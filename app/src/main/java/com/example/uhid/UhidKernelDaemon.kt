package com.example.uhid

import android.annotation.SuppressLint
import android.hardware.input.InputManager
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import java.io.BufferedReader
import java.io.File
import java.io.FileDescriptor
import java.io.InputStreamReader
import java.io.PrintWriter
import kotlin.system.exitProcess
import java.lang.reflect.Method
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Privileged / Shell UHID & InputManager Daemon.
 * Launched via ADB (`adb shell "setsid nohup /system/bin/app_process -Djava.class.path=... /system/bin --nice-name=rishpad_uhid com.example.uhid.UhidKernelDaemon </dev/null >/data/local/tmp/rishpad_uhid.log 2>&1 &"`),
 * `rish start-uhid`, `shizuku.sh start-uhid`, or `su`.
 *
 * Tier 1 (KERN_UHID): Opens Linux `/dev/uhid`, sends `UHID_CREATE2`, waits for kernel `UHID_START`,
 *   verifies registration in Android `InputManager` (`InputDevice`), and streams `UHID_INPUT2` packets.
 *   Android's InputReader + PointerController automatically display the ACTUAL default system mouse cursor!
 * Tier 2 (SHIZUKU_INJECT): If `/dev/uhid` is denied (e.g. SELinux/DAC on stock UID 2000), uses
 *   `InputManager.injectInputEvent` (`SOURCE_MOUSE` / `SOURCE_KEYBOARD`) with `INJECT_EVENTS`.
 */
object UhidKernelDaemon {
    const val PORT = 47891
    const val DEVICE_NAME = "RishPad Virtual Mouse & Keyboard"

    private val running = AtomicBoolean(true)
    private val clientSeq = AtomicInteger(1)
    private val inputLock = Any()
    private val uhidWriteLock = Any()

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var uhidFd: FileDescriptor? = null
    private var uhidReaderThread: Thread? = null
    @Volatile
    private var uhidStartedByKernel = false
    @Volatile
    private var registeredInputDeviceId: Int = -1
    @Volatile
    private var uhidOpenError: String = ""
    @Volatile
    private var mode: String = "DISCONNECTED"

    private var inputManagerInstance: Any? = null
    private var injectMethod: Method? = null
    private var setActionButtonMethod: Method? = null

