package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.uhid.HidKeyCodes
import com.example.uhid.UhidBusEngine
import java.lang.ref.WeakReference
import kotlin.math.abs

/**
 * On-Device Mouse & Keyboard Accessibility Bridge (Zero Wireless Debugging, Zero ADB, Zero Root).
 * Translates UHID mouse packets (move, click, hold-drag, 2-finger scroll, RMB back, MMB home)
 * and USB HID Usage 0x07 keyboard packets (typing, Backspace, Enter, Arrows, Ctrl+A/C/V/X)
 * into real system-wide Android input across any app.
 */
class RishPadAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var maxDisplayWidthPx = 1080f

    @Volatile
    private var maxDisplayHeightPx = 1920f

    // Synchronized continuous drag stroke state (API 26+) so fast moves never cancel an in-flight stroke
    private val dragLock = Any()
    private var isDragSessionActive = false
    private var dragStrokeInFlight = false
    private var activeDragStroke: GestureDescription.StrokeDescription? = null
    private var lastSentDragX = 0f
    private var lastSentDragY = 0f
    private var pendingDragX = 0f
    private var pendingDragY = 0f
    private var pendingEndDrag = false

    // Scroll coalescing buffer to avoid dropping rapid 2-finger trackpad scroll ticks
    private var pendingScrollX = 540f
    private var pendingScrollY = 960f
    private var pendingWheel = 0
    private var pendingPan = 0
    private var scrollRunnableScheduled = false
    private var scrollGestureInFlight = false

    private val flushScrollRunnable = Runnable {
        scrollRunnableScheduled = false
        val w = pendingWheel
        val p = pendingPan
        val x = clampX(pendingScrollX)
        val y = clampY(pendingScrollY)
        pendingWheel = 0
        pendingPan = 0
        if (w != 0 || p != 0) {
            dispatchScrollInternal(x, y, w, p, allowGesture = true, onDone = null)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        UhidBusEngine.setAccessibilityBridgeActive(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Active input dispatch only
    }

    override fun onInterrupt() {
        synchronized(dragLock) {
            isDragSessionActive = false
            dragStrokeInFlight = false
            activeDragStroke = null
            pendingEndDrag = false
        }
        scrollGestureInFlight = false
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(flushScrollRunnable)
        synchronized(dragLock) {
            isDragSessionActive = false
            dragStrokeInFlight = false
            activeDragStroke = null
            pendingEndDrag = false
        }
        scrollGestureInFlight = false
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        UhidBusEngine.setAccessibilityBridgeActive(false)
        super.onDestroy()
    }

    fun setDisplayBounds(widthPx: Float, heightPx: Float) {
        if (widthPx > 100f && heightPx > 100f) {
            maxDisplayWidthPx = widthPx
            maxDisplayHeightPx = heightPx
        }
    }

    private fun clampX(xPx: Float): Float =
        xPx.coerceIn(1f, (maxDisplayWidthPx - 2f).coerceAtLeast(2f))

    private fun clampY(yPx: Float): Float =
        yPx.coerceIn(1f, (maxDisplayHeightPx - 2f).coerceAtLeast(2f))

    fun performTapAt(xPx: Float, yPx: Float, onComplete: (() -> Unit)? = null) {
        val x = clampX(xPx)
        val y = clampY(yPx)
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 42L)
        val callback = if (onComplete != null) {
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) = onComplete()
                override fun onCancelled(gestureDescription: GestureDescription?) = onComplete()
            }
        } else {
            null
        }
        val dispatched = runCatching {
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), callback, mainHandler)
        }.getOrDefault(false)
        if (!dispatched) {
            onComplete?.invoke()
        }
    }

    fun maxSupportedTouchFingers(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            GestureDescription.getMaxStrokeCount().coerceIn(1, 10)
        } else {
            1
        }

    fun performMultiFingerTap(pointsPx: List<Pair<Float, Float>>, onComplete: (() -> Unit)? = null) {
        performMultiFingerGestures(
            paths = pointsPx.map { listOf(it) },
            durationMs = 45L,
            onComplete = onComplete
        )
    }

    fun performMultiFingerGestures(
        paths: List<List<Pair<Float, Float>>>,
        durationMs: Long = 175L,
        onComplete: (() -> Unit)? = null
    ) {
        val limit = maxSupportedTouchFingers()
        val nonEmpty = paths.filter { it.isNotEmpty() }.take(limit)
        if (nonEmpty.isEmpty()) {
            onComplete?.invoke()
            return
        }
        var anyMoved = false
        val strokePaths = ArrayList<Pair<Path, Float>>(nonEmpty.size)
        for (pts in nonEmpty) {
            val sx = clampX(pts.first().first)
            val sy = clampY(pts.first().second)
            val path = Path().apply { moveTo(sx, sy) }
            var totalDist = 0f
            var prevX = sx
            var prevY = sy
            val stride = (pts.size / 14).coerceAtLeast(1)
            for (idx in 1 until pts.size) {
                val isLast = idx == pts.size - 1
                if (!isLast && idx % stride != 0) continue
                val nx = clampX(pts[idx].first)
                val ny = clampY(pts[idx].second)
                val segDist = kotlin.math.hypot((nx - prevX).toDouble(), (ny - prevY).toDouble()).toFloat()
                if (segDist >= 2f) {
                    path.lineTo(nx, ny)
                    totalDist += segDist
                    prevX = nx
                    prevY = ny
                }
            }
            if (totalDist >= 6f) anyMoved = true
            strokePaths.add(path to totalDist)
        }

        val resolvedDuration = if (anyMoved) durationMs.coerceIn(65L, 650L) else 45L
        val builder = GestureDescription.Builder()
        strokePaths.forEach { (p, _) ->
            builder.addStroke(GestureDescription.StrokeDescription(p, 0L, resolvedDuration))
        }
        val callback = if (onComplete != null) {
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) = onComplete()
                override fun onCancelled(gestureDescription: GestureDescription?) = onComplete()
            }
        } else {
            null
        }
        val dispatched = runCatching {
            dispatchGesture(builder.build(), callback, mainHandler)
        }.getOrDefault(false)
        if (!dispatched) {
            onComplete?.invoke()
        }
    }

    fun performSwipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 170L,
        onComplete: (() -> Unit)? = null
    ) {
        val sx = clampX(startX)
        val sy = clampY(startY)
        val ex = clampX(endX)
        val ey = clampY(endY)
        if (abs(ex - sx) < 4f && abs(ey - sy) < 4f) {
            performTapAt(ex, ey, onComplete)
            return
        }
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(60L, 600L))
        val callback = if (onComplete != null) {
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) = onComplete()
                override fun onCancelled(gestureDescription: GestureDescription?) = onComplete()
            }
        } else {
            null
        }
        val dispatched = runCatching {
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), callback, mainHandler)
        }.getOrDefault(false)
        if (!dispatched) {
            onComplete?.invoke()
        }
    }

    fun beginDragAt(xPx: Float, yPx: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val x = clampX(xPx)
        val y = clampY(yPx)
        val initialStroke: GestureDescription.StrokeDescription
        synchronized(dragLock) {
            isDragSessionActive = true
            pendingEndDrag = false
            dragStrokeInFlight = true
            lastSentDragX = x
            lastSentDragY = y
            pendingDragX = x
            pendingDragY = y
            val path = Path().apply { moveTo(x, y) }
            initialStroke = GestureDescription.StrokeDescription(path, 0L, 24L, true)
            activeDragStroke = initialStroke
        }

        val ok = runCatching {
            dispatchGesture(
                GestureDescription.Builder().addStroke(initialStroke).build(),
                dragCallback,
                mainHandler
            )
        }.getOrDefault(false)
        if (!ok) {
            synchronized(dragLock) {
                dragStrokeInFlight = false
                isDragSessionActive = false
                activeDragStroke = null
            }
        }
    }

    fun moveDragTo(xPx: Float, yPx: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        synchronized(dragLock) {
            if (!isDragSessionActive) return
            pendingDragX = clampX(xPx)
            pendingDragY = clampY(yPx)
        }
        if (!dragStrokeInFlight) {
            pumpNextDragSegment()
        }
    }

    fun endDragAt(xPx: Float, yPx: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            performTapAt(xPx, yPx)
            return
        }
        var shouldTapFallback = false
        synchronized(dragLock) {
            pendingDragX = clampX(xPx)
            pendingDragY = clampY(yPx)
            if (!isDragSessionActive || activeDragStroke == null) {
                isDragSessionActive = false
                dragStrokeInFlight = false
                pendingEndDrag = false
                activeDragStroke = null
                shouldTapFallback = true
            } else {
                pendingEndDrag = true
            }
        }
        if (shouldTapFallback) {
            performTapAt(xPx, yPx)
        } else if (!dragStrokeInFlight) {
            pumpNextDragSegment()
        }
    }

    private val dragCallback = object : GestureResultCallback() {
        override fun onCompleted(gestureDescription: GestureDescription?) {
            synchronized(dragLock) {
                dragStrokeInFlight = false
            }
            pumpNextDragSegment()
        }

        override fun onCancelled(gestureDescription: GestureDescription?) {
            synchronized(dragLock) {
                dragStrokeInFlight = false
                isDragSessionActive = false
                activeDragStroke = null
                pendingEndDrag = false
            }
        }
    }

    private fun pumpNextDragSegment() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nextStroke: GestureDescription.StrokeDescription?
        val finishing: Boolean
        synchronized(dragLock) {
            if (dragStrokeInFlight || !isDragSessionActive) return
            val prev = activeDragStroke ?: run {
                isDragSessionActive = false
                return
            }
            finishing = pendingEndDrag
            val fromX = lastSentDragX
            val fromY = lastSentDragY
            val toX = pendingDragX
            val toY = pendingDragY
            val moved = abs(toX - fromX) >= 0.5f || abs(toY - fromY) >= 0.5f
            val path = Path().apply {
                moveTo(fromX, fromY)
                if (moved) lineTo(toX, toY)
            }
            val duration = when {
                finishing -> 18L
                moved -> 18L
                else -> 45L
            }
            nextStroke = runCatching {
                prev.continueStroke(path, 0L, duration, !finishing)
            }.getOrNull()

            if (nextStroke == null) {
                isDragSessionActive = false
                activeDragStroke = null
                pendingEndDrag = false
                return
            }

            lastSentDragX = toX
            lastSentDragY = toY
            if (finishing) {
                isDragSessionActive = false
                activeDragStroke = null
                pendingEndDrag = false
                dragStrokeInFlight = false
            } else {
                activeDragStroke = nextStroke
                dragStrokeInFlight = true
            }
        }

        if (nextStroke != null) {
            val ok = runCatching {
                dispatchGesture(
                    GestureDescription.Builder().addStroke(nextStroke).build(),
                    if (finishing) null else dragCallback,
                    mainHandler
                )
            }.getOrDefault(false)
            if (!ok) {
                synchronized(dragLock) {
                    dragStrokeInFlight = false
                    isDragSessionActive = false
                    activeDragStroke = null
                }
            }
        }
    }

    /**
     * Scrolls via AccessibilityNodeInfo actions directly (works even while Screen Pad overlay is active!)
     * or falls back to a coalesced non-overlapping swipe gesture when target doesn't expose scrollable nodes.
     */
    fun tryNativeNodeScrollAt(xPx: Float, yPx: Float, wheelDelta: Int, panDelta: Int): Boolean {
        val x = clampX(xPx).toInt()
        val y = clampY(yPx).toInt()
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        for (win in windowList.sortedByDescending { it.layer }) {
            val root = runCatching { win.root }.getOrNull() ?: continue
            val pkg = root.packageName?.toString().orEmpty()
            // Skip RishPad's own overlay window when in Screen Pad mode so we hit the app underneath
            if (win.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY ||
                pkg == packageName
            ) {
                continue
            }
            val bounds = Rect()
            win.getBoundsInScreen(bounds)
            if (!bounds.contains(x, y)) continue
            if (tryScrollNodeRecursive(root, x, y, wheelDelta, panDelta)) {
                return true
            }
        }
        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
        if (activeRoot != null && activeRoot.packageName?.toString() != packageName) {
            return tryScrollNodeRecursive(activeRoot, x, y, wheelDelta, panDelta)
        }
        return false
    }

    private fun tryScrollNodeRecursive(
        node: AccessibilityNodeInfo,
        x: Int,
        y: Int,
        wheelDelta: Int,
        panDelta: Int
    ): Boolean {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.contains(x, y)) return false

        for (i in node.childCount - 1 downTo 0) {
            val child = node.getChild(i) ?: continue
            if (tryScrollNodeRecursive(child, x, y, wheelDelta, panDelta)) {
                return true
            }
        }

        if (!node.isScrollable) return false

        if (wheelDelta != 0) {
            val action = if (wheelDelta > 0) {
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
            } else {
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
            }
            val fallback = if (wheelDelta > 0) {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            }
            if (node.performAction(action) || node.performAction(fallback)) {
                return true
            }
        }
        if (panDelta != 0) {
            val action = if (panDelta > 0) {
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.id
            } else {
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.id
            }
            val fallback = if (panDelta > 0) {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            }
            if (node.performAction(action) || node.performAction(fallback)) {
                return true
            }
        }
        return false
    }

    fun queueScrollAt(xPx: Float, yPx: Float, wheelDelta: Int, panDelta: Int) {
        if (tryNativeNodeScrollAt(xPx, yPx, wheelDelta, panDelta)) {
            return
        }
        pendingScrollX = xPx
        pendingScrollY = yPx
        pendingWheel += wheelDelta
        pendingPan += panDelta
        if (!scrollRunnableScheduled) {
            scrollRunnableScheduled = true
            mainHandler.postDelayed(flushScrollRunnable, 110L)
        }
    }

    fun dispatchScrollSwipeDirect(
        xPx: Float,
        yPx: Float,
        wheelDelta: Int,
        panDelta: Int,
        onComplete: (() -> Unit)? = null
    ) {
        dispatchScrollInternal(clampX(xPx), clampY(yPx), wheelDelta, panDelta, allowGesture = true, onDone = onComplete)
    }

    private fun dispatchScrollInternal(
        x: Float,
        y: Float,
        wheelDelta: Int,
        panDelta: Int,
        allowGesture: Boolean,
        onDone: (() -> Unit)?
    ) {
        if (tryNativeNodeScrollAt(x, y, wheelDelta, panDelta)) {
            onDone?.invoke()
            return
        }
        if (!allowGesture || scrollGestureInFlight) {
            onDone?.invoke()
            return
        }
        val dy = (wheelDelta * 96f).coerceIn(-560f, 560f)
        val dx = (panDelta * 96f).coerceIn(-560f, 560f)
        if (abs(dx) < 8f && abs(dy) < 8f) {
            onDone?.invoke()
            return
        }

        val endX = clampX(x + dx)
        val endY = clampY(y + dy)
        val path = Path().apply {
            moveTo(x, y)
            lineTo(endX, endY)
        }
        scrollGestureInFlight = true
        val stroke = GestureDescription.StrokeDescription(path, 0L, 150L)
        val ok = runCatching {
            dispatchGesture(
                GestureDescription.Builder().addStroke(stroke).build(),
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        scrollGestureInFlight = false
                        onDone?.invoke()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        scrollGestureInFlight = false
                        onDone?.invoke()
                    }
                },
                mainHandler
            )
        }.getOrDefault(false)
        if (!ok) {
            scrollGestureInFlight = false
            onDone?.invoke()
        }
    }

    fun performBackAction() {
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    fun performHomeAction() {
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    fun performKeyUsage(
        usageCode: Int,
        modifierMask: Int,
        cursorX: Float = 540f,
        cursorY: Float = 960f
    ) {
        val ctrl = (modifierMask and (HidKeyCodes.MOD_LEFT_CTRL or HidKeyCodes.MOD_RIGHT_CTRL)) != 0
        val shift = (modifierMask and (HidKeyCodes.MOD_LEFT_SHIFT or HidKeyCodes.MOD_RIGHT_SHIFT)) != 0

        if (ctrl) {
            when (usageCode) {
                HidKeyCodes.KEY_A -> {
                    findFocusedInputNode()?.let { node ->
                        val len = currentEditableText(node).length
                        val args = Bundle().apply {
                            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len)
                        }
                        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
                    }
                    return
                }
                HidKeyCodes.KEY_C -> {
                    findFocusedInputNode()?.performAction(AccessibilityNodeInfo.ACTION_COPY)
                    return
                }
                HidKeyCodes.KEY_V -> {
                    findFocusedInputNode()?.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                    return
                }
                HidKeyCodes.KEY_X -> {
                    findFocusedInputNode()?.performAction(AccessibilityNodeInfo.ACTION_CUT)
                    return
                }
            }
        }

        when (usageCode) {
            HidKeyCodes.KEY_ESC -> performGlobalAction(GLOBAL_ACTION_BACK)
            HidKeyCodes.KEY_ENTER -> {
                val focused = findFocusedInputNode()
                if (focused != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val ok = focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                    if (!ok) insertTextAtCursor("\n")
                } else {
                    insertTextAtCursor("\n")
                }
            }
            HidKeyCodes.KEY_BACKSPACE -> deleteBeforeCursor()
            HidKeyCodes.KEY_DELETE -> deleteAfterCursor()
            HidKeyCodes.KEY_SPACE -> insertTextAtCursor(" ")
            HidKeyCodes.KEY_TAB -> {
                val focused = findFocusedInputNode()
                if (focused != null) {
                    val moved = focused.focusSearch(android.view.View.FOCUS_FORWARD)
                    if (moved != null) {
                        moved.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    } else {
                        insertTextAtCursor("  ")
                    }
                }
            }
            HidKeyCodes.KEY_LEFT -> moveCursorOrScroll(-1, cursorX, cursorY, 0, -2)
            HidKeyCodes.KEY_RIGHT -> moveCursorOrScroll(1, cursorX, cursorY, 0, 2)
            HidKeyCodes.KEY_UP -> {
                val focused = findFocusedInputNode()
                if (focused != null) moveCursorBy(focused, -16) else dispatchScrollInternal(clampX(cursorX), clampY(cursorY), 3, 0, allowGesture = true, onDone = null)
            }
            HidKeyCodes.KEY_DOWN -> {
                val focused = findFocusedInputNode()
                if (focused != null) moveCursorBy(focused, 16) else dispatchScrollInternal(clampX(cursorX), clampY(cursorY), -3, 0, allowGesture = true, onDone = null)
            }
            HidKeyCodes.KEY_HOME -> findFocusedInputNode()?.let { setSelection(it, 0) }
            HidKeyCodes.KEY_END -> findFocusedInputNode()?.let { setSelection(it, currentEditableText(it).length) }
            in HidKeyCodes.KEY_A..HidKeyCodes.KEY_Z -> {
                val base = ('a' + (usageCode - HidKeyCodes.KEY_A))
                val ch = if (shift) base.uppercaseChar() else base
                insertTextAtCursor(ch.toString())
            }
            in HidKeyCodes.KEY_1..HidKeyCodes.KEY_9 -> {
                insertTextAtCursor(('1' + (usageCode - HidKeyCodes.KEY_1)).toString())
            }
            HidKeyCodes.KEY_0 -> insertTextAtCursor("0")
            HidKeyCodes.KEY_DOT -> insertTextAtCursor(".")
            HidKeyCodes.KEY_COMMA -> insertTextAtCursor(",")
            HidKeyCodes.KEY_SLASH -> insertTextAtCursor("/")
            HidKeyCodes.KEY_MINUS -> insertTextAtCursor("-")
        }
    }

    fun injectTextToFocusedNode(text: String) {
        insertTextAtCursor(text)
    }

    private fun moveCursorOrScroll(
        delta: Int,
        cursorX: Float,
        cursorY: Float,
        wheel: Int,
        pan: Int
    ) {
        val focused = findFocusedInputNode()
        if (focused != null) {
            moveCursorBy(focused, delta)
        } else {
            dispatchScrollInternal(clampX(cursorX), clampY(cursorY), wheel, pan, allowGesture = true, onDone = null)
        }
    }

    private fun moveCursorBy(node: AccessibilityNodeInfo, delta: Int) {
        val text = currentEditableText(node)
        val selEnd = node.textSelectionEnd.takeIf { it >= 0 } ?: text.length
        val next = (selEnd + delta).coerceIn(0, text.length)
        setSelection(node, next)
    }

    private fun setSelection(node: AccessibilityNodeInfo, pos: Int) {
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, pos)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, pos)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
    }

    private fun findFocusedInputNode(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        return root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
    }

    private fun currentEditableText(node: AccessibilityNodeInfo): String {
        return if (node.isShowingHintText) "" else (node.text?.toString() ?: "")
    }

    private fun insertTextAtCursor(addition: String) {
        val node = findFocusedInputNode() ?: return
        val existing = currentEditableText(node)
        val start = node.textSelectionStart.takeIf { it in 0..existing.length } ?: existing.length
        val end = node.textSelectionEnd.takeIf { it in 0..existing.length } ?: existing.length
        val lo = minOf(start, end)
        val hi = maxOf(start, end)

        val updated = existing.substring(0, lo) + addition + existing.substring(hi)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated)
        }
        val setOk = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (setOk) {
            setSelection(node, lo + addition.length)
        } else {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("rishpad_hid", addition))
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
    }

    private fun deleteBeforeCursor() {
        val node = findFocusedInputNode() ?: return
        val existing = currentEditableText(node)
        if (existing.isEmpty()) return
        val start = node.textSelectionStart.takeIf { it in 0..existing.length } ?: existing.length
        val end = node.textSelectionEnd.takeIf { it in 0..existing.length } ?: existing.length
        val lo = minOf(start, end)
        val hi = maxOf(start, end)

        val (updated, nextCursor) = if (lo != hi) {
            (existing.substring(0, lo) + existing.substring(hi)) to lo
        } else if (lo > 0) {
            (existing.substring(0, lo - 1) + existing.substring(lo)) to (lo - 1)
        } else {
            return
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            setSelection(node, nextCursor)
        }
    }

    private fun deleteAfterCursor() {
        val node = findFocusedInputNode() ?: return
        val existing = currentEditableText(node)
        if (existing.isEmpty()) return
        val start = node.textSelectionStart.takeIf { it in 0..existing.length } ?: existing.length
        val end = node.textSelectionEnd.takeIf { it in 0..existing.length } ?: existing.length
        val lo = minOf(start, end)
        val hi = maxOf(start, end)

        val updated = if (lo != hi) {
            existing.substring(0, lo) + existing.substring(hi)
        } else if (lo < existing.length) {
            existing.substring(0, lo) + existing.substring(lo + 1)
        } else {
            return
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            setSelection(node, lo)
        }
    }

    companion object {
        @Volatile
        private var instanceRef: WeakReference<RishPadAccessibilityService>? = null

        fun current(): RishPadAccessibilityService? = instanceRef?.get()
    }
}
