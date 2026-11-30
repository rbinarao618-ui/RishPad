package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.uhid.HidKeyCodes
import com.example.uhid.UhidBusEngine
import com.example.uhid.UhidProtocol
import com.example.ui.theme.AmberPulse
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Precision capacitive trackpad surface that emits relative delta & scroll gestures
 * directly into UhidBusEngine as real struct uhid_event UHID_INPUT2 packets.
 */
@Composable
fun VirtualTrackpadSurface(
    lastDx: Int,
    lastDy: Int,
    lastReportHex: String,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    testTagName: String = "virtual_trackpad_surface"
) {
    val cdText = stringResource(R.string.cd_trackpad_surface)
    var activePointerPos by remember { mutableStateOf<Offset?>(null) }
    val trailPoints = remember { mutableStateListOf<Offset>() }
    var lastTapTimeMs by remember { mutableStateOf(0L) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) 156.dp else 210.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(ObsidianSurfaceHigh, ObsidianSurface)
                )
            )
            .border(1.dp, ObsidianOutline, RoundedCornerShape(16.dp))
            .testTag(testTagName)
            .semantics { contentDescription = cdText }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    val downTime = System.currentTimeMillis()
                    val isDoubleTapDrag = (downTime - lastTapTimeMs) < 260L
                    var engagedDragHold = false
                    if (isDoubleTapDrag) {
                        UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, true)
                        engagedDragHold = true
                    }

                    var totalTravel = 0f
                    var maxPointers = 1
                    var lastCentroid = firstDown.position
                    activePointerPos = firstDown.position
                    trailPoints.clear()
                    trailPoints.add(firstDown.position)

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        maxPointers = maxOf(maxPointers, pressed.size)
                        val centroid = pressed.fold(Offset.Zero) { acc, c -> acc + c.position } / pressed.size.toFloat()
                        val delta = centroid - lastCentroid

                        if (pressed.any { it.positionChanged() } && (delta.x != 0f || delta.y != 0f)) {
                            totalTravel += hypot(delta.x, delta.y)
                            if (pressed.size >= 2) {
                                UhidBusEngine.dispatchScrollDelta(delta.x, delta.y)
                            } else {
                                UhidBusEngine.dispatchTrackpadDelta(delta.x, delta.y)
                            }
                            activePointerPos = centroid
                            trailPoints.add(centroid)
                            if (trailPoints.size > 16) trailPoints.removeAt(0)
                        }

                        lastCentroid = centroid
                        event.changes.forEach { it.consume() }
                    }

                    val elapsed = System.currentTimeMillis() - downTime
                    if (engagedDragHold) {
                        UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, false)
                        lastTapTimeMs = 0L
                    } else if (totalTravel < 14f && elapsed < 240L) {
                        if (maxPointers >= 2) {
                            UhidBusEngine.tapMouseButton(UhidProtocol.MOUSE_BTN_RIGHT)
                        } else {
                            UhidBusEngine.tapMouseButton(UhidProtocol.MOUSE_BTN_LEFT)
                            lastTapTimeMs = System.currentTimeMillis()
                        }
                    }
                    activePointerPos = null
                    trailPoints.clear()
                }
            }
    ) {
        // Dot matrix capacitive grid & finger trail
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 22.dp.toPx()
            var x = step
            while (x < size.width) {
                var y = step
                while (y < size.height) {
                    drawCircle(
                        color = ObsidianOutline.copy(alpha = 0.45f),
                        radius = 1.3.dp.toPx(),
                        center = Offset(x, y)
                    )
                    y += step
                }
                x += step
            }

            if (trailPoints.size >= 2) {
                for (i in 1 until trailPoints.size) {
                    val alpha = i.toFloat() / trailPoints.size
                    drawLine(
                        color = CyanElectric.copy(alpha = alpha * 0.55f),
                        start = trailPoints[i - 1],
                        end = trailPoints[i],
                        strokeWidth = 3.dp.toPx()
                    )
                }
            }

            activePointerPos?.let { pos ->
                drawCircle(
                    color = CyanElectric.copy(alpha = 0.22f),
                    radius = 24.dp.toPx(),
                    center = pos
                )
                drawCircle(
                    color = CyanElectric,
                    radius = 6.dp.toPx(),
                    center = pos
                )
            }
        }

        // Top-left gesture guide label
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.TouchApp,
                contentDescription = null,
                tint = CyanElectric.copy(alpha = 0.8f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "1F GUIDE · 2xDRAG LMB · 2F SCROLL",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontSize = 10.sp
            )
        }

        // Bottom-right live UHID packet badge
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
            color = ObsidianBg.copy(alpha = 0.82f),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = "dX:$lastDx dY:$lastDy · $lastReportHex",
                style = MaterialTheme.typography.labelSmall,
                color = CyanElectric,
                fontFamily = JetBrainsMonoFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * Tactile Mouse Buttons (LMB / MMB / RMB) + prominent Keyboard toggle button.
 */
