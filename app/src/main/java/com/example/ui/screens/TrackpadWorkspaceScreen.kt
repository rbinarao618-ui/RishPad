package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.ui.draw.drawWithCache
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.adb.WirelessDebuggingState
import com.example.uhid.DaemonBridgeMode
import com.example.uhid.UhidBusEngine
import com.example.uhid.WorkspaceUiState
import com.example.ui.components.GuiderCursorOverlay
import com.example.ui.components.IsolatedVirtualKeyboardDeck
import com.example.ui.components.MouseButtonAndKeyboardBar
import com.example.ui.components.MouseHoldKey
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
    workspaceState: WorkspaceUiState,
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

    val bridgeAccent = when (workspaceState.bridgeMode) {
        DaemonBridgeMode.KERN_UHID, DaemonBridgeMode.SHIZUKU_INJECT -> EmeraldSignal
        DaemonBridgeMode.A11Y_BRIDGE -> CyanElectric
        DaemonBridgeMode.SIM_LOOPBACK -> AmberPulse
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight && maxWidth >= 560.dp

        if (workspaceState.screenTrackpadMode) {
            BackHandler {
                UhidBusEngine.setScreenTrackpadMode(false)
            }
            FullScreenInAppTrackpadStage(
                workspaceState = workspaceState,
                isLandscape = isLandscape,
                modifier = Modifier.fillMaxSize()
            )
            return@BoxWithConstraints
        }

        Column(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (isLandscape) {
                    val leftScrollState = rememberScrollState()
                    val rightScrollState = rememberScrollState()
                    val landscapeTrackpadHeight = (maxHeight * 0.48f * workspaceState.sizePreset.uiScale).coerceIn(115.dp, 250.dp)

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
                                workspaceState = workspaceState,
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
                                overlayRunning = workspaceState.overlayRunning,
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
                                workspaceState = workspaceState,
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
                                workspaceState = workspaceState,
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
                                overlayRunning = workspaceState.overlayRunning,
                                targetClicks = targetClicks,
                                onIncrementTargetClicks = { targetClicks++ },
                                stageHeight = 176.dp
                            )

                            TrackpadAndMouseBarSection(
                                workspaceState = workspaceState,
                                trackpadHeight = workspaceState.sizePreset.inAppTrackpadHeightDp.dp,
                                compact = false
                            )
                        }
                    }
                }
            }

            // Bottom-docked Mobile Gboard-style keyboard (100% independent of trackpad hiding)
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.BottomCenter
            ) {
                IsolatedVirtualKeyboardDeck(
                    compact = isLandscape,
                    dockedBottom = true,
                    showQuickTextInput = true,
                    onDismissKeyboard = { UhidBusEngine.setVirtualKeyboardOpen(false) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = (920f * workspaceState.sizePreset.uiScale).coerceIn(780f, 1120f).dp)
                )
            }
        }
    }
}

