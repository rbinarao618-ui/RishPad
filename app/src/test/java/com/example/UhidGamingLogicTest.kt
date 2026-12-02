package com.example

import com.example.uhid.HidKeyCodes
import com.example.uhid.InputSizePreset
import com.example.uhid.NativeApiConfig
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
}
