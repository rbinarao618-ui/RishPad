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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.uhid.HidKeyCodes
import com.example.uhid.InputSizePreset
import com.example.uhid.NativeApiConfig
import com.example.uhid.TouchContact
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val FingerPalette = listOf(
    CyanElectric,
    EmeraldSignal,
    AmberPulse,
    Color(0xFFA78BFA),
    Color(0xFFF472B6),
    Color(0xFF38BDF8),
    Color(0xFFA3E635),
    Color(0xFFFB923C),
    Color(0xFF2DD4BF),
    Color(0xFFF87171)
)

/**
 * Precision 10-finger capacitive trackpad & multi-touch digitizer surface.
 * Supports up to 10 simultaneous fingers:
 * - Standard mode: 1F cursor + LMB tap/long-press/2-click swipe, 2F scroll + RMB, 3F..10F HID multitouch & MMB chord
 * - 10F Touch mode: Full 1..10 finger simultaneous touch contacts streamed to UHID Report ID 0x03 / Android touch injection
 */
@Composable
fun VirtualTrackpadSurface(
    compact: Boolean = false,
    heightDp: Dp? = null,
    fillMaxHeightMode: Boolean = false,
    transparentScreenMode: Boolean = false,
    isScreenPadOverlay: Boolean = false,
    sizePreset: InputSizePreset = InputSizePreset.NORMAL_NATIVE,
    nativeConfig: NativeApiConfig = NativeApiConfig(),
    longPressToHoldEnabled: Boolean = true,
    twoClickSwipeEnabled: Boolean = true,
    multiTouchModeEnabled: Boolean = false,
    modifier: Modifier = Modifier,
    testTagName: String = "virtual_trackpad_surface"
) {
    val cdText = stringResource(R.string.cd_trackpad_surface)
    val activeTouches = remember { mutableStateMapOf<Int, Offset>() }
    val fingerTrails = remember { mutableStateMapOf<Int, List<Offset>>() }
    var holdBadgeActive by remember { mutableStateOf(false) }
    var holdBadgeText by remember { mutableStateOf("HOLDING LMB (ANY DURATION)") }
    var liveFingerCount by remember { mutableIntStateOf(0) }
    var lastTapTimeMs by remember { mutableStateOf(0L) }
    val resolvedHeight = heightDp ?: (if (compact) sizePreset.floatingTrackpadHeightDp.dp else sizePreset.inAppTrackpadHeightDp.dp)
    val touchSlop = nativeConfig.touchSlopPx.coerceAtLeast(16f)
    val doubleTapMs = nativeConfig.doubleTapTimeoutMs.coerceIn(320L, 480L)
    val tapMaxMs = nativeConfig.tapTimeoutMs.coerceAtLeast(280L)
    val longPressMs = nativeConfig.longPressTimeoutMs.coerceIn(250L, 1200L)
    val cornerRadius = if (fillMaxHeightMode) 0.dp else 16.dp
    val surfaceShape = RoundedCornerShape(cornerRadius)

    val sizeModifier = if (fillMaxHeightMode) {
        modifier.fillMaxSize()
    } else {
        modifier
            .fillMaxWidth()
            .height(resolvedHeight)
    }

    val backgroundModifier = if (transparentScreenMode) {
        Modifier.background(Color.Transparent)
    } else {
        Modifier.background(
            Brush.radialGradient(
                colors = listOf(ObsidianSurfaceHigh, ObsidianSurface)
            )
        )
    }

    val borderColor = when {
        holdBadgeActive -> EmeraldSignal
        multiTouchModeEnabled -> Color(0xFFA78BFA)
        transparentScreenMode -> CyanElectric.copy(alpha = 0.42f)
        else -> ObsidianOutline
    }

    Box(
        modifier = sizeModifier
            .clip(surfaceShape)
            .then(backgroundModifier)
            .border(
                width = if (transparentScreenMode || multiTouchModeEnabled) 1.5.dp else 1.dp,
                color = borderColor,
                shape = surfaceShape
            )
            .testTag(testTagName)
            .semantics { contentDescription = cdText }
            .pointerInput(
                isScreenPadOverlay,
                multiTouchModeEnabled,
                longPressToHoldEnabled,
                twoClickSwipeEnabled,
                touchSlop,
                doubleTapMs,
                tapMaxMs,
                longPressMs
            ) {
                coroutineScope {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        // Ignore hardware/injected mouse pointer events so injected LMB clicks never loop into self-taps
                        if (firstDown.type == PointerType.Mouse) {
                            return@awaitEachGesture
                        }
                        firstDown.consume()

                        if (isScreenPadOverlay) {
                            UhidBusEngine.setScreenPadTouchActive(true)
                        }

                        val downTime = System.currentTimeMillis()
                        val tapDeltaMs = downTime - lastTapTimeMs
                        val isDoubleTapDrag = !multiTouchModeEnabled &&
                            twoClickSwipeEnabled &&
                            tapDeltaMs in 60L..doubleTapMs
                        var engagedDragHold = false
                        if (isDoubleTapDrag) {
                            UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, true)
                            engagedDragHold = true
                            holdBadgeActive = true
                            holdBadgeText = "2-CLICK SWIPE (LMB HOLD)"
                        }

                        val pointerIdToSlot = LinkedHashMap<Long, Int>(UhidProtocol.MAX_MULTITOUCH_FINGERS)
                        val recordedPaths = LinkedHashMap<Int, MutableList<TouchContact>>(UhidProtocol.MAX_MULTITOUCH_FINGERS)
                        val lastSeenContact = LinkedHashMap<Int, TouchContact>(UhidProtocol.MAX_MULTITOUCH_FINGERS)
                        val usedSlots = BooleanArray(UhidProtocol.MAX_MULTITOUCH_FINGERS)
                        val maxW = (size.width - 1).coerceAtLeast(1).toFloat()
                        val maxH = (size.height - 1).coerceAtLeast(1).toFloat()

                        fun assignSlot(pointerId: Long): Int? {
                            pointerIdToSlot[pointerId]?.let { return it }
                            for (slot in 0 until UhidProtocol.MAX_MULTITOUCH_FINGERS) {
                                if (!usedSlots[slot]) {
                                    usedSlots[slot] = true
                                    pointerIdToSlot[pointerId] = slot
                                    return slot
                                }
                            }
                            return null
                        }

                        fun toContact(slot: Int, pos: Offset, down: Boolean): TouchContact =
                            TouchContact(
                                slotId = slot,
                                tipDown = down,
                                normX = (pos.x / maxW).coerceIn(0f, 1f),
                                normY = (pos.y / maxH).coerceIn(0f, 1f)
                            )

                        val firstSlot = assignSlot(firstDown.id.value) ?: 0
                        activeTouches.clear()
                        fingerTrails.clear()
                        activeTouches[firstSlot] = firstDown.position
                        fingerTrails[firstSlot] = listOf(firstDown.position)
                        val firstContact = toContact(firstSlot, firstDown.position, down = true)
                        lastSeenContact[firstSlot] = firstContact
                        recordedPaths[firstSlot] = mutableListOf(firstContact)
                        liveFingerCount = 1

                        if (multiTouchModeEnabled) {
                            UhidBusEngine.dispatchMultitouchContacts(listOf(firstContact), forceTelemetry = true)
                        }

                        var totalTravel = 0f
                        var maxPointers = 1
                        var prevPointerCount = 1
                        var lastCentroid = firstDown.position

                        val longPressJob = if (!multiTouchModeEnabled && !engagedDragHold && longPressToHoldEnabled) {
                            launch {
                                delay(longPressMs)
                                if (totalTravel < touchSlop && maxPointers == 1) {
                                    UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, true)
                                    engagedDragHold = true
                                    holdBadgeActive = true
                                    holdBadgeText = "HOLDING LMB (ANY DURATION)"
                                }
                            }
                        } else {
                            null
                        }

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes
                                    .filter { it.pressed && it.type != PointerType.Mouse }
                                    .take(UhidProtocol.MAX_MULTITOUCH_FINGERS)
                                if (pressed.isEmpty()) break

                                maxPointers = maxOf(maxPointers, pressed.size)
                                liveFingerCount = pressed.size
                                if (maxPointers > 1) {
                                    longPressJob?.cancel()
                                }

                                val currentIds = HashSet<Long>(pressed.size)
                                pressed.forEach { currentIds.add(it.id.value) }

                                // Release lifted pointer slots so up to 10 dynamic fingers can swap cleanly
                                val liftedIter = pointerIdToSlot.entries.iterator()
                                while (liftedIter.hasNext()) {
                                    val entry = liftedIter.next()
                                    if (entry.key !in currentIds) {
                                        usedSlots[entry.value] = false
                                        activeTouches.remove(entry.value)
                                        liftedIter.remove()
                                    }
                                }

                                val currentContacts = ArrayList<TouchContact>(pressed.size)
                                for (change in pressed) {
                                    val slot = assignSlot(change.id.value) ?: continue
                                    val pos = change.position
                                    activeTouches[slot] = pos
                                    val trail = fingerTrails[slot].orEmpty()
                                    val lastPt = trail.lastOrNull()
                                    if (lastPt == null || hypot(pos.x - lastPt.x, pos.y - lastPt.y) >= 10f) {
                                        fingerTrails[slot] = (trail + pos).takeLast(10)
                                    }
                                    val contact = toContact(slot, pos, down = true)
                                    currentContacts.add(contact)
                                    lastSeenContact[slot] = contact
                                    val pathList = recordedPaths.getOrPut(slot) { mutableListOf() }
                                    val prevSample = pathList.lastOrNull()
                                    if (prevSample == null ||
                                        hypot((contact.normX - prevSample.normX) * maxW, (contact.normY - prevSample.normY) * maxH) >= 5f
                                    ) {
                                        pathList.add(contact)
                                    }
                                }

                                val centroid = if (pressed.size == 1) {
                                    pressed[0].position
                                } else {
                                    pressed.fold(Offset.Zero) { acc, c -> acc + c.position } / pressed.size.toFloat()
                                }

                                if (multiTouchModeEnabled) {
                                    UhidBusEngine.dispatchMultitouchContacts(currentContacts)
                                } else {
                                    if (pressed.size != prevPointerCount) {
                                        lastCentroid = centroid
                                        prevPointerCount = pressed.size
                                        if (pressed.size >= 3) {
                                            UhidBusEngine.dispatchMultitouchContacts(currentContacts, forceTelemetry = true)
                                        }
                                        event.changes.forEach { it.consume() }
                                        continue
                                    }
                                    val delta = centroid - lastCentroid
                                    if (pressed.any { it.positionChanged() } && (delta.x != 0f || delta.y != 0f)) {
                                        totalTravel += hypot(delta.x, delta.y)
                                        if (!engagedDragHold && totalTravel >= touchSlop) {
                                            longPressJob?.cancel()
                                        }
                                        when {
                                            pressed.size >= 3 -> UhidBusEngine.dispatchMultitouchContacts(currentContacts)
                                            pressed.size == 2 -> UhidBusEngine.dispatchScrollDelta(delta.x, delta.y)
                                            else -> UhidBusEngine.dispatchTrackpadDelta(delta.x, delta.y)
                                        }
                                    }
                                    lastCentroid = centroid
                                }

                                event.changes.forEach { it.consume() }
                            }
                        } finally {
                            longPressJob?.cancel()
                            val elapsed = System.currentTimeMillis() - downTime
                            val hadMultiTouchPackets = multiTouchModeEnabled || maxPointers >= 3
                            if (hadMultiTouchPackets) {
                                val releaseFrame = lastSeenContact.values.map { it.copy(tipDown = false) }
                                UhidBusEngine.dispatchMultitouchContacts(releaseFrame, forceTelemetry = true)
                            }

                            if (multiTouchModeEnabled) {
                                if (isScreenPadOverlay && !UhidBusEngine.isSelfTapSuppressed()) {
                                    UhidBusEngine.replayScreenPadMultitouch(
                                        fingerPaths = recordedPaths.values.toList(),
                                        durationMs = elapsed.coerceIn(65L, 650L)
                                    )
                                }
                            } else if (engagedDragHold) {
                                UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, false)
                                lastTapTimeMs = 0L
                                if (isScreenPadOverlay) {
                                    UhidBusEngine.onScreenPadGestureEnded()
                                }
                            } else if (totalTravel < touchSlop && elapsed < tapMaxMs && !UhidBusEngine.isSelfTapSuppressed()) {
                                if (maxPointers >= 4 && isScreenPadOverlay) {
                                    UhidBusEngine.replayScreenPadMultitouch(
                                        fingerPaths = recordedPaths.values.toList(),
                                        durationMs = 45L
                                    )
                                } else {
                                    if (isScreenPadOverlay) {
                                        UhidBusEngine.onScreenPadGestureEnded()
                                    }
                                    when {
                                        maxPointers == 3 -> UhidBusEngine.tapMouseButton(UhidProtocol.MOUSE_BTN_MIDDLE)
                                        maxPointers == 2 -> UhidBusEngine.tapMouseButton(UhidProtocol.MOUSE_BTN_RIGHT)
                                        else -> {
                                            UhidBusEngine.tapMouseButton(UhidProtocol.MOUSE_BTN_LEFT)
                                            lastTapTimeMs = System.currentTimeMillis()
                                        }
                                    }
                                }
                            } else if (isScreenPadOverlay) {
                                UhidBusEngine.onScreenPadGestureEnded()
                            }

                            if (isScreenPadOverlay) {
                                UhidBusEngine.setScreenPadTouchActive(false)
                            }
                            holdBadgeActive = false
                            liveFingerCount = 0
                            activeTouches.clear()
                            fingerTrails.clear()
                        }
                    }
                }
            }
    ) {
        // Static cached dot matrix grid (computed only on resize, skipped in transparent screen-pad mode)
        if (!transparentScreenMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val step = 24.dp.toPx()
                        val dots = ArrayList<Offset>(((size.width / step).toInt() + 1) * ((size.height / step).toInt() + 1))
                        var x = step
                        while (x < size.width) {
                            var y = step
                            while (y < size.height) {
                                dots.add(Offset(x, y))
                                y += step
                            }
                            x += step
                        }
                        val dotColor = ObsidianOutline.copy(alpha = 0.42f)
                        val dotStroke = 2.6.dp.toPx()
                        onDrawBehind {
                            if (dots.isNotEmpty()) {
                                drawPoints(
                                    points = dots,
                                    pointMode = PointMode.Points,
                                    color = dotColor,
                                    strokeWidth = dotStroke,
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }
            )
        }

        // Dynamic up-to-10-finger touch rings & per-slot trails
        TrackpadTouchOverlayCanvas(
            activeTouches = activeTouches,
            fingerTrails = fingerTrails,
            holdActiveProvider = { holdBadgeActive }
        )

        // Top-left gesture guide label + live 1..10 finger counter
        Surface(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
            color = if (transparentScreenMode || multiTouchModeEnabled) ObsidianBg.copy(alpha = 0.76f) else Color.Transparent,
            shape = RoundedCornerShape(8.dp)
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (transparentScreenMode || multiTouchModeEnabled) 8.dp else 0.dp,
                    vertical = if (transparentScreenMode || multiTouchModeEnabled) 4.dp else 0.dp
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.TouchApp,
                    contentDescription = null,
                    tint = (when {
                        holdBadgeActive -> EmeraldSignal
                        multiTouchModeEnabled -> Color(0xFFA78BFA)
                        else -> CyanElectric
                    }).copy(alpha = 0.88f),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = when {
                        holdBadgeActive -> holdBadgeText
                        liveFingerCount > 1 -> "${liveFingerCount}/10 FINGERS ACTIVE"
                        multiTouchModeEnabled && transparentScreenMode -> "10F SCREEN TOUCH · UP TO 10 FINGERS LIVE"
                        multiTouchModeEnabled -> "10F MULTI-TOUCH · 1..10 FINGER DIGITIZER"
                        transparentScreenMode -> "SCREEN PAD ACTIVE · 1F GUIDE · 2F SCROLL · 3F MMB · 10F HID"
                        else -> "1F GUIDE · 2F SCROLL · 3F MMB · 10F MULTI-TOUCH"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        holdBadgeActive -> EmeraldSignal
                        liveFingerCount > 1 || multiTouchModeEnabled -> Color(0xFFA78BFA)
                        transparentScreenMode -> TextSecondary
                        else -> TextMuted
                    },
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Bottom-right isolated live UHID packet badge (collects throttled hudState)
        TrackpadHudBadge(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
            transparentScreenMode = transparentScreenMode
        )
    }
}

@Composable
private fun TrackpadTouchOverlayCanvas(
    activeTouches: Map<Int, Offset>,
    fingerTrails: Map<Int, List<Offset>>,
    holdActiveProvider: () -> Boolean
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val holdActive = holdActiveProvider()
        val trailStrokeW = 2.6.dp.toPx()
        fingerTrails.forEach { (slot, trail) ->
            val color = if (holdActive && slot == 0) EmeraldSignal else FingerPalette[slot % FingerPalette.size]
            val count = trail.size
            if (count >= 2) {
                for (i in 1 until count) {
                    val alpha = (i.toFloat() / count) * 0.55f
                    drawLine(
                        color = color.copy(alpha = alpha),
                        start = trail[i - 1],
                        end = trail[i],
                        strokeWidth = trailStrokeW,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
        activeTouches.forEach { (slot, pos) ->
            val color = if (holdActive && slot == 0) EmeraldSignal else FingerPalette[slot % FingerPalette.size]
            drawCircle(
                color = color.copy(alpha = 0.24f),
                radius = if (holdActive && slot == 0) 28.dp.toPx() else 22.dp.toPx(),
                center = pos
            )
            drawCircle(
                color = color.copy(alpha = 0.72f),
                radius = 13.dp.toPx(),
                center = pos,
                style = Stroke(width = 1.6.dp.toPx())
            )
            drawCircle(
                color = color,
                radius = 5.5.dp.toPx(),
                center = pos
            )
        }
    }
}

@Composable
private fun TrackpadHudBadge(
    modifier: Modifier = Modifier,
    transparentScreenMode: Boolean = false
) {
    val hudState by UhidBusEngine.hudState.collectAsStateWithLifecycle()
    val badgeText = if (hudState.activeTouchCount > 0) {
        "MT:${hudState.activeTouchCount}/10 · ${hudState.lastReportHex}"
    } else {
        "dX:${hudState.lastMouseDx} dY:${hudState.lastMouseDy} · ${hudState.lastReportHex}"
    }
    Surface(
        modifier = modifier,
        color = ObsidianBg.copy(alpha = if (transparentScreenMode) 0.74f else 0.82f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = badgeText,
            style = MaterialTheme.typography.labelSmall,
            color = if (hudState.activeTouchCount > 0) Color(0xFFA78BFA) else CyanElectric,
            fontFamily = JetBrainsMonoFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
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
    sizePreset: InputSizePreset = InputSizePreset.NORMAL_NATIVE,
    modifier: Modifier = Modifier
) {
    val kbdDesc = stringResource(R.string.cd_keyboard_toggle)
    val btnHeight = ((if (compact) 42f else 48f) * sizePreset.uiScale).coerceIn(38f, 58f).dp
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
            buttonHeight = btnHeight,
            modifier = Modifier
                .weight(1.25f)
                .testTag("mouse_lmb_button"),
            onPressChange = { pressed -> UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, pressed) }
        )

        MouseHoldKey(
            label = "MMB",
            active = mmbActive,
            buttonHeight = btnHeight,
            modifier = Modifier
                .weight(0.85f)
                .testTag("mouse_mmb_button"),
            onPressChange = { pressed -> UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_MIDDLE, pressed) }
        )

        MouseHoldKey(
            label = "RMB",
            active = rmbActive,
            buttonHeight = btnHeight,
            modifier = Modifier
                .weight(1.25f)
                .testTag("mouse_rmb_button"),
            onPressChange = { pressed -> UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_RIGHT, pressed) }
        )

        // Dedicated Keyboard Button (100% independent from trackpad visibility)
        FilledTonalButton(
            onClick = onToggleKeyboard,
            modifier = Modifier
                .height(btnHeight)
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
fun MouseHoldKey(
    label: String,
    active: Boolean,
    buttonHeight: Dp,
    modifier: Modifier = Modifier,
    onPressChange: (Boolean) -> Unit
) {
    val latestOnPressChange by rememberUpdatedState(onPressChange)
    Surface(
        modifier = modifier
            .height(buttonHeight)
            .clip(RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.type == PointerType.Mouse) return@awaitEachGesture
                    down.consume()
                    val trackedId = down.id
                    latestOnPressChange(true)
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            var stillPressed = false
                            for (change in ev.changes) {
                                if (change.id == trackedId) {
                                    change.consume()
                                    if (change.pressed) {
                                        stillPressed = true
                                    }
                                }
                            }
                            if (!stillPressed) break
                        }
                    } finally {
                        latestOnPressChange(false)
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

private data class GboardKeySpec(
    val label: String,
    val usageCode: Int,
    val extraMod: Int = 0
)

/**
 * Isolated wrapper around VirtualKeyboardDeck that subscribes only to keyboardState,
 * preventing trackpad/cursor updates from recomposing the keyboard keys.
 */
@Composable
fun IsolatedVirtualKeyboardDeck(
    compact: Boolean = false,
    dockedBottom: Boolean = true,
    showQuickTextInput: Boolean = true,
    onDismissKeyboard: (() -> Unit)? = { UhidBusEngine.setVirtualKeyboardOpen(false) },
    modifier: Modifier = Modifier
) {
    val kbdState by UhidBusEngine.keyboardState.collectAsStateWithLifecycle()
    VirtualKeyboardDeck(
        visible = kbdState.virtualKeyboardOpen,
        activeModifiersMask = kbdState.activeModifiersMask,
        activeHeldKeys = kbdState.activeHeldKeys,
        lastHoldDurationMs = kbdState.lastHoldDurationMs,
        compact = compact,
        dockedBottom = dockedBottom,
        sizePreset = kbdState.sizePreset,
        nativeConfig = kbdState.nativeConfig,
        showQuickTextInput = showQuickTextInput,
        onDismissKeyboard = onDismissKeyboard,
        modifier = modifier
    )
}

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
    activeHeldKeys: Set<Int> = emptySet(),
    lastHoldDurationMs: Long = 0L,
    compact: Boolean = false,
    dockedBottom: Boolean = true,
    sizePreset: InputSizePreset = InputSizePreset.NORMAL_NATIVE,
    nativeConfig: NativeApiConfig = NativeApiConfig(),
    showQuickTextInput: Boolean = true,
    onDismissKeyboard: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var quickInput by remember { mutableStateOf("") }
    var showQuickTextField by remember { mutableStateOf(false) }
    // 0 = ABC QWERTY, 1 = ?123 primary symbols, 2 = =\< secondary symbols
    var keyboardLayer by remember { mutableIntStateOf(0) }
    val uiScale = sizePreset.uiScale
    val pillHeight = (28f * uiScale).coerceIn(24f, 38f).dp
    val pillFontSp = (10f * uiScale).coerceIn(9f, 13f).sp
    val longPressMs = nativeConfig.longPressTimeoutMs.coerceIn(250L, 1200L)
    val modHoldThresholdMs = (longPressMs * 0.55f).roundToInt().toLong().coerceIn(180L, 320L)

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
                // Gboard-style top toolbar strip (modifiers, arrows, hold status, optional text sender, hide button)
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
                                active = showQuickTextField,
                                pillHeight = pillHeight,
                                fontSizeSp = pillFontSp.value,
                                onClick = { showQuickTextField = !showQuickTextField }
                            )
                        }
                        HidToolbarHoldPill(
                            label = "ESC",
                            held = HidKeyCodes.KEY_ESC in activeHeldKeys,
                            pillHeight = pillHeight,
                            fontSizeSp = pillFontSp.value,
                            longPressMs = longPressMs,
                            onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_ESC, down) }
                        )
                        HidToolbarHoldPill(
                            label = "TAB",
                            held = HidKeyCodes.KEY_TAB in activeHeldKeys,
                            pillHeight = pillHeight,
                            fontSizeSp = pillFontSp.value,
                            longPressMs = longPressMs,
                            onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_TAB, down) }
                        )
                        HidModifierPill(
                            label = "CTRL",
                            modBit = HidKeyCodes.MOD_LEFT_CTRL,
                            active = (activeModifiersMask and HidKeyCodes.MOD_LEFT_CTRL) != 0,
                            pillHeight = pillHeight,
                            fontSizeSp = pillFontSp.value,
                            holdThresholdMs = modHoldThresholdMs
                        )
                        HidModifierPill(
                            label = "ALT",
                            modBit = HidKeyCodes.MOD_LEFT_ALT,
                            active = (activeModifiersMask and HidKeyCodes.MOD_LEFT_ALT) != 0,
                            pillHeight = pillHeight,
                            fontSizeSp = pillFontSp.value,
                            holdThresholdMs = modHoldThresholdMs
                        )
                        HidToolbarHoldIconPill(
                            icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            desc = "Left arrow",
                            held = HidKeyCodes.KEY_LEFT in activeHeldKeys,
                            pillHeight = pillHeight,
                            uiScale = uiScale,
                            longPressMs = longPressMs,
                            onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_LEFT, down) }
                        )
                        HidToolbarHoldIconPill(
                            icon = Icons.Rounded.KeyboardArrowUp,
                            desc = "Up arrow",
                            held = HidKeyCodes.KEY_UP in activeHeldKeys,
                            pillHeight = pillHeight,
                            uiScale = uiScale,
                            longPressMs = longPressMs,
                            onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_UP, down) }
                        )
                        HidToolbarHoldIconPill(
                            icon = Icons.Rounded.KeyboardArrowDown,
                            desc = "Down arrow",
                            held = HidKeyCodes.KEY_DOWN in activeHeldKeys,
                            pillHeight = pillHeight,
                            uiScale = uiScale,
                            longPressMs = longPressMs,
                            onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_DOWN, down) }
                        )
                        HidToolbarHoldIconPill(
                            icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            desc = "Right arrow",
                            held = HidKeyCodes.KEY_RIGHT in activeHeldKeys,
                            pillHeight = pillHeight,
                            uiScale = uiScale,
                            longPressMs = longPressMs,
                            onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_RIGHT, down) }
                        )
                        HidToolbarHoldPill(
                            label = "HOME",
                            held = HidKeyCodes.KEY_HOME in activeHeldKeys,
                            pillHeight = pillHeight,
                            fontSizeSp = pillFontSp.value,
                            longPressMs = longPressMs,
                            onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_HOME, down) }
                        )
                        HidToolbarHoldPill(
                            label = "END",
                            held = HidKeyCodes.KEY_END in activeHeldKeys,
                            pillHeight = pillHeight,
                            fontSizeSp = pillFontSp.value,
                            longPressMs = longPressMs,
                            onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_END, down) }
                        )
                        HidToolbarHoldPill(
                            label = "DEL",
                            held = HidKeyCodes.KEY_DELETE in activeHeldKeys,
                            pillHeight = pillHeight,
                            fontSizeSp = pillFontSp.value,
                            longPressMs = longPressMs,
                            onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_DELETE, down) }
                        )
                    }

                    val sizeTag = when (sizePreset) {
                        InputSizePreset.COMPACT -> "CMP"
                        InputSizePreset.NORMAL_NATIVE -> "NAT"
                        InputSizePreset.HIGH_DPI -> "HI-DPI"
                    }
                    val statusTag = when {
                        activeHeldKeys.isNotEmpty() -> "HOLD×${activeHeldKeys.size}"
                        lastHoldDurationMs > 0L -> "${lastHoldDurationMs}ms"
                        else -> sizeTag
                    }
                    Surface(
                        modifier = Modifier
                            .height(pillHeight)
                            .border(
                                1.dp,
                                if (activeHeldKeys.isNotEmpty()) EmeraldSignal else ObsidianOutline.copy(alpha = 0.55f),
                                RoundedCornerShape(7.dp)
                            ),
                        color = if (activeHeldKeys.isNotEmpty()) EmeraldSignal.copy(alpha = 0.2f) else ObsidianBg,
                        shape = RoundedCornerShape(7.dp)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = statusTag,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = (pillFontSp.value - 0.5f).sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (activeHeldKeys.isNotEmpty()) EmeraldSignal else TextMuted,
                                maxLines = 1
                            )
                        }
                    }

                    if (onDismissKeyboard != null) {
                        HidToolbarIconPill(
                            icon = Icons.Rounded.KeyboardHide,
                            desc = "Hide keyboard",
                            pillHeight = pillHeight,
                            uiScale = uiScale,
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
                val keyHeight = (if (compact) sizePreset.compactKeyHeightDp else sizePreset.keyHeightDp).dp
                val numRowHeight = ((if (compact) sizePreset.compactKeyHeightDp else sizePreset.keyHeightDp) * 0.85f).roundToInt().dp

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
                        // Number row (matching Mobile Gboard number row, supports gaming holds)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap)
                        ) {
                            numRow.forEach { k ->
                                HidHoldDeckKey(
                                    label = k.label,
                                    modifier = Modifier.weight(1f),
                                    compact = compact,
                                    keyHeight = numRowHeight,
                                    uiScale = uiScale,
                                    longPressMs = longPressMs,
                                    held = k.usageCode in activeHeldKeys,
                                    onPressChange = { down ->
                                        UhidBusEngine.setKeyPressed(k.usageCode, down)
                                    }
                                )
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
                                HidHoldDeckKey(
                                    label = lbl,
                                    modifier = Modifier.weight(1f),
                                    compact = compact,
                                    keyHeight = keyHeight,
                                    uiScale = uiScale,
                                    longPressMs = longPressMs,
                                    held = code in activeHeldKeys,
                                    onPressChange = { down -> UhidBusEngine.setKeyPressed(code, down) }
                                )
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
                                HidHoldDeckKey(
                                    label = lbl,
                                    modifier = Modifier.weight(1f),
                                    compact = compact,
                                    keyHeight = keyHeight,
                                    uiScale = uiScale,
                                    longPressMs = longPressMs,
                                    held = code in activeHeldKeys,
                                    onPressChange = { down -> UhidBusEngine.setKeyPressed(code, down) }
                                )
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
                            HidModifierIconKey(
                                icon = Icons.Rounded.KeyboardCapslock,
                                desc = "Shift",
                                modBit = HidKeyCodes.MOD_LEFT_SHIFT,
                                active = shiftActive,
                                modifier = Modifier
                                    .weight(1.5f)
                                    .testTag("kbd_shift_button"),
                                compact = compact,
                                keyHeight = keyHeight,
                                uiScale = uiScale,
                                holdThresholdMs = modHoldThresholdMs
                            )
                            row3.forEach { (ch, code) ->
                                val lbl = if (shiftActive) ch.uppercase() else ch.toString()
                                HidHoldDeckKey(
                                    label = lbl,
                                    modifier = Modifier.weight(1f),
                                    compact = compact,
                                    keyHeight = keyHeight,
                                    uiScale = uiScale,
                                    longPressMs = longPressMs,
                                    held = code in activeHeldKeys,
                                    onPressChange = { down -> UhidBusEngine.setKeyPressed(code, down) }
                                )
                            }
                            HidHoldDeckIconKey(
                                icon = Icons.AutoMirrored.Rounded.Backspace,
                                desc = "Backspace",
                                modifier = Modifier
                                    .weight(1.5f)
                                    .testTag("kbd_backspace_button"),
                                compact = compact,
                                keyHeight = keyHeight,
                                uiScale = uiScale,
                                longPressMs = longPressMs,
                                actionKey = true,
                                held = HidKeyCodes.KEY_BACKSPACE in activeHeldKeys,
                                onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_BACKSPACE, down) }
                            )
                        }
                    }

                    1 -> {
                        // ?123 Page 1 Row 1: 1 2 3 4 5 6 7 8 9 0
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap)
                        ) {
                            numRow.forEach { k ->
                                HidHoldDeckKey(
                                    label = k.label,
                                    modifier = Modifier.weight(1f),
                                    compact = compact,
                                    keyHeight = numRowHeight,
                                    uiScale = uiScale,
                                    longPressMs = longPressMs,
                                    held = k.usageCode in activeHeldKeys,
                                    onPressChange = { down -> UhidBusEngine.setKeyPressed(k.usageCode, down) }
                                )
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
                                HidHoldDeckKey(
                                    label = k.label,
                                    modifier = Modifier.weight(1f),
                                    compact = compact,
                                    keyHeight = keyHeight,
                                    uiScale = uiScale,
                                    longPressMs = longPressMs,
                                    held = k.usageCode in activeHeldKeys,
                                    onPressChange = { down ->
                                        UhidBusEngine.setKeyPressed(k.usageCode, down, k.extraMod, k.label)
                                    }
                                )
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
                                uiScale = uiScale,
                                actionKey = true
                            ) {
                                keyboardLayer = 2
                            }
                            symRow3.forEach { k ->
                                HidHoldDeckKey(
                                    label = k.label,
                                    modifier = Modifier.weight(1f),
                                    compact = compact,
                                    keyHeight = keyHeight,
                                    uiScale = uiScale,
                                    longPressMs = longPressMs,
                                    held = k.usageCode in activeHeldKeys,
                                    onPressChange = { down ->
                                        UhidBusEngine.setKeyPressed(k.usageCode, down, k.extraMod, k.label)
                                    }
                                )
                            }
                            HidHoldDeckIconKey(
                                icon = Icons.AutoMirrored.Rounded.Backspace,
                                desc = "Backspace",
                                modifier = Modifier.weight(1.5f),
                                compact = compact,
                                keyHeight = keyHeight,
                                uiScale = uiScale,
                                longPressMs = longPressMs,
                                actionKey = true,
                                held = HidKeyCodes.KEY_BACKSPACE in activeHeldKeys,
                                onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_BACKSPACE, down) }
                            )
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
                                HidHoldDeckKey(
                                    label = k.label,
                                    modifier = Modifier.weight(1f),
                                    compact = compact,
                                    keyHeight = numRowHeight,
                                    uiScale = uiScale,
                                    longPressMs = longPressMs,
                                    held = k.usageCode in activeHeldKeys,
                                    onPressChange = { down ->
                                        UhidBusEngine.setKeyPressed(k.usageCode, down, k.extraMod, k.label)
                                    }
                                )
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
                                HidHoldDeckKey(
                                    label = k.label,
                                    modifier = Modifier.weight(1f),
                                    compact = compact,
                                    keyHeight = keyHeight,
                                    uiScale = uiScale,
                                    longPressMs = longPressMs,
                                    held = k.usageCode in activeHeldKeys,
                                    onPressChange = { down ->
                                        UhidBusEngine.setKeyPressed(k.usageCode, down, k.extraMod, k.label)
                                    }
                                )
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
                                uiScale = uiScale,
                                actionKey = true
                            ) {
                                keyboardLayer = 1
                            }
                            extRow3.forEach { k ->
                                HidHoldDeckKey(
                                    label = k.label,
                                    modifier = Modifier.weight(1f),
                                    compact = compact,
                                    keyHeight = keyHeight,
                                    uiScale = uiScale,
                                    longPressMs = longPressMs,
                                    held = k.usageCode in activeHeldKeys,
                                    onPressChange = { down ->
                                        UhidBusEngine.setKeyPressed(k.usageCode, down, k.extraMod, k.label)
                                    }
                                )
                            }
                            HidHoldDeckIconKey(
                                icon = Icons.AutoMirrored.Rounded.Backspace,
                                desc = "Backspace",
                                modifier = Modifier.weight(1.5f),
                                compact = compact,
                                keyHeight = keyHeight,
                                uiScale = uiScale,
                                longPressMs = longPressMs,
                                actionKey = true,
                                held = HidKeyCodes.KEY_BACKSPACE in activeHeldKeys,
                                onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_BACKSPACE, down) }
                            )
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
                        uiScale = uiScale,
                        actionKey = true
                    ) {
                        keyboardLayer = if (keyboardLayer == 0) 1 else 0
                    }
                    HidHoldDeckKey(
                        label = ",",
                        modifier = Modifier.weight(1.0f),
                        compact = compact,
                        keyHeight = keyHeight,
                        uiScale = uiScale,
                        longPressMs = longPressMs,
                        actionKey = true,
                        held = HidKeyCodes.KEY_COMMA in activeHeldKeys,
                        onPressChange = { down ->
                            UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_COMMA, down, displayLabel = ",")
                        }
                    )
                    HidHoldDeckKey(
                        label = "space",
                        modifier = Modifier
                            .weight(5.0f)
                            .testTag("kbd_space_button"),
                        compact = compact,
                        keyHeight = keyHeight,
                        uiScale = uiScale,
                        longPressMs = longPressMs,
                        held = HidKeyCodes.KEY_SPACE in activeHeldKeys,
                        onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_SPACE, down) }
                    )
                    HidHoldDeckKey(
                        label = ".",
                        modifier = Modifier.weight(1.0f),
                        compact = compact,
                        keyHeight = keyHeight,
                        uiScale = uiScale,
                        longPressMs = longPressMs,
                        actionKey = true,
                        held = HidKeyCodes.KEY_DOT in activeHeldKeys,
                        onPressChange = { down ->
                            UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_DOT, down, displayLabel = ".")
                        }
                    )
                    HidHoldDeckIconKey(
                        icon = Icons.AutoMirrored.Rounded.KeyboardReturn,
                        desc = "Enter",
                        modifier = Modifier
                            .weight(1.5f)
                            .testTag("kbd_enter_button"),
                        compact = compact,
                        keyHeight = keyHeight,
                        uiScale = uiScale,
                        longPressMs = longPressMs,
                        accent = true,
                        held = HidKeyCodes.KEY_ENTER in activeHeldKeys,
                        onPressChange = { down -> UhidBusEngine.setKeyPressed(HidKeyCodes.KEY_ENTER, down) }
                    )
                }
            }
        }
    }
}

