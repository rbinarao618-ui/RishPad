package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.shizuku.BuiltInScript
import com.example.shizuku.ShellEnvironmentStatus
import com.example.shizuku.ShellExecutionResult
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
fun ShizukuRishScreen(
    selectedScript: BuiltInScript,
    shellStatus: ShellEnvironmentStatus?,
    commandInput: String,
    shellHistory: List<ShellExecutionResult>,
    isRunning: Boolean,
    onSelectScript: (BuiltInScript) -> Unit,
    onCommandInputChange: (String) -> Unit,
    onRunCommand: (String) -> Unit,
    onRefreshEnvironment: () -> Unit,
    onClearHistory: () -> Unit,
    onExportScript: (BuiltInScript) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val currentScriptMeta = shellStatus?.scripts?.firstOrNull { it.script == selectedScript }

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
            // Built-in rish & shizuku.sh Environment Card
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Built-in rish & shizuku.sh",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Bundled POSIX scripts provisioned to app bin/",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                            IconButton(
                                onClick = onRefreshEnvironment,
                                modifier = Modifier.testTag("refresh_shizuku_status_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh Shizuku environment",
                                    tint = CyanElectric
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusBadgeBox(
                                title = "SHIZUKU APP",
                                value = if (shellStatus?.shizukuInstalled == true) "DETECTED" else "LOCAL SANDBOX",
                                active = shellStatus?.shizukuInstalled == true,
                                modifier = Modifier.weight(1f)
                            )
                            StatusBadgeBox(
                                title = "/dev/uhid NODE",
                                value = when {
                                    shellStatus?.devUhidWritable == true -> "READ/WRITE"
                                    shellStatus?.devUhidExists == true -> "RESTRICTED"
                                    else -> "SIMULATED BUS"
                                },
                                active = shellStatus?.devUhidWritable == true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (shellStatus != null) {
                            Text(
                                text = "BIN PATH: ${shellStatus.binDirPath}",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Built-in Script Selector & Source Inspector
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BuiltInScript.entries.forEach { script ->
                                val selected = script == selectedScript
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSelectScript(script) }
                                        .border(
                                            1.dp,
                                            if (selected) CyanElectric else ObsidianOutline,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .testTag("script_tab_${script.assetName}"),
                                    color = if (selected) CyanElectric.copy(alpha = 0.16f) else ObsidianSurfaceElevated
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = if (selected) EmeraldSignal else TextMuted,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = script.displayName,
                                            fontFamily = JetBrainsMonoFamily,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) CyanElectric else TextPrimary
                                        )
                                    }
                                }
                            }
                        }

                        if (currentScriptMeta != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "chmod 0755 · ${currentScriptMeta.sizeBytes}B · sha256:${currentScriptMeta.sha256Short}",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = EmeraldSignal
                                )
                            }

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(170.dp)
                                    .border(1.dp, ObsidianOutline.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
                                color = ObsidianBg,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = currentScriptMeta.content,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        color = TextSecondary
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(currentScriptMeta.content))
                                        onShowMessage("Copied ${currentScriptMeta.script.displayName} to clipboard")
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .testTag("copy_script_button"),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = ObsidianSurfaceHigh,
                                        contentColor = TextPrimary
                                    )
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy", style = MaterialTheme.typography.labelLarge)
                                }

                                FilledTonalButton(
                                    onClick = { onExportScript(selectedScript) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .testTag("export_script_button"),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = ObsidianSurfaceHigh,
                                        contentColor = CyanElectric
                                    )
                                ) {
                                    Icon(Icons.Rounded.Download, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Export", style = MaterialTheme.typography.labelLarge)
                                }

                                Button(
                                    onClick = {
                                        val defaultCmd = if (selectedScript == BuiltInScript.RISH) {
                                            "rish --status"
                                        } else {
                                            "shizuku.sh check"
                                        }
                                        onRunCommand(defaultCmd)
                                    },
                                    modifier = Modifier
                                        .weight(1.1f)
                                        .height(44.dp)
                                        .testTag("run_selected_script_button"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldSignal,
                                        contentColor = ObsidianBg
                                    )
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Run", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }

            // Interactive Shell Runner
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Terminal,
                                    contentDescription = null,
                                    tint = CyanElectric,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Built-in Shell Console",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                            }
                            if (shellHistory.isNotEmpty()) {
                                IconButton(
                                    onClick = onClearHistory,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteSweep,
                                        contentDescription = "Clear shell output",
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // Quick command chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "shizuku.sh start-uhid",
                                "rish start-uhid",
                                "shizuku.sh input-devices",
                                "shizuku.sh check",
                                "shizuku.sh uhid-check",
                                "rish --status",
                                "rish --uhid-probe",
                                "rish uhid-emit 24 -12 1",
                                "shizuku.sh starter"
                            ).forEach { quickCmd ->
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onRunCommand(quickCmd) }
                                        .border(1.dp, ObsidianOutline, RoundedCornerShape(8.dp)),
                                    color = ObsidianSurfaceElevated
                                ) {
                                    Text(
                                        text = quickCmd,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        color = CyanElectric,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ObsidianBg, RoundedCornerShape(12.dp))
                                .border(1.dp, ObsidianOutline, RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$ ",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldSignal
                            )
                            BasicTextField(
                                value = commandInput,
                                onValueChange = onCommandInputChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.labelMedium.copy(color = TextPrimary),
                                cursorBrush = SolidColor(CyanElectric),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("shell_command_input")
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { onRunCommand(commandInput) },
                                enabled = !isRunning,
                                modifier = Modifier
                                    .height(38.dp)
                                    .testTag("execute_shell_button"),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyanElectric,
                                    contentColor = ObsidianBg
                                )
                            ) {
                                Text(
                                    text = if (isRunning) "..." else "Exec",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Shell Output History
            items(shellHistory) { entry ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ObsidianOutline.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
                    color = ObsidianSurface,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$ ${entry.command}",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanElectric,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                color = if (entry.exitCode == 0) EmeraldSignal.copy(alpha = 0.16f) else CoralError.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "exit ${entry.exitCode} · ${entry.durationMs}ms",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = if (entry.exitCode == 0) EmeraldSignal else CoralError,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (entry.stdout.isNotEmpty()) {
                            Text(
                                text = entry.stdout,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = TextPrimary
                            )
                        }
                        if (entry.stderr.isNotEmpty()) {
                            Text(
                                text = entry.stderr,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = CoralError
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadgeBox(
    title: String,
    value: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.border(
            1.dp,
            if (active) EmeraldSignal.copy(alpha = 0.45f) else AmberPulse.copy(alpha = 0.35f),
            RoundedCornerShape(12.dp)
        ),
        color = ObsidianSurfaceElevated,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = title,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 9.sp,
                color = TextMuted
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                fontFamily = JetBrainsMonoFamily,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (active) EmeraldSignal else AmberPulse,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
