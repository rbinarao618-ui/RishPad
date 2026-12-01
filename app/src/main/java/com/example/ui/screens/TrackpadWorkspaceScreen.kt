package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.adb.WirelessDebuggingState
import com.example.uhid.DaemonBridgeMode
import com.example.uhid.UhidBusEngine
import com.example.uhid.UhidBusState
import com.example.ui.components.MouseButtonAndKeyboardBar
import com.example.ui.components.VirtualKeyboardDeck
import com.example.ui.components.VirtualMouseCursor
import com.example.ui.components.VirtualTrackpadSurface
import com.example.ui.components.WirelessDebuggingCard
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

@Composable
fun TrackpadWorkspaceScreen(
    uhidState: UhidBusState,
    wirelessState: WirelessDebuggingState,
    overlayPermissionGranted: Boolean,
    isStartingBridge: Boolean,
    onToggleOverlay: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onStartHardwareBridge: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onCopyAdbCommand: () -> Unit,
    onStartWirelessPairing: () -> Unit,
    onStopWirelessPairing: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onSubmitWirelessPairingCode: (String, Int?) -> Unit,
    onConnectWirelessAdb: (Int?) -> Unit,
    onNavigateToScripts: () -> Unit,
    modifier: Modifier = Modifier
) {
    var targetClicks by remember { mutableIntStateOf(0) }

    val bridgeAccent = when (uhidState.bridgeMode) {
        DaemonBridgeMode.KERN_UHID, DaemonBridgeMode.SHIZUKU_INJECT -> EmeraldSignal
        DaemonBridgeMode.A11Y_BRIDGE -> CyanElectric
        DaemonBridgeMode.SIM_LOOPBACK -> AmberPulse
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight && maxWidth >= 560.dp

        Column(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (isLandscape) {
                    val leftScrollState = rememberScrollState()
                    val rightScrollState = rememberScrollState()
                    val landscapeTrackpadHeight = (maxHeight * 0.48f * uhidState.sizePreset.uiScale).coerceIn(115.dp, 250.dp)

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.45f)
                                .fillMaxHeight()
                                .verticalScroll(leftScrollState),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            BridgeAndWirelessSection(
                                uhidState = uhidState,
                                wirelessState = wirelessState,
                                bridgeAccent = bridgeAccent,
                                overlayPermissionGranted = overlayPermissionGranted,
                                isStartingBridge = isStartingBridge,
                                onToggleOverlay = onToggleOverlay,
                                onRequestOverlayPermission = onRequestOverlayPermission,
                                onStartHardwareBridge = onStartHardwareBridge,
                                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                                onCopyAdbCommand = onCopyAdbCommand,
                                onStartWirelessPairing = onStartWirelessPairing,
                                onStopWirelessPairing = onStopWirelessPairing,
                                onOpenDeveloperOptions = onOpenDeveloperOptions,
                                onSubmitWirelessPairingCode = onSubmitWirelessPairingCode,
                                onConnectWirelessAdb = onConnectWirelessAdb,
                                onNavigateToScripts = onNavigateToScripts
                            )

                            GuiderStageSection(
                                uhidState = uhidState,
                                targetClicks = targetClicks,
                                onIncrementTargetClicks = { targetClicks++ },
                                stageHeight = 144.dp
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(0.55f)
                                .fillMaxHeight()
                                .verticalScroll(rightScrollState),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TrackpadAndMouseBarSection(
                                uhidState = uhidState,
                                trackpadHeight = landscapeTrackpadHeight,
                                compact = true
                            )
                        }
                    }
                } else {
                    val scrollState = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Column(
                            modifier = Modifier.widthIn(max = 720.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BridgeAndWirelessSection(
                                uhidState = uhidState,
                                wirelessState = wirelessState,
                                bridgeAccent = bridgeAccent,
                                overlayPermissionGranted = overlayPermissionGranted,
                                isStartingBridge = isStartingBridge,
                                onToggleOverlay = onToggleOverlay,
                                onRequestOverlayPermission = onRequestOverlayPermission,
                                onStartHardwareBridge = onStartHardwareBridge,
                                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                                onCopyAdbCommand = onCopyAdbCommand,
                                onStartWirelessPairing = onStartWirelessPairing,
                                onStopWirelessPairing = onStopWirelessPairing,
                                onOpenDeveloperOptions = onOpenDeveloperOptions,
                                onSubmitWirelessPairingCode = onSubmitWirelessPairingCode,
                                onConnectWirelessAdb = onConnectWirelessAdb,
                                onNavigateToScripts = onNavigateToScripts
                            )

                            GuiderStageSection(
                                uhidState = uhidState,
                                targetClicks = targetClicks,
                                onIncrementTargetClicks = { targetClicks++ },
                                stageHeight = 176.dp
                            )

                            TrackpadAndMouseBarSection(
                                uhidState = uhidState,
                                trackpadHeight = uhidState.sizePreset.inAppTrackpadHeightDp.dp,
                                compact = false
                            )
                        }
                    }
                }
            }

            // Bottom-docked Mobile Gboard-style keyboard spanning the full bottom edge
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.BottomCenter
            ) {
                VirtualKeyboardDeck(
                    visible = uhidState.virtualKeyboardOpen,
                    activeModifiersMask = uhidState.activeModifiersMask,
                    activeHeldKeys = uhidState.activeHeldKeys,
                    lastHoldDurationMs = uhidState.lastHoldDurationMs,
                    compact = isLandscape,
                    dockedBottom = true,
                    sizePreset = uhidState.sizePreset,
                    nativeConfig = uhidState.nativeConfig,
                    showQuickTextInput = true,
                    onDismissKeyboard = { UhidBusEngine.setVirtualKeyboardOpen(false) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = (920f * uhidState.sizePreset.uiScale).coerceIn(780f, 1120f).dp)
                )
            }
        }
    }
}