@Composable
private fun HidToolbarPill(
    label: String,
    active: Boolean = false,
    pillHeight: Dp = 28.dp,
    fontSizeSp: Float = 10f,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .height(pillHeight)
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
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) AmberPulse else TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun HidToolbarHoldPill(
    label: String,
    held: Boolean = false,
    pillHeight: Dp = 28.dp,
    fontSizeSp: Float = 10f,
    longPressMs: Long = 400L,
    onPressChange: (Boolean) -> Unit
) {
    val latestOnPressChange by rememberUpdatedState(onPressChange)
    var longHeld by remember { mutableStateOf(false) }
    LaunchedEffect(held, longPressMs) {
        if (held) {
            delay(longPressMs)
            longHeld = true
        } else {
            longHeld = false
        }
    }
    val holdAccent = if (longHeld) EmeraldSignal else CyanElectric
    Surface(
        modifier = Modifier
            .height(pillHeight)
            .clip(RoundedCornerShape(7.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.type == PointerType.Mouse) return@awaitEachGesture
                    down.consume()
                    val trackedId = down.id
                    latestOnPressChange(true)
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            var stillPressed = false
                            for (change in ev.changes) {
                                if (change.id == trackedId) {
                                    change.consume()
                                    if (change.pressed) stillPressed = true
                                }
                            }
                            if (!stillPressed) break
                        }
                    } finally {
                        latestOnPressChange(false)
                    }
                }
            }
            .border(
                1.dp,
                if (held) holdAccent else ObsidianOutline.copy(alpha = 0.6f),
                RoundedCornerShape(7.dp)
            ),
        color = if (held) holdAccent.copy(alpha = 0.24f) else ObsidianSurfaceElevated
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (held) holdAccent else TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun HidModifierPill(
    label: String,
    modBit: Int,
    active: Boolean,
    pillHeight: Dp = 28.dp,
    fontSizeSp: Float = 10f,
    holdThresholdMs: Long = 220L
) {
    val latestActive by rememberUpdatedState(active)
    Surface(
        modifier = Modifier
            .height(pillHeight)
            .clip(RoundedCornerShape(7.dp))
            .pointerInput(modBit, holdThresholdMs) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.type == PointerType.Mouse) return@awaitEachGesture
                    down.consume()
                    val trackedId = down.id
                    val wasSticky = latestActive
                    val downAt = System.currentTimeMillis()
                    if (!wasSticky) {
                        UhidBusEngine.setModifierHeld(modBit, true)
                    }
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            var stillPressed = false
                            for (change in ev.changes) {
                                if (change.id == trackedId) {
                                    change.consume()
                                    if (change.pressed) stillPressed = true
                                }
                            }
                            if (!stillPressed) break
                        }
                    } finally {
                        val elapsed = System.currentTimeMillis() - downAt
                        if (wasSticky || elapsed >= holdThresholdMs) {
                            UhidBusEngine.setModifierHeld(modBit, false)
                        }
                    }
                }
            }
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
                fontSize = fontSizeSp.sp,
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
    pillHeight: Dp = 28.dp,
    uiScale: Float = 1.0f,
    onClick: () -> Unit
) {
    val pillWidth = (32f * uiScale).coerceIn(28f, 44f).dp
    Surface(
        modifier = Modifier
            .size(width = pillWidth, height = pillHeight)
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
                modifier = Modifier.size((15f * uiScale).coerceIn(13f, 21f).dp)
            )
        }
    }
}

