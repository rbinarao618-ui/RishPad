package com.example.uhid

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DaemonBridgeMode(val label: String, val description: String) {
    KERN_UHID(
        "KERN /dev/uhid",
        "Linux /dev/uhid hardware Mouse + Keyboard active with Android default OS cursor"
    ),
    SHIZUKU_INJECT(
        "SHIZUKU INJECT",
        "InputManager system Mouse + Keyboard via ADB/rish (UID 2000)"
    ),
    A11Y_BRIDGE(
        "ON-DEVICE MOUSE & KBD",
        "Active without Wireless Debugging or root — clicks, drags, scrolls & types in any app"
    ),
    SIM_LOOPBACK(
        "LOCAL STAGE ONLY",
        "Enable On-Device Input (no ADB) or launch UHID daemon via ADB / rish"
    )
}

data class DaemonProbeInfo(
    val mode: DaemonBridgeMode?,
    val inputDeviceId: Int = -1,
    val kernelStarted: Boolean = false,
    val uid: Int = -1,
    val errorHint: String = ""
)

object UhidDaemonClient {
    private val singleThreadDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + singleThreadDispatcher)

    private var socket: Socket? = null
    private var writer: PrintWriter? = null
    private var reader: BufferedReader? = null

    @Volatile
    var connectedDaemonMode: DaemonBridgeMode? = null
        private set

    @Volatile
    var lastProbeInfo: DaemonProbeInfo = DaemonProbeInfo(null)
        private set

    fun probeAndConnect(onResult: (DaemonProbeInfo) -> Unit = {}) {
        scope.launch {
            val info = connectInternal()
            withContext(Dispatchers.Main) { onResult(info) }
        }
    }

    fun sendCursorSync(xPx: Float, yPx: Float) {
        if (connectedDaemonMode == null) return
        scope.launch {
            sendLine("CURSOR:${xPx.toInt()},${yPx.toInt()}")
        }
    }

    fun sendUhidFrame(uhidFrameBytes: ByteArray) {
        if (connectedDaemonMode == null) return
        val hex = UhidProtocol.toCompactHex(uhidFrameBytes)
        scope.launch {
            sendLine("UHID:$hex")
        }
    }

    fun disconnect() {
        scope.launch {
            closeInternal()
            connectedDaemonMode = null
            lastProbeInfo = DaemonProbeInfo(null)
        }
    }

    suspend fun tryAutoStartDaemon(context: Context): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val existing = probeBlocking()
        if (existing.mode != null) {
            return@withContext true to formatSuccessMsg(existing)
        }

        val apkPath = context.applicationInfo.sourceDir
        val binDir = File(context.filesDir, "bin")
        val rish = File(binDir, "rish")
        val launchExpr =
            "trap '' HUP; " +
                "if command -v setsid >/dev/null 2>&1; then " +
                "setsid nohup /system/bin/app_process -Djava.class.path=$apkPath /system/bin --nice-name=rishpad_uhid com.example.uhid.UhidKernelDaemon </dev/null >/data/local/tmp/rishpad_uhid.log 2>&1 & " +
                "else " +
                "nohup /system/bin/app_process -Djava.class.path=$apkPath /system/bin --nice-name=rishpad_uhid com.example.uhid.UhidKernelDaemon </dev/null >/data/local/tmp/rishpad_uhid.log 2>&1 & " +
                "fi"

        // Try `su` first if rooted (UID 0 can open /dev/uhid directly for native default cursor!)
        val hasSu = listOf("/system/xbin/su", "/system/bin/su", "/sbin/su").any { File(it).exists() }
        if (hasSu) {
            runCatching {
                val p = ProcessBuilder("su", "-c", launchExpr).start()
                p.waitFor()
            }
            repeat(4) {
                Thread.sleep(300)
                val infoAfterSu = probeBlocking()
                if (infoAfterSu.mode != null) {
                    return@withContext true to formatSuccessMsg(infoAfterSu)
                }
            }
        }

        // Try `rish` if rish_shizuku.dex is deployed alongside rish
        if (File(binDir, "rish_shizuku.dex").exists() && rish.exists()) {
            val rishCmd = "sh \"${rish.absolutePath}\" -c \"$launchExpr\""
            runCatching {
                val pb = ProcessBuilder("/system/bin/sh", "-c", rishCmd)
                pb.environment()["RISH_APPLICATION_ID"] = context.packageName
                pb.start().waitFor()
            }
            repeat(4) {
                Thread.sleep(300)
                val infoAfterRish = probeBlocking()
                if (infoAfterRish.mode != null) {
                    return@withContext true to formatSuccessMsg(infoAfterRish)
                }
            }
        }

        val adbHint =
            "adb shell \"setsid nohup /system/bin/app_process -Djava.class.path=$apkPath /system/bin --nice-name=rishpad_uhid com.example.uhid.UhidKernelDaemon </dev/null >/data/local/tmp/rishpad_uhid.log 2>&1 &\""
        false to "Run via ADB or rish: $adbHint"
    }

    private fun formatSuccessMsg(info: DaemonProbeInfo): String {
        return when (info.mode) {
            DaemonBridgeMode.KERN_UHID ->
                "Kernel /dev/uhid active (InputDevice #${info.inputDeviceId}) — Android default cursor enabled"
            DaemonBridgeMode.SHIZUKU_INJECT ->
                "InputManager bridge active (UID ${info.uid}, /dev/uhid=${info.errorHint.ifEmpty { "restricted" }})"
            else -> "Connected"
        }
    }

    private fun probeBlocking(): DaemonProbeInfo {
        return try {
            connectInternal()
        } catch (_: Exception) {
            DaemonProbeInfo(null)
        }
    }

    private fun connectInternal(): DaemonProbeInfo {
        closeInternal()
        return try {
            val sock = Socket()
            sock.connect(InetSocketAddress("127.0.0.1", UhidKernelDaemon.PORT), 350)
            sock.soTimeout = 600
            val w = PrintWriter(sock.getOutputStream(), true)
            val r = BufferedReader(InputStreamReader(sock.getInputStream()))
            val hello = r.readLine() ?: ""
            w.println("PING")
            val pingResp = r.readLine() ?: hello
            val info = parseProbeInfo(pingResp)
            if (info.mode != null) {
                socket = sock
                writer = w
                reader = r
                connectedDaemonMode = info.mode
                lastProbeInfo = info
            } else {
                sock.close()
                connectedDaemonMode = null
                lastProbeInfo = DaemonProbeInfo(null)
            }
            info
        } catch (_: Exception) {
            connectedDaemonMode = null
            lastProbeInfo = DaemonProbeInfo(null)
            lastProbeInfo
        }
    }

    private fun sendLine(line: String) {
        val w = writer ?: connectInternal().let { writer } ?: return
        runCatching {
            w.println(line)
            if (w.checkError()) {
                closeInternal()
                connectedDaemonMode = null
            }
        }.onFailure {
            closeInternal()
            connectedDaemonMode = null
        }
    }

    private fun parseProbeInfo(response: String): DaemonProbeInfo {
        val mode = when {
            response.contains("KERN_UHID") -> DaemonBridgeMode.KERN_UHID
            response.contains("SHIZUKU_INJECT") -> DaemonBridgeMode.SHIZUKU_INJECT
            else -> null
        }
        var devId = -1
        var started = false
        var uid = -1
        var err = ""
        response.split(":").forEach { part ->
            when {
                part.startsWith("DEVID=") -> devId = part.removePrefix("DEVID=").toIntOrNull() ?: -1
                part.startsWith("STARTED=") -> started = part.removePrefix("STARTED=").toBooleanStrictOrNull() ?: false
                part.startsWith("UID=") -> uid = part.removePrefix("UID=").toIntOrNull() ?: -1
                part.startsWith("ERR=") -> err = part.removePrefix("ERR=")
            }
        }
        return DaemonProbeInfo(mode, devId, started, uid, err)
    }

    private fun closeInternal() {
        runCatching { writer?.close() }
        runCatching { reader?.close() }
        runCatching { socket?.close() }
        writer = null
        reader = null
        socket = null
    }
}