@Composable
fun MouseButtonAndKeyboardBar(
    activeButtonsMask: Int,
    keyboardOpen: Boolean,
    onToggleKeyboard: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val kbdDesc = stringResource(R.string.cd_keyboard_toggle)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val lmbActive = (activeButtonsMask and UhidProtocol.MOUSE_BTN_LEFT) != 0
        val mmbActive = (activeButtonsMask and UhidProtocol.MOUSE_BTN_MIDDLE) != 0
        val rmbActive = (activeButtonsMask and UhidProtocol.MOUSE_BTN_RIGHT) != 0

        MouseHoldKey(
            label = "LMB",
            active = lmbActive,
            modifier = Modifier
                .weight(1.25f)
                .testTag("mouse_lmb_button"),
            compact = compact,
            onPressChange = { pressed -> UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, pressed) }
        )

        MouseActionKey(
            label = "MMB",
            active = mmbActive,
            modifier = Modifier
                .weight(0.85f)
                .testTag("mouse_mmb_button"),
            compact = compact,
            onClick = { UhidBusEngine.tapMouseButton(UhidProtocol.MOUSE_BTN_MIDDLE) }
        )

        MouseActionKey(
            label = "RMB",
            active = rmbActive,
            modifier = Modifier
                .weight(1.25f)
                .testTag("mouse_rmb_button"),
            compact = compact,
            onClick = { UhidBusEngine.tapMouseButton(UhidProtocol.MOUSE_BTN_RIGHT) }
        )

        // Dedicated Keyboard Button requested by user
        FilledTonalButton(
            onClick = onToggleKeyboard,
            modifier = Modifier
                .height(if (compact) 44.dp else 48.dp)
                .testTag("keyboard_button")
                .semantics { contentDescription = kbdDesc },
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (keyboardOpen) CyanElectric else ObsidianSurfaceHigh,
                contentColor = if (keyboardOpen) ObsidianBg else CyanElectric
            )
        ) {
            Icon(
                imageVector = if (keyboardOpen) Icons.Rounded.KeyboardHide else Icons.Rounded.Keyboard,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (compact) "KBD" else "Keys",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun MouseHoldKey(
    label: String,
    active: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onPressChange: (Boolean) -> Unit
) {
    Surface(
        modifier = modifier
            .height(if (compact) 44.dp else 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onPressChange(true)
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.none { it.pressed }) break
                        }
                    } finally {
                        onPressChange(false)
                    }
                }
            }
            .border(
                width = 1.dp,
                color = if (active) CyanElectric else ObsidianOutline,
                shape = RoundedCornerShape(12.dp)
            ),
        color = if (active) CyanElectric.copy(alpha = 0.22f) else ObsidianSurfaceElevated
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (active) CyanElectric else TextPrimary
            )
        }
    }
}