@Composable
private fun FullScreenInAppTrackpadStage(
    workspaceState: WorkspaceUiState,
    isLandscape: Boolean,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.background(ObsidianBg)) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("full_screen_trackpad_stage")
        ) {
            val density = LocalDensity.current
            val stageWidthPx = with(density) { maxWidth.toPx() }
            val stageHeightPx = with(density) { maxHeight.toPx() }

            LaunchedEffect(stageWidthPx, stageHeightPx, workspaceState.overlayRunning) {
                if (!workspaceState.overlayRunning) {
                    UhidBusEngine.updateGuiderBounds(stageWidthPx, stageHeightPx)
                }
            }

            // Cached background grid
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val grid = 32.dp.toPx()
                        val lineColor = ObsidianOutline.copy(alpha = 0.2f)
                        onDrawBehind {
                            var gx = grid
                            while (gx < size.width) {
                                drawLine(lineColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                                gx += grid
                            }
                            var gy = grid
                            while (gy < size.height) {
                                drawLine(lineColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                                gy += grid
                            }
                        }
                    }
            )

            // Virtual cursor rendered via graphicsLayer (zero layout pass lag)
            GuiderCursorOverlay(
                stageWidthPx = stageWidthPx,
                stageHeightPx = stageHeightPx,
                showCoordPill = true
            )

            // Full-screen interactive trackpad layer
            VirtualTrackpadSurface(
                compact = false,
                fillMaxHeightMode = true,
                transparentScreenMode = true,
                sizePreset = workspaceState.sizePreset,
                nativeConfig = workspaceState.nativeConfig,
                longPressToHoldEnabled = workspaceState.trackpadLongPressEnabled,
                twoClickSwipeEnabled = workspaceState.twoClickSwipeEnabled,
                multiTouchModeEnabled = workspaceState.multiTouchModeEnabled,
                modifier = Modifier.fillMaxSize(),
                testTagName = "in_app_full_screen_trackpad"
            )

            // Compact top bar on top so Exit / LMB / MMB / RMB / Keys stay clickable
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .border(1.dp, EmeraldSignal.copy(alpha = 0.65f), RoundedCornerShape(14.dp)),
                color = ObsidianSurface.copy(alpha = 0.9f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MouseHoldKey(
                        label = "LMB",
                        active = (workspaceState.activeButtonsMask and com.example.uhid.UhidProtocol.MOUSE_BTN_LEFT) != 0,
                        buttonHeight = 36.dp,
                        modifier = Modifier.weight(1f),
                        onPressChange = { UhidBusEngine.setMouseButton(com.example.uhid.UhidProtocol.MOUSE_BTN_LEFT, it) }
                    )
                    MouseHoldKey(
                        label = "MMB",
                        active = (workspaceState.activeButtonsMask and com.example.uhid.UhidProtocol.MOUSE_BTN_MIDDLE) != 0,
                        buttonHeight = 36.dp,
                        modifier = Modifier.weight(0.75f),
                        onPressChange = { UhidBusEngine.setMouseButton(com.example.uhid.UhidProtocol.MOUSE_BTN_MIDDLE, it) }
                    )
                    MouseHoldKey(
                        label = "RMB",
                        active = (workspaceState.activeButtonsMask and com.example.uhid.UhidProtocol.MOUSE_BTN_RIGHT) != 0,
                        buttonHeight = 36.dp,
                        modifier = Modifier.weight(1f),
                        onPressChange = { UhidBusEngine.setMouseButton(com.example.uhid.UhidProtocol.MOUSE_BTN_RIGHT, it) }
                    )
                    Surface(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { UhidBusEngine.centerCursor() }
                            .border(1.dp, ObsidianOutline, RoundedCornerShape(10.dp)),
                        color = ObsidianSurfaceElevated
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CenterFocusStrong,
                                contentDescription = "Center cursor",
                                tint = TextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { UhidBusEngine.toggleMultiTouchMode() }
                            .border(
                                1.dp,
                                if (workspaceState.multiTouchModeEnabled) Color(0xFFA78BFA) else ObsidianOutline,
                                RoundedCornerShape(10.dp)
                            )
                            .testTag("screen_pad_multitouch_button"),
                        color = if (workspaceState.multiTouchModeEnabled) Color(0xFFA78BFA).copy(alpha = 0.24f) else ObsidianSurfaceHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = "Toggle 10-finger multi-touch mode",
                                tint = if (workspaceState.multiTouchModeEnabled) Color(0xFFA78BFA) else TextPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "10F",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (workspaceState.multiTouchModeEnabled) Color(0xFFA78BFA) else TextPrimary
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { UhidBusEngine.toggleVirtualKeyboard() }
                            .border(
                                1.dp,
                                if (workspaceState.virtualKeyboardOpen) CyanElectric else ObsidianOutline,
                                RoundedCornerShape(10.dp)
                            )
                            .testTag("screen_pad_keyboard_button"),
                        color = if (workspaceState.virtualKeyboardOpen) CyanElectric else ObsidianSurfaceHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Keyboard,
                                contentDescription = "Toggle keyboard",
                                tint = if (workspaceState.virtualKeyboardOpen) ObsidianBg else CyanElectric,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "KBD",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (workspaceState.virtualKeyboardOpen) ObsidianBg else CyanElectric
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { UhidBusEngine.setScreenTrackpadMode(false) }
                            .border(1.dp, AmberPulse.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                            .testTag("exit_screen_pad_button"),
                        color = AmberPulse.copy(alpha = 0.2f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FullscreenExit,
                                contentDescription = "Exit screen trackpad",
                                tint = AmberPulse,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Exit",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = AmberPulse
                            )
                        }
                    }
                }
            }
        }

        // Bottom-docked Mobile Gboard-style keyboard works cleanly alongside full-screen trackpad
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.BottomCenter
        ) {
            IsolatedVirtualKeyboardDeck(
                compact = isLandscape,
                dockedBottom = true,
                showQuickTextInput = true,
                onDismissKeyboard = { UhidBusEngine.setVirtualKeyboardOpen(false) },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = (920f * workspaceState.sizePreset.uiScale).coerceIn(780f, 1120f).dp)
            )
        }
    }
}