@Composable
private fun HidToolbarHoldIconPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    held: Boolean = false,
    pillHeight: Dp = 28.dp,
    uiScale: Float = 1.0f,
    longPressMs: Long = 400L,
    onPressChange: (Boolean) -> Unit
) {
    val latestOnPressChange by rememberUpdatedState(onPressChange)
    var longHeld by remember { mutableStateOf(false) }
    LaunchedEffect(held, longPressMs) {
        if (held) {
            delay(longPressMs)
            longHeld = true
        } else {
            longHeld = false
        }
    }
    val holdAccent = if (longHeld) EmeraldSignal else CyanElectric
    val pillWidth = (32f * uiScale).coerceIn(28f, 44f).dp
    Surface(
        modifier = Modifier
            .size(width = pillWidth, height = pillHeight)
            .clip(RoundedCornerShape(7.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.type == PointerType.Mouse) return@awaitEachGesture
                    down.consume()
                    val trackedId = down.id
                    latestOnPressChange(true)
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            var stillPressed = false
                            for (change in ev.changes) {
                                if (change.id == trackedId) {
                                    change.consume()
                                    if (change.pressed) stillPressed = true
                                }
                            }
                            if (!stillPressed) break
                        }
                    } finally {
                        latestOnPressChange(false)
                    }
                }
            }
            .border(
                1.dp,
                if (held) holdAccent else ObsidianOutline.copy(alpha = 0.6f),
                RoundedCornerShape(7.dp)
            ),
        color = if (held) holdAccent.copy(alpha = 0.24f) else ObsidianSurfaceElevated
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = if (held) holdAccent else TextSecondary,
                modifier = Modifier.size((15f * uiScale).coerceIn(13f, 21f).dp)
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
    uiScale: Float = 1.0f,
    actionKey: Boolean = false,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val bgColor = when {
        highlighted -> AmberPulse.copy(alpha = 0.24f)
        actionKey -> ObsidianSurfaceElevated
        else -> ObsidianSurfaceHigh
    }
    val baseFont = when {
        actionKey -> if (compact) 11f else 13f
        label == "space" -> if (compact) 11f else 12f
        else -> if (compact) 14f else 17f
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
                fontSize = (baseFont * uiScale).coerceIn(10f, 22f).sp,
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
private fun HidHoldDeckKey(
    label: String,
    modifier: Modifier = Modifier,
    compact: Boolean,
    keyHeight: Dp = if (compact) 34.dp else 44.dp,
    uiScale: Float = 1.0f,
    longPressMs: Long = 400L,
    actionKey: Boolean = false,
    held: Boolean = false,
    onPressChange: (Boolean) -> Unit
) {
    val latestOnPressChange by rememberUpdatedState(onPressChange)
    var longHeld by remember { mutableStateOf(false) }
    LaunchedEffect(held, longPressMs) {
        if (held) {
            delay(longPressMs)
            longHeld = true
        } else {
            longHeld = false
        }
    }
    val holdAccent = if (longHeld) EmeraldSignal else CyanElectric
    val bgColor = when {
        held -> holdAccent.copy(alpha = 0.28f)
        actionKey -> ObsidianSurfaceElevated
        else -> ObsidianSurfaceHigh
    }
    val baseFont = when {
        actionKey -> if (compact) 11f else 13f
        label == "space" -> if (compact) 11f else 12f
        else -> if (compact) 14f else 17f
    }
    Surface(
        modifier = modifier
            .height(keyHeight)
            .clip(RoundedCornerShape(7.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.type == PointerType.Mouse) return@awaitEachGesture
                    down.consume()
                    val trackedId = down.id
                    latestOnPressChange(true)
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            var stillPressed = false
                            for (change in ev.changes) {
                                if (change.id == trackedId) {
                                    change.consume()
                                    if (change.pressed) stillPressed = true
                                }
                            }
                            if (!stillPressed) break
                        }
                    } finally {
                        latestOnPressChange(false)
                    }
                }
            }
            .border(
                width = 1.dp,
                color = if (held) holdAccent else ObsidianOutline.copy(alpha = 0.55f),
                shape = RoundedCornerShape(7.dp)
            ),
        color = bgColor
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = (baseFont * uiScale).coerceIn(10f, 22f).sp,
                fontWeight = if (actionKey || held) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    held -> holdAccent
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
private fun HidModifierIconKey(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    modBit: Int,
    active: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean,
    keyHeight: Dp = if (compact) 34.dp else 44.dp,
    uiScale: Float = 1.0f,
    holdThresholdMs: Long = 220L
) {
    val latestActive by rememberUpdatedState(active)
    val iconSize = ((if (compact) 17f else 20f) * uiScale).coerceIn(15f, 26f).dp
    Surface(
        modifier = modifier
            .height(keyHeight)
            .clip(RoundedCornerShape(7.dp))
            .pointerInput(modBit, holdThresholdMs) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.type == PointerType.Mouse) return@awaitEachGesture
                    down.consume()
                    val trackedId = down.id
                    val wasSticky = latestActive
                    val downAt = System.currentTimeMillis()
                    if (!wasSticky) {
                        UhidBusEngine.setModifierHeld(modBit, true)
                    }
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            var stillPressed = false
                            for (change in ev.changes) {
                                if (change.id == trackedId) {
                                    change.consume()
                                    if (change.pressed) stillPressed = true
                                }
                            }
                            if (!stillPressed) break
                        }
                    } finally {
                        val elapsed = System.currentTimeMillis() - downAt
                        if (wasSticky || elapsed >= holdThresholdMs) {
                            UhidBusEngine.setModifierHeld(modBit, false)
                        }
                    }
                }
            }
            .border(
                width = 1.dp,
                color = if (active) AmberPulse else ObsidianOutline.copy(alpha = 0.55f),
                shape = RoundedCornerShape(7.dp)
            ),
        color = if (active) AmberPulse.copy(alpha = 0.24f) else ObsidianSurfaceElevated
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = if (active) AmberPulse else TextPrimary,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun HidHoldDeckIconKey(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    modifier: Modifier = Modifier,
    compact: Boolean,
    keyHeight: Dp = if (compact) 34.dp else 44.dp,
    uiScale: Float = 1.0f,
    longPressMs: Long = 400L,
    actionKey: Boolean = false,
    held: Boolean = false,
    accent: Boolean = false,
    onPressChange: (Boolean) -> Unit
) {
    val latestOnPressChange by rememberUpdatedState(onPressChange)
    var longHeld by remember { mutableStateOf(false) }
    LaunchedEffect(held, longPressMs) {
        if (held) {
            delay(longPressMs)
            longHeld = true
        } else {
            longHeld = false
        }
    }
    val holdAccent = if (longHeld) EmeraldSignal else CyanElectric
    val bgColor = when {
        held && accent -> EmeraldSignal
        accent -> CyanElectric
        held -> holdAccent.copy(alpha = 0.28f)
        actionKey -> ObsidianSurfaceElevated
        else -> ObsidianSurfaceHigh
    }
    val shape = if (accent) RoundedCornerShape(18.dp) else RoundedCornerShape(7.dp)
    val iconSize = ((if (compact) 17f else 20f) * uiScale).coerceIn(15f, 26f).dp
    Surface(
        modifier = modifier
            .height(keyHeight)
            .clip(shape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.type == PointerType.Mouse) return@awaitEachGesture
                    down.consume()
                    val trackedId = down.id
                    latestOnPressChange(true)
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            var stillPressed = false
                            for (change in ev.changes) {
                                if (change.id == trackedId) {
                                    change.consume()
                                    if (change.pressed) stillPressed = true
                                }
                            }
                            if (!stillPressed) break
                        }
                    } finally {
                        latestOnPressChange(false)
                    }
                }
            }
            .border(
                width = 1.dp,
                color = when {
                    held && accent -> EmeraldSignal
                    accent -> CyanElectric
                    held -> holdAccent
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
                    held -> holdAccent
                    else -> TextPrimary
                },
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Self-contained Guider Cursor overlay subscribing ONLY to cursorState and positioning
 * via RenderThread graphicsLayer translation (zero measure/layout passes during movement).
 */
@Composable
fun GuiderCursorOverlay(
    stageWidthPx: Float,
    stageHeightPx: Float,
    originOffsetX: Float = 0f,
    originOffsetY: Float = 0f,
    arrowTipOffsetPx: Float = 2f,
    showCoordPill: Boolean = true,
    nativeDefaultStyle: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cursor by UhidBusEngine.cursorState.collectAsStateWithLifecycle()
    val maxW = (stageWidthPx - 1f).coerceAtLeast(1f)
    val maxH = (stageHeightPx - 1f).coerceAtLeast(1f)

    if (cursor.touchContacts.isNotEmpty() && cursor.multiTouchModeEnabled) {
        Box(modifier = modifier.fillMaxSize()) {
            cursor.touchContacts.take(UhidProtocol.MAX_MULTITOUCH_FINGERS).forEach { contact ->
                val color = FingerPalette[contact.slotId % FingerPalette.size]
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = (contact.normX * maxW) - originOffsetX - 16.dp.toPx()
                            translationY = (contact.normY * maxH) - originOffsetY - 16.dp.toPx()
                        }
                        .size(32.dp)
                        .border(1.8.dp, color, CircleShape)
                        .background(color.copy(alpha = 0.22f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "F${contact.slotId + 1}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = color
                    )
                }
            }
        }
    } else {
        VirtualMouseCursor(
            xPxProvider = { (cursor.cursorNormX * maxW) - originOffsetX - arrowTipOffsetPx },
            yPxProvider = { (cursor.cursorNormY * maxH) - originOffsetY - arrowTipOffsetPx },
            activeButtonsMask = cursor.activeButtonsMask,
            clickPulseId = cursor.lastClickPulseId,
            clickLabel = cursor.lastClickLabel,
            showCoordPill = showCoordPill,
            nativeDefaultStyle = nativeDefaultStyle,
            modifier = modifier
        )
    }
}