@Composable
private fun MouseActionKey(
    label: String,
    active: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(if (compact) 44.dp else 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .border(
                width = 1.dp,
                color = if (active) CyanElectric else ObsidianOutline,
                shape = RoundedCornerShape(12.dp)
            ),
        color = if (active) CyanElectric.copy(alpha = 0.22f) else ObsidianSurfaceElevated
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (active) CyanElectric else TextPrimary
            )
        }
    }
}

/**
 * Compact Virtual UHID Keyboard Deck toggled by the Keyboard Button.
 * Dispatches real USB HID Usage 0x07 reports via UhidBusEngine.
 */
@Composable
fun VirtualKeyboardDeck(
    visible: Boolean,
    activeModifiersMask: Int,
    compact: Boolean = false,
    showQuickTextInput: Boolean = true,
    modifier: Modifier = Modifier
) {
    var quickInput by remember { mutableStateOf("") }

    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
        exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(),
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .border(1.dp, ObsidianOutline, RoundedCornerShape(14.dp)),
            color = ObsidianSurfaceElevated,
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (showQuickTextInput) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ObsidianBg, RoundedCornerShape(10.dp))
                            .border(1.dp, ObsidianOutline, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicTextField(
                            value = quickInput,
                            onValueChange = { quickInput = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.labelMedium.copy(color = TextPrimary),
                            cursorBrush = SolidColor(CyanElectric),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hid_quick_text_input"),
                            decorationBox = { inner ->
                                if (quickInput.isEmpty()) {
                                    Text(
                                        text = "Type text to send as HID Usage 0x07...",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted
                                    )
                                }
                                inner()
                            }
                        )
                        Surface(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (quickInput.isNotEmpty()) {
                                        UhidBusEngine.sendTextAsHid(quickInput)
                                        quickInput = ""
                                    }
                                }
                                .testTag("send_hid_text_button"),
                            color = CyanElectric.copy(alpha = 0.16f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Dispatch HID text",
                                    tint = CyanElectric,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                // Modifier & Navigation Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HidDeckKey("ESC", Modifier.weight(1f), compact) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_ESC)
                    }
                    HidDeckKey("TAB", Modifier.weight(1f), compact) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_TAB)
                    }
                    HidDeckKey(
                        label = "CTRL",
                        modifier = Modifier.weight(1.1f),
                        compact = compact,
                        highlighted = (activeModifiersMask and HidKeyCodes.MOD_LEFT_CTRL) != 0
                    ) {
                        UhidBusEngine.toggleModifier(HidKeyCodes.MOD_LEFT_CTRL)
                    }
                    HidDeckKey(
                        label = "SHFT",
                        modifier = Modifier.weight(1.1f),
                        compact = compact,
                        highlighted = (activeModifiersMask and HidKeyCodes.MOD_LEFT_SHIFT) != 0
                    ) {
                        UhidBusEngine.toggleModifier(HidKeyCodes.MOD_LEFT_SHIFT)
                    }
                    HidDeckKey(
                        label = "ALT",
                        modifier = Modifier.weight(1f),
                        compact = compact,
                        highlighted = (activeModifiersMask and HidKeyCodes.MOD_LEFT_ALT) != 0
                    ) {
                        UhidBusEngine.toggleModifier(HidKeyCodes.MOD_LEFT_ALT)
                    }
                    HidDeckIconKey(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Left arrow", Modifier.weight(0.9f), compact) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_LEFT)
                    }
                    HidDeckIconKey(Icons.Rounded.KeyboardArrowUp, "Up arrow", Modifier.weight(0.9f), compact) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_UP)
                    }
                    HidDeckIconKey(Icons.Rounded.KeyboardArrowDown, "Down arrow", Modifier.weight(0.9f), compact) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_DOWN)
                    }
                    HidDeckIconKey(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Right arrow", Modifier.weight(0.9f), compact) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_RIGHT)
                    }
                }

                val row1 = listOf('q' to HidKeyCodes.KEY_Q, 'w' to HidKeyCodes.KEY_W, 'e' to HidKeyCodes.KEY_E, 'r' to HidKeyCodes.KEY_R, 't' to HidKeyCodes.KEY_T, 'y' to HidKeyCodes.KEY_Y, 'u' to HidKeyCodes.KEY_U, 'i' to HidKeyCodes.KEY_I, 'o' to HidKeyCodes.KEY_O, 'p' to HidKeyCodes.KEY_P)
                val row2 = listOf('a' to HidKeyCodes.KEY_A, 's' to HidKeyCodes.KEY_S, 'd' to HidKeyCodes.KEY_D, 'f' to HidKeyCodes.KEY_F, 'g' to HidKeyCodes.KEY_G, 'h' to HidKeyCodes.KEY_H, 'j' to HidKeyCodes.KEY_J, 'k' to HidKeyCodes.KEY_K, 'l' to HidKeyCodes.KEY_L)
                val row3 = listOf('z' to HidKeyCodes.KEY_Z, 'x' to HidKeyCodes.KEY_X, 'c' to HidKeyCodes.KEY_C, 'v' to HidKeyCodes.KEY_V, 'b' to HidKeyCodes.KEY_B, 'n' to HidKeyCodes.KEY_N, 'm' to HidKeyCodes.KEY_M)

                val shiftActive = (activeModifiersMask and HidKeyCodes.MOD_LEFT_SHIFT) != 0

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    row1.forEach { (ch, code) ->
                        val lbl = if (shiftActive) ch.uppercase() else ch.toString()
                        HidDeckKey(lbl, Modifier.weight(1f), compact) {
                            UhidBusEngine.sendKeyTap(code)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Spacer(modifier = Modifier.weight(0.4f))
                    row2.forEach { (ch, code) ->
                        val lbl = if (shiftActive) ch.uppercase() else ch.toString()
                        HidDeckKey(lbl, Modifier.weight(1f), compact) {
                            UhidBusEngine.sendKeyTap(code)
                        }
                    }
                    Spacer(modifier = Modifier.weight(0.4f))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    row3.forEach { (ch, code) ->
                        val lbl = if (shiftActive) ch.uppercase() else ch.toString()
                        HidDeckKey(lbl, Modifier.weight(1f), compact) {
                            UhidBusEngine.sendKeyTap(code)
                        }
                    }
                    HidDeckKey("/", Modifier.weight(0.9f), compact) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_SLASH)
                    }
                    HidDeckKey("-", Modifier.weight(0.9f), compact) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_MINUS)
                    }
                    HidDeckIconKey(
                        icon = Icons.AutoMirrored.Rounded.Backspace,
                        desc = "Backspace",
                        modifier = Modifier.weight(1.3f),
                        compact = compact
                    ) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_BACKSPACE)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HidDeckKey("SPACE", Modifier.weight(3.2f), compact) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_SPACE)
                    }
                    HidDeckKey(".", Modifier.weight(0.8f), compact) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_DOT)
                    }
                    HidDeckIconKey(
                        icon = Icons.AutoMirrored.Rounded.KeyboardReturn,
                        desc = "Enter",
                        modifier = Modifier.weight(1.4f),
                        compact = compact,
                        accent = true
                    ) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_ENTER)
                    }
                }
            }
        }
    }
}