@Composable
private fun BridgeAndWirelessSection(
    workspaceState: WorkspaceUiState,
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
                            BridgePacketStatusText(
                                bridgeLabel = workspaceState.bridgeMode.label,
                                kernelInputDeviceId = workspaceState.kernelInputDeviceId,
                                bridgeAccent = bridgeAccent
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
                text = workspaceState.bridgeMode.description,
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
                        containerColor = if (workspaceState.accessibilityBridgeActive) EmeraldSignal else CyanElectric,
                        contentColor = ObsidianBg
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Rounded.AccessibilityNew, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (workspaceState.accessibilityBridgeActive) "On-Device: ON" else "Enable Input",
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
                        containerColor = if (workspaceState.overlayRunning) EmeraldSignal else ObsidianSurfaceHigh,
                        contentColor = if (workspaceState.overlayRunning) ObsidianBg else CyanElectric
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(
                        imageVector = if (workspaceState.overlayRunning) Icons.Rounded.LayersClear else Icons.Rounded.Layers,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            !overlayPermissionGranted -> "Grant Float"
                            workspaceState.overlayRunning -> "Stop Float"
                            else -> "Float Pad"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            // Secondary Row: Screen Pad Mode + Auto Sim + Kernel Daemon + ADB
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        if (!workspaceState.screenTrackpadMode && !workspaceState.overlayRunning && overlayPermissionGranted) {
                            onToggleOverlay()
                        }
                        UhidBusEngine.toggleScreenTrackpadMode()
                    },
                    modifier = Modifier
                        .weight(1.1f)
                        .height(40.dp)
                        .testTag("screen_pad_toggle_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (workspaceState.screenTrackpadMode) EmeraldSignal.copy(alpha = 0.24f) else ObsidianSurfaceElevated,
                        contentColor = if (workspaceState.screenTrackpadMode) EmeraldSignal else CyanElectric
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Rounded.Fullscreen, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Screen Pad",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                FilledTonalButton(
                    onClick = { UhidBusEngine.toggleSignalGenerator() },
                    modifier = Modifier
                        .weight(0.95f)
                        .height(40.dp)
                        .testTag("signal_sim_toggle_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (workspaceState.signalGeneratorRunning) AmberPulse.copy(alpha = 0.22f) else ObsidianSurfaceElevated,
                        contentColor = if (workspaceState.signalGeneratorRunning) AmberPulse else TextSecondary
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesomeMotion, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (workspaceState.signalGeneratorRunning) "Sim: ON" else "Auto Sim",
                        maxLines = 1,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                FilledTonalButton(
                    onClick = onStartHardwareBridge,
                    enabled = !isStartingBridge,
                    modifier = Modifier
                        .weight(1.05f)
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
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isStartingBridge) "Probing..." else "Daemon",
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
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = ObsidianSurfaceElevated,
                        contentColor = TextMuted
                    )
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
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
private fun BridgePacketStatusText(
    bridgeLabel: String,
    kernelInputDeviceId: Int,
    bridgeAccent: Color
) {
    val hudState by UhidBusEngine.hudState.collectAsStateWithLifecycle()
    Text(
        text = buildString {
            append(bridgeLabel)
            if (kernelInputDeviceId > 0) {
                append(" · InputDev #$kernelInputDeviceId")
            }
            append(" · ${hudState.packetsSent} pkts")
        },
        fontFamily = JetBrainsMonoFamily,
        style = MaterialTheme.typography.labelSmall,
        color = bridgeAccent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun GuiderStageSection(
    overlayRunning: Boolean,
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
                    GuiderPosReadout()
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

                LaunchedEffect(stageWidthPx, stageHeightPx, overlayRunning) {
                    if (!overlayRunning) {
                        UhidBusEngine.updateGuiderBounds(stageWidthPx, stageHeightPx)
                    }
                }

                // Cached background grid lines (only re-computed on stage resize)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val grid = 28.dp.toPx()
                            val lineColor = ObsidianOutline.copy(alpha = 0.25f)
                            onDrawBehind {
                                var gx = grid
                                while (gx < size.width) {
                                    drawLine(lineColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                                    gx += grid
                                }
                                var gy = grid
                                while (gy < size.height) {
                                    drawLine(lineColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                                    gy += grid
                                }
                            }
                        }
                )

                GuiderTargetCard(
                    targetClicks = targetClicks,
                    onIncrementTargetClicks = onIncrementTargetClicks,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(14.dp)
                )

                GuiderTypedBufferBar(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                )

                GuiderCursorOverlay(
                    stageWidthPx = stageWidthPx,
                    stageHeightPx = stageHeightPx,
                    showCoordPill = true
                )
            }
        }
    }
}

@Composable
private fun GuiderPosReadout() {
    val hudState by UhidBusEngine.hudState.collectAsStateWithLifecycle()
    Text(
        text = "POS ${(hudState.cursorNormX * 100).toInt()}%, ${(hudState.cursorNormY * 100).toInt()}% · WHL ${hudState.scrollAccumulator.toInt()}",
        fontFamily = JetBrainsMonoFamily,
        style = MaterialTheme.typography.labelSmall,
        color = CyanElectric
    )
}

@Composable
private fun GuiderTargetCard(
    targetClicks: Int,
    onIncrementTargetClicks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cursor by UhidBusEngine.cursorState.collectAsStateWithLifecycle()
    val inHitZone = cursor.cursorNormX in 0.62f..0.92f &&
        cursor.cursorNormY in 0.14f..0.52f
    LaunchedEffect(cursor.lastClickPulseId) {
        if (cursor.lastClickPulseId > 0L && inHitZone) {
            onIncrementTargetClicks()
        }
    }

    Surface(
        modifier = modifier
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
}

@Composable
private fun GuiderTypedBufferBar(modifier: Modifier = Modifier) {
    val kbdState by UhidBusEngine.keyboardState.collectAsStateWithLifecycle()
    Surface(
        modifier = modifier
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
                    kbdState.activeHeldKeys.isNotEmpty() ->
                        "HOLDING: ${kbdState.lastKeyLabel}"
                    kbdState.typedBuffer.isEmpty() ->
                        "HID KBD > tap Keys below to type"
                    kbdState.lastHoldDurationMs > 0L ->
                        "HID KBD (${kbdState.lastHoldDurationMs}ms) > ${kbdState.typedBuffer}"
                    else ->
                        "HID KBD > ${kbdState.typedBuffer}"
                },
                fontFamily = JetBrainsMonoFamily,
                style = MaterialTheme.typography.labelSmall,
                color = if (kbdState.typedBuffer.isEmpty() && kbdState.activeHeldKeys.isEmpty()) TextMuted else EmeraldSignal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (kbdState.typedBuffer.isNotEmpty()) {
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
}

@Composable
private fun TrackpadAndMouseBarSection(
    workspaceState: WorkspaceUiState,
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
            // Independent Trackpad Hiding & Screen Pad Bar (separated cleanly from keyboard visibility)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (workspaceState.trackpadHidden) "TRACKPAD HIDDEN (KBD INDEPENDENT)" else "CAPACITIVE TRACKPAD",
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (workspaceState.trackpadHidden) AmberPulse else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { UhidBusEngine.toggleMultiTouchMode() }
                            .border(
                                1.dp,
                                if (workspaceState.multiTouchModeEnabled) Color(0xFFA78BFA) else ObsidianOutline,
                                RoundedCornerShape(8.dp)
                            )
                            .testTag("card_multitouch_button"),
                        color = if (workspaceState.multiTouchModeEnabled) Color(0xFFA78BFA).copy(alpha = 0.2f) else ObsidianSurfaceElevated
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = "Toggle 10-finger multi-touch mode",
                                tint = if (workspaceState.multiTouchModeEnabled) Color(0xFFA78BFA) else TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "10F Touch",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = if (workspaceState.multiTouchModeEnabled) Color(0xFFA78BFA) else TextSecondary
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { UhidBusEngine.setScreenTrackpadMode(true) }
                            .border(1.dp, CyanElectric.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .testTag("card_screen_pad_button"),
                        color = ObsidianSurfaceElevated
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fullscreen,
                                contentDescription = "Use screen as trackpad",
                                tint = CyanElectric,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Screen Pad",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = CyanElectric
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { UhidBusEngine.toggleTrackpadHidden() }
                            .border(
                                1.dp,
                                if (workspaceState.trackpadHidden) EmeraldSignal else ObsidianOutline,
                                RoundedCornerShape(8.dp)
                            )
                            .testTag("toggle_trackpad_hidden_button"),
                        color = if (workspaceState.trackpadHidden) EmeraldSignal.copy(alpha = 0.16f) else ObsidianSurfaceElevated
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (workspaceState.trackpadHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = if (workspaceState.trackpadHidden) "Show trackpad" else "Hide trackpad",
                                tint = if (workspaceState.trackpadHidden) EmeraldSignal else TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (workspaceState.trackpadHidden) "Show Pad" else "Hide Pad",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = if (workspaceState.trackpadHidden) EmeraldSignal else TextSecondary
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = !workspaceState.trackpadHidden,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                VirtualTrackpadSurface(
                    compact = compact,
                    heightDp = trackpadHeight,
                    sizePreset = workspaceState.sizePreset,
                    nativeConfig = workspaceState.nativeConfig,
                    longPressToHoldEnabled = workspaceState.trackpadLongPressEnabled,
                    twoClickSwipeEnabled = workspaceState.twoClickSwipeEnabled,
                    multiTouchModeEnabled = workspaceState.multiTouchModeEnabled,
                    testTagName = "in_app_trackpad_surface"
                )
            }

            MouseButtonAndKeyboardBar(
                activeButtonsMask = workspaceState.activeButtonsMask,
                keyboardOpen = workspaceState.virtualKeyboardOpen,
                onToggleKeyboard = { UhidBusEngine.toggleVirtualKeyboard() },
                compact = compact,
                sizePreset = workspaceState.sizePreset
            )
        }
    }
}
