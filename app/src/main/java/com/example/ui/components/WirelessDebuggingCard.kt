package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.adb.WirelessDebuggingState
import com.example.adb.WirelessPairingStage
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
fun WirelessDebuggingCard(
    wirelessState: WirelessDebuggingState,
    onStartPairing: () -> Unit,
    onStopPairing: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onSubmitPairingCode: (code: String, portOverride: Int?) -> Unit,
    onConnectWirelessAdb: (portOverride: Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!wirelessState.supported) return

    var showManualEntry by remember { mutableStateOf(false) }
    var pairingCodeInput by remember { mutableStateOf("") }
    var portInput by remember { mutableStateOf("") }

    LaunchedEffect(wirelessState.pairingPort, wirelessState.connectPort, wirelessState.stage) {
        if (wirelessState.stage == WirelessPairingStage.SERVICE_FOUND) {
            showManualEntry = true
            wirelessState.pairingPort?.let { portInput = it.toString() }
        } else if (portInput.isBlank()) {
            val discovered = wirelessState.pairingPort ?: wirelessState.connectPort
            if (discovered != null) portInput = discovered.toString()
        }
    }

    val accent = when (wirelessState.stage) {
        WirelessPairingStage.CONNECTED -> EmeraldSignal
        WirelessPairingStage.SERVICE_FOUND,
        WirelessPairingStage.PAIRING,
        WirelessPairingStage.CONNECTING -> CyanElectric
        WirelessPairingStage.SEARCHING -> AmberPulse
        WirelessPairingStage.ERROR -> CoralError
        WirelessPairingStage.IDLE -> if (wirelessState.wirelessAdbEnabled) EmeraldSignal else TextSecondary
    }

    val isSearchingOrPairing = wirelessState.stage == WirelessPairingStage.SEARCHING ||
        wirelessState.stage == WirelessPairingStage.SERVICE_FOUND ||
        wirelessState.stage == WirelessPairingStage.PAIRING ||
        wirelessState.stage == WirelessPairingStage.CONNECTING

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, ObsidianOutline, RoundedCornerShape(18.dp))
            .testTag("wireless_debugging_card"),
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
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accent.copy(alpha = 0.14f))
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Wifi,
                            contentDescription = "Wireless Debugging status",
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Wireless Debugging (Shizuku Pairing)",
                            style = MaterialTheme.typography.titleSmall,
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
                                    .background(accent)
                            )
                            Text(
                                text = buildString {
                                    append(if (wirelessState.wirelessAdbEnabled) "ADB Wi-Fi: ON" else "ADB Wi-Fi: OFF")
                                    wirelessState.pairingPort?.let { append(" · Pair :$it") }
                                    wirelessState.connectPort?.let { append(" · Port :$it") }
                                },
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { showManualEntry = !showManualEntry }
                        .border(1.dp, ObsidianOutline, RoundedCornerShape(9.dp))
                        .testTag("wireless_manual_toggle"),
                    color = if (showManualEntry) CyanElectric.copy(alpha = 0.16f) else ObsidianSurfaceElevated
                ) {
                    Text(
                        text = if (showManualEntry) "Hide Code" else "Code / Port",
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (showManualEntry) CyanElectric else TextSecondary,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
            }

            Text(
                text = wirelessState.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = if (wirelessState.stage == WirelessPairingStage.ERROR) CoralError else TextSecondary
            )

            // Shizuku-style action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isSearchingOrPairing) {
                    Button(
                        onClick = onOpenDeveloperOptions,
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                            .testTag("wireless_dev_options_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanElectric,
                            contentColor = ObsidianBg
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Rounded.DeveloperMode, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Developer Options",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    FilledTonalButton(
                        onClick = onStopPairing,
                        modifier = Modifier
                            .weight(0.8f)
                            .height(48.dp)
                            .testTag("wireless_stop_pairing_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = ObsidianSurfaceHigh,
                            contentColor = CoralError
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Stop",
                            maxLines = 1,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                } else {
                    Button(
                        onClick = onStartPairing,
                        modifier = Modifier
                            .weight(1.1f)
                            .height(48.dp)
                            .testTag("wireless_pair_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanElectric,
                            contentColor = ObsidianBg
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Rounded.PhonelinkSetup, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Pair Device",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    FilledTonalButton(
                        onClick = { onConnectWirelessAdb(portInput.trim().toIntOrNull()) },
                        modifier = Modifier
                            .weight(0.95f)
                            .height(48.dp)
                            .testTag("wireless_connect_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (wirelessState.connectPort != null) {
                                EmeraldSignal.copy(alpha = 0.22f)
                            } else {
                                ObsidianSurfaceHigh
                            },
                            contentColor = if (wirelessState.connectPort != null) EmeraldSignal else TextPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Connect",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            // Shizuku-style Notification + Manual fallback instructions & fields
            AnimatedVisibility(visible = showManualEntry || isSearchingOrPairing) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianBg.copy(alpha = 0.72f))
                        .border(1.dp, ObsidianOutline.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "1. Tap Pair Device (keeps a live notification bar active)\n" +
                            "2. Open Wireless debugging → Pair device with pairing code\n" +
                            "3. Keep that dialog open: pull down the notification shade to type the 6-digit code (or use split-screen below):",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = pairingCodeInput,
                            onValueChange = { raw ->
                                pairingCodeInput = raw.filter { it.isDigit() }.take(6)
                            },
                            label = { Text("6-digit code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("wireless_code_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyanElectric,
                                unfocusedBorderColor = ObsidianOutline,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                focusedLabelColor = CyanElectric,
                                unfocusedLabelColor = TextMuted
                            )
                        )

                        OutlinedTextField(
                            value = portInput,
                            onValueChange = { raw ->
                                portInput = raw.filter { it.isDigit() }.take(5)
                            },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(0.85f)
                                .testTag("wireless_port_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyanElectric,
                                unfocusedBorderColor = ObsidianOutline,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                focusedLabelColor = CyanElectric,
                                unfocusedLabelColor = TextMuted
                            )
                        )
                    }

                    Button(
                        onClick = {
                            onSubmitPairingCode(pairingCodeInput, portInput.trim().toIntOrNull())
                        },
                        enabled = pairingCodeInput.length == 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("wireless_submit_code_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldSignal,
                            contentColor = ObsidianBg,
                            disabledContainerColor = ObsidianSurfaceHigh,
                            disabledContentColor = TextMuted
                        )
                    ) {
                        Text(
                            text = "Submit Code & Start UHID Daemon",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}
