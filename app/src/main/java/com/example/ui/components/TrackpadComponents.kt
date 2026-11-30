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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.rounded.KeyboardCapslock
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.Dp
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
    heightDp: Dp? = null,
    modifier: Modifier = Modifier,
    testTagName: String = "virtual_trackpad_surface"
) {
    val cdText = stringResource(R.string.cd_trackpad_surface)
    var activePointerPos by remember { mutableStateOf<Offset?>(null) }
    val trailPoints = remember { mutableStateListOf<Offset>() }
    var lastTapTimeMs by remember { mutableStateOf(0L) }
    val resolvedHeight = heightDp ?: if (compact) 146.dp else 210.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(resolvedHeight)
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

private data class GboardKeySpec(
    val label: String,
    val usageCode: Int,
    val extraMod: Int = 0
)

/**
 * Mobile Gboard-aligned Virtual UHID Keyboard Deck.
 * Renders an edge-to-edge bottom-docked keyboard matching Mobile Gboard key placement
 * (toolbar strip + number row + staggered QWERTY + Shift/Backspace + ?123/,/space/./Enter)
 * in both Portrait and Landscape orientations.
 */
@Composable
fun VirtualKeyboardDeck(
    visible: Boolean,
    activeModifiersMask: Int,
    compact: Boolean = false,
    dockedBottom: Boolean = true,
    showQuickTextInput: Boolean = true,
    onDismissKeyboard: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var quickInput by remember { mutableStateOf("") }
    var showQuickTextField by remember { mutableStateOf(false) }
    // 0 = ABC QWERTY, 1 = ?123 primary symbols, 2 = =\< secondary symbols
    var keyboardLayer by remember { mutableIntStateOf(0) }

    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(
            expandFrom = Alignment.Bottom,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
        ) + fadeIn(),
        exit = shrinkVertically(
            shrinkTowards = Alignment.Bottom,
            animationSpec = tween(180)
        ) + fadeOut(),
        modifier = modifier.fillMaxWidth()
    ) {
        val deckShape = if (dockedBottom) {
            RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
        } else {
            RoundedCornerShape(14.dp)
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = ObsidianOutline,
                    shape = deckShape
                ),
            color = ObsidianSurface,
            shape = deckShape
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (dockedBottom) 5.dp else 6.dp,
                        vertical = if (compact) 5.dp else 7.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
            ) {
                // Gboard-style top toolbar strip (modifiers, arrows, optional text sender, hide button)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showQuickTextInput) {
                            HidToolbarPill(
                                label = "TXT",
                                active = showQuickTextField
                            ) { showQuickTextField = !showQuickTextField }
                        }
                        HidToolbarPill("ESC") { UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_ESC) }
                        HidToolbarPill("TAB") { UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_TAB) }
                        HidToolbarPill(
                            label = "CTRL",
                            active = (activeModifiersMask and HidKeyCodes.MOD_LEFT_CTRL) != 0
                        ) { UhidBusEngine.toggleModifier(HidKeyCodes.MOD_LEFT_CTRL) }
                        HidToolbarPill(
                            label = "ALT",
                            active = (activeModifiersMask and HidKeyCodes.MOD_LEFT_ALT) != 0
                        ) { UhidBusEngine.toggleModifier(HidKeyCodes.MOD_LEFT_ALT) }
                        HidToolbarIconPill(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Left arrow") {
                            UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_LEFT)
                        }
                        HidToolbarIconPill(Icons.Rounded.KeyboardArrowUp, "Up arrow") {
                            UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_UP)
                        }
                        HidToolbarIconPill(Icons.Rounded.KeyboardArrowDown, "Down arrow") {
                            UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_DOWN)
                        }
                        HidToolbarIconPill(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Right arrow") {
                            UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_RIGHT)
                        }
                        HidToolbarPill("HOME") { UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_HOME) }
                        HidToolbarPill("END") { UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_END) }
                        HidToolbarPill("DEL") { UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_DELETE) }
                    }

                    if (onDismissKeyboard != null) {
                        HidToolbarIconPill(
                            icon = Icons.Rounded.KeyboardHide,
                            desc = "Hide keyboard",
                            onClick = onDismissKeyboard
                        )
                    }
                }

                if (showQuickTextInput && showQuickTextField) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ObsidianBg, RoundedCornerShape(10.dp))
                            .border(1.dp, ObsidianOutline, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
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
                                .size(32.dp)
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

                val shiftActive = (activeModifiersMask and HidKeyCodes.MOD_LEFT_SHIFT) != 0
                val keyGap = if (compact) 4.dp else 5.dp
                val keyHeight = if (compact) 34.dp else 44.dp
                val numRowHeight = if (compact) 30.dp else 38.dp

                val numRow = listOf(
                    GboardKeySpec("1", HidKeyCodes.KEY_1),
                    GboardKeySpec("2", HidKeyCodes.KEY_2),
                    GboardKeySpec("3", HidKeyCodes.KEY_3),
                    GboardKeySpec("4", HidKeyCodes.KEY_4),
                    GboardKeySpec("5", HidKeyCodes.KEY_5),
                    GboardKeySpec("6", HidKeyCodes.KEY_6),
                    GboardKeySpec("7", HidKeyCodes.KEY_7),
                    GboardKeySpec("8", HidKeyCodes.KEY_8),
                    GboardKeySpec("9", HidKeyCodes.KEY_9),
                    GboardKeySpec("0", HidKeyCodes.KEY_0)
                )

                when (keyboardLayer) {
                    0 -> {
                        // Number row (matching Mobile Gboard number row)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap)
                        ) {
                            numRow.forEach { k ->
                                HidDeckKey(
                                    label = k.label,
                                    modifier = Modifier.weight(1f),
                                    compact = compact,
                                    keyHeight = numRowHeight
                                ) {
                                    UhidBusEngine.sendKeyTap(k.usageCode)
                                }
                            }
                        }

                        // Row 1: Q W E R T Y U I O P
                        val row1 = listOf(
                            'q' to HidKeyCodes.KEY_Q, 'w' to HidKeyCodes.KEY_W, 'e' to HidKeyCodes.KEY_E,
                            'r' to HidKeyCodes.KEY_R, 't' to HidKeyCodes.KEY_T, 'y' to HidKeyCodes.KEY_Y,
                            'u' to HidKeyCodes.KEY_U, 'i' to HidKeyCodes.KEY_I, 'o' to HidKeyCodes.KEY_O,
                            'p' to HidKeyCodes.KEY_P
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap)
                        ) {
                            row1.forEach { (ch, code) ->
                                val lbl = if (shiftActive) ch.uppercase() else ch.toString()
                                HidDeckKey(lbl, Modifier.weight(1f), compact, keyHeight = keyHeight) {
                                    UhidBusEngine.sendKeyTap(code)
                                }
                            }
                        }

                        // Row 2: A S D F G H J K L (Mobile Gboard 0.5u staggered side insets)
                        val row2 = listOf(
                            'a' to HidKeyCodes.KEY_A, 's' to HidKeyCodes.KEY_S, 'd' to HidKeyCodes.KEY_D,
                            'f' to HidKeyCodes.KEY_F, 'g' to HidKeyCodes.KEY_G, 'h' to HidKeyCodes.KEY_H,
                            'j' to HidKeyCodes.KEY_J, 'k' to HidKeyCodes.KEY_K, 'l' to HidKeyCodes.KEY_L
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap)
                        ) {
                            Spacer(modifier = Modifier.weight(0.5f))
                            row2.forEach { (ch, code) ->
                                val lbl = if (shiftActive) ch.uppercase() else ch.toString()
                                HidDeckKey(lbl, Modifier.weight(1f), compact, keyHeight = keyHeight) {
                                    UhidBusEngine.sendKeyTap(code)
                                }
                            }
                            Spacer(modifier = Modifier.weight(0.5f))
                        }

                        // Row 3 (Mobile Gboard): [Shift 1.5u] Z X C V B N M [Backspace 1.5u]
                        val row3 = listOf(
                            'z' to HidKeyCodes.KEY_Z, 'x' to HidKeyCodes.KEY_X, 'c' to HidKeyCodes.KEY_C,
                            'v' to HidKeyCodes.KEY_V, 'b' to HidKeyCodes.KEY_B, 'n' to HidKeyCodes.KEY_N,
                            'm' to HidKeyCodes.KEY_M
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap)
                        ) {
                            HidDeckIconKey(
                                icon = Icons.Rounded.KeyboardCapslock,
                                desc = "Shift",
                                modifier = Modifier
                                    .weight(1.5f)
                                    .testTag("kbd_shift_button"),
                                compact = compact,
                                keyHeight = keyHeight,
                                actionKey = true,
                                highlighted = shiftActive
                            ) {
                                UhidBusEngine.toggleModifier(HidKeyCodes.MOD_LEFT_SHIFT)
                            }
                            row3.forEach { (ch, code) ->
                                val lbl = if (shiftActive) ch.uppercase() else ch.toString()
                                HidDeckKey(lbl, Modifier.weight(1f), compact, keyHeight = keyHeight) {
                                    UhidBusEngine.sendKeyTap(code)
                                }
                            }
                            HidDeckIconKey(
                                icon = Icons.AutoMirrored.Rounded.Backspace,
                                desc = "Backspace",
                                modifier = Modifier
                                    .weight(1.5f)
                                    .testTag("kbd_backspace_button"),
                                compact = compact,
                                keyHeight = keyHeight,
                                actionKey = true
                            ) {
                                UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_BACKSPACE)
                            }
                        }
                    }

                    1 -> {
                        // ?123 Page 1 Row 1: 1 2 3 4 5 6 7 8 9 0
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap)
                        ) {
                            numRow.forEach { k ->
                                HidDeckKey(k.label, Modifier.weight(1f), compact, keyHeight = numRowHeight) {
                                    UhidBusEngine.sendKeyTap(k.usageCode)
                                }
                            }
                        }

                        // ?123 Page 1 Row 2: @ # $ _ & - + ( ) /
                        val symRow2 = listOf(
                            GboardKeySpec("@", HidKeyCodes.KEY_2, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("#", HidKeyCodes.KEY_3, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("$", HidKeyCodes.KEY_4, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("_", HidKeyCodes.KEY_MINUS, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("&", HidKeyCodes.KEY_7, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("-", HidKeyCodes.KEY_MINUS),
                            GboardKeySpec("+", HidKeyCodes.KEY_EQUAL, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("(", HidKeyCodes.KEY_9, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec(")", HidKeyCodes.KEY_0, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("/", HidKeyCodes.KEY_SLASH)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap)
                        ) {
                            symRow2.forEach { k ->
                                HidDeckKey(k.label, Modifier.weight(1f), compact, keyHeight = keyHeight) {
                                    UhidBusEngine.sendKeyTap(k.usageCode, k.extraMod, k.label)
                                }
                            }
                        }

                        // ?123 Page 1 Row 3: [=\<] * " ' : ; ! ? [Backspace]
                        val symRow3 = listOf(
                            GboardKeySpec("*", HidKeyCodes.KEY_8, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("\"", HidKeyCodes.KEY_APOSTROPHE, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("'", HidKeyCodes.KEY_APOSTROPHE),
                            GboardKeySpec(":", HidKeyCodes.KEY_SEMICOLON, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec(";", HidKeyCodes.KEY_SEMICOLON),
                            GboardKeySpec("!", HidKeyCodes.KEY_1, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("?", HidKeyCodes.KEY_SLASH, HidKeyCodes.MOD_LEFT_SHIFT)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap)
                        ) {
                            HidDeckKey(
                                label = "=\\<",
                                modifier = Modifier.weight(1.5f),
                                compact = compact,
                                keyHeight = keyHeight,
                                actionKey = true
                            ) {
                                keyboardLayer = 2
                            }
                            symRow3.forEach { k ->
                                HidDeckKey(k.label, Modifier.weight(1f), compact, keyHeight = keyHeight) {
                                    UhidBusEngine.sendKeyTap(k.usageCode, k.extraMod, k.label)
                                }
                            }
                            HidDeckIconKey(
                                icon = Icons.AutoMirrored.Rounded.Backspace,
                                desc = "Backspace",
                                modifier = Modifier.weight(1.5f),
                                compact = compact,
                                keyHeight = keyHeight,
                                actionKey = true
                            ) {
                                UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_BACKSPACE)
                            }
                        }
                    }

                    else -> {
                        // =\< Page 2 Row 1: ~ ` | ^ = { } [ ] \
                        val extRow1 = listOf(
                            GboardKeySpec("~", HidKeyCodes.KEY_GRAVE, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("`", HidKeyCodes.KEY_GRAVE),
                            GboardKeySpec("|", HidKeyCodes.KEY_BACKSLASH, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("^", HidKeyCodes.KEY_6, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("=", HidKeyCodes.KEY_EQUAL),
                            GboardKeySpec("{", HidKeyCodes.KEY_LEFT_BRACE, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("}", HidKeyCodes.KEY_RIGHT_BRACE, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("[", HidKeyCodes.KEY_LEFT_BRACE),
                            GboardKeySpec("]", HidKeyCodes.KEY_RIGHT_BRACE),
                            GboardKeySpec("\\", HidKeyCodes.KEY_BACKSLASH)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap)
                        ) {
                            extRow1.forEach { k ->
                                HidDeckKey(k.label, Modifier.weight(1f), compact, keyHeight = numRowHeight) {
                                    UhidBusEngine.sendKeyTap(k.usageCode, k.extraMod, k.label)
                                }
                            }
                        }

                        // =\< Page 2 Row 2: < > % + - * / ( ) _
                        val extRow2 = listOf(
                            GboardKeySpec("<", HidKeyCodes.KEY_COMMA, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec(">", HidKeyCodes.KEY_DOT, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("%", HidKeyCodes.KEY_5, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("+", HidKeyCodes.KEY_EQUAL, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("-", HidKeyCodes.KEY_MINUS),
                            GboardKeySpec("*", HidKeyCodes.KEY_8, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("/", HidKeyCodes.KEY_SLASH),
                            GboardKeySpec("(", HidKeyCodes.KEY_9, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec(")", HidKeyCodes.KEY_0, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("_", HidKeyCodes.KEY_MINUS, HidKeyCodes.MOD_LEFT_SHIFT)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap)
                        ) {
                            extRow2.forEach { k ->
                                HidDeckKey(k.label, Modifier.weight(1f), compact, keyHeight = keyHeight) {
                                    UhidBusEngine.sendKeyTap(k.usageCode, k.extraMod, k.label)
                                }
                            }
                        }

                        // =\< Page 2 Row 3: [?123] ! @ # $ & : ; [Backspace]
                        val extRow3 = listOf(
                            GboardKeySpec("!", HidKeyCodes.KEY_1, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("@", HidKeyCodes.KEY_2, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("#", HidKeyCodes.KEY_3, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("$", HidKeyCodes.KEY_4, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec("&", HidKeyCodes.KEY_7, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec(":", HidKeyCodes.KEY_SEMICOLON, HidKeyCodes.MOD_LEFT_SHIFT),
                            GboardKeySpec(";", HidKeyCodes.KEY_SEMICOLON)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap)
                        ) {
                            HidDeckKey(
                                label = "?123",
                                modifier = Modifier.weight(1.5f),
                                compact = compact,
                                keyHeight = keyHeight,
                                actionKey = true
                            ) {
                                keyboardLayer = 1
                            }
                            extRow3.forEach { k ->
                                HidDeckKey(k.label, Modifier.weight(1f), compact, keyHeight = keyHeight) {
                                    UhidBusEngine.sendKeyTap(k.usageCode, k.extraMod, k.label)
                                }
                            }
                            HidDeckIconKey(
                                icon = Icons.AutoMirrored.Rounded.Backspace,
                                desc = "Backspace",
                                modifier = Modifier.weight(1.5f),
                                compact = compact,
                                keyHeight = keyHeight,
                                actionKey = true
                            ) {
                                UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_BACKSPACE)
                            }
                        }
                    }
                }

                // Bottom Mobile Gboard Row (aligned 10u grid):
                // [?123 / ABC 1.5u] [, 1u] [       space 5u       ] [. 1u] [Enter 1.5u]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keyGap)
                ) {
                    HidDeckKey(
                        label = if (keyboardLayer == 0) "?123" else "ABC",
                        modifier = Modifier
                            .weight(1.5f)
                            .testTag("kbd_layer_toggle_button"),
                        compact = compact,
                        keyHeight = keyHeight,
                        actionKey = true
                    ) {
                        keyboardLayer = if (keyboardLayer == 0) 1 else 0
                    }
                    HidDeckKey(
                        label = ",",
                        modifier = Modifier.weight(1.0f),
                        compact = compact,
                        keyHeight = keyHeight,
                        actionKey = true
                    ) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_COMMA, displayLabel = ",")
                    }
                    HidDeckKey(
                        label = "space",
                        modifier = Modifier
                            .weight(5.0f)
                            .testTag("kbd_space_button"),
                        compact = compact,
                        keyHeight = keyHeight
                    ) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_SPACE)
                    }
                    HidDeckKey(
                        label = ".",
                        modifier = Modifier.weight(1.0f),
                        compact = compact,
                        keyHeight = keyHeight,
                        actionKey = true
                    ) {
                        UhidBusEngine.sendKeyTap(HidKeyCodes.KEY_DOT, displayLabel = ".")
                    }
                    HidDeckIconKey(
                        icon = Icons.AutoMirrored.Rounded.KeyboardReturn,
                        desc = "Enter",
                        modifier = Modifier
                            .weight(1.5f)
                            .testTag("kbd_enter_button"),
                        compact = compact,
                        keyHeight = keyHeight,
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
private fun HidToolbarPill(
    label: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .border(
                1.dp,
                if (active) AmberPulse else ObsidianOutline.copy(alpha = 0.6f),
                RoundedCornerShape(7.dp)
            ),
        color = if (active) AmberPulse.copy(alpha = 0.22f) else ObsidianSurfaceElevated
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) AmberPulse else TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun HidToolbarIconPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(width = 32.dp, height = 28.dp)
            .clip(RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .border(1.dp, ObsidianOutline.copy(alpha = 0.6f), RoundedCornerShape(7.dp)),
        color = ObsidianSurfaceElevated
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = TextSecondary,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun HidDeckKey(
    label: String,
    modifier: Modifier = Modifier,
    compact: Boolean,
    keyHeight: Dp = if (compact) 34.dp else 44.dp,
    actionKey: Boolean = false,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val bgColor = when {
        highlighted -> AmberPulse.copy(alpha = 0.24f)
        actionKey -> ObsidianSurfaceElevated
        else -> ObsidianSurfaceHigh
    }
    Surface(
        modifier = modifier
            .height(keyHeight)
            .clip(RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .border(
                width = 1.dp,
                color = if (highlighted) AmberPulse else ObsidianOutline.copy(alpha = 0.55f),
                shape = RoundedCornerShape(7.dp)
            ),
        color = bgColor
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = when {
                    actionKey -> if (compact) 11.sp else 13.sp
                    label == "space" -> if (compact) 11.sp else 12.sp
                    else -> if (compact) 14.sp else 17.sp
                },
                fontWeight = if (actionKey) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    highlighted -> AmberPulse
                    actionKey -> TextSecondary
                    label == "space" -> TextMuted
                    else -> TextPrimary
                },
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
    keyHeight: Dp = if (compact) 34.dp else 44.dp,
    actionKey: Boolean = false,
    highlighted: Boolean = false,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    val bgColor = when {
        accent -> CyanElectric
        highlighted -> AmberPulse.copy(alpha = 0.24f)
        actionKey -> ObsidianSurfaceElevated
        else -> ObsidianSurfaceHigh
    }
    val shape = if (accent) RoundedCornerShape(18.dp) else RoundedCornerShape(7.dp)
    Surface(
        modifier = modifier
            .height(keyHeight)
            .clip(shape)
            .clickable(onClick = onClick)
            .border(
                width = 1.dp,
                color = when {
                    accent -> CyanElectric
                    highlighted -> AmberPulse
                    else -> ObsidianOutline.copy(alpha = 0.55f)
                },
                shape = shape
            ),
        color = bgColor
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = when {
                    accent -> ObsidianBg
                    highlighted -> AmberPulse
                    else -> TextPrimary
                },
                modifier = Modifier.size(if (compact) 17.dp else 20.dp)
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