/**
 * Tactical Virtual Mouse Cursor rendered at decoded UHID coordinates using
 * GPU graphicsLayer translation and cached vector Path.
 */
@Composable
fun VirtualMouseCursor(
    xPxProvider: () -> Float,
    yPxProvider: () -> Float,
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
            .graphicsLayer {
                translationX = xPxProvider()
                translationY = yPxProvider()
            }
            .semantics { contentDescription = cursorDesc }
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .drawWithCache {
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
                    val nativeStroke = Stroke(width = 3.2.dp.toPx())
                    val hudStroke = Stroke(width = 1.6.dp.toPx())
                    val ringStroke = Stroke(width = 2.5.dp.toPx())
                    val pulseBaseColor = if (nativeDefaultStyle) Color.White else EmeraldSignal
                    onDrawBehind {
                        if (pulseAlpha.value > 0.01f) {
                            drawCircle(
                                color = pulseBaseColor.copy(alpha = pulseAlpha.value),
                                radius = pulseRadius.value,
                                center = Offset(4f, 4f),
                                style = ringStroke
                            )
                        }
                        if (nativeDefaultStyle) {
                            drawPath(path = arrow, color = Color.White, style = nativeStroke)
                            drawPath(path = arrow, color = pointerColor)
                        } else {
                            drawPath(path = arrow, color = ObsidianBg)
                            drawPath(path = arrow, color = Color.White, style = hudStroke)
                            drawPath(path = arrow, color = pointerColor.copy(alpha = 0.92f))
                        }
                    }
                }
        )

        if (showCoordPill) {
            val pillAccent = if (nativeDefaultStyle) CyanElectric else pointerColor
            Surface(
                modifier = Modifier
                    .graphicsLayer {
                        translationX = 20.dp.toPx()
                        translationY = 20.dp.toPx()
                    }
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
