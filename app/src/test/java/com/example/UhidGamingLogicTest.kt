package com.example

import com.example.uhid.HidKeyCodes
import com.example.uhid.InputSizePreset
import com.example.uhid.NativeApiConfig
import com.example.uhid.ScreenPadPassthroughController
import com.example.uhid.UhidBusEngine
import com.example.uhid.UhidProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UhidGamingLogicTest {

    @Test
    fun `gaming key holds persist across any duration and support 6kro multi-touch`() {
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_W, true)
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_A, true)
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_SPACE, true)
        UhidBusEngine.setModifierHeld(HidKeyCodes.MOD_LEFT_SHIFT, true)

        val heldState = UhidBusEngine.state.value
        assertTrue(HidKeyCodes.KEY_W in heldState.activeHeldKeys)
        assertTrue(HidKeyCodes.KEY_A in heldState.activeHeldKeys)
        assertTrue(HidKeyCodes.KEY_SPACE in heldState.activeHeldKeys)
        assertTrue((heldState.activeModifiersMask and HidKeyCodes.MOD_LEFT_SHIFT) != 0)

        Thread.sleep(35)
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_A, false)
        val midRelease = UhidBusEngine.state.value
        assertTrue(HidKeyCodes.KEY_W in midRelease.activeHeldKeys)
        assertTrue(HidKeyCodes.KEY_SPACE in midRelease.activeHeldKeys)
        assertFalse(HidKeyCodes.KEY_A in midRelease.activeHeldKeys)
        assertTrue(midRelease.lastHoldDurationMs >= 20L)

        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_W, false)
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_SPACE, false)
        UhidBusEngine.setModifierHeld(HidKeyCodes.MOD_LEFT_SHIFT, false)
        assertTrue(UhidBusEngine.state.value.activeHeldKeys.isEmpty())
        assertEquals(0, UhidBusEngine.state.value.activeModifiersMask)
    }

    @Test
    fun `two-click swipe cancels pending tap auto-release so LMB stays held`() {
        UhidBusEngine.setTwoClickSwipeEnabled(true)
        assertTrue(UhidBusEngine.state.value.twoClickSwipeEnabled)

        UhidBusEngine.tapMouseButton(UhidProtocol.MOUSE_BTN_LEFT)
        UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, true)
        Thread.sleep(90)
        assertTrue((UhidBusEngine.state.value.activeButtonsMask and UhidProtocol.MOUSE_BTN_LEFT) != 0)

        UhidBusEngine.dispatchTrackpadDelta(32f, 0f)
        assertTrue((UhidBusEngine.state.value.activeButtonsMask and UhidProtocol.MOUSE_BTN_LEFT) != 0)

        UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, false)
        assertEquals(0, UhidBusEngine.state.value.activeButtonsMask and UhidProtocol.MOUSE_BTN_LEFT)
    }

    @Test
    fun `high dpi and normal size presets scale keys and trackpad proportionally`() {
        assertTrue(InputSizePreset.HIGH_DPI.keyHeightDp > InputSizePreset.NORMAL_NATIVE.keyHeightDp)
        assertTrue(InputSizePreset.NORMAL_NATIVE.keyHeightDp > InputSizePreset.COMPACT.keyHeightDp)
        assertTrue(InputSizePreset.HIGH_DPI.compactKeyHeightDp > InputSizePreset.NORMAL_NATIVE.compactKeyHeightDp)
        assertTrue(InputSizePreset.HIGH_DPI.floatingTrackpadHeightDp > InputSizePreset.NORMAL_NATIVE.floatingTrackpadHeightDp)
        assertTrue(InputSizePreset.HIGH_DPI.inAppTrackpadHeightDp > InputSizePreset.NORMAL_NATIVE.inAppTrackpadHeightDp)
        assertTrue(InputSizePreset.HIGH_DPI.uiScale > InputSizePreset.NORMAL_NATIVE.uiScale)
        assertEquals(1.0f, InputSizePreset.NORMAL_NATIVE.uiScale)
        assertEquals(1.0f, InputSizePreset.NORMAL_NATIVE.dpiGainMultiplier)

        val defaultNative = NativeApiConfig()
        assertEquals(1.0f, defaultNative.nativePointerGain)
        assertTrue(defaultNative.longPressTimeoutMs >= 250L)
        assertTrue(defaultNative.doubleTapTimeoutMs >= 180L)
    }

    @Test
    fun `screen trackpad mode toggles cleanly and resets when overlay stops`() {
        UhidBusEngine.setOverlayRunning(true)
        UhidBusEngine.setScreenTrackpadMode(false)
        assertFalse(UhidBusEngine.workspaceState.value.screenTrackpadMode)

        UhidBusEngine.toggleScreenTrackpadMode()
        assertTrue(UhidBusEngine.workspaceState.value.screenTrackpadMode)
        assertTrue(UhidBusEngine.state.value.screenTrackpadMode)

        UhidBusEngine.setOverlayRunning(false)
        assertFalse(UhidBusEngine.workspaceState.value.screenTrackpadMode)
    }

    @Test
    fun `keyboard visibility and trackpad hiding remain completely independent`() {
        UhidBusEngine.setTrackpadHidden(false)
        UhidBusEngine.setVirtualKeyboardOpen(true)
        assertTrue(UhidBusEngine.keyboardState.value.virtualKeyboardOpen)
        assertTrue(UhidBusEngine.workspaceState.value.virtualKeyboardOpen)
        assertFalse(UhidBusEngine.workspaceState.value.trackpadHidden)

        // Hiding the trackpad must keep the keyboard open
        UhidBusEngine.setTrackpadHidden(true)
        assertTrue(UhidBusEngine.workspaceState.value.trackpadHidden)
        assertTrue(UhidBusEngine.keyboardState.value.virtualKeyboardOpen)
        assertTrue(UhidBusEngine.workspaceState.value.virtualKeyboardOpen)

        // Closing the keyboard must leave the trackpad hidden
        UhidBusEngine.setVirtualKeyboardOpen(false)
        assertFalse(UhidBusEngine.keyboardState.value.virtualKeyboardOpen)
        assertTrue(UhidBusEngine.workspaceState.value.trackpadHidden)

        // Opening keyboard while trackpad stays hidden must keep trackpadHidden true
        UhidBusEngine.toggleVirtualKeyboard()
        assertTrue(UhidBusEngine.keyboardState.value.virtualKeyboardOpen)
        assertTrue(UhidBusEngine.workspaceState.value.trackpadHidden)

        // Clean up state
        UhidBusEngine.setVirtualKeyboardOpen(false)
        UhidBusEngine.setTrackpadHidden(false)
    }

    @Test
    fun `split cursor hud and telemetry flows sync on pointer movement`() {
        UhidBusEngine.centerCursor()
        val beforeX = UhidBusEngine.cursorState.value.cursorNormX
        val beforePkts = UhidBusEngine.hudState.value.packetsSent

        UhidBusEngine.dispatchTrackpadDelta(45f, 15f)
        assertTrue(UhidBusEngine.cursorState.value.cursorNormX != beforeX)
        assertTrue(UhidBusEngine.state.value.packetsSent > beforePkts)
        assertTrue(UhidBusEngine.telemetryLog.value.isNotEmpty())
    }

    @Test
    fun `cursor coordinates clamp cleanly to full 0 to 1 SurfaceFlinger bounds in portrait and landscape`() {
        UhidBusEngine.updateGuiderBounds(1080f, 2400f)
        UhidBusEngine.centerCursor()

        // Drive cursor to top-left corner (0f, 0f)
        repeat(30) {
            UhidBusEngine.emitDirectUhidDelta(-127, -127)
        }
        assertEquals(0f, UhidBusEngine.cursorState.value.cursorNormX, 0.0001f)
        assertEquals(0f, UhidBusEngine.cursorState.value.cursorNormY, 0.0001f)

        // Drive cursor to bottom-right corner (1f, 1f)
        repeat(40) {
            UhidBusEngine.emitDirectUhidDelta(127, 127)
        }
        assertEquals(1f, UhidBusEngine.cursorState.value.cursorNormX, 0.0001f)
        assertEquals(1f, UhidBusEngine.cursorState.value.cursorNormY, 0.0001f)

        // Landscape/in-app height below 640px must not be distorted
        UhidBusEngine.updateGuiderBounds(2400f, 420f)
        assertEquals(2400f, UhidBusEngine.state.value.guiderWidthPx, 0.001f)
        assertEquals(420f, UhidBusEngine.state.value.guiderHeightPx, 0.001f)

        UhidBusEngine.updateGuiderBounds(1080f, 2400f)
        UhidBusEngine.centerCursor()
    }

    @Test
    fun `screen pad passthrough controller toggles around taps and 2-click swipe without self-clicks`() {
        val transitions = mutableListOf<Boolean>()
        val controller = object : ScreenPadPassthroughController {
            override fun setScreenPadPassthrough(passthrough: Boolean) {
                synchronized(transitions) {
                    transitions.add(passthrough)
                }
            }
        }

        UhidBusEngine.registerScreenPadController(controller)
        UhidBusEngine.setOverlayRunning(true)
        UhidBusEngine.setScreenTrackpadMode(true)

        // 1. Tap while Screen Pad is active must enable passthrough, suppress recursive taps, then restore false
        UhidBusEngine.tapMouseButton(UhidProtocol.MOUSE_BTN_LEFT)
        assertTrue(UhidBusEngine.isSelfTapSuppressed())
        Thread.sleep(160)
        synchronized(transitions) {
            assertTrue("Expected passthrough=true on tap", true in transitions)
            assertFalse("Expected passthrough restored to false after tap", transitions.last())
            transitions.clear()
        }

        // 2. 2-click swipe while Screen Pad touch is active defers passthrough until release
        UhidBusEngine.setScreenPadTouchActive(true)
        UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, true)
        assertTrue((UhidBusEngine.state.value.activeButtonsMask and UhidProtocol.MOUSE_BTN_LEFT) != 0)
        synchronized(transitions) {
            assertTrue("Deferred drag must keep Screen Pad touchable while sliding", transitions.isEmpty())
        }
        UhidBusEngine.dispatchTrackpadDelta(60f, 0f)
        UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, false)
        UhidBusEngine.setScreenPadTouchActive(false)
        Thread.sleep(160)
        synchronized(transitions) {
            assertTrue("Expected passthrough=true for swipe replay", true in transitions)
        }

        UhidBusEngine.registerScreenPadController(null)
        UhidBusEngine.setScreenTrackpadMode(false)
        UhidBusEngine.setOverlayRunning(false)
    }

    @Test
    fun `primary HID descriptor stays pure Mouse and Keyboard without Digitizers collection`() {
        val rd = UhidProtocol.HID_REPORT_DESCRIPTOR.map { it.toInt() and 0xFF }
        val mtRd = UhidProtocol.HID_MULTITOUCH_REPORT_DESCRIPTOR.map { it.toInt() and 0xFF }
        assertTrue(rd.isNotEmpty())
        assertTrue(mtRd.isNotEmpty())
        // Primary descriptor must declare Usage Page Generic Desktop (0x05, 0x01) + Mouse (0x09, 0x02) & Keyboard (0x09, 0x06)
        assertTrue(rd.windowed(2).any { it[0] == 0x05 && it[1] == 0x01 })
        assertTrue(rd.windowed(2).any { it[0] == 0x09 && it[1] == 0x02 })
        assertTrue(rd.windowed(2).any { it[0] == 0x09 && it[1] == 0x06 })
        // Must NOT embed Digitizers (0x05, 0x0D) so Linux /dev/uhid never loses SOURCE_MOUSE OS cursor
        assertFalse(rd.windowed(2).any { it[0] == 0x05 && it[1] == 0x0D })
        assertTrue(mtRd.windowed(2).any { it[0] == 0x05 && it[1] == 0x0D })
    }

    @Test
    fun `10-finger HID multitouch report encodes and decodes all 10 simultaneous slots`() {
        val tenContacts = (0 until 10).map { slot ->
            com.example.uhid.TouchContact(
                slotId = slot,
                tipDown = true,
                normX = (slot + 0.5f) / 10f,
                normY = 1f - ((slot + 0.5f) / 10f)
            )
        }
        val report = UhidProtocol.buildMultitouchHidReport(tenContacts)
        assertEquals(62, report.size)
        assertEquals(UhidProtocol.REPORT_ID_MULTITOUCH, report[0])
        assertEquals(10, report[61].toInt() and 0xFF)

        val frame = UhidProtocol.buildInput2Event(report)
        val decoded = UhidProtocol.decodeMultitouchInput2Event(frame)
        assertTrue(decoded != null)
        assertEquals(3, decoded!!.reportId)
        assertEquals(10, decoded.contactCount)
        assertEquals(10, decoded.contacts.size)
        for (slot in 0 until 10) {
            val c = decoded.contacts[slot]
            assertEquals(slot, c.slotId)
            assertTrue(c.tipDown)
            assertEquals(tenContacts[slot].normX, c.normX, 0.001f)
            assertEquals(tenContacts[slot].normY, c.normY, 0.001f)
        }
    }

    @Test
    fun `UhidBusEngine dispatches 10 simultaneous touch contacts and clears cleanly on lift`() {
        UhidBusEngine.setMultiTouchModeEnabled(true)
        assertTrue(UhidBusEngine.workspaceState.value.multiTouchModeEnabled)

        val tenContacts = (0 until 10).map { slot ->
            com.example.uhid.TouchContact(
                slotId = slot,
                tipDown = true,
                normX = 0.05f + slot * 0.09f,
                normY = 0.5f
            )
        }
        UhidBusEngine.dispatchMultitouchContacts(tenContacts, forceTelemetry = true)
        assertEquals(10, UhidBusEngine.state.value.activeTouchCount)
        assertEquals(10, UhidBusEngine.hudState.value.activeTouchCount)
        assertEquals(10, UhidBusEngine.cursorState.value.touchContacts.size)
        assertTrue(UhidBusEngine.hudState.value.maxFingersSeen >= 10)

        val lifted = tenContacts.map { it.copy(tipDown = false) }
        UhidBusEngine.dispatchMultitouchContacts(lifted, forceTelemetry = true)
        assertEquals(0, UhidBusEngine.state.value.activeTouchCount)
        assertEquals(0, UhidBusEngine.cursorState.value.touchContacts.size)

        UhidBusEngine.setMultiTouchModeEnabled(false)
    }

    @Test
    fun `keyboard holds track up to 10 simultaneous keys`() {
        val tenKeys = listOf(
            HidKeyCodes.KEY_Q, HidKeyCodes.KEY_W, HidKeyCodes.KEY_E, HidKeyCodes.KEY_R, HidKeyCodes.KEY_T,
            HidKeyCodes.KEY_A, HidKeyCodes.KEY_S, HidKeyCodes.KEY_D, HidKeyCodes.KEY_F, HidKeyCodes.KEY_SPACE
        )
        tenKeys.forEach { UhidBusEngine.setKeyPressed(it, true) }
        assertEquals(10, UhidBusEngine.keyboardState.value.activeHeldKeys.size)
        tenKeys.forEach { key ->
            assertTrue(key in UhidBusEngine.keyboardState.value.activeHeldKeys)
        }
        tenKeys.forEach { UhidBusEngine.setKeyPressed(it, false) }
        assertTrue(UhidBusEngine.keyboardState.value.activeHeldKeys.isEmpty())
    }

    @Test
    fun `simultaneous mouse LMB drag and keyboard WASD plus Shift holds run independently without cancelling`() {
        UhidBusEngine.updateGuiderBounds(1080f, 1920f)
        UhidBusEngine.centerCursor()

        // Hold W + D + Left Shift (moving diagonally while sprinting)
        UhidBusEngine.setModifierHeld(HidKeyCodes.MOD_LEFT_SHIFT, true)
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_W, true)
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_D, true)

        // Simultaneously press LMB and drag mouse across trackpad
        UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, true)
        val startX = UhidBusEngine.cursorState.value.cursorNormX
        UhidBusEngine.dispatchTrackpadDelta(60f, -20f)
        UhidBusEngine.dispatchTrackpadDelta(40f, 10f)

        // Cursor moved, LMB stays held, AND W + D + Shift remain held simultaneously
        assertTrue(UhidBusEngine.cursorState.value.cursorNormX > startX)
        assertTrue((UhidBusEngine.cursorState.value.activeButtonsMask and UhidProtocol.MOUSE_BTN_LEFT) != 0)
        assertTrue(HidKeyCodes.KEY_W in UhidBusEngine.keyboardState.value.activeHeldKeys)
        assertTrue(HidKeyCodes.KEY_D in UhidBusEngine.keyboardState.value.activeHeldKeys)
        assertTrue((UhidBusEngine.keyboardState.value.activeModifiersMask and HidKeyCodes.MOD_LEFT_SHIFT) != 0)

        // Release D while keeping W + LMB active
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_D, false)
        assertTrue(HidKeyCodes.KEY_W in UhidBusEngine.keyboardState.value.activeHeldKeys)
        assertFalse(HidKeyCodes.KEY_D in UhidBusEngine.keyboardState.value.activeHeldKeys)
        assertTrue((UhidBusEngine.cursorState.value.activeButtonsMask and UhidProtocol.MOUSE_BTN_LEFT) != 0)

        // Release remaining inputs cleanly
        UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, false)
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_W, false)
        UhidBusEngine.setModifierHeld(HidKeyCodes.MOD_LEFT_SHIFT, false)
        assertEquals(0, UhidBusEngine.cursorState.value.activeButtonsMask)
        assertTrue(UhidBusEngine.keyboardState.value.activeHeldKeys.isEmpty())
    }

    @Test
    fun `holding LMB button in Screen Pad keeps Screen Pad touchable for drag while WASD is held`() {
        val transitions = mutableListOf<Boolean>()
        val controller = object : ScreenPadPassthroughController {
            override fun setScreenPadPassthrough(passthrough: Boolean) {
                synchronized(transitions) { transitions.add(passthrough) }
            }
        }

        UhidBusEngine.registerScreenPadController(controller)
        UhidBusEngine.setOverlayRunning(true)
        UhidBusEngine.setScreenTrackpadMode(true)
        UhidBusEngine.setScreenPadTouchActive(false)
        UhidBusEngine.centerCursor()

        // Press W on keyboard + press LMB on bar BEFORE touching Screen Pad
        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_W, true)
        UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, true)

        synchronized(transitions) {
            assertTrue("Screen Pad must remain touchable while LMB is held so user can drag", transitions.isEmpty())
        }
        // Drag on Screen Pad while W and LMB are both held
        UhidBusEngine.setScreenPadTouchActive(true)
        UhidBusEngine.dispatchTrackpadDelta(90f, 30f)
        assertTrue(HidKeyCodes.KEY_W in UhidBusEngine.keyboardState.value.activeHeldKeys)
        assertTrue((UhidBusEngine.cursorState.value.activeButtonsMask and UhidProtocol.MOUSE_BTN_LEFT) != 0)

        // Release LMB -> commits drag through passthrough and restores touchable Screen Pad
        UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, false)
        UhidBusEngine.setScreenPadTouchActive(false)
        Thread.sleep(160)
        synchronized(transitions) {
            assertTrue("Expected passthrough=true for drag replay on LMB release", true in transitions)
            assertFalse("Expected passthrough restored to false after replay", transitions.last())
        }

        UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_W, false)
        UhidBusEngine.registerScreenPadController(null)
        UhidBusEngine.setScreenTrackpadMode(false)
        UhidBusEngine.setOverlayRunning(false)
    }
}