@Composable
private fun BridgeAndWirelessSection(
    uhidState: UhidBusState,
    wirelessState: WirelessDebuggingState,
    bridgeAccent: Color,
    overlayPermissionGranted: Boolean,
    isStartingBridge: Boolean,
    onToggleOverlay: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onStartHardwareBridge: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onCopyAdbCommand: () -> Unit,
    onStartWirelessPairing: () -> Unit,
    onStopWirelessPairing: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onSubmitWirelessPairingCode: (String, Int?) -> Unit,
    onConnectWirelessAdb: (Int?) -> Unit,
    onNavigateToScripts: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ObsidianOutline, RoundedCornerShape(18.dp)),
        color = ObsidianSurface,
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(bridgeAccent.copy(alpha = 0.14f))
                            .border(1.dp, bridgeAccent.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Memory,
                            contentDescription = null,
                            tint = bridgeAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "UHID Virtual Mouse & Keyboard",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(bridgeAccent)
                            )
                            Text(
                                text = buildString {
                                    append(uhidState.bridgeMode.label)
                                    if (uhidState.kernelInputDeviceId > 0) {
                                        append(" · InputDev #${uhidState.kernelInputDeviceId}")
                                    }
                                    append(" · ${uhidState.packetsSent} pkts")
                                },
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = bridgeAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onNavigateToScripts() }
                        .border(1.dp, ObsidianOutline, RoundedCornerShape(10.dp)),
                    color = ObsidianSurfaceElevated
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = "Open rish and shizuku.sh console",
                            tint = EmeraldSignal,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "rish",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            Text(
                text = uhidState.bridgeMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            // Primary Zero-Wireless-Debugging Action Row: On-Device Input + Launch Floating Pad
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier
                        .weight(1.15f)
                        .height(48.dp)
                        .testTag("enable_a11y_bridge_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (uhidState.accessibilityBridgeActive) EmeraldSignal else CyanElectric,
                        contentColor = ObsidianBg
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Rounded.AccessibilityNew, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (uhidState.accessibilityBridgeActive) "On-Device: ON" else "Enable Input",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Button(
                    onClick = {
                        if (overlayPermissionGranted) {
                            onToggleOverlay()
                        } else {
                            onRequestOverlayPermission()
                        }
                    },
                    modifier = Modifier
                        .weight(1.25f)
                        .height(48.dp)
                        .testTag("floating_overlay_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (uhidState.overlayRunning) EmeraldSignal else ObsidianSurfaceHigh,
                        contentColor = if (uhidState.overlayRunning) ObsidianBg else CyanElectric
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(
                        imageVector = if (uhidState.overlayRunning) Icons.Rounded.LayersClear else Icons.Rounded.Layers,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            !overlayPermissionGranted -> "Grant Float"
                            uhidState.overlayRunning -> "Stop Float"
                            else -> "Float Pad"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            // Secondary Row: Auto Signal Sim + Optional Root/Shizuku Kernel UHID Daemon
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { UhidBusEngine.toggleSignalGenerator() },
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .testTag("signal_sim_toggle_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (uhidState.signalGeneratorRunning) AmberPulse.copy(alpha = 0.22f) else ObsidianSurfaceElevated,
                        contentColor = if (uhidState.signalGeneratorRunning) AmberPulse else TextSecondary
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesomeMotion, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (uhidState.signalGeneratorRunning) "Sim: ON" else "Auto Sim",
                        maxLines = 1,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                FilledTonalButton(
                    onClick = onStartHardwareBridge,
                    enabled = !isStartingBridge,
                    modifier = Modifier
                        .weight(1.1f)
                        .height(40.dp)
                        .testTag("connect_uhid_daemon_button"),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = ObsidianSurfaceElevated,
                        contentColor = TextSecondary
                    )
                ) {
                    Icon(Icons.Rounded.Power, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (isStartingBridge) "Probing..." else "Kernel Daemon",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }

                FilledTonalButton(
                    onClick = onCopyAdbCommand,
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("copy_adb_daemon_cmd_button"),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = ObsidianSurfaceElevated,
                        contentColor = TextMuted
                    )
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "ADB",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }
            }
        }
    }

    if (wirelessState.supported) {
        WirelessDebuggingCard(
            wirelessState = wirelessState,
            onStartPairing = onStartWirelessPairing,
            onStopPairing = onStopWirelessPairing,
            onOpenDeveloperOptions = onOpenDeveloperOptions,
            onSubmitPairingCode = onSubmitWirelessPairingCode,
            onConnectWirelessAdb = onConnectWirelessAdb
        )
    }
}

@Composable
private fun GuiderStageSection(
    uhidState: UhidBusState,
    targetClicks: Int,
    onIncrementTargetClicks: () -> Unit,
    stageHeight: Dp
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ObsidianOutline, RoundedCornerShape(18.dp)),
        color = ObsidianSurface,
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "VIRTUAL GUIDER STAGE",
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "POS ${(uhidState.cursorNormX * 100).toInt()}%, ${(uhidState.cursorNormY * 100).toInt()}% · WHL ${uhidState.scrollAccumulator.toInt()}",
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanElectric
                    )
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { UhidBusEngine.centerCursor() }
                            .testTag("center_cursor_button"),
                        color = ObsidianSurfaceHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CenterFocusStrong,
                                contentDescription = "Center virtual cursor",
                                tint = TextPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Center",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(stageHeight)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(ObsidianBg, ObsidianSurfaceElevated)
                        )
                    )
                    .border(1.dp, ObsidianOutline.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                    .testTag("virtual_guider_stage")
            ) {
                val density = LocalDensity.current
                val stageWidthPx = with(density) { maxWidth.toPx() }
                val stageHeightPx = with(density) { maxHeight.toPx() }

                LaunchedEffect(stageWidthPx, stageHeightPx, uhidState.overlayRunning) {
                    if (!uhidState.overlayRunning) {
                        UhidBusEngine.updateGuiderBounds(stageWidthPx, stageHeightPx)
                    }
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val grid = 28.dp.toPx()
                    var gx = grid
                    while (gx < size.width) {
                        drawLine(
                            color = ObsidianOutline.copy(alpha = 0.25f),
                            start = Offset(gx, 0f),
                            end = Offset(gx, size.height),
                            strokeWidth = 1f
                        )
                        gx += grid
                    }
                    var gy = grid
                    while (gy < size.height) {
                        drawLine(
                            color = ObsidianOutline.copy(alpha = 0.25f),
                            start = Offset(0f, gy),
                            end = Offset(size.width, gy),
                            strokeWidth = 1f
                        )
                        gy += grid
                    }
                }

                val inHitZone = uhidState.cursorNormX in 0.62f..0.92f &&
                    uhidState.cursorNormY in 0.14f..0.52f
                LaunchedEffect(uhidState.lastClickPulseId) {
                    if (uhidState.lastClickPulseId > 0L && inHitZone) {
                        onIncrementTargetClicks()
                    }
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(14.dp)
                        .width(116.dp)
                        .border(
                            width = 1.dp,
                            color = if (inHitZone) EmeraldSignal else ObsidianOutline,
                            shape = RoundedCornerShape(10.dp)
                        ),
                    color = if (inHitZone) EmeraldSignal.copy(alpha = 0.16f) else ObsidianSurface.copy(alpha = 0.86f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Text(
                            text = if (inHitZone) "TARGET LOCKED" else "GUIDE TARGET",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (inHitZone) EmeraldSignal else TextMuted
                        )
                        Text(
                            text = "Clicks: $targetClicks",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .fillMaxWidth(0.76f)
                        .border(1.dp, ObsidianOutline.copy(alpha = 0.8f), RoundedCornerShape(9.dp)),
                    color = ObsidianBg.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = when {
                                uhidState.activeHeldKeys.isNotEmpty() ->
                                    "HOLDING: ${uhidState.lastKeyLabel}"
                                uhidState.typedBuffer.isEmpty() ->
                                    "HID KBD > tap Keys below to type"
                                uhidState.lastHoldDurationMs > 0L ->
                                    "HID KBD (${uhidState.lastHoldDurationMs}ms) > ${uhidState.typedBuffer}"
                                else ->
                                    "HID KBD > ${uhidState.typedBuffer}"
                            },
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (uhidState.typedBuffer.isEmpty() && uhidState.activeHeldKeys.isEmpty()) TextMuted else EmeraldSignal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (uhidState.typedBuffer.isNotEmpty()) {
                            Text(
                                text = "CLR",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                color = AmberPulse,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .clickable { UhidBusEngine.clearTypedBuffer() }
                            )
                        }
                    }
                }

                VirtualMouseCursor(
                    xPx = uhidState.cursorNormX * (stageWidthPx - 24f),
                    yPx = uhidState.cursorNormY * (stageHeightPx - 24f),
                    activeButtonsMask = uhidState.activeButtonsMask,
                    clickPulseId = uhidState.lastClickPulseId,
                    clickLabel = uhidState.lastClickLabel,
                    showCoordPill = true
                )
            }
        }
    }
}

@Composable
private fun TrackpadAndMouseBarSection(
    uhidState: UhidBusState,
    trackpadHeight: Dp,
    compact: Boolean
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ObsidianOutline, RoundedCornerShape(18.dp)),
        color = ObsidianSurface,
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            VirtualTrackpadSurface(
                lastDx = uhidState.lastMouseDx,
                lastDy = uhidState.lastMouseDy,
                lastReportHex = uhidState.lastReportHex,
                compact = compact,
                heightDp = trackpadHeight,
                sizePreset = uhidState.sizePreset,
                nativeConfig = uhidState.nativeConfig,
                longPressToHoldEnabled = uhidState.trackpadLongPressEnabled,
                twoClickSwipeEnabled = uhidState.twoClickSwipeEnabled,
                testTagName = "in_app_trackpad_surface"
            )

            MouseButtonAndKeyboardBar(
                activeButtonsMask = uhidState.activeButtonsMask,
                keyboardOpen = uhidState.virtualKeyboardOpen,
                onToggleKeyboard = { UhidBusEngine.toggleVirtualKeyboard() },
                compact = compact,
                sizePreset = uhidState.sizePreset
            )
        }
    }
}
