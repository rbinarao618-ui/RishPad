package com.example.ui

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.adb.WirelessDebuggingManager
import com.example.adb.WirelessDebuggingState
import com.example.data.TrackpadPreferencesRepository
import com.example.data.TrackpadSettings
import com.example.overlay.FloatingTrackpadService
import com.example.shizuku.BuiltInScript
import com.example.shizuku.ShellEnvironmentStatus
import com.example.shizuku.ShellExecutionResult
import com.example.shizuku.ShizukuAssetManager
import com.example.uhid.InputSizePreset
import com.example.uhid.TrackpadHudState
import com.example.uhid.UhidBusEngine
import com.example.uhid.UhidBusState
import com.example.uhid.UhidBusType
import com.example.uhid.UhidDaemonClient
import com.example.uhid.UhidPacketRecord
import com.example.uhid.WorkspaceUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab {
    TRACKPAD,
    UHID_BUS,
    SHIZUKU_SCRIPTS
}

data class MainUiState(
    val activeTab: AppTab = AppTab.TRACKPAD,
    val overlayPermissionGranted: Boolean = false,
    val selectedScript: BuiltInScript = BuiltInScript.RISH,
    val shellStatus: ShellEnvironmentStatus? = null,
    val shellCommandInput: String = "shizuku.sh start-uhid",
    val shellHistory: List<ShellExecutionResult> = emptyList(),
    val isRunningShell: Boolean = false,
    val isStartingBridge: Boolean = false,
    val statusBannerMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = TrackpadPreferencesRepository(application)
    private val shizukuAssets = ShizukuAssetManager(application)

    val uhidState: StateFlow<UhidBusState> = UhidBusEngine.state
    val workspaceState: StateFlow<WorkspaceUiState> = UhidBusEngine.workspaceState
    val hudState: StateFlow<TrackpadHudState> = UhidBusEngine.hudState
    val telemetryLog: StateFlow<List<UhidPacketRecord>> = UhidBusEngine.telemetryLog
    val wirelessState: StateFlow<WirelessDebuggingState> = WirelessDebuggingManager.state

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        UhidBusEngine.syncFromAndroidContext(application, applySensitivityIfSynced = false)
        refreshPermissionsAndBridges()
        loadPreferences()
        provisionScriptsAndInspect()
    }

    private fun loadPreferences() {
        viewModelScope.launch {
            prefsRepo.settingsFlow.collect { settings: TrackpadSettings ->
                UhidBusEngine.setSizePreset(settings.sizePreset)
                UhidBusEngine.setSyncNativeApiConfig(settings.syncNativeApiConfig)
                if (settings.syncNativeApiConfig) {
                    UhidBusEngine.syncFromAndroidContext(getApplication(), applySensitivityIfSynced = true)
                } else {
                    UhidBusEngine.setSensitivity(settings.sensitivity)
                }
                UhidBusEngine.setAccelerationEnabled(settings.accelerationEnabled)
                UhidBusEngine.setNaturalScroll(settings.naturalScroll)
                UhidBusEngine.setBusType(settings.busType)
                UhidBusEngine.setTrackpadLongPressEnabled(settings.trackpadLongPressEnabled)
                UhidBusEngine.setTwoClickSwipeEnabled(settings.twoClickSwipeEnabled)
                UhidBusEngine.setMultiTouchModeEnabled(settings.multiTouchModeEnabled)
            }
        }
    }

    fun refreshPermissionsAndBridges() {
        val ctx = getApplication<Application>()
        UhidBusEngine.syncFromAndroidContext(ctx, applySensitivityIfSynced = true)
        val granted = Settings.canDrawOverlays(ctx)
        _uiState.update { it.copy(overlayPermissionGranted = granted) }
        UhidBusEngine.refreshBridgeStatus()
        WirelessDebuggingManager.refreshSupportAndSystemFlag(ctx)
    }

    fun startWirelessPairing() {
        WirelessDebuggingManager.startPairingSession(getApplication())
    }

    fun stopWirelessPairing() {
        WirelessDebuggingManager.stopPairingSession(getApplication())
    }

    fun submitWirelessPairingCode(code: String, overridePort: Int? = null) {
        WirelessDebuggingManager.submitPairingCode(getApplication(), code, overridePort)
    }

    fun connectWirelessAdb(overridePort: Int? = null) {
        WirelessDebuggingManager.connectDirect(getApplication(), overridePort)
    }

    fun tryStartRealHardwareBridge() {
        if (_uiState.value.isStartingBridge) return
        viewModelScope.launch {
            _uiState.update { it.copy(isStartingBridge = true) }
            val (started, msg) = UhidDaemonClient.tryAutoStartDaemon(getApplication())
            UhidBusEngine.refreshBridgeStatus()
            _uiState.update {
                it.copy(
                    isStartingBridge = false,
                    statusBannerMessage = msg
                )
            }
            if (started) {
                UhidBusEngine.attachVirtualDevice()
            }
        }
    }

    fun getAdbStartCommand(): String {
        val apkPath = getApplication<Application>().applicationInfo.sourceDir
        return "adb shell /system/bin/app_process -Djava.class.path=$apkPath /system/bin --nice-name=rishpad_uhid com.example.uhid.UhidKernelDaemon --daemon"
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectScript(script: BuiltInScript) {
        _uiState.update { it.copy(selectedScript = script) }
    }

    fun updateShellCommandInput(value: String) {
        _uiState.update { it.copy(shellCommandInput = value) }
    }

    fun provisionScriptsAndInspect() {
        viewModelScope.launch {
            val status = shizukuAssets.ensureProvisionedAndInspect()
            _uiState.update { it.copy(shellStatus = status) }
        }
    }

    fun runShellCommand(command: String = _uiState.value.shellCommandInput) {
        val cmd = command.trim()
        if (cmd.isEmpty() || _uiState.value.isRunningShell) return

        viewModelScope.launch {
            _uiState.update { it.copy(isRunningShell = true, shellCommandInput = cmd) }
            val result = shizukuAssets.runScriptCommand(cmd)
            UhidBusEngine.refreshBridgeStatus()
            _uiState.update { curr ->
                curr.copy(
                    isRunningShell = false,
                    shellHistory = (listOf(result) + curr.shellHistory).take(25)
                )
            }
        }
    }

    fun clearShellHistory() {
        _uiState.update { it.copy(shellHistory = emptyList()) }
    }

    fun getScriptBytes(script: BuiltInScript): ByteArray = shizukuAssets.getScriptBytes(script)

    fun toggleFloatingOverlay(): Boolean {
        val ctx = getApplication<Application>()
        val granted = Settings.canDrawOverlays(ctx)
        _uiState.update { it.copy(overlayPermissionGranted = granted) }
        if (!granted) return false

        if (UhidBusEngine.state.value.overlayRunning) {
            FloatingTrackpadService.stop(ctx)
        } else {
            FloatingTrackpadService.start(ctx)
        }
        return true
    }

    fun updateSensitivity(value: Float) {
        UhidBusEngine.setSyncNativeApiConfig(false)
        UhidBusEngine.setSensitivity(value)
        viewModelScope.launch {
            prefsRepo.setSyncNativeApiConfig(false)
            prefsRepo.setSensitivity(value)
        }
    }

    fun updateAcceleration(enabled: Boolean) {
        UhidBusEngine.setAccelerationEnabled(enabled)
        viewModelScope.launch { prefsRepo.setAcceleration(enabled) }
    }

    fun updateNaturalScroll(enabled: Boolean) {
        UhidBusEngine.setNaturalScroll(enabled)
        viewModelScope.launch { prefsRepo.setNaturalScroll(enabled) }
    }

    fun updateBusType(busType: UhidBusType) {
        UhidBusEngine.setBusType(busType)
        viewModelScope.launch { prefsRepo.setBusType(busType) }
    }

    fun updateSizePreset(preset: InputSizePreset) {
        UhidBusEngine.setSizePreset(preset)
        viewModelScope.launch { prefsRepo.setSizePreset(preset) }
    }

    fun updateSyncNativeApiConfig(sync: Boolean) {
        UhidBusEngine.setSyncNativeApiConfig(sync)
        if (sync) {
            UhidBusEngine.syncFromAndroidContext(getApplication(), applySensitivityIfSynced = true)
        }
        viewModelScope.launch { prefsRepo.setSyncNativeApiConfig(sync) }
    }

    fun syncNowToNativeAndroidConfig() {
        val ctx = getApplication<Application>()
        UhidBusEngine.setSyncNativeApiConfig(true)
        UhidBusEngine.syncFromAndroidContext(ctx, applySensitivityIfSynced = true)
        val nc = UhidBusEngine.state.value.nativeConfig
        viewModelScope.launch {
            prefsRepo.setSyncNativeApiConfig(true)
        }
        showBanner(
            "Synced native Android API (${nc.densityDpi}dpi, slop=${nc.touchSlopPx.toInt()}px, hold=${nc.longPressTimeoutMs}ms)"
        )
    }

    fun updateTrackpadLongPress(enabled: Boolean) {
        UhidBusEngine.setTrackpadLongPressEnabled(enabled)
        viewModelScope.launch { prefsRepo.setTrackpadLongPressEnabled(enabled) }
    }

    fun updateTwoClickSwipe(enabled: Boolean) {
        UhidBusEngine.setTwoClickSwipeEnabled(enabled)
        viewModelScope.launch { prefsRepo.setTwoClickSwipeEnabled(enabled) }
    }

    fun updateMultiTouchMode(enabled: Boolean) {
        UhidBusEngine.setMultiTouchModeEnabled(enabled)
        viewModelScope.launch { prefsRepo.setMultiTouchModeEnabled(enabled) }
    }

    fun showBanner(message: String?) {
        _uiState.update { it.copy(statusBannerMessage = message) }
    }
}