    private var cursorX = 540f
    private var cursorY = 960f
    private var displayWidth = 1080f
    private var displayHeight = 1920f
    private var prevButtons = 0
    private var downTime = 0L
    private var touchDownTime = 0L
    private val activeTouchSlots = LinkedHashMap<Int, Pair<Float, Float>>()
    private val injectedHeldKeys = mutableMapOf<Int, Long>()

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.any { it == "--daemon" }) {
            launchDetachedDaemonAndWait(args)
            return
        }

        // Detach from controlling terminal/PTY if not already session leader
        runCatching { Os.setsid() }

        if (Looper.getMainLooper() == null) {
            @Suppress("DEPRECATION")
            Looper.prepareMainLooper()
        }

        // Replace any stale local daemon listening on PORT before binding
        requestExistingDaemonQuit()

        initInputManagerReflection()

        if (!tryOpenKernelUhid()) {
            mode = if (injectMethod != null) "SHIZUKU_INJECT" else "UNPRIVILEGED"
        }

        val server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 8)
        }
        serverSocket = server

        println(
            "RishPad UHID Daemon listening on 127.0.0.1:$PORT " +
                "mode=$mode uid=${Os.getuid()} devId=$registeredInputDeviceId err=$uhidOpenError"
        )

        Runtime.getRuntime().addShutdownHook(Thread {
            running.set(false)
            cleanup()
            runCatching { server.close() }
        })

        val acceptThread = Thread({
            while (running.get()) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                val id = clientSeq.getAndIncrement()
                Thread({
                    runCatching { handleClient(client) }
                }, "uhid-client-$id").apply {
                    isDaemon = true
                    start()
                }
            }
            shutdownMainLoop()
        }, "uhid-socket-server")
        acceptThread.isDaemon = false
        acceptThread.start()

        // Pump main Looper so InputManagerGlobal / Binder callbacks never stall
        runCatching { Looper.loop() }
        cleanup()
    }

    private fun launchDetachedDaemonAndWait(args: Array<String>) {
        val apkPath = args.firstOrNull { it.startsWith("--apk=") }?.removePrefix("--apk=")
            ?: System.getProperty("java.class.path")?.takeIf { it.isNotBlank() }
            ?: System.getenv("CLASSPATH")?.takeIf { it.isNotBlank() }
        if (apkPath.isNullOrBlank()) {
            System.err.println("Missing java.class.path / CLASSPATH for RishPad APK")
            exitProcess(2)
        }

        requestExistingDaemonQuit()

        val logFile = resolveWritableLogFile()
        val hasSetsid = listOf("/system/bin/setsid", "/system/xbin/setsid").any { File(it).canExecute() }
        val hasNohup = listOf("/system/bin/nohup", "/system/xbin/nohup").any { File(it).canExecute() }

        val execPrefix = when {
            hasSetsid -> "trap '' HUP; exec setsid"
            hasNohup -> "exec nohup"
            else -> "trap '' HUP; exec"
        }
        val innerCmd =
            "$execPrefix /system/bin/app_process -Djava.class.path=\"$apkPath\" /system/bin --nice-name=rishpad_uhid com.example.uhid.UhidKernelDaemon"

        val child = try {
            ProcessBuilder("/system/bin/sh", "-c", innerCmd).apply {
                environment()["CLASSPATH"] = apkPath
                redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
                redirectOutput(ProcessBuilder.Redirect.to(logFile))
                redirectErrorStream(true)
            }.start()
        } catch (t: Throwable) {
            System.err.println("Failed to spawn detached UHID daemon: ${t.message}")
            exitProcess(1)
        }

        val deadline = System.currentTimeMillis() + 3000L
        while (System.currentTimeMillis() < deadline) {
            val status = probeLocalDaemon()
            if (status != null) {
                println("OK: RishPad UHID Daemon active ($status)")
                exitProcess(0)
            }
            val exitCode = runCatching { child.exitValue() }.getOrNull()
            if (exitCode != null && exitCode != 0) {
                val tail = runCatching {
                    if (logFile.absolutePath != "/dev/null" && logFile.canRead()) {
                        logFile.readText().trim()
                    } else {
                        ""
                    }
                }.getOrDefault("")
                val sigHint = if (exitCode == 137) " (SIGKILL / Killed)" else ""
                System.err.println("Daemon exited code=$exitCode$sigHint uid=${Os.getuid()}: $tail")
                exitProcess(exitCode)
            }
            Thread.sleep(150)
        }

        val tail = runCatching {
            if (logFile.absolutePath != "/dev/null" && logFile.canRead()) logFile.readText().trim() else ""
        }.getOrDefault("")
        System.err.println("Timed out waiting for daemon on 127.0.0.1:$PORT. $tail")
        exitProcess(1)
    }

    private fun resolveWritableLogFile(): File {
        val primary = File("/data/local/tmp/rishpad_uhid.log")
        val ok = runCatching {
            primary.parentFile?.mkdirs()
            primary.writeText("")
            true
        }.getOrDefault(false)
        return if (ok) primary else File("/dev/null")
    }

    private fun probeLocalDaemon(): String? {
        return runCatching {
            Socket().use { sock ->
                sock.connect(InetSocketAddress("127.0.0.1", PORT), 200)
                sock.soTimeout = 300
                val r = BufferedReader(InputStreamReader(sock.getInputStream()))
                val w = PrintWriter(sock.getOutputStream(), true)
                r.readLine()
                w.println("PING")
                r.readLine()?.takeIf { it.contains("MODE:") }
            }
        }.getOrNull()
    }

    private fun requestExistingDaemonQuit() {
        runCatching {
            Socket().use { sock ->
                sock.connect(InetSocketAddress("127.0.0.1", PORT), 200)
                sock.soTimeout = 250
                val w = PrintWriter(sock.getOutputStream(), true)
                w.println("QUIT")
                Thread.sleep(150)
            }
        }
    }

    private fun shutdownMainLoop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        runCatching { Looper.getMainLooper()?.quitSafely() }
    }

    private fun tryOpenKernelUhid(): Boolean {
        return try {
            val fd = Os.open("/dev/uhid", OsConstants.O_RDWR or OsConstants.O_NONBLOCK, 0)
            uhidFd = fd
            mode = "KERN_UHID"
            startUhidReaderThread(fd)

            // Register real Linux kernel USB Mouse + Keyboard via UHID_CREATE2
            val create2 = UhidProtocol.padToKernelStruct(
                UhidProtocol.buildCreate2Event(
                    name = DEVICE_NAME,
                    bus = UhidBusType.BUS_USB
                )
            )
            Os.write(fd, create2, 0, create2.size)

            // Wait briefly for kernel hid-generic + Android InputManager to register the InputDevice
            val deadline = SystemClock.uptimeMillis() + 650L
            while (SystemClock.uptimeMillis() < deadline) {
                val devId = findRegisteredUhidInputDeviceId()
                if (devId > 0) {
                    registeredInputDeviceId = devId
                    break
                }
                Thread.sleep(45)
            }
            true
        } catch (e: ErrnoException) {
            uhidOpenError = Os.strerror(e.errno) ?: "errno=${e.errno}"
            System.err.println("Cannot open /dev/uhid (${uhidOpenError}); using InputManager injection")
            false
        } catch (t: Throwable) {
            uhidOpenError = t.message ?: "unknown"
            System.err.println("Cannot open /dev/uhid (${uhidOpenError}); using InputManager injection")
            false
        }
    }

    private fun startUhidReaderThread(fd: FileDescriptor) {
        val thread = Thread({
            val buf = ByteArray(UhidProtocol.UHID_EVENT_STRUCT_SIZE)
            while (running.get() && uhidFd != null) {
                try {
                    val read = Os.read(fd, buf, 0, buf.size)
                    if (read >= 4) {
                        val evType = ByteBuffer.wrap(buf, 0, 4)
                            .order(ByteOrder.LITTLE_ENDIAN)
                            .int
                        when (evType) {
                            UhidEventType.UHID_START.code -> {
                                uhidStartedByKernel = true
                                if (registeredInputDeviceId <= 0) {
                                    registeredInputDeviceId = findRegisteredUhidInputDeviceId()
                                }
                            }
                            UhidEventType.UHID_STOP.code -> uhidStartedByKernel = false
                            UhidEventType.UHID_GET_REPORT.code -> if (read >= 9) {
                                val reqId = ByteBuffer.wrap(buf, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
                                val rnum = buf[8].toInt() and 0xFF
                                val replyData = if (rnum == UhidProtocol.REPORT_ID_TOUCH_FEATURE.toInt()) {
                                    byteArrayOf(
                                        UhidProtocol.REPORT_ID_TOUCH_FEATURE,
                                        UhidProtocol.MAX_MULTITOUCH_FINGERS.toByte()
                                    )
                                } else {
                                    byteArrayOf(rnum.toByte(), 0x00)
                                }
                                val reply = UhidProtocol.padToKernelStruct(
                                    UhidProtocol.buildGetReportReplyEvent(reqId, 0, replyData)
                                )
                                synchronized(uhidWriteLock) {
                                    runCatching { Os.write(fd, reply, 0, reply.size) }
                                }
                            }
                            UhidEventType.UHID_SET_REPORT.code -> if (read >= 8) {
                                val reqId = ByteBuffer.wrap(buf, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
                                val reply = UhidProtocol.padToKernelStruct(
                                    UhidProtocol.buildSetReportReplyEvent(reqId, 0)
                                )
                                synchronized(uhidWriteLock) {
                                    runCatching { Os.write(fd, reply, 0, reply.size) }
                                }
                            }
                        }
                    } else {
                        Thread.sleep(25)
                    }
                } catch (e: ErrnoException) {
                    if (e.errno == OsConstants.EAGAIN) {
                        Thread.sleep(30)
                    } else {
                        break
                    }
                } catch (_: Throwable) {
                    break
                }
            }
        }, "uhid-kernel-reader")
        thread.isDaemon = true
        thread.start()
        uhidReaderThread = thread
    }

    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun initInputManagerReflection() {
        try {
            val imClass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                runCatching { Class.forName("android.hardware.input.InputManagerGlobal") }
                    .getOrElse { InputManager::class.java }
            } else {
                InputManager::class.java
            }
            val getInstance = imClass.getMethod("getInstance")
            inputManagerInstance = getInstance.invoke(null)
            injectMethod = imClass.getMethod(
                "injectInputEvent",
                InputEvent::class.java,
                Int::class.javaPrimitiveType
            )
            setActionButtonMethod = runCatching {
                MotionEvent::class.java.getMethod("setActionButton", Int::class.javaPrimitiveType)
            }.getOrNull()
        } catch (t: Throwable) {
            System.err.println("InputManager reflection init failed: ${t.message}")
        }
    }

    private fun findRegisteredUhidInputDeviceId(): Int {
        return runCatching {
            val ids = InputDevice.getDeviceIds()
            ids.firstOrNull { id ->
                val dev = InputDevice.getDevice(id)
                dev != null &&
                    dev.name.contains("RishPad", ignoreCase = true) &&
                    ((dev.sources and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE)
            } ?: -1
        }.getOrDefault(-1)
    }

    private fun statusLine(): String {
        if (mode == "KERN_UHID" && registeredInputDeviceId <= 0) {
            registeredInputDeviceId = findRegisteredUhidInputDeviceId()
        }
        return "MODE:$mode:DEVID=$registeredInputDeviceId:STARTED=$uhidStartedByKernel:UID=${Os.getuid()}:ERR=$uhidOpenError"
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
            val writer = PrintWriter(sock.getOutputStream(), true)
            writer.println("HELLO:${statusLine()}")

            while (running.get()) {
                val line = reader.readLine() ?: break
                when {
                    line == "PING" -> writer.println(statusLine())
                    line.startsWith("BOUNDS:") -> {
                        val parts = line.removePrefix("BOUNDS:").split(",")
                        if (parts.size == 2) {
                            synchronized(inputLock) {
                                val w = parts[0].toFloatOrNull()
                                val h = parts[1].toFloatOrNull()
                                if (w != null && w >= 100f) displayWidth = w
                                if (h != null && h >= 100f) displayHeight = h
                                cursorX = cursorX.coerceIn(0f, (displayWidth - 1f).coerceAtLeast(1f))
                                cursorY = cursorY.coerceIn(0f, (displayHeight - 1f).coerceAtLeast(1f))
                            }
                        }
                    }
                    line.startsWith("CURSOR:") -> {
                        val parts = line.removePrefix("CURSOR:").split(",")
                        if (parts.size == 2) {
                            synchronized(inputLock) {
                                cursorX = (parts[0].toFloatOrNull() ?: cursorX)
                                    .coerceIn(0f, (displayWidth - 1f).coerceAtLeast(1f))
                                cursorY = (parts[1].toFloatOrNull() ?: cursorY)
                                    .coerceIn(0f, (displayHeight - 1f).coerceAtLeast(1f))
                            }
                        }
                    }
                    line.startsWith("UHID:") -> {
                        val bytes = runCatching {
                            UhidProtocol.fromCompactHex(line.removePrefix("UHID:"))
                        }.getOrNull() ?: continue
                        processUhidBytes(bytes)
                    }
                    line == "DESTROY" -> {
                        destroyKernelDevice()
                        writer.println("OK:DESTROY")
                    }
                    line == "QUIT" -> {
                        writer.println("BYE")
                        shutdownMainLoop()
                        break
                    }
                }
            }
        }
    }

    private fun processUhidBytes(compactFrame: ByteArray) {
        val fd = uhidFd
        if (fd != null && mode == "KERN_UHID") {
            // Handle 10-finger multitouch separately via InputManager injection so primary
            // /dev/uhid stays a pure Mouse + Keyboard HID device with native OS cursor.
            UhidProtocol.decodeMultitouchInput2Event(compactFrame)?.let { mt ->
                synchronized(inputLock) {
                    injectMultitouchReport(mt)
                }
                return
            }
            // Avoid double-creating if we already created the kernel device on startup
            if (compactFrame.size >= 4) {
                val evType = ByteBuffer.wrap(compactFrame, 0, 4)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .int
                if (evType == UhidEventType.UHID_CREATE2.code && registeredInputDeviceId > 0) {
                    return
                }
            }
            val padded = UhidProtocol.padToKernelStruct(compactFrame)
            synchronized(uhidWriteLock) {
                runCatching { Os.write(fd, padded, 0, padded.size) }
                    .onFailure { System.err.println("/dev/uhid write failed: ${it.message}") }
            }
            return
        }

        if (mode == "SHIZUKU_INJECT") {
            UhidProtocol.decodeMultitouchInput2Event(compactFrame)?.let { mt ->
                synchronized(inputLock) {
                    injectMultitouchReport(mt)
                }
                return
            }
            UhidProtocol.decodeMouseInput2Event(compactFrame)?.let { mouse ->
                synchronized(inputLock) {
                    injectMouseReport(mouse)
                }
                return
            }
            UhidProtocol.decodeKeyboardInput2Event(compactFrame)?.let { kbd ->
                injectKeyboardReport(kbd)
            }
        }
    }

    private fun injectMouseReport(report: DecodedMouseReport) {
        val now = SystemClock.uptimeMillis()
        cursorX = (cursorX + report.dx).coerceIn(0f, (displayWidth - 1f).coerceAtLeast(1f))
        cursorY = (cursorY + report.dy).coerceIn(0f, (displayHeight - 1f).coerceAtLeast(1f))

        val buttonState = toAndroidButtonState(report.buttonsMask)
        val pressedDiff = report.buttonsMask and prevButtons.inv()
        val releasedDiff = prevButtons and report.buttonsMask.inv()

        if (pressedDiff != 0 && prevButtons == 0) {
            downTime = now
            sendMouseMotion(downTime, now, MotionEvent.ACTION_DOWN, buttonState, 0, 0f, 0f)
            val btn = firstChangedButton(pressedDiff)
            sendMouseMotion(downTime, now, MotionEvent.ACTION_BUTTON_PRESS, buttonState, btn, 0f, 0f)
        } else if (pressedDiff != 0) {
            val btn = firstChangedButton(pressedDiff)
            sendMouseMotion(downTime, now, MotionEvent.ACTION_BUTTON_PRESS, buttonState, btn, 0f, 0f)
        }

        if (report.dx != 0 || report.dy != 0) {
            val action = if (buttonState != 0) MotionEvent.ACTION_MOVE else MotionEvent.ACTION_HOVER_MOVE
            sendMouseMotion(if (buttonState != 0) downTime else now, now, action, buttonState, 0, 0f, 0f)
        }

        if (report.wheel != 0 || report.pan != 0) {
            if (buttonState == 0) {
                sendMouseMotion(now, now, MotionEvent.ACTION_HOVER_MOVE, 0, 0, 0f, 0f)
            }
            sendMouseMotion(
                now,
                now,
                MotionEvent.ACTION_SCROLL,
                buttonState,
                0,
                report.wheel.toFloat(),
                report.pan.toFloat()
            )
        }

        if (releasedDiff != 0) {
            val btn = firstChangedButton(releasedDiff)
            sendMouseMotion(downTime, now, MotionEvent.ACTION_BUTTON_RELEASE, buttonState, btn, 0f, 0f)
            if (report.buttonsMask == 0) {
                sendMouseMotion(downTime, now, MotionEvent.ACTION_UP, 0, 0, 0f, 0f)
            }
        }

        prevButtons = report.buttonsMask
    }

    private fun sendMouseMotion(
        downT: Long,
        eventT: Long,
        action: Int,
        buttonState: Int,
        actionButton: Int,
        vScroll: Float,
        hScroll: Float
    ) {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_MOUSE
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = cursorX
                y = cursorY
                pressure = if (buttonState != 0) 1f else 0f
                size = 1f
                if (action == MotionEvent.ACTION_SCROLL) {
                    setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll)
                    setAxisValue(MotionEvent.AXIS_HSCROLL, hScroll)
                }
            }
        )
        val ev = MotionEvent.obtain(
            downT,
            eventT,
            action,
            1,
            props,
            coords,
            0,
            buttonState,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
        if (actionButton != 0) {
            runCatching { setActionButtonMethod?.invoke(ev, actionButton) }
        }
        injectEvent(ev)
        ev.recycle()
    }

    private fun injectMultitouchReport(report: DecodedMultitouchReport) {
        val now = SystemClock.uptimeMillis()
        val maxW = (displayWidth - 1f).coerceAtLeast(1f)
        val maxH = (displayHeight - 1f).coerceAtLeast(1f)
        val desired = LinkedHashMap<Int, Pair<Float, Float>>()
        for (c in report.contacts) {
            if (c.tipDown && desired.size < UhidProtocol.MAX_MULTITOUCH_FINGERS) {
                val px = (c.normX.coerceIn(0f, 1f) * maxW).coerceIn(0f, maxW)
                val py = (c.normY.coerceIn(0f, 1f) * maxH).coerceIn(0f, maxH)
                desired[c.slotId.coerceIn(0, UhidProtocol.MAX_MULTITOUCH_FINGERS - 1)] = px to py
            }
        }

        // 1. Lift any pointers that are no longer down
        val liftedSlots = activeTouchSlots.keys.filter { it !in desired }
        for (slot in liftedSlots) {
            val idx = activeTouchSlots.keys.indexOf(slot)
            if (idx >= 0) {
                val action = if (activeTouchSlots.size <= 1) {
                    MotionEvent.ACTION_UP
                } else {
                    MotionEvent.ACTION_POINTER_UP or (idx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                }
                sendTouchMotion(touchDownTime, now, action, activeTouchSlots)
            }
            activeTouchSlots.remove(slot)
        }

        // 2. Press any newly added pointers (up to 10 simultaneous fingers)
        val addedSlots = desired.keys.filter { it !in activeTouchSlots }
        for (slot in addedSlots) {
            val coords = desired[slot] ?: continue
            if (activeTouchSlots.isEmpty()) {
                touchDownTime = now
                activeTouchSlots[slot] = coords
                sendTouchMotion(touchDownTime, now, MotionEvent.ACTION_DOWN, activeTouchSlots)
            } else if (activeTouchSlots.size < UhidProtocol.MAX_MULTITOUCH_FINGERS) {
                activeTouchSlots[slot] = coords
                val idx = activeTouchSlots.keys.indexOf(slot)
                sendTouchMotion(
                    touchDownTime,
                    now,
                    MotionEvent.ACTION_POINTER_DOWN or (idx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    activeTouchSlots
                )
            }
        }

        // 3. Emit ACTION_MOVE across all held pointers when coordinates updated
        var anyMoved = false
        for ((slot, pos) in desired) {
            val prev = activeTouchSlots[slot]
            if (prev != null && (kotlin.math.abs(prev.first - pos.first) >= 0.25f || kotlin.math.abs(prev.second - pos.second) >= 0.25f)) {
                anyMoved = true
            }
            if (slot in activeTouchSlots) {
                activeTouchSlots[slot] = pos
            }
        }
        if (anyMoved && activeTouchSlots.isNotEmpty()) {
            sendTouchMotion(touchDownTime, now, MotionEvent.ACTION_MOVE, activeTouchSlots)
        }
    }

    private fun sendTouchMotion(
        downT: Long,
        eventT: Long,
        action: Int,
        slots: Map<Int, Pair<Float, Float>>
    ) {
        if (slots.isEmpty()) return
        val count = slots.size.coerceAtMost(UhidProtocol.MAX_MULTITOUCH_FINGERS)
        val props = Array(count) { MotionEvent.PointerProperties() }
        val coords = Array(count) { MotionEvent.PointerCoords() }
        var i = 0
        for ((slotId, pos) in slots) {
            if (i >= count) break
            props[i].id = slotId
            props[i].toolType = MotionEvent.TOOL_TYPE_FINGER
            coords[i].x = pos.first
            coords[i].y = pos.second
            coords[i].pressure = 1f
            coords[i].size = 0.08f
            i++
        }
        val ev = MotionEvent.obtain(
            downT,
            eventT,
            action,
            count,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            0
        )
        injectEvent(ev)
        ev.recycle()
    }

    private fun injectKeyboardReport(report: DecodedKeyboardReport) {
        val now = SystemClock.uptimeMillis()
        val meta = HidKeyCodes.toAndroidMetaState(report.modifierMask)
        val targetKeyCodes = buildSet {
            if (report.modifierMask and HidKeyCodes.MOD_LEFT_CTRL != 0) add(KeyEvent.KEYCODE_CTRL_LEFT)
            if (report.modifierMask and HidKeyCodes.MOD_RIGHT_CTRL != 0) add(KeyEvent.KEYCODE_CTRL_RIGHT)
            if (report.modifierMask and HidKeyCodes.MOD_LEFT_SHIFT != 0) add(KeyEvent.KEYCODE_SHIFT_LEFT)
            if (report.modifierMask and HidKeyCodes.MOD_RIGHT_SHIFT != 0) add(KeyEvent.KEYCODE_SHIFT_RIGHT)
            if (report.modifierMask and HidKeyCodes.MOD_LEFT_ALT != 0) add(KeyEvent.KEYCODE_ALT_LEFT)
            if (report.modifierMask and HidKeyCodes.MOD_RIGHT_ALT != 0) add(KeyEvent.KEYCODE_ALT_RIGHT)
            if (report.modifierMask and HidKeyCodes.MOD_LEFT_META != 0) add(KeyEvent.KEYCODE_META_LEFT)
            if (report.modifierMask and HidKeyCodes.MOD_RIGHT_META != 0) add(KeyEvent.KEYCODE_META_RIGHT)
            report.keyCodes.forEach { usage ->
                val kc = HidKeyCodes.toAndroidKeyCode(usage)
                if (kc != KeyEvent.KEYCODE_UNKNOWN) add(kc)
            }
        }

        synchronized(inputLock) {
            // Release keys no longer present in the HID report after holding for any duration
            val released = injectedHeldKeys.keys.filter { it !in targetKeyCodes }
            for (keyCode in released) {
                val keyDownTime = injectedHeldKeys.remove(keyCode) ?: now
                val up = KeyEvent(
                    keyDownTime,
                    now,
                    KeyEvent.ACTION_UP,
                    keyCode,
                    0,
                    meta,
                    KeyCharacterMap.VIRTUAL_KEYBOARD,
                    0,
                    0,
                    InputDevice.SOURCE_KEYBOARD
                )
                injectEvent(up)
            }

            // Press newly held keys and keep them down until a later report releases them
            for (keyCode in targetKeyCodes) {
                if (!injectedHeldKeys.containsKey(keyCode)) {
                    injectedHeldKeys[keyCode] = now
                    val down = KeyEvent(
                        now,
                        now,
                        KeyEvent.ACTION_DOWN,
                        keyCode,
                        0,
                        meta,
                        KeyCharacterMap.VIRTUAL_KEYBOARD,
                        0,
                        0,
                        InputDevice.SOURCE_KEYBOARD
                    )
                    injectEvent(down)
                }
            }
        }
    }

    private fun injectEvent(event: InputEvent) {
        val im = inputManagerInstance ?: return
        val method = injectMethod ?: return
        runCatching {
            method.invoke(im, event, 0)
        }.onFailure { err ->
            System.err.println("injectInputEvent failed: ${err.cause?.message ?: err.message}")
        }
    }

    private fun toAndroidButtonState(mask: Int): Int {
        var state = 0
        if (mask and UhidProtocol.MOUSE_BTN_LEFT != 0) state = state or MotionEvent.BUTTON_PRIMARY
        if (mask and UhidProtocol.MOUSE_BTN_RIGHT != 0) state = state or MotionEvent.BUTTON_SECONDARY
        if (mask and UhidProtocol.MOUSE_BTN_MIDDLE != 0) state = state or MotionEvent.BUTTON_TERTIARY
        return state
    }

    private fun firstChangedButton(diff: Int): Int = when {
        diff and UhidProtocol.MOUSE_BTN_LEFT != 0 -> MotionEvent.BUTTON_PRIMARY
        diff and UhidProtocol.MOUSE_BTN_RIGHT != 0 -> MotionEvent.BUTTON_SECONDARY
        diff and UhidProtocol.MOUSE_BTN_MIDDLE != 0 -> MotionEvent.BUTTON_TERTIARY
        else -> 0
    }

    private fun destroyKernelDevice() {
        val fd = uhidFd ?: return
        val destroy = UhidProtocol.padToKernelStruct(
            UhidProtocol.buildSimpleLifecycleEvent(UhidEventType.UHID_DESTROY)
        )
        runCatching { Os.write(fd, destroy, 0, destroy.size) }
        registeredInputDeviceId = -1
        uhidStartedByKernel = false
    }

    private fun cleanup() {
        destroyKernelDevice()
        uhidFd?.let { runCatching { Os.close(it) } }
        uhidFd = null
    }
}