@Composable
private fun HidDeckKey(
    label: String,
    modifier: Modifier = Modifier,
    compact: Boolean,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(if (compact) 30.dp else 36.dp)
            .clip(RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .border(
                width = 1.dp,
                color = if (highlighted) AmberPulse else ObsidianOutline.copy(alpha = 0.75f),
                shape = RoundedCornerShape(7.dp)
            ),
        color = if (highlighted) AmberPulse.copy(alpha = 0.22f) else ObsidianSurfaceHigh
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = if (compact) 10.sp else 11.sp,
                fontWeight = FontWeight.Medium,
                color = if (highlighted) AmberPulse else TextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun HidDeckIconKey(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    modifier: Modifier = Modifier,
    compact: Boolean,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(if (compact) 30.dp else 36.dp)
            .clip(RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .border(
                width = 1.dp,
                color = if (accent) CyanElectric.copy(alpha = 0.7f) else ObsidianOutline.copy(alpha = 0.75f),
                shape = RoundedCornerShape(7.dp)
            ),
        color = if (accent) CyanElectric.copy(alpha = 0.18f) else ObsidianSurfaceHigh
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = if (accent) CyanElectric else TextPrimary,
                modifier = Modifier.size(if (compact) 14.dp else 16.dp)
            )
        }
    }
}

