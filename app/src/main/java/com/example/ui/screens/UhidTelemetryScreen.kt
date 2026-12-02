package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.uhid.HidKeyCodes
import com.example.uhid.InputSizePreset
import com.example.uhid.TrackpadHudState
import com.example.uhid.UhidBusEngine
import com.example.uhid.UhidBusType
import com.example.uhid.UhidPacketChannel
import com.example.uhid.UhidPacketRecord
import com.example.uhid.UhidProtocol
import com.example.uhid.WorkspaceUiState
import com.example.ui.theme.AmberPulse
import com.example.ui.theme.CoralError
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
fun UhidTelemetryScreen(
    workspaceState: WorkspaceUiState,
    hudState: TrackpadHudState,
    telemetryLog: List<UhidPacketRecord>,
    onSensitivityChange: (Float) -> Unit,
    onAccelerationChange: (Boolean) -> Unit,
    onNaturalScrollChange: (Boolean) -> Unit,
    onBusTypeChange: (UhidBusType) -> Unit,
    onSizePresetChange: (InputSizePreset) -> Unit = {},
    onSyncNativeApiChange: (Boolean) -> Unit = {},
    onSyncNativeApiNow: () -> Unit = {},
    onTrackpadLongPressChange: (Boolean) -> Unit = {},
    onTwoClickSwipeChange: (Boolean) -> Unit = {},
    onMultiTouchModeChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Virtual UHID Device Descriptor Card
            item {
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
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Simulated UHID Device Node",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "${workspaceState.deviceName} · VID:0x18D1 PID:0x4EE7",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (workspaceState.deviceAttached) {
                                        UhidBusEngine.detachVirtualDevice()
                                    } else {
                                        UhidBusEngine.attachVirtualDevice()
                                    }
                                },
                                modifier = Modifier
                                    .height(40.dp)
                                    .testTag("uhid_attach_toggle"),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (workspaceState.deviceAttached) EmeraldSignal.copy(alpha = 0.2f) else CoralError.copy(alpha = 0.2f),
                                    contentColor = if (workspaceState.deviceAttached) EmeraldSignal else CoralError
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (workspaceState.deviceAttached) "Attached" else "Detached",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }

                        // Bus Type Selector
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            UhidBusType.entries.forEach { bus ->
                                val selected = bus == workspaceState.busType
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onBusTypeChange(bus) }
                                        .border(
                                            1.dp,
                                            if (selected) CyanElectric else ObsidianOutline,
                                            RoundedCornerShape(10.dp)
                                        ),
                                    color = if (selected) CyanElectric.copy(alpha = 0.16f) else ObsidianSurfaceElevated
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = bus.name.removePrefix("BUS_"),
                                            fontFamily = JetBrainsMonoFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) CyanElectric else TextSecondary
                                        )
                                    }
                                }
                            }
                        }

                        // Report Descriptor Preview
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, ObsidianOutline.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
                            color = ObsidianBg,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "HID_REPORT_DESCRIPTOR (${UhidProtocol.HID_REPORT_DESCRIPTOR.size} bytes · Mouse ID:1 + KBD ID:2 + Touch 10F ID:3)",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = CyanElectric
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = UhidProtocol.toHex(UhidProtocol.HID_REPORT_DESCRIPTOR, 28),
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                        }
                    }
                }
            }

            // Trackpad Tuning & Synthetic UHID Signal Generators
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ObsidianOutline, RoundedCornerShape(18.dp)),
                    color = ObsidianSurface,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Pointer Gain & Acceleration",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "%.2fx".format(workspaceState.sensitivity),
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanElectric
                            )
                        }

                        Slider(
                            value = workspaceState.sensitivity,
                            onValueChange = onSensitivityChange,
                            valueRange = 0.4f..3.5f,
                            colors = SliderDefaults.colors(
                                thumbColor = CyanElectric,
                                activeTrackColor = CyanElectric,
                                inactiveTrackColor = ObsidianSurfaceHigh
                            ),
                            modifier = Modifier.testTag("sensitivity_slider")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Velocity Acceleration Curve",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                            Switch(
                                checked = workspaceState.accelerationEnabled,
                                onCheckedChange = onAccelerationChange,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = CyanElectric
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Natural 2-Finger Scroll",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                            Switch(
                                checked = workspaceState.naturalScroll,
                                onCheckedChange = onNaturalScrollChange,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = CyanElectric
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Use Actual OS Default Cursor (KERN_UHID)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = workspaceState.preferNativeDefaultCursor,
                                onCheckedChange = { UhidBusEngine.setPreferNativeDefaultCursor(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = EmeraldSignal
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Trackpad Long-Press Hold LMB (Gaming)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                                Text(
                                    text = "Press & hold trackpad for any duration · Keys & LMB/MMB/RMB hold natively",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                            Switch(
                                checked = workspaceState.trackpadLongPressEnabled,
                                onCheckedChange = onTrackpadLongPressChange,
                                modifier = Modifier.testTag("trackpad_longpress_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = EmeraldSignal
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Two-Click (Double-Tap) to Swipe",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                                Text(
                                    text = "Double-tap & slide within native double-tap timeout to swipe/drag with LMB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                            Switch(
                                checked = workspaceState.twoClickSwipeEnabled,
                                onCheckedChange = onTwoClickSwipeChange,
                                modifier = Modifier.testTag("two_click_swipe_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = CyanElectric
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "10-Finger Multi-Touch Mode (Report ID 0x03)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                                Text(
                                    text = "Stream up to 10 simultaneous finger contacts directly as HID Touch / Android MotionEvent pointers",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                            Switch(
                                checked = workspaceState.multiTouchModeEnabled,
                                onCheckedChange = onMultiTouchModeChange,
                                modifier = Modifier.testTag("multitouch_mode_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = ColorTokens.VioletSim
                                )
                            )
                        }

                        HorizontalDivider(color = ObsidianOutline.copy(alpha = 0.6f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "SIZE & DPI SCALING MODE",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanElectric
                            )
                            Text(
                                text = "${workspaceState.sizePreset.uiScale}x UI · ${workspaceState.sizePreset.dpiGainMultiplier}x DPI",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            InputSizePreset.entries.forEach { preset ->
                                val selected = preset == workspaceState.sizePreset
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onSizePresetChange(preset) }
                                        .testTag("size_preset_${preset.name.lowercase()}")
                                        .border(
                                            1.dp,
                                            if (selected) CyanElectric else ObsidianOutline,
                                            RoundedCornerShape(10.dp)
                                        ),
                                    color = if (selected) CyanElectric.copy(alpha = 0.16f) else ObsidianSurfaceElevated
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = preset.label,
                                            fontFamily = JetBrainsMonoFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) CyanElectric else TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Sync Normal Config to Native Android APIs",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                                val nc = workspaceState.nativeConfig
                                Text(
                                    text = "${nc.densityDpi}dpi (${nc.smallestWidthDp}sw) · slop ${nc.touchSlopPx.toInt()}px · hold ${nc.longPressTimeoutMs}ms · 2x ${nc.doubleTapTimeoutMs}ms · ptr ${nc.systemPointerSpeed}",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = TextMuted
                                )
                            }
                            Switch(
                                checked = workspaceState.syncNativeApiConfig,
                                onCheckedChange = onSyncNativeApiChange,
                                modifier = Modifier.testTag("sync_native_api_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = CyanElectric
                                )
                            )
                        }

                        FilledTonalButton(
                            onClick = onSyncNativeApiNow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                                .testTag("reset_native_api_button"),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ObsidianSurfaceHigh,
                                contentColor = CyanElectric
                            )
                        ) {
                            Text(
                                text = "Re-Sync DisplayMetrics & ViewConfiguration Now",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        HorizontalDivider(color = ObsidianOutline.copy(alpha = 0.6f))

                        Text(
                            text = "SYNTHETIC UHID SIGNAL BURSTS",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberPulse
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { UhidBusEngine.emitBurstSweep() },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("emit_sweep_button"),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = ObsidianSurfaceHigh,
                                    contentColor = CyanElectric
                                )
                            ) {
                                Icon(Icons.Rounded.Gesture, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Circle Sweep", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }

                            FilledTonalButton(
                                onClick = { UhidBusEngine.emitScrollBurst() },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("emit_scroll_button"),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = ObsidianSurfaceHigh,
                                    contentColor = EmeraldSignal
                                )
                            ) {
                                Icon(Icons.Rounded.SwapVert, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Scroll Burst", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }

                            FilledTonalButton(
                                onClick = {
                                    UhidBusEngine.sendKeyTap(
                                        HidKeyCodes.KEY_T,
                                        HidKeyCodes.MOD_LEFT_CTRL or HidKeyCodes.MOD_LEFT_ALT,
                                        "CTRL+ALT+T"
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("emit_shortcut_button"),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = ObsidianSurfaceHigh,
                                    contentColor = AmberPulse
                                )
                            ) {
                                Icon(Icons.Rounded.Keyboard, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Ctrl+Alt+T", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // Telemetry Stream Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "LIVE struct uhid_event STREAM",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "${hudState.packetsSent} frames · ${hudState.bytesTransmitted} bytes transmitted",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    IconButton(
                        onClick = { UhidBusEngine.clearTelemetry() },
                        modifier = Modifier.testTag("clear_uhid_log_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear UHID packet log",
                            tint = TextSecondary
                        )
                    }
                }
            }

            if (telemetryLog.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, ObsidianOutline, RoundedCornerShape(14.dp)),
                        color = ObsidianSurface,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = "No UHID packets captured yet. Touch the trackpad or trigger a synthetic signal burst.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(telemetryLog, key = { it.id }) { packet ->
                    UhidPacketRow(packet)
                }
            }
        }
    }
}

@Composable
private fun UhidPacketRow(packet: UhidPacketRecord) {
    val badgeColor = when (packet.channel) {
        UhidPacketChannel.LIFECYCLE -> EmeraldSignal
        UhidPacketChannel.MOUSE -> CyanElectric
        UhidPacketChannel.KEYBOARD -> AmberPulse
        UhidPacketChannel.TOUCH -> ColorTokens.VioletSim
        UhidPacketChannel.SYNTHETIC_SIM -> ColorTokens.VioletSim
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ObsidianOutline.copy(alpha = 0.65f), RoundedCornerShape(12.dp)),
        color = ObsidianSurface,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = badgeColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "${packet.eventType.symbol} · ${packet.channel.name}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "#${packet.id} · ${packet.timestamp}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = TextMuted
                )
            }

            Text(
                text = packet.decodedSummary,
                fontFamily = JetBrainsMonoFamily,
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "HID: ${packet.reportHex}  |  FRAME: ${packet.uhidFrameHex}",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private object ColorTokens {
    val VioletSim = androidx.compose.ui.graphics.Color(0xFFA78BFA)
}
