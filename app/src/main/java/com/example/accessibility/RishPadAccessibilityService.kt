package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.uhid.HidKeyCodes
import com.example.uhid.UhidBusEngine
import java.lang.ref.WeakReference

/**
 * On-Device Mouse & Keyboard Accessibility Bridge (Zero Wireless Debugging, Zero ADB, Zero Root).
 * Translates UHID mouse packets (move, click, hold-drag, 2-finger scroll, RMB back, MMB home)
 * and USB HID Usage 0x07 keyboard packets (typing, Backspace, Enter, Arrows, Ctrl+A/C/V/X)
 * into real system-wide Android input across any app.
 */
class RishPadAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())

    // Continuous drag stroke state (API 26+)
    private var activeDragStroke: GestureDescription.StrokeDescription? = null
    private var lastDragX = 0f
    private var lastDragY = 0f

    // Scroll coalescing buffer to avoid dropping rapid 2-finger trackpad scroll ticks
    private var pendingScrollX = 0f
    private var pendingScrollY = 0f
    private var pendingWheel = 0
    private var pendingPan = 0
    private var scrollRunnableScheduled = false

    private val flushScrollRunnable = Runnable {
        scrollRunnableScheduled = false
        val w = pendingWheel
        val p = pendingPan
        val x = pendingScrollX.coerceAtLeast(24f)
        val y = pendingScrollY.coerceAtLeast(24f)
        pendingWheel = 0
        pendingPan = 0
        if (w != 0 || p != 0) {
            dispatchScrollGesture(x, y, w, p)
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
        activeDragStroke = null
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(flushScrollRunnable)
        activeDragStroke = null
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        UhidBusEngine.setAccessibilityBridgeActive(false)
        super.onDestroy()
    }

    fun performTapAt(xPx: Float, yPx: Float) {
        val x = xPx.coerceAtLeast(1f)
        val y = yPx.coerceAtLeast(1f)
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private val dragLock = Any()

    fun beginDragAt(xPx: Float, yPx: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        synchronized(dragLock) {
            val x = xPx.coerceAtLeast(1f)
            val y = yPx.coerceAtLeast(1f)
            lastDragX = x
            lastDragY = y
            val path = Path().apply { moveTo(x, y) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 40L, true)
            activeDragStroke = stroke
            runCatching {
                dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
            }
        }
    }

    fun moveDragTo(xPx: Float, yPx: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        synchronized(dragLock) {
            val prev = activeDragStroke ?: return
            val x = xPx.coerceAtLeast(1f)
            val y = yPx.coerceAtLeast(1f)
            if (x == lastDragX && y == lastDragY) return
            val path = Path().apply {
                moveTo(lastDragX, lastDragY)
                lineTo(x, y)
            }
            lastDragX = x
            lastDragY = y
            runCatching {
                val next = prev.continueStroke(path, 0L, 24L, true)
                activeDragStroke = next
                dispatchGesture(GestureDescription.Builder().addStroke(next).build(), null, null)
            }
        }
    }

    fun endDragAt(xPx: Float, yPx: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            performTapAt(xPx, yPx)
            return
        }
        synchronized(dragLock) {
            val prev = activeDragStroke
            activeDragStroke = null
            if (prev == null) {
                performTapAt(xPx, yPx)
                return
            }
            val x = xPx.coerceAtLeast(1f)
            val y = yPx.coerceAtLeast(1f)
            val path = Path().apply {
                moveTo(lastDragX, lastDragY)
                lineTo(x, y)
            }
            runCatching {
                val finalStroke = prev.continueStroke(path, 0L, 24L, false)
                dispatchGesture(GestureDescription.Builder().addStroke(finalStroke).build(), null, null)
            }.onFailure {
                performTapAt(x, y)
            }
        }
    }

    fun queueScrollAt(xPx: Float, yPx: Float, wheelDelta: Int, panDelta: Int) {
        pendingScrollX = xPx
        pendingScrollY = yPx
        pendingWheel += wheelDelta
        pendingPan += panDelta
        if (!scrollRunnableScheduled) {
            scrollRunnableScheduled = true
            mainHandler.postDelayed(flushScrollRunnable, 85L)
        }
    }

    private fun dispatchScrollGesture(x: Float, y: Float, wheelDelta: Int, panDelta: Int) {
        val dy = (wheelDelta * 68f).coerceIn(-420f, 420f)
        val dx = (panDelta * 68f).coerceIn(-420f, 420f)
        if (dx == 0f && dy == 0f) return

        val path = Path().apply {
            moveTo(x, y)
            lineTo((x + dx).coerceAtLeast(1f), (y + dy).coerceAtLeast(1f))
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 140L)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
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
                if (focused != null) moveCursorBy(focused, -16) else dispatchScrollGesture(cursorX, cursorY, 3, 0)
            }
            HidKeyCodes.KEY_DOWN -> {
                val focused = findFocusedInputNode()
                if (focused != null) moveCursorBy(focused, 16) else dispatchScrollGesture(cursorX, cursorY, -3, 0)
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
            dispatchScrollGesture(cursorX, cursorY, wheel, pan)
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
            // Fallback via Clipboard + ACTION_PASTE for custom EditTexts / WebViews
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