/**
 * Tactical Virtual Mouse Cursor rendered at decoded UHID coordinates.
 */
@Composable
fun VirtualMouseCursor(
    xPx: Float,
    yPx: Float,
    activeButtonsMask: Int,
    clickPulseId: Long,
    clickLabel: String,
    showCoordPill: Boolean = true,
    nativeDefaultStyle: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cursorDesc = stringResource(R.string.cd_virtual_cursor)
    val pulseRadius = remember { Animatable(0f) }
    val pulseAlpha = remember { Animatable(0f) }

    LaunchedEffect(clickPulseId) {
        if (clickPulseId > 0L) {
            pulseRadius.snapTo(6f)
            pulseAlpha.snapTo(0.85f)
            pulseRadius.animateTo(34f, tween(280, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(clickPulseId) {
        if (clickPulseId > 0L) {
            pulseAlpha.animateTo(0f, tween(280))
        }
    }

    val isPressed = activeButtonsMask != 0
    val pointerColor = if (nativeDefaultStyle) {
        if (isPressed) Color(0xFF1F2937) else Color(0xFF0A0A0A)
    } else {
        if (isPressed) EmeraldSignal else CyanElectric
    }

    Box(
        modifier = modifier
            .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
            .semantics { contentDescription = cursorDesc }
    ) {
        Canvas(modifier = Modifier.size(44.dp)) {
            if (pulseAlpha.value > 0.01f) {
                drawCircle(
                    color = (if (nativeDefaultStyle) Color.White else EmeraldSignal).copy(alpha = pulseAlpha.value),
                    radius = pulseRadius.value,
                    center = Offset(4f, 4f),
                    style = Stroke(width = 2.5.dp.toPx())
                )
            }

            // Sharp pointer arrow tip at (2, 2)
            val arrow = Path().apply {
                moveTo(2f, 2f)
                lineTo(2f, 24.dp.toPx())
                lineTo(8.5.dp.toPx(), 18.5.dp.toPx())
                lineTo(13.5.dp.toPx(), 27.dp.toPx())
                lineTo(17.dp.toPx(), 25.dp.toPx())
                lineTo(12.dp.toPx(), 16.5.dp.toPx())
                lineTo(20.dp.toPx(), 16.5.dp.toPx())
                close()
            }
            if (nativeDefaultStyle) {
                drawPath(path = arrow, color = Color.White, style = Stroke(width = 3.2.dp.toPx()))
                drawPath(path = arrow, color = pointerColor)
            } else {
                drawPath(path = arrow, color = ObsidianBg)
                drawPath(path = arrow, color = Color.White, style = Stroke(width = 1.6.dp.toPx()))
                drawPath(path = arrow, color = pointerColor.copy(alpha = 0.92f))
            }
        }

        if (showCoordPill) {
            val pillAccent = if (nativeDefaultStyle) CyanElectric else pointerColor
            Surface(
                modifier = Modifier
                    .offset(x = 20.dp, y = 20.dp)
                    .border(1.dp, pillAccent.copy(alpha = 0.65f), RoundedCornerShape(6.dp)),
                color = ObsidianBg.copy(alpha = 0.88f),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = if (isPressed && clickLabel.isNotEmpty()) clickLabel else "UHID",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    color = pillAccent,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
    }
}
