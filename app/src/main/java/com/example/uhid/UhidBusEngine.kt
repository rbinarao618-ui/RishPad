package com.example.uhid

import android.content.Context
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.ViewConfiguration
import com.example.accessibility.RishPadAccessibilityService
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class UhidPacketChannel {
    LIFECYCLE,
    MOUSE,
    KEYBOARD,
    TOUCH,
    SYNTHETIC_SIM
}

enum class InputSizePreset(
    val label: String,
    val uiScale: Float,
    val dpiGainMultiplier: Float,
    val keyHeightDp: Int,
    val compactKeyHeightDp: Int,
    val floatingTrackpadHeightDp: Int,
    val inAppTrackpadHeightDp: Int
) {
    COMPACT(
        label = "Compact",
        uiScale = 0.86f,
        dpiGainMultiplier = 0.90f,
        keyHeightDp = 36,
        compactKeyHeightDp = 30,
        floatingTrackpadHeightDp = 116,
        inAppTrackpadHeightDp = 160
    ),
    NORMAL_NATIVE(
        label = "Normal (Native)",
        uiScale = 1.0f,
        dpiGainMultiplier = 1.0f,
        keyHeightDp = 44,
        compactKeyHeightDp = 34,
        floatingTrackpadHeightDp = 148,
        inAppTrackpadHeightDp = 200
    ),
    HIGH_DPI(
        label = "High DPI",
        uiScale = 1.24f,
        dpiGainMultiplier = 1.38f,
        keyHeightDp = 52,
        compactKeyHeightDp = 40,
        floatingTrackpadHeightDp = 188,
        inAppTrackpadHeightDp = 244
    )
}

data class NativeApiConfig(
    val density: Float = 2.75f,
    val densityDpi: Int = DisplayMetrics.DENSITY_XXHIGH,
    val smallestWidthDp: Int = 360,
    val touchSlopPx: Float = 24f,
    val tapTimeoutMs: Long = 100L,
    val longPressTimeoutMs: Long = 400L,
    val doubleTapTimeoutMs: Long = 300L,
    val systemPointerSpeed: Int = 0,
    val nativePointerGain: Float = 1.0f,
    val isHighDpiDisplay: Boolean = false
)

data class UhidPacketRecord(
    val id: Long,
    val timestamp: String,
    val eventType: UhidEventType,
    val channel: UhidPacketChannel,
    val reportHex: String,
    val uhidFrameHex: String,
    val decodedSummary: String
)

data class UhidBusState(
    val deviceAttached: Boolean = false,
    val deviceOpen: Boolean = false,
    val deviceName: String = "RishPad Virtual Mouse & Keyboard",
    val busType: UhidBusType = UhidBusType.BUS_USB,
    val bridgeMode: DaemonBridgeMode = DaemonBridgeMode.SIM_LOOPBACK,
    val kernelInputDeviceId: Int = -1,
    val preferNativeDefaultCursor: Boolean = true,
    val accessibilityBridgeActive: Boolean = false,
    val cursorNormX: Float = 0.5f,
    val cursorNormY: Float = 0.45f,
    val guiderWidthPx: Float = 1080f,
    val guiderHeightPx: Float = 1920f,
    val activeButtonsMask: Int = 0,
    val activeModifiersMask: Int = 0,
    val activeHeldKeys: Set<Int> = emptySet(),
    val lastHoldDurationMs: Long = 0L,
    val sensitivity: Float = 1.4f,
    val accelerationEnabled: Boolean = true,
    val naturalScroll: Boolean = false,
    val sizePreset: InputSizePreset = InputSizePreset.NORMAL_NATIVE,
    val syncNativeApiConfig: Boolean = true,
    val nativeConfig: NativeApiConfig = NativeApiConfig(),
    val trackpadLongPressEnabled: Boolean = true,
    val twoClickSwipeEnabled: Boolean = true,
    val multiTouchModeEnabled: Boolean = false,
    val screenTrackpadMode: Boolean = false,
    val trackpadHidden: Boolean = false,
    val packetsSent: Long = 0L,
    val bytesTransmitted: Long = 0L,
    val lastMouseDx: Int = 0,
    val lastMouseDy: Int = 0,
    val lastWheel: Int = 0,
    val lastReportHex: String = "01 00 00 00 00 00",
    val lastKeyLabel: String = "IDLE",
    val lastClickPulseId: Long = 0L,
    val lastClickLabel: String = "",
    val scrollAccumulator: Float = 0f,
    val touchContacts: List<TouchContact> = emptyList(),
    val activeTouchCount: Int = 0,
    val maxFingersSeen: Int = 0,
    val signalGeneratorRunning: Boolean = false,
    val virtualKeyboardOpen: Boolean = false,
    val overlayRunning: Boolean = false,
    val typedBuffer: String = "",
    val telemetryLog: List<UhidPacketRecord> = emptyList()
)

data class CursorUiState(
    val cursorNormX: Float = 0.5f,
    val cursorNormY: Float = 0.45f,
    val activeButtonsMask: Int = 0,
    val lastClickPulseId: Long = 0L,
    val lastClickLabel: String = "",
    val touchContacts: List<TouchContact> = emptyList(),
    val multiTouchModeEnabled: Boolean = false
)

data class TrackpadHudState(
    val cursorNormX: Float = 0.5f,
    val cursorNormY: Float = 0.45f,
    val lastMouseDx: Int = 0,
    val lastMouseDy: Int = 0,
    val lastReportHex: String = "01 00 00 00 00 00",
    val scrollAccumulator: Float = 0f,
    val activeTouchCount: Int = 0,
    val maxFingersSeen: Int = 0,
    val packetsSent: Long = 0L,
    val bytesTransmitted: Long = 0L
)

data class KeyboardUiState(
    val virtualKeyboardOpen: Boolean = false,
    val activeModifiersMask: Int = 0,
    val activeHeldKeys: Set<Int> = emptySet(),
    val lastHoldDurationMs: Long = 0L,
    val lastKeyLabel: String = "IDLE",
    val typedBuffer: String = "",
    val sizePreset: InputSizePreset = InputSizePreset.NORMAL_NATIVE,
    val nativeConfig: NativeApiConfig = NativeApiConfig()
)

data class WorkspaceUiState(
    val deviceAttached: Boolean = false,
    val deviceOpen: Boolean = false,
    val deviceName: String = "RishPad Virtual Mouse & Keyboard",
    val busType: UhidBusType = UhidBusType.BUS_USB,
    val bridgeMode: DaemonBridgeMode = DaemonBridgeMode.SIM_LOOPBACK,
    val kernelInputDeviceId: Int = -1,
    val preferNativeDefaultCursor: Boolean = true,
    val accessibilityBridgeActive: Boolean = false,
    val activeButtonsMask: Int = 0,
    val sensitivity: Float = 1.4f,
    val accelerationEnabled: Boolean = true,
    val naturalScroll: Boolean = false,
    val sizePreset: InputSizePreset = InputSizePreset.NORMAL_NATIVE,
    val syncNativeApiConfig: Boolean = true,
    val nativeConfig: NativeApiConfig = NativeApiConfig(),
    val trackpadLongPressEnabled: Boolean = true,
    val twoClickSwipeEnabled: Boolean = true,
    val multiTouchModeEnabled: Boolean = false,
    val screenTrackpadMode: Boolean = false,
    val trackpadHidden: Boolean = false,
    val signalGeneratorRunning: Boolean = false,
    val virtualKeyboardOpen: Boolean = false,
    val overlayRunning: Boolean = false
)

interface ScreenPadPassthroughController {
    fun setScreenPadPassthrough(passthrough: Boolean)
    fun setScreenPadPassthrough(passthrough: Boolean, onCommitted: () -> Unit) {
        setScreenPadPassthrough(passthrough)
        onCommitted()
    }
}

/**
 * Shared UHID Bus & Hardware Input Bridge Engine.
 * Encodes trackpad gestures & keyboard holds/taps into real struct uhid_event frames and forwards them to:
 * 1) UhidKernelDaemon (/dev/uhid KERN_UHID with Android's actual default OS cursor, or SHIZUKU_INJECT),
 * 2) RishPadAccessibilityService (Zero Wireless Debugging / Zero ADB / Zero Root on-device bridge), and
 * 3) Local Virtual Mouse Guider cursor & packet telemetry stream.
 */
object UhidBusEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val packetIdGen = AtomicLong(1L)
    private val clickIdGen = AtomicLong(1L)

    private val _state = MutableStateFlow(UhidBusState())
    val state: StateFlow<UhidBusState> = _state.asStateFlow()

    private val _cursorState = MutableStateFlow(CursorUiState())
    val cursorState: StateFlow<CursorUiState> = _cursorState.asStateFlow()

    private val _hudState = MutableStateFlow(TrackpadHudState())
    val hudState: StateFlow<TrackpadHudState> = _hudState.asStateFlow()

    private val _keyboardState = MutableStateFlow(KeyboardUiState())
    val keyboardState: StateFlow<KeyboardUiState> = _keyboardState.asStateFlow()

    private val _workspaceState = MutableStateFlow(WorkspaceUiState())
    val workspaceState: StateFlow<WorkspaceUiState> = _workspaceState.asStateFlow()

    private val _telemetryLog = MutableStateFlow<List<UhidPacketRecord>>(emptyList())
    val telemetryLog: StateFlow<List<UhidPacketRecord>> = _telemetryLog.asStateFlow()

    private val telemetryLock = Any()
    private val telemetryRing = ArrayDeque<UhidPacketRecord>(84)

    @Volatile
    private var lastHudEmitMs = 0L
    @Volatile
    private var lastTelemetryEmitMs = 0L

    @Volatile
    private var screenPadController: ScreenPadPassthroughController? = null
    @Volatile
    private var screenPadTouchActive = false
    @Volatile
    private var suppressTrackpadTapUntilMs = 0L
    @Volatile
    private var screenPadDeferredDragActive = false
    private var screenPadDragStartX = 0f
    private var screenPadDragStartY = 0f
    private var pendingScreenScrollWheel = 0
    private var pendingScreenScrollPan = 0

    private val keyStateLock = Any()
    private val mouseTapLock = Any()
    private val pendingTapJobs = mutableMapOf<Int, Job>()
    private val heldKeyDownTimestamps = LinkedHashMap<Int, Long>()
    private val heldKeyExtraMods = mutableMapOf<Int, Int>()
    private var stickyKeyConsumedByHold = false

    private var simJob: Job? = null
    private var fracDx = 0f
    private var fracDy = 0f
    private var fracWheel = 0f
    private var fracPan = 0f

    init {
        attachVirtualDevice()
    }

    fun registerScreenPadController(controller: ScreenPadPassthroughController?) {
        screenPadController = controller
    }

    fun setScreenPadTouchActive(active: Boolean) {
        screenPadTouchActive = active
    }

    fun isSelfTapSuppressed(): Boolean = System.currentTimeMillis() < suppressTrackpadTapUntilMs

    private fun markSelfTapSuppression(durationMs: Long = 130L) {
        val until = System.currentTimeMillis() + durationMs
        if (until > suppressTrackpadTapUntilMs) {
            suppressTrackpadTapUntilMs = until
        }
    }

    private suspend fun awaitScreenPadPassthrough(controller: ScreenPadPassthroughController) {
        val done = CompletableDeferred<Unit>()
        controller.setScreenPadPassthrough(true) {
            done.complete(Unit)
        }
        withTimeoutOrNull(90L) { done.await() } ?: delay(45)
    }

    private fun currentSurfaceFlingerX(s: UhidBusState = _state.value): Float =
        s.cursorNormX * (s.guiderWidthPx - 1f).coerceAtLeast(1f)

    private fun currentSurfaceFlingerY(s: UhidBusState = _state.value): Float =
        s.cursorNormY * (s.guiderHeightPx - 1f).coerceAtLeast(1f)

    private fun updateMainState(
        syncCursor: Boolean = false,
        syncHud: Boolean = false,
        forceHud: Boolean = false,
        syncKeyboard: Boolean = false,
        syncWorkspace: Boolean = false,
        transform: (UhidBusState) -> UhidBusState
    ): UhidBusState {
        var snapshot = _state.value
        _state.update { curr ->
            val next = transform(curr)
            snapshot = next
            next
        }
        if (syncCursor) {
            _cursorState.value = CursorUiState(
                cursorNormX = snapshot.cursorNormX,
                cursorNormY = snapshot.cursorNormY,
                activeButtonsMask = snapshot.activeButtonsMask,
                lastClickPulseId = snapshot.lastClickPulseId,
                lastClickLabel = snapshot.lastClickLabel,
                touchContacts = snapshot.touchContacts,
                multiTouchModeEnabled = snapshot.multiTouchModeEnabled
            )
        }
        if (syncHud) {
            val now = System.currentTimeMillis()
            if (forceHud || now - lastHudEmitMs >= 45L) {
                lastHudEmitMs = now
                _hudState.value = TrackpadHudState(
                    cursorNormX = snapshot.cursorNormX,
                    cursorNormY = snapshot.cursorNormY,
                    lastMouseDx = snapshot.lastMouseDx,
                    lastMouseDy = snapshot.lastMouseDy,
                    lastReportHex = snapshot.lastReportHex,
                    scrollAccumulator = snapshot.scrollAccumulator,
                    activeTouchCount = snapshot.activeTouchCount,
                    maxFingersSeen = snapshot.maxFingersSeen,
                    packetsSent = snapshot.packetsSent,
                    bytesTransmitted = snapshot.bytesTransmitted
                )
            }
        }
        if (syncKeyboard) {
            _keyboardState.value = KeyboardUiState(
                virtualKeyboardOpen = snapshot.virtualKeyboardOpen,
                activeModifiersMask = snapshot.activeModifiersMask,
                activeHeldKeys = snapshot.activeHeldKeys,
                lastHoldDurationMs = snapshot.lastHoldDurationMs,
                lastKeyLabel = snapshot.lastKeyLabel,
                typedBuffer = snapshot.typedBuffer,
                sizePreset = snapshot.sizePreset,
                nativeConfig = snapshot.nativeConfig
            )
        }
        if (syncWorkspace) {
            _workspaceState.value = WorkspaceUiState(
                deviceAttached = snapshot.deviceAttached,
                deviceOpen = snapshot.deviceOpen,
                deviceName = snapshot.deviceName,
                busType = snapshot.busType,
                bridgeMode = snapshot.bridgeMode,
                kernelInputDeviceId = snapshot.kernelInputDeviceId,
                preferNativeDefaultCursor = snapshot.preferNativeDefaultCursor,
                accessibilityBridgeActive = snapshot.accessibilityBridgeActive,
                activeButtonsMask = snapshot.activeButtonsMask,
                sensitivity = snapshot.sensitivity,
                accelerationEnabled = snapshot.accelerationEnabled,
                naturalScroll = snapshot.naturalScroll,
                sizePreset = snapshot.sizePreset,
                syncNativeApiConfig = snapshot.syncNativeApiConfig,
                nativeConfig = snapshot.nativeConfig,
                trackpadLongPressEnabled = snapshot.trackpadLongPressEnabled,
                twoClickSwipeEnabled = snapshot.twoClickSwipeEnabled,
                multiTouchModeEnabled = snapshot.multiTouchModeEnabled,
                screenTrackpadMode = snapshot.screenTrackpadMode,
                trackpadHidden = snapshot.trackpadHidden,
                signalGeneratorRunning = snapshot.signalGeneratorRunning,
                virtualKeyboardOpen = snapshot.virtualKeyboardOpen,
                overlayRunning = snapshot.overlayRunning
            )
        }
        return snapshot
    }

    fun syncFromAndroidContext(context: Context, applySensitivityIfSynced: Boolean = true) {
        val dm = context.resources.displayMetrics
        val cfg = context.resources.configuration
        val vc = runCatching { ViewConfiguration.get(context) }.getOrNull()
        val pointerSpeed = runCatching {
            Settings.System.getInt(context.contentResolver, "pointer_speed", 0)
        }.getOrDefault(0).coerceIn(-7, 7)

        // Matches Android InputManager PointerController gain curve around 1.0x at speed=0
        val nativeGain = (2.0.pow(pointerSpeed / 7.0)).toFloat().coerceIn(0.4f, 2.5f)
        val densityDpi = dm.densityDpi.coerceAtLeast(DisplayMetrics.DENSITY_LOW)
        val swDp = cfg.smallestScreenWidthDp.takeIf { it > 0 } ?: 360
        val isHighDpi = densityDpi >= DisplayMetrics.DENSITY_XXHIGH || swDp >= 520

        val resolvedNative = NativeApiConfig(
            density = dm.density.coerceAtLeast(0.75f),
            densityDpi = densityDpi,
            smallestWidthDp = swDp,
            touchSlopPx = (vc?.scaledTouchSlop?.toFloat() ?: (8f * dm.density)).coerceAtLeast(8f),
            tapTimeoutMs = ViewConfiguration.getTapTimeout().toLong().coerceIn(80L, 250L),
            longPressTimeoutMs = ViewConfiguration.getLongPressTimeout().toLong().coerceIn(250L, 1200L),
            doubleTapTimeoutMs = ViewConfiguration.getDoubleTapTimeout().toLong().coerceIn(180L, 500L),
            systemPointerSpeed = pointerSpeed,
            nativePointerGain = nativeGain,
            isHighDpiDisplay = isHighDpi
        )

        updateMainState(syncKeyboard = true, syncWorkspace = true) { curr ->
            val nextSensitivity = if (applySensitivityIfSynced && curr.syncNativeApiConfig) {
                resolvedNative.nativePointerGain
            } else {
                curr.sensitivity
            }
            curr.copy(
                nativeConfig = resolvedNative,
                sensitivity = nextSensitivity
            )
        }
    }

    fun setPreferNativeDefaultCursor(prefer: Boolean) {
        updateMainState(syncWorkspace = true) { it.copy(preferNativeDefaultCursor = prefer) }
    }

    fun setSizePreset(preset: InputSizePreset) {
        updateMainState(syncKeyboard = true, syncWorkspace = true) { it.copy(sizePreset = preset) }
    }

    fun setSyncNativeApiConfig(sync: Boolean) {
        updateMainState(syncWorkspace = true) { curr ->
            curr.copy(
                syncNativeApiConfig = sync,
                sensitivity = if (sync) curr.nativeConfig.nativePointerGain else curr.sensitivity
            )
        }
    }

    fun setTrackpadLongPressEnabled(enabled: Boolean) {
        updateMainState(syncWorkspace = true) { it.copy(trackpadLongPressEnabled = enabled) }
    }

    fun setTwoClickSwipeEnabled(enabled: Boolean) {
        updateMainState(syncWorkspace = true) { it.copy(twoClickSwipeEnabled = enabled) }
    }

    fun setMultiTouchModeEnabled(enabled: Boolean) {
        updateMainState(syncCursor = true, syncWorkspace = true) { it.copy(multiTouchModeEnabled = enabled) }
    }

    fun toggleMultiTouchMode() {
        updateMainState(syncCursor = true, syncWorkspace = true) { it.copy(multiTouchModeEnabled = !it.multiTouchModeEnabled) }
    }

    fun setScreenTrackpadMode(enabled: Boolean) {
        updateMainState(syncWorkspace = true) { it.copy(screenTrackpadMode = enabled) }
    }

    fun toggleScreenTrackpadMode() {
        updateMainState(syncWorkspace = true) { it.copy(screenTrackpadMode = !it.screenTrackpadMode) }
    }

    fun setTrackpadHidden(hidden: Boolean) {
        updateMainState(syncWorkspace = true) { it.copy(trackpadHidden = hidden) }
    }

    fun toggleTrackpadHidden() {
        updateMainState(syncWorkspace = true) { it.copy(trackpadHidden = !it.trackpadHidden) }
    }

    fun refreshBridgeStatus() {
        UhidDaemonClient.probeAndConnect { probe ->
            val a11yActive = RishPadAccessibilityService.current() != null
            val resolved = probe.mode ?: if (a11yActive) {
                DaemonBridgeMode.A11Y_BRIDGE
            } else {
                DaemonBridgeMode.SIM_LOOPBACK
            }
            val curr = updateMainState(syncWorkspace = true) {
                it.copy(
                    bridgeMode = resolved,
                    kernelInputDeviceId = probe.inputDeviceId,
                    accessibilityBridgeActive = a11yActive
                )
            }
            if (probe.mode != null) {
                UhidDaemonClient.sendDisplayBounds(curr.guiderWidthPx, curr.guiderHeightPx)
                UhidDaemonClient.sendCursorSync(
                    currentSurfaceFlingerX(curr),
                    currentSurfaceFlingerY(curr)
                )
            }
            RishPadAccessibilityService.current()?.setDisplayBounds(curr.guiderWidthPx, curr.guiderHeightPx)
        }
    }

    fun setAccessibilityBridgeActive(active: Boolean) {
        updateMainState(syncWorkspace = true) { curr ->
            val daemonMode = UhidDaemonClient.connectedDaemonMode
            val resolved = daemonMode ?: if (active) {
                DaemonBridgeMode.A11Y_BRIDGE
            } else {
                DaemonBridgeMode.SIM_LOOPBACK
            }
            curr.copy(accessibilityBridgeActive = active, bridgeMode = resolved)
        }
    }

    fun attachVirtualDevice(busType: UhidBusType = _state.value.busType) {
        val createFrame = UhidProtocol.buildCreate2Event(
            name = _state.value.deviceName,
            bus = busType
        )
        val startFrame = UhidProtocol.buildSimpleLifecycleEvent(UhidEventType.UHID_START)
        val openFrame = UhidProtocol.buildSimpleLifecycleEvent(UhidEventType.UHID_OPEN)

        UhidDaemonClient.sendUhidFrame(createFrame)
        updateMainState(syncWorkspace = true) {
            it.copy(deviceAttached = true, deviceOpen = true, busType = busType)
        }

        recordFrame(
            eventType = UhidEventType.UHID_CREATE2,
            channel = UhidPacketChannel.LIFECYCLE,
            hidReport = UhidProtocol.HID_REPORT_DESCRIPTOR,
            uhidFrame = createFrame,
            summary = "Register '${_state.value.deviceName}' on ${busType.label} (${UhidProtocol.HID_REPORT_DESCRIPTOR.size}B RD)",
            immediate = true
        )
        recordFrame(
            eventType = UhidEventType.UHID_START,
            channel = UhidPacketChannel.LIFECYCLE,
            hidReport = ByteArray(0),
            uhidFrame = startFrame,
            summary = "UHID stream started (${_state.value.bridgeMode.label})",
            immediate = true
        )
        recordFrame(
            eventType = UhidEventType.UHID_OPEN,
            channel = UhidPacketChannel.LIFECYCLE,
            hidReport = ByteArray(0),
            uhidFrame = openFrame,
            summary = "InputReader opened hidraw/input node",
            immediate = true
        )
    }

    fun detachVirtualDevice() {
        stopSignalGenerator()
        synchronized(keyStateLock) {
            heldKeyDownTimestamps.clear()
            heldKeyExtraMods.clear()
        }
        val closeFrame = UhidProtocol.buildSimpleLifecycleEvent(UhidEventType.UHID_CLOSE)
        val stopFrame = UhidProtocol.buildSimpleLifecycleEvent(UhidEventType.UHID_STOP)
        val destroyFrame = UhidProtocol.buildSimpleLifecycleEvent(UhidEventType.UHID_DESTROY)

        UhidDaemonClient.sendUhidFrame(destroyFrame)

        recordFrame(
            eventType = UhidEventType.UHID_CLOSE,
            channel = UhidPacketChannel.LIFECYCLE,
            hidReport = ByteArray(0),
            uhidFrame = closeFrame,
            summary = "Closed virtual HID consumer",
            immediate = true
        )
        recordFrame(
            eventType = UhidEventType.UHID_STOP,
            channel = UhidPacketChannel.LIFECYCLE,
            hidReport = ByteArray(0),
            uhidFrame = stopFrame,
            summary = "Stopped UHID stream",
            immediate = true
        )
        recordFrame(
            eventType = UhidEventType.UHID_DESTROY,
            channel = UhidPacketChannel.LIFECYCLE,
            hidReport = ByteArray(0),
            uhidFrame = destroyFrame,
            summary = "Destroyed virtual UHID device node",
            immediate = true
        )
        updateMainState(syncCursor = true, syncKeyboard = true, syncWorkspace = true) {
            it.copy(
                deviceAttached = false,
                deviceOpen = false,
                activeButtonsMask = 0,
                activeModifiersMask = 0,
                activeHeldKeys = emptySet()
            )
        }
    }

    fun updateGuiderBounds(widthPx: Float, heightPx: Float) {
        if (widthPx > 10f && heightPx > 10f) {
            val curr = updateMainState { it.copy(guiderWidthPx = widthPx, guiderHeightPx = heightPx) }
            RishPadAccessibilityService.current()?.setDisplayBounds(widthPx, heightPx)
            UhidDaemonClient.sendDisplayBounds(widthPx, heightPx)
            UhidDaemonClient.sendCursorSync(currentSurfaceFlingerX(curr), currentSurfaceFlingerY(curr))
        }
    }

    fun setSensitivity(value: Float) {
        updateMainState(syncWorkspace = true) { it.copy(sensitivity = value.coerceIn(0.4f, 3.5f)) }
    }

    fun setAccelerationEnabled(enabled: Boolean) {
        updateMainState(syncWorkspace = true) { it.copy(accelerationEnabled = enabled) }
    }

    fun setNaturalScroll(enabled: Boolean) {
        updateMainState(syncWorkspace = true) { it.copy(naturalScroll = enabled) }
    }

    fun setBusType(busType: UhidBusType) {
        if (busType != _state.value.busType) {
            if (_state.value.deviceAttached) {
                detachVirtualDevice()
            }
            attachVirtualDevice(busType)
        }
    }

    fun setOverlayRunning(running: Boolean) {
        updateMainState(syncWorkspace = true) {
            it.copy(
                overlayRunning = running,
                screenTrackpadMode = if (running) it.screenTrackpadMode else false
            )
        }
    }

    fun toggleVirtualKeyboard() {
        updateMainState(syncKeyboard = true, syncWorkspace = true) {
            it.copy(virtualKeyboardOpen = !it.virtualKeyboardOpen)
        }
    }

    fun setVirtualKeyboardOpen(open: Boolean) {
        updateMainState(syncKeyboard = true, syncWorkspace = true) {
            it.copy(virtualKeyboardOpen = open)
        }
    }

    fun centerCursor() {
        val curr = updateMainState(syncCursor = true, syncHud = true, forceHud = true) {
            it.copy(cursorNormX = 0.5f, cursorNormY = 0.45f)
        }
        UhidDaemonClient.sendCursorSync(currentSurfaceFlingerX(curr), currentSurfaceFlingerY(curr))
    }

    fun clearTelemetry() {
        synchronized(telemetryLock) {
            telemetryRing.clear()
        }
        _telemetryLog.value = emptyList()
        _state.update { it.copy(telemetryLog = emptyList()) }
    }

    fun clearTypedBuffer() {
        updateMainState(syncKeyboard = true) { it.copy(typedBuffer = "") }
    }

    fun dispatchTrackpadDelta(rawDxPx: Float, rawDyPx: Float, synthetic: Boolean = false) {
        ensureAttached()
        val current = _state.value
        // Normalize raw touch pixels against DisplayMetrics density so physical swipe distance matches across DPI configs
        val dpiNorm = (2.75f / current.nativeConfig.density).coerceIn(0.55f, 1.85f)
        val speed = hypot(rawDxPx, rawDyPx) * dpiNorm
        val accelFactor = if (current.accelerationEnabled) {
            1f + (speed / 28f).coerceAtMost(1.35f)
        } else {
            1f
        }
        val gain = current.sensitivity * current.sizePreset.dpiGainMultiplier * dpiNorm * accelFactor
        fracDx += rawDxPx * gain
        fracDy += rawDyPx * gain

        val dxInt = fracDx.roundToInt()
        val dyInt = fracDy.roundToInt()
        if (dxInt == 0 && dyInt == 0) return

        fracDx -= dxInt
        fracDy -= dyInt

        var remX = dxInt
        var remY = dyInt
        while (remX != 0 || remY != 0) {
            val chunkX = remX.coerceIn(-127, 127)
            val chunkY = remY.coerceIn(-127, 127)
            remX -= chunkX
            remY -= chunkY
            emitMousePacket(
                buttonsMask = current.activeButtonsMask,
                dx = chunkX,
                dy = chunkY,
                wheel = 0,
                pan = 0,
                channel = if (synthetic) UhidPacketChannel.SYNTHETIC_SIM else UhidPacketChannel.MOUSE
            )
        }
    }

    fun dispatchScrollDelta(rawDxPx: Float, rawDyPx: Float) {
        ensureAttached()
        val current = _state.value
        val sign = if (current.naturalScroll) 1f else -1f
        val scrollStepPx = (current.nativeConfig.density * 5.2f).coerceIn(10f, 26f)
        fracWheel += (rawDyPx / scrollStepPx) * sign
        fracPan += (rawDxPx / scrollStepPx) * sign

        val wheelInt = fracWheel.roundToInt().coerceIn(-127, 127)
        val panInt = fracPan.roundToInt().coerceIn(-127, 127)
        if (wheelInt == 0 && panInt == 0) return

        fracWheel -= wheelInt
        fracPan -= panInt
        emitMousePacket(
            buttonsMask = current.activeButtonsMask,
            dx = 0,
            dy = 0,
            wheel = wheelInt,
            pan = panInt,
            channel = UhidPacketChannel.MOUSE
        )
    }

    /**
     * Dispatches up to 10 simultaneous touch contacts (slotId 0..9) encoded as HID Report ID 0x03.
     * Streams live to /dev/uhid & SHIZUKU_INJECT when not blocked by the fullscreen Screen Pad overlay,
     * and mirrors all 10 contacts to the Virtual Guider Stage & telemetry HUD.
     */
    fun dispatchMultitouchContacts(
        contacts: List<TouchContact>,
        forceTelemetry: Boolean = false
    ) {
        ensureAttached()
        val clamped = contacts.take(UhidProtocol.MAX_MULTITOUCH_FINGERS)
        val downContacts = clamped.filter { it.tipDown }
        val curr = _state.value
        val inScreenPadOverlay = curr.screenTrackpadMode && curr.overlayRunning && screenPadTouchActive
        val report = UhidProtocol.buildMultitouchHidReport(clamped)
        val uhidEvent = UhidProtocol.buildInput2Event(report)

        if (!inScreenPadOverlay) {
            UhidDaemonClient.sendUhidFrame(uhidEvent)
        }

        val now = System.currentTimeMillis()
        val isDiscreteChange = forceTelemetry || downContacts.size != curr.activeTouchCount
        val reportHex = if (isDiscreteChange || now - lastHudEmitMs >= 45L) {
            UhidProtocol.toHex(report, 16)
        } else {
            curr.lastReportHex
        }

        updateMainState(
            syncCursor = true,
            syncHud = true,
            forceHud = isDiscreteChange
        ) { state ->
            state.copy(
                touchContacts = downContacts,
                activeTouchCount = downContacts.size,
                maxFingersSeen = maxOf(state.maxFingersSeen, downContacts.size),
                lastReportHex = reportHex
            )
        }

        if (isDiscreteChange || now - lastTelemetryEmitMs >= 60L) {
            recordFrame(
                eventType = UhidEventType.UHID_INPUT2,
                channel = UhidPacketChannel.TOUCH,
                hidReport = report,
                uhidFrame = uhidEvent,
                summary = "TOUCH [${downContacts.size}/10 fingers active]",
                immediate = isDiscreteChange
            )
        } else {
            _state.update {
                it.copy(
                    packetsSent = it.packetsSent + 1,
                    bytesTransmitted = it.bytesTransmitted + uhidEvent.size
                )
            }
        }
    }

    /**
     * Replays up to 10 simultaneous touch strokes/taps through the Screen Pad overlay by committing
     * passthrough first and dispatching through the active backend (HID Daemon or Accessibility Bridge).
     */
    fun replayScreenPadMultitouch(
        fingerPaths: List<List<TouchContact>>,
        durationMs: Long = 175L
    ) {
        val validPaths = fingerPaths.filter { it.isNotEmpty() }.take(UhidProtocol.MAX_MULTITOUCH_FINGERS)
        if (validPaths.isEmpty()) return
        ensureAttached()
        val curr = _state.value
        val maxW = (curr.guiderWidthPx - 1f).coerceAtLeast(1f)
        val maxH = (curr.guiderHeightPx - 1f).coerceAtLeast(1f)
        val controller = screenPadController

        scope.launch {
            try {
                markSelfTapSuppression(260L)
                if (controller != null) {
                    awaitScreenPadPassthrough(controller)
                }
                val daemonMode = UhidDaemonClient.connectedDaemonMode
                if (daemonMode != null) {
                    val maxLen = validPaths.maxOf { it.size }.coerceAtLeast(1)
                    val sampleStep = (maxLen / 8).coerceAtLeast(1)
                    var stepIdx = 0
                    while (stepIdx < maxLen) {
                        val frameContacts = validPaths.mapNotNull { path ->
                            val sample = path[minOf(stepIdx, path.lastIndex)]
                            sample.copy(tipDown = true)
                        }
                        val ev = UhidProtocol.buildInput2Event(UhidProtocol.buildMultitouchHidReport(frameContacts))
                        UhidDaemonClient.sendUhidFrame(ev)
                        delay(14)
                        stepIdx = if (stepIdx == maxLen - 1) maxLen else minOf(stepIdx + sampleStep, maxLen - 1)
                    }
                    val releaseContacts = validPaths.map { path ->
                        path.last().copy(tipDown = false)
                    }
                    UhidDaemonClient.sendUhidFrame(
                        UhidProtocol.buildInput2Event(UhidProtocol.buildMultitouchHidReport(releaseContacts))
                    )
                    delay(35)
                } else {
                    val a11y = RishPadAccessibilityService.current()
                    if (a11y != null) {
                        val pxPaths = validPaths.map { path ->
                            path.map { c -> (c.normX * maxW) to (c.normY * maxH) }
                        }
                        val done = CompletableDeferred<Unit>()
                        a11y.performMultiFingerGestures(pxPaths, durationMs) {
                            done.complete(Unit)
                        }
                        withTimeoutOrNull(750L) { done.await() }
                        delay(16)
                    }
                }
            } finally {
                withContext(NonCancellable) {
                    markSelfTapSuppression(50L)
                    if (_state.value.activeButtonsMask == 0 && !screenPadTouchActive) {
                        controller?.setScreenPadPassthrough(false)
                    }
                }
            }
        }
    }

    /**
     * Called when fingers lift from the full-screen Screen Pad overlay so any accumulated
     * non-accessibility scroll burst can pass cleanly through SurfaceFlinger to the app below.
     */
    fun onScreenPadGestureEnded() {
        screenPadTouchActive = false
        val w = pendingScreenScrollWheel
        val p = pendingScreenScrollPan
        pendingScreenScrollWheel = 0
        pendingScreenScrollPan = 0
        if (w == 0 && p == 0) return

        val curr = _state.value
        if (!curr.screenTrackpadMode || !curr.overlayRunning) return
        val xPx = currentSurfaceFlingerX(curr)
        val yPx = currentSurfaceFlingerY(curr)
        val controller = screenPadController
        scope.launch {
            try {
                markSelfTapSuppression(220L)
                if (controller != null) {
                    awaitScreenPadPassthrough(controller)
                }
                val daemonMode = UhidDaemonClient.connectedDaemonMode
                if (daemonMode != null) {
                    UhidDaemonClient.sendCursorSync(xPx, yPx)
                    val report = UhidProtocol.buildMouseHidReport(
                        curr.activeButtonsMask,
                        0,
                        0,
                        w.coerceIn(-127, 127),
                        p.coerceIn(-127, 127)
                    )
                    UhidDaemonClient.sendUhidFrame(UhidProtocol.buildInput2Event(report))
                    delay(45)
                } else {
                    val a11y = RishPadAccessibilityService.current()
                    if (a11y != null) {
                        val scrollDone = CompletableDeferred<Unit>()
                        a11y.dispatchScrollSwipeDirect(xPx, yPx, w, p) {
                            scrollDone.complete(Unit)
                        }
                        withTimeoutOrNull(300L) { scrollDone.await() }
                        delay(16)
                    }
                }
            } finally {
                withContext(NonCancellable) {
                    markSelfTapSuppression(45L)
                    if (_state.value.activeButtonsMask == 0 && !screenPadTouchActive) {
                        controller?.setScreenPadPassthrough(false)
                    }
                }
            }
        }
    }

    fun setMouseButton(buttonBit: Int, pressed: Boolean) {
        ensureAttached()
        if (pressed) {
            synchronized(mouseTapLock) {
                pendingTapJobs.remove(buttonBit)?.cancel()
            }
        }
        val curr = _state.value
        val currentMask = curr.activeButtonsMask
        val nextMask = if (pressed) currentMask or buttonBit else currentMask and buttonBit.inv()
        if (nextMask != currentMask || pressed) {
            val label = when (buttonBit) {
                UhidProtocol.MOUSE_BTN_LEFT -> "LMB"
                UhidProtocol.MOUSE_BTN_RIGHT -> "RMB"
                UhidProtocol.MOUSE_BTN_MIDDLE -> "MMB"
                else -> "BTN"
            }

            val inOverlayScreenPad = curr.screenTrackpadMode && curr.overlayRunning
            val xPx = currentSurfaceFlingerX(curr)
            val yPx = currentSurfaceFlingerY(curr)

            // Case 1: Holding LMB during full-screen Screen Pad (via 2-click swipe, long-press, or LMB bar button).
            // Keep Screen Pad touchable while dragging (so user can drag aim/mouse AND hold WASD on keyboard),
            // then commit the real LMB click or press+drag through passthrough on release.
            if (pressed && inOverlayScreenPad && buttonBit == UhidProtocol.MOUSE_BTN_LEFT) {
                if (!screenPadDeferredDragActive) {
                    screenPadDeferredDragActive = true
                    screenPadDragStartX = xPx
                    screenPadDragStartY = yPx
                }
                updateMainState(syncCursor = true, syncHud = true, forceHud = true, syncWorkspace = true) { state ->
                    state.copy(
                        activeButtonsMask = nextMask,
                        lastClickPulseId = clickIdGen.getAndIncrement(),
                        lastClickLabel = label
                    )
                }
                return
            }

            if (!pressed && screenPadDeferredDragActive && buttonBit == UhidProtocol.MOUSE_BTN_LEFT) {
                screenPadDeferredDragActive = false
                val startX = screenPadDragStartX
                val startY = screenPadDragStartY
                val endX = xPx
                val endY = yPx
                val movedDrag = hypot(endX - startX, endY - startY) >= 6f
                updateMainState(syncCursor = true, syncHud = true, forceHud = true, syncWorkspace = true) { state ->
                    state.copy(activeButtonsMask = nextMask)
                }
                val controller = screenPadController
                scope.launch {
                    try {
                        markSelfTapSuppression(260L)
                        if (controller != null) {
                            awaitScreenPadPassthrough(controller)
                        }
                        val daemonMode = UhidDaemonClient.connectedDaemonMode
                        if (daemonMode != null) {
                            if (movedDrag) {
                                UhidDaemonClient.sendCursorSync(startX, startY)
                                UhidDaemonClient.sendUhidFrame(
                                    UhidProtocol.buildInput2Event(UhidProtocol.buildMouseHidReport(UhidProtocol.MOUSE_BTN_LEFT, 0, 0))
                                )
                                val steps = 6
                                val stepDx = (endX - startX) / steps
                                val stepDy = (endY - startY) / steps
                                repeat(steps) {
                                    delay(14)
                                    UhidDaemonClient.sendUhidFrame(
                                        UhidProtocol.buildInput2Event(
                                            UhidProtocol.buildMouseHidReport(
                                                UhidProtocol.MOUSE_BTN_LEFT,
                                                stepDx.roundToInt().coerceIn(-127, 127),
                                                stepDy.roundToInt().coerceIn(-127, 127)
                                            )
                                        )
                                    )
                                }
                                delay(18)
                                UhidDaemonClient.sendUhidFrame(
                                    UhidProtocol.buildInput2Event(UhidProtocol.buildMouseHidReport(0, 0, 0))
                                )
                            } else {
                                UhidDaemonClient.sendCursorSync(endX, endY)
                                UhidDaemonClient.sendUhidFrame(
                                    UhidProtocol.buildInput2Event(UhidProtocol.buildMouseHidReport(UhidProtocol.MOUSE_BTN_LEFT, 0, 0))
                                )
                                delay(42)
                                UhidDaemonClient.sendUhidFrame(
                                    UhidProtocol.buildInput2Event(UhidProtocol.buildMouseHidReport(0, 0, 0))
                                )
                            }
                            UhidDaemonClient.sendCursorSync(endX, endY)
                            delay(40)
                        } else {
                            val a11y = RishPadAccessibilityService.current()
                            if (a11y != null) {
                                val done = CompletableDeferred<Unit>()
                                if (movedDrag) {
                                    a11y.performSwipe(startX, startY, endX, endY, 175L) {
                                        done.complete(Unit)
                                    }
                                    withTimeoutOrNull(350L) { done.await() }
                                } else {
                                    a11y.performTapAt(endX, endY) {
                                        done.complete(Unit)
                                    }
                                    withTimeoutOrNull(240L) { done.await() }
                                }
                                delay(16)
                            }
                        }
                    } finally {
                        withContext(NonCancellable) {
                            markSelfTapSuppression(45L)
                            if (_state.value.activeButtonsMask == 0 && !screenPadTouchActive) {
                                controller?.setScreenPadPassthrough(false)
                            }
                        }
                    }
                }
                return
            }

            // Case 2: Pressing RMB/MMB from the floating control bar during Screen Pad -> pass through immediately!
            if (inOverlayScreenPad && !screenPadTouchActive) {
                markSelfTapSuppression(130L)
                if (pressed) {
                    screenPadController?.setScreenPadPassthrough(true)
                }
            }

            if (pressed || nextMask == 0) {
                UhidDaemonClient.sendCursorSync(xPx, yPx)
            }

            emitMousePacket(
                buttonsMask = nextMask,
                dx = 0,
                dy = 0,
                wheel = 0,
                pan = 0,
                channel = UhidPacketChannel.MOUSE,
                clickPulseLabel = if (pressed) label else ""
            )

            // Zero-Wireless-Debugging On-Device Accessibility dispatch
            if (UhidDaemonClient.connectedDaemonMode == null && _state.value.overlayRunning) {
                val a11y = RishPadAccessibilityService.current()
                if (a11y != null) {
                    if (buttonBit == UhidProtocol.MOUSE_BTN_LEFT) {
                        if (pressed && (currentMask and UhidProtocol.MOUSE_BTN_LEFT) == 0) {
                            a11y.beginDragAt(xPx, yPx)
                        } else if (!pressed && (currentMask and UhidProtocol.MOUSE_BTN_LEFT) != 0) {
                            a11y.endDragAt(xPx, yPx)
                        }
                    } else if (pressed) {
                        when (buttonBit) {
                            UhidProtocol.MOUSE_BTN_RIGHT -> a11y.performBackAction()
                            UhidProtocol.MOUSE_BTN_MIDDLE -> a11y.performHomeAction()
                        }
                    }
                }
            }

            if (inOverlayScreenPad && !pressed && nextMask == 0 && !screenPadTouchActive) {
                val controller = screenPadController
                scope.launch {
                    delay(65)
                    if (_state.value.activeButtonsMask == 0 && _state.value.screenTrackpadMode) {
                        controller?.setScreenPadPassthrough(false)
                    }
                }
            }
        }
    }

    fun tapMouseButton(buttonBit: Int) {
        ensureAttached()
        markSelfTapSuppression(180L)
        val curr = _state.value
        val inOverlayScreenPad = curr.screenTrackpadMode && curr.overlayRunning
        val controller = screenPadController

        if (inOverlayScreenPad && controller != null) {
            val tapJob = scope.launch {
                try {
                    val snap = _state.value
                    val xPx = currentSurfaceFlingerX(snap)
                    val yPx = currentSurfaceFlingerY(snap)
                    awaitScreenPadPassthrough(controller)
                    markSelfTapSuppression(120L)

                    val daemonMode = UhidDaemonClient.connectedDaemonMode
                    if (daemonMode != null) {
                        UhidDaemonClient.sendCursorSync(xPx, yPx)
                        emitMousePacket(
                            buttonsMask = buttonBit,
                            dx = 0,
                            dy = 0,
                            wheel = 0,
                            pan = 0,
                            channel = UhidPacketChannel.MOUSE,
                            clickPulseLabel = when (buttonBit) {
                                UhidProtocol.MOUSE_BTN_LEFT -> "LMB"
                                UhidProtocol.MOUSE_BTN_RIGHT -> "RMB"
                                UhidProtocol.MOUSE_BTN_MIDDLE -> "MMB"
                                else -> "BTN"
                            }
                        )
                        delay(42)
                        emitMousePacket(
                            buttonsMask = 0,
                            dx = 0,
                            dy = 0,
                            wheel = 0,
                            pan = 0,
                            channel = UhidPacketChannel.MOUSE
                        )
                        delay(30)
                    } else {
                        val a11y = RishPadAccessibilityService.current()
                        updateMainState(syncCursor = true, syncHud = true, forceHud = true) { state ->
                            state.copy(
                                lastClickPulseId = clickIdGen.getAndIncrement(),
                                lastClickLabel = when (buttonBit) {
                                    UhidProtocol.MOUSE_BTN_LEFT -> "LMB"
                                    UhidProtocol.MOUSE_BTN_RIGHT -> "RMB"
                                    UhidProtocol.MOUSE_BTN_MIDDLE -> "MMB"
                                    else -> "BTN"
                                }
                            )
                        }
                        if (a11y != null) {
                            when (buttonBit) {
                                UhidProtocol.MOUSE_BTN_LEFT -> {
                                    val tapDone = CompletableDeferred<Unit>()
                                    a11y.performTapAt(xPx, yPx) {
                                        tapDone.complete(Unit)
                                    }
                                    withTimeoutOrNull(240L) { tapDone.await() }
                                    delay(16)
                                }
                                UhidProtocol.MOUSE_BTN_RIGHT -> {
                                    a11y.performBackAction()
                                    delay(35)
                                }
                                UhidProtocol.MOUSE_BTN_MIDDLE -> {
                                    a11y.performHomeAction()
                                    delay(35)
                                }
                            }
                        } else {
                            delay(35)
                        }
                    }
                } finally {
                    withContext(NonCancellable) {
                        markSelfTapSuppression(45L)
                        if (_state.value.activeButtonsMask == 0 && !screenPadTouchActive) {
                            controller.setScreenPadPassthrough(false)
                        }
                    }
                }
            }
            synchronized(mouseTapLock) {
                pendingTapJobs.remove(buttonBit)?.cancel()
                pendingTapJobs[buttonBit] = tapJob
            }
            return
        }

        // Standard (non-Screen-Pad) tap
        setMouseButton(buttonBit, true)
        val releaseJob = scope.launch {
            delay(55)
            setMouseButton(buttonBit, false)
        }
        synchronized(mouseTapLock) {
            pendingTapJobs.remove(buttonBit)?.cancel()
            pendingTapJobs[buttonBit] = releaseJob
        }
    }

    fun toggleModifier(modBit: Int) {
        val next = _state.value.activeModifiersMask xor modBit
        val heldKeys = synchronized(keyStateLock) { heldKeyDownTimestamps.keys.take(6) }
        updateMainState(syncKeyboard = true) { it.copy(activeModifiersMask = next) }
        emitKeyboardPacket(next, heldKeys, UhidPacketChannel.KEYBOARD)
    }

    fun setModifierHeld(modBit: Int, held: Boolean) {
        ensureAttached()
        val currMask = _state.value.activeModifiersMask
        val nextMask = if (held) currMask or modBit else currMask and modBit.inv()
        val heldKeys = synchronized(keyStateLock) { heldKeyDownTimestamps.keys.take(6) }
        if (nextMask != currMask) {
            updateMainState(syncKeyboard = true) { it.copy(activeModifiersMask = nextMask) }
            emitKeyboardPacket(nextMask, heldKeys, UhidPacketChannel.KEYBOARD)
        }
    }

    /**
     * Gaming-capable press/release key handler supporting arbitrary press durations
     * and simultaneous multi-key holds (6-key HID rollover).
     */
    fun setKeyPressed(
        usageCode: Int,
        pressed: Boolean,
        extraModifierMask: Int = 0,
        displayLabel: String? = null
    ) {
        ensureAttached()
        var heldKeysSnapshot: List<Int>
        var combinedModSnapshot: Int
        var holdDurationMs = 0L
        var shouldDispatchPressSideEffects = false

        synchronized(keyStateLock) {
            if (pressed) {
                val alreadyDown = heldKeyDownTimestamps.containsKey(usageCode)
                if (!alreadyDown) {
                    heldKeyDownTimestamps[usageCode] = System.currentTimeMillis()
                    if (extraModifierMask != 0) {
                        heldKeyExtraMods[usageCode] = extraModifierMask
                    }
                    shouldDispatchPressSideEffects = true
                    if (_state.value.activeModifiersMask != 0) {
                        stickyKeyConsumedByHold = true
                    }
                }
            } else {
                val downAt = heldKeyDownTimestamps.remove(usageCode)
                heldKeyExtraMods.remove(usageCode)
                if (downAt != null) {
                    holdDurationMs = (System.currentTimeMillis() - downAt).coerceAtLeast(1L)
                }
            }

            heldKeysSnapshot = heldKeyDownTimestamps.keys.take(UhidProtocol.MAX_MULTITOUCH_FINGERS)
            val extraCombined = heldKeyExtraMods.values.fold(0) { acc, m -> acc or m }
            val stickyMask = if (!pressed && heldKeysSnapshot.isEmpty() && stickyKeyConsumedByHold) {
                stickyKeyConsumedByHold = false
                0
            } else {
                _state.value.activeModifiersMask
            }
            combinedModSnapshot = stickyMask or extraCombined
            if (!pressed && heldKeysSnapshot.isEmpty() && stickyMask == 0 && _state.value.activeModifiersMask != 0) {
                updateMainState(syncKeyboard = true) { it.copy(activeModifiersMask = 0) }
            }
        }

        val label = if (pressed) {
            displayLabel ?: HidKeyCodes.usageName(usageCode)
        } else if (heldKeysSnapshot.isEmpty()) {
            "REL (${holdDurationMs}ms)"
        } else {
            heldKeysSnapshot.joinToString("+") { HidKeyCodes.usageName(it) }
        }

        updateMainState(syncKeyboard = true) { curr ->
            curr.copy(
                activeHeldKeys = heldKeysSnapshot.toSet(),
                lastHoldDurationMs = if (!pressed && holdDurationMs > 0L) holdDurationMs else curr.lastHoldDurationMs
            )
        }

        emitKeyboardPacket(
            modifierMask = combinedModSnapshot,
            keyCodes = heldKeysSnapshot.take(6),
            channel = UhidPacketChannel.KEYBOARD,
            labelOverride = label
        )

        if (shouldDispatchPressSideEffects) {
            applyKeyToTypedBuffer(usageCode, combinedModSnapshot)
            if (UhidDaemonClient.connectedDaemonMode == null) {
                val curr = _state.value
                RishPadAccessibilityService.current()?.performKeyUsage(
                    usageCode = usageCode,
                    modifierMask = combinedModSnapshot,
                    cursorX = curr.cursorNormX * curr.guiderWidthPx,
                    cursorY = curr.cursorNormY * curr.guiderHeightPx
                )
            }
        }
    }

    fun sendKeyTap(usageCode: Int, extraModifierMask: Int = 0, displayLabel: String? = null) {
        ensureAttached()
        val combinedMod = _state.value.activeModifiersMask or extraModifierMask
        val label = displayLabel ?: HidKeyCodes.usageName(usageCode)

        emitKeyboardPacket(combinedMod, listOf(usageCode), UhidPacketChannel.KEYBOARD, label)
        applyKeyToTypedBuffer(usageCode, combinedMod)

        if (UhidDaemonClient.connectedDaemonMode == null) {
            val curr = _state.value
            RishPadAccessibilityService.current()?.performKeyUsage(
                usageCode = usageCode,
                modifierMask = combinedMod,
                cursorX = curr.cursorNormX * curr.guiderWidthPx,
                cursorY = curr.cursorNormY * curr.guiderHeightPx
            )
        }

        scope.launch {
            delay(45)
            updateMainState(syncKeyboard = true) { it.copy(activeModifiersMask = 0, activeHeldKeys = emptySet()) }
            emitKeyboardPacket(0, emptyList(), UhidPacketChannel.KEYBOARD, "REL")
        }
    }

    fun sendTextAsHid(text: String) {
        if (text.isEmpty()) return
        ensureAttached()
        if (UhidDaemonClient.connectedDaemonMode == null) {
            RishPadAccessibilityService.current()?.injectTextToFocusedNode(text)
        }
        scope.launch {
            text.forEach { ch ->
                val stroke = HidKeyCodes.fromChar(ch)
                if (stroke != null) {
                    emitKeyboardPacket(
                        modifierMask = stroke.modifierMask,
                        keyCodes = listOf(stroke.usageCode),
                        channel = UhidPacketChannel.KEYBOARD,
                        labelOverride = stroke.label
                    )
                    applyKeyToTypedBuffer(stroke.usageCode, stroke.modifierMask, explicitChar = ch)
                    delay(20)
                    emitKeyboardPacket(0, emptyList(), UhidPacketChannel.KEYBOARD, "REL")
                    delay(12)
                }
            }
        }
    }

    fun toggleSignalGenerator() {
        if (_state.value.signalGeneratorRunning) {
            stopSignalGenerator()
        } else {
            startSignalGenerator()
        }
    }

    fun startSignalGenerator() {
        if (simJob?.isActive == true) return
        ensureAttached()
        updateMainState(syncWorkspace = true) { it.copy(signalGeneratorRunning = true) }
        simJob = scope.launch {
            var tick = 0
            while (isActive) {
                val angle = tick * 0.22
                val dx = (cos(angle) * 14.0).roundToInt()
                val dy = (sin(angle * 2.0) * 10.0).roundToInt()
                emitMousePacket(
                    buttonsMask = _state.value.activeButtonsMask,
                    dx = dx,
                    dy = dy,
                    wheel = if (tick % 24 == 0) 1 else 0,
                    pan = 0,
                    channel = UhidPacketChannel.SYNTHETIC_SIM
                )
                tick++
                delay(55)
            }
        }
    }

    fun stopSignalGenerator() {
        simJob?.cancel()
        simJob = null
        updateMainState(syncWorkspace = true) { it.copy(signalGeneratorRunning = false) }
    }

    fun emitBurstSweep() {
        ensureAttached()
        scope.launch {
            for (step in 0 until 18) {
                val angle = (step / 18.0) * 2.0 * PI
                val dx = (cos(angle) * 18.0).roundToInt()
                val dy = (sin(angle) * 18.0).roundToInt()
                emitMousePacket(0, dx, dy, 0, 0, UhidPacketChannel.SYNTHETIC_SIM)
                delay(24)
            }
        }
    }

    fun emitScrollBurst() {
        ensureAttached()
        scope.launch {
            repeat(5) {
                emitMousePacket(0, 0, 0, wheel = -2, pan = 0, channel = UhidPacketChannel.SYNTHETIC_SIM)
                delay(40)
            }
        }
    }

    fun emitDirectUhidDelta(dx: Int, dy: Int, buttonsMask: Int = 0) {
        ensureAttached()
        emitMousePacket(
            buttonsMask = buttonsMask,
            dx = dx.coerceIn(-127, 127),
            dy = dy.coerceIn(-127, 127),
            wheel = 0,
            pan = 0,
            channel = UhidPacketChannel.SYNTHETIC_SIM
        )
    }

    private fun ensureAttached() {
        if (!_state.value.deviceAttached) {
            attachVirtualDevice()
        }
    }

    private fun emitMousePacket(
        buttonsMask: Int,
        dx: Int,
        dy: Int,
        wheel: Int,
        pan: Int,
        channel: UhidPacketChannel,
        clickPulseLabel: String = ""
    ) {
        val prevState = _state.value
        val inScreenPadActive = prevState.screenTrackpadMode && prevState.overlayRunning && screenPadTouchActive
        val skipLiveWheelForScreenPad = inScreenPadActive && (wheel != 0 || pan != 0)

        val report = UhidProtocol.buildMouseHidReport(
            buttonsMask,
            dx,
            dy,
            if (skipLiveWheelForScreenPad) 0 else wheel,
            if (skipLiveWheelForScreenPad) 0 else pan
        )
        val uhidEvent = UhidProtocol.buildInput2Event(report)

        if (!skipLiveWheelForScreenPad || dx != 0 || dy != 0) {
            UhidDaemonClient.sendUhidFrame(uhidEvent)
        }

        val decoded = UhidProtocol.decodeMouseInput2Event(uhidEvent) ?: return
        val w = prevState.guiderWidthPx.coerceAtLeast(100f)
        val h = prevState.guiderHeightPx.coerceAtLeast(100f)
        val maxW = (w - 1f).coerceAtLeast(1f)
        val maxH = (h - 1f).coerceAtLeast(1f)
        val isDiscreteMouseChange = clickPulseLabel.isNotEmpty() ||
            decoded.buttonsMask != prevState.activeButtonsMask ||
            wheel != 0 ||
            pan != 0

        val now = System.currentTimeMillis()
        val shouldFormatHudHex = isDiscreteMouseChange || (now - lastHudEmitMs >= 45L)
        val reportHex = if (shouldFormatHudHex) UhidProtocol.toHex(report) else prevState.lastReportHex

        val curr = updateMainState(
            syncCursor = true,
            syncHud = true,
            forceHud = isDiscreteMouseChange,
            syncWorkspace = decoded.buttonsMask != prevState.activeButtonsMask
        ) { state ->
            val nextX = (state.cursorNormX + decoded.dx / maxW).coerceIn(0f, 1f)
            val nextY = (state.cursorNormY + decoded.dy / maxH).coerceIn(0f, 1f)
            val nextPulseId = if (clickPulseLabel.isNotEmpty()) clickIdGen.getAndIncrement() else state.lastClickPulseId
            val nextPulseLabel = if (clickPulseLabel.isNotEmpty()) clickPulseLabel else state.lastClickLabel
            state.copy(
                cursorNormX = nextX,
                cursorNormY = nextY,
                activeButtonsMask = decoded.buttonsMask,
                lastMouseDx = decoded.dx,
                lastMouseDy = decoded.dy,
                lastWheel = wheel,
                lastReportHex = reportHex,
                scrollAccumulator = state.scrollAccumulator + wheel,
                lastClickPulseId = nextPulseId,
                lastClickLabel = nextPulseLabel
            )
        }

        val curXPx = curr.cursorNormX * maxW
        val curYPx = curr.cursorNormY * maxH

        if (UhidDaemonClient.connectedDaemonMode == null && curr.overlayRunning) {
            val a11y = RishPadAccessibilityService.current()
            if (a11y != null) {
                if (!screenPadDeferredDragActive &&
                    (decoded.buttonsMask and UhidProtocol.MOUSE_BTN_LEFT) != 0 &&
                    (decoded.dx != 0 || decoded.dy != 0)
                ) {
                    a11y.moveDragTo(curXPx, curYPx)
                }
                if (wheel != 0 || pan != 0) {
                    if (inScreenPadActive) {
                        if (!a11y.tryNativeNodeScrollAt(curXPx, curYPx, wheel, pan)) {
                            pendingScreenScrollWheel = (pendingScreenScrollWheel + wheel).coerceIn(-40, 40)
                            pendingScreenScrollPan = (pendingScreenScrollPan + pan).coerceIn(-40, 40)
                        }
                    } else {
                        a11y.queueScrollAt(curXPx, curYPx, wheel, pan)
                    }
                }
            }
        } else if (skipLiveWheelForScreenPad) {
            pendingScreenScrollWheel = (pendingScreenScrollWheel + wheel).coerceIn(-40, 40)
            pendingScreenScrollPan = (pendingScreenScrollPan + pan).coerceIn(-40, 40)
        }

        if (isDiscreteMouseChange || now - lastTelemetryEmitMs >= 60L) {
            val btnDesc = buildString {
                if (decoded.buttonsMask and UhidProtocol.MOUSE_BTN_LEFT != 0) append("L ")
                if (decoded.buttonsMask and UhidProtocol.MOUSE_BTN_MIDDLE != 0) append("M ")
                if (decoded.buttonsMask and UhidProtocol.MOUSE_BTN_RIGHT != 0) append("R ")
            }.trim().ifEmpty { "0" }

            recordFrame(
                eventType = UhidEventType.UHID_INPUT2,
                channel = channel,
                hidReport = report,
                uhidFrame = uhidEvent,
                summary = "MOUSE [btn=$btnDesc dX=${decoded.dx} dY=${decoded.dy} whl=${decoded.wheel}]",
                immediate = isDiscreteMouseChange
            )
        } else {
            _state.update {
                it.copy(
                    packetsSent = it.packetsSent + 1,
                    bytesTransmitted = it.bytesTransmitted + uhidEvent.size
                )
            }
        }
    }

    private fun emitKeyboardPacket(
        modifierMask: Int,
        keyCodes: List<Int>,
        channel: UhidPacketChannel,
        labelOverride: String? = null
    ) {
        val report = UhidProtocol.buildKeyboardHidReport(modifierMask, keyCodes)
        val uhidEvent = UhidProtocol.buildInput2Event(report)
        UhidDaemonClient.sendUhidFrame(uhidEvent)

        val decoded = UhidProtocol.decodeKeyboardInput2Event(uhidEvent) ?: return

        val keyNames = decoded.keyCodes.joinToString("+") { HidKeyCodes.usageName(it) }.ifEmpty { "RELEASE" }
        val modText = HidKeyCodes.modifierLabel(decoded.modifierMask)
        val badge = labelOverride ?: if (modText == "NONE") keyNames else "$modText+$keyNames"

        updateMainState(syncHud = true, forceHud = true, syncKeyboard = true) {
            it.copy(
                lastReportHex = UhidProtocol.toHex(report),
                lastKeyLabel = badge
            )
        }

        recordFrame(
            eventType = UhidEventType.UHID_INPUT2,
            channel = channel,
            hidReport = report,
            uhidFrame = uhidEvent,
            summary = "KBD [mod=$modText keys=$keyNames]",
            immediate = true
        )
    }

    private fun applyKeyToTypedBuffer(usageCode: Int, modifierMask: Int, explicitChar: Char? = null) {
        updateMainState(syncKeyboard = true) { curr ->
            val mappedChar = explicitChar ?: HidKeyCodes.displayCharFor(usageCode, modifierMask)
            val updated = when {
                usageCode == HidKeyCodes.KEY_BACKSPACE -> curr.typedBuffer.dropLast(1)
                usageCode == HidKeyCodes.KEY_ENTER -> (curr.typedBuffer + "\n").takeLast(140)
                usageCode == HidKeyCodes.KEY_SPACE -> (curr.typedBuffer + " ").takeLast(140)
                usageCode == HidKeyCodes.KEY_TAB -> (curr.typedBuffer + "  ").takeLast(140)
                mappedChar != null -> (curr.typedBuffer + mappedChar).takeLast(140)
                else -> (curr.typedBuffer + "[${HidKeyCodes.usageName(usageCode)}]").takeLast(140)
            }
            curr.copy(typedBuffer = updated)
        }
    }

    private fun formatTimestampFast(nowMs: Long): String {
        val offset = TimeZone.getDefault().getOffset(nowMs)
        val localMs = (nowMs + offset).mod(86_400_000L)
        val totalSec = (localMs / 1000L).toInt()
        val ms = (localMs % 1000L).toInt()
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return buildString(12) {
            if (h < 10) append('0'); append(h).append(':')
            if (m < 10) append('0'); append(m).append(':')
            if (s < 10) append('0'); append(s).append('.')
            if (ms < 100) append('0'); if (ms < 10) append('0'); append(ms)
        }
    }

    private fun recordFrame(
        eventType: UhidEventType,
        channel: UhidPacketChannel,
        hidReport: ByteArray,
        uhidFrame: ByteArray,
        summary: String,
        immediate: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        if (immediate || now - lastTelemetryEmitMs >= 60L) {
            lastTelemetryEmitMs = now
            val record = UhidPacketRecord(
                id = packetIdGen.getAndIncrement(),
                timestamp = formatTimestampFast(now),
                eventType = eventType,
                channel = channel,
                reportHex = if (hidReport.isEmpty()) "--" else UhidProtocol.toHex(hidReport, 16),
                uhidFrameHex = UhidProtocol.toHex(uhidFrame, 20),
                decodedSummary = summary
            )
            val snapshot = synchronized(telemetryLock) {
                telemetryRing.addFirst(record)
                while (telemetryRing.size > 80) {
                    telemetryRing.removeLast()
                }
                telemetryRing.toList()
            }
            _telemetryLog.value = snapshot
        }
        _state.update { curr ->
            curr.copy(
                packetsSent = curr.packetsSent + 1,
                bytesTransmitted = curr.bytesTransmitted + uhidFrame.size
            )
        }
    }
}
