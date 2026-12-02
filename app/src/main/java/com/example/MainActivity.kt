package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.shizuku.BuiltInScript
import com.example.ui.AppTab
import com.example.ui.MainViewModel
import com.example.ui.screens.ShizukuRishScreen
import com.example.ui.screens.TrackpadWorkspaceScreen
import com.example.ui.screens.UhidTelemetryScreen
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.RishPadTheme
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RishPadTheme {
                RishPadApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RishPadApp(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val workspaceState by viewModel.workspaceState.collectAsStateWithLifecycle()
    val wirelessState by viewModel.wirelessState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var pendingExportScript by remember { mutableStateOf<BuiltInScript?>(null) }

    val openDeveloperOptions: () -> Unit = {
        val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        val openedDev = runCatching { context.startActivity(devIntent) }.isSuccess
        if (!openedDev) {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            viewModel.showBanner("Enable Developer options (tap Build number 7x) -> Wireless debugging")
        }
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissionsAndBridges()
        if (Settings.canDrawOverlays(context)) {
            viewModel.toggleFloatingOverlay()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.toggleFloatingOverlay()
    }

    val wirelessNotificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.startWirelessPairing()
        if (!granted) {
            viewModel.showBanner("Notification permission denied — enter 6-digit pairing code directly in RishPad")
        }
        openDeveloperOptions()
    }

    val exportDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/x-shellscript")
    ) { uri: Uri? ->
        val script = pendingExportScript
        if (uri != null && script != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.getScriptBytes(script))
                }
            }.onSuccess {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Exported ${script.displayName}")
                }
            }.onFailure { err ->
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Export failed: ${err.message}")
                }
            }
        }
        pendingExportScript = null
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionsAndBridges()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.statusBannerMessage) {
        val msg = uiState.statusBannerMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.showBanner(null)
        }
    }

    if (uiState.activeTab != AppTab.TRACKPAD) {
        BackHandler {
            viewModel.selectTab(AppTab.TRACKPAD)
        }
    }

    val launchOverlayFlow: () -> Unit = {
        if (!Settings.canDrawOverlays(context)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            overlayPermissionLauncher.launch(intent)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !workspaceState.overlayRunning
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.toggleFloatingOverlay()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = when (uiState.activeTab) {
                                AppTab.TRACKPAD -> "RishPad · Trackpad & Guider"
                                AppTab.UHID_BUS -> "RishPad · UHID Signal Bus"
                                AppTab.SHIZUKU_SCRIPTS -> "RishPad · rish & shizuku.sh"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = ObsidianBg,
                        titleContentColor = TextPrimary
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        tonalElevation = 0.dp
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = uiState.activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ObsidianBg,
                                    selectedTextColor = CyanElectric,
                                    indicatorColor = CyanElectric,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = ObsidianSurface) {
                        AppTab.entries.forEach { tab ->
                            val selected = uiState.activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                modifier = Modifier.testTag("rail_${tab.name.lowercase()}"),
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ObsidianBg,
                                    selectedTextColor = CyanElectric,
                                    indicatorColor = CyanElectric,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (uiState.activeTab) {
                        AppTab.TRACKPAD -> TrackpadWorkspaceScreen(
                            workspaceState = workspaceState,
                            wirelessState = wirelessState,
                            overlayPermissionGranted = uiState.overlayPermissionGranted,
                            isStartingBridge = uiState.isStartingBridge,
                            onToggleOverlay = launchOverlayFlow,
                            onRequestOverlayPermission = launchOverlayFlow,
                            onStartHardwareBridge = viewModel::tryStartRealHardwareBridge,
                            onOpenAccessibilitySettings = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                }
                            },
                            onCopyAdbCommand = {
                                val cmd = viewModel.getAdbStartCommand()
                                clipboard.setText(AnnotatedString(cmd))
                                viewModel.showBanner("Copied ADB UHID daemon command")
                            },
                            onStartWirelessPairing = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    wirelessNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    viewModel.startWirelessPairing()
                                    openDeveloperOptions()
                                }
                            },
                            onStopWirelessPairing = viewModel::stopWirelessPairing,
                            onOpenDeveloperOptions = openDeveloperOptions,
                            onSubmitWirelessPairingCode = viewModel::submitWirelessPairingCode,
                            onConnectWirelessAdb = viewModel::connectWirelessAdb,
                            onNavigateToScripts = { viewModel.selectTab(AppTab.SHIZUKU_SCRIPTS) }
                        )

                        AppTab.UHID_BUS -> {
                            val hudState by viewModel.hudState.collectAsStateWithLifecycle()
                            val telemetryLog by viewModel.telemetryLog.collectAsStateWithLifecycle()
                            UhidTelemetryScreen(
                                workspaceState = workspaceState,
                                hudState = hudState,
                                telemetryLog = telemetryLog,
                                onSensitivityChange = viewModel::updateSensitivity,
                                onAccelerationChange = viewModel::updateAcceleration,
                                onNaturalScrollChange = viewModel::updateNaturalScroll,
                                onBusTypeChange = viewModel::updateBusType,
                                onSizePresetChange = viewModel::updateSizePreset,
                                onSyncNativeApiChange = viewModel::updateSyncNativeApiConfig,
                                onSyncNativeApiNow = viewModel::syncNowToNativeAndroidConfig,
                                onTrackpadLongPressChange = viewModel::updateTrackpadLongPress,
                                onTwoClickSwipeChange = viewModel::updateTwoClickSwipe,
                                onMultiTouchModeChange = viewModel::updateMultiTouchMode
                            )
                        }

                        AppTab.SHIZUKU_SCRIPTS -> ShizukuRishScreen(
                            selectedScript = uiState.selectedScript,
                            shellStatus = uiState.shellStatus,
                            commandInput = uiState.shellCommandInput,
                            shellHistory = uiState.shellHistory,
                            isRunning = uiState.isRunningShell,
                            onSelectScript = viewModel::selectScript,
                            onCommandInputChange = viewModel::updateShellCommandInput,
                            onRunCommand = { cmd -> viewModel.runShellCommand(cmd) },
                            onRefreshEnvironment = viewModel::provisionScriptsAndInspect,
                            onClearHistory = viewModel::clearShellHistory,
                            onExportScript = { script ->
                                pendingExportScript = script
                                exportDocumentLauncher.launch(script.assetName)
                            },
                            onShowMessage = { viewModel.showBanner(it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun tabLabel(tab: AppTab): String = when (tab) {
    AppTab.TRACKPAD -> stringResource(R.string.nav_trackpad)
    AppTab.UHID_BUS -> stringResource(R.string.nav_uhid)
    AppTab.SHIZUKU_SCRIPTS -> stringResource(R.string.nav_scripts)
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.TRACKPAD -> if (selected) Icons.Rounded.Mouse else Icons.Outlined.Mouse
    AppTab.UHID_BUS -> if (selected) Icons.Rounded.Memory else Icons.Outlined.Memory
    AppTab.SHIZUKU_SCRIPTS -> if (selected) Icons.Rounded.Terminal else Icons.Outlined.Terminal
}
