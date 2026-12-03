package com.example.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.R
import com.example.uhid.DaemonBridgeMode
import com.example.uhid.ScreenPadPassthroughController
import com.example.uhid.UhidBusEngine
import com.example.uhid.UhidProtocol
import com.example.ui.components.GuiderCursorOverlay
import com.example.ui.components.MouseButtonAndKeyboardBar
import com.example.ui.components.MouseHoldKey
import com.example.ui.components.VirtualKeyboardDeck
import com.example.ui.components.VirtualTrackpadSurface
import com.example.ui.theme.AmberPulse
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.RishPadTheme
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

class FloatingTrackpadService : Service() {

    private lateinit var windowManager: WindowManager
    private var screenPadView: ComposeView? = null
    private var cursorView: ComposeView? = null
    private var trackpadView: ComposeView? = null
    private var keyboardView: ComposeView? = null
    private var screenPadLifecycleOwner: OverlayLifecycleOwner? = null
    private var cursorLifecycleOwner: OverlayLifecycleOwner? = null
    private var trackpadLifecycleOwner: OverlayLifecycleOwner? = null
    private var keyboardLifecycleOwner: OverlayLifecycleOwner? = null
    private var screenPadParams: WindowManager.LayoutParams? = null
    private var cursorParams: WindowManager.LayoutParams? = null
    private var trackpadParams: WindowManager.LayoutParams? = null
    private var keyboardParams: WindowManager.LayoutParams? = null
    private var screenWidthPx by mutableFloatStateOf(1080f)
    private var screenHeightPx by mutableFloatStateOf(1920f)
    private var screenWidthDp by mutableFloatStateOf(360f)
    private var screenHeightDp by mutableFloatStateOf(780f)
    private var cursorWindowOriginX by mutableFloatStateOf(0f)
    private var cursorWindowOriginY by mutableFloatStateOf(0f)
    private var isLandscape by mutableStateOf(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val screenPadPassthroughController = object : ScreenPadPassthroughController {
        override fun setScreenPadPassthrough(passthrough: Boolean) {
            setScreenPadPassthrough(passthrough) {}
        }

        override fun setScreenPadPassthrough(passthrough: Boolean, onCommitted: () -> Unit) {
            val applyTask = Runnable {
                val changed = applyScreenPadPassthroughOnMain(passthrough)
                if (passthrough) {
                    val settleMs = if (changed) 18L else 4L
                    Choreographer.getInstance().postFrameCallback {
                        Choreographer.getInstance().postFrameCallback {
                            mainHandler.postDelayed({ onCommitted() }, settleMs)
                        }
                    }
                } else {
                    onCommitted()
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                applyTask.run()
            } else {
                mainHandler.post(applyTask)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        updateDisplayMetrics()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateDisplayMetrics()
        screenPadParams?.let { params ->
            applyFullscreenOverlayWindowAttributes(params)
            screenPadView?.let { view ->
                runCatching { windowManager.updateViewLayout(view, params) }
            }
        }
        cursorParams?.let { params ->
            applyFullscreenOverlayWindowAttributes(params)
            cursorView?.let { view ->
                runCatching { windowManager.updateViewLayout(view, params) }
            }
        }
        trackpadParams?.let { params ->
            params.x = params.x.coerceIn(0, (screenWidthPx * 0.72f).roundToInt())
            params.y = params.y.coerceIn(0, (screenHeightPx * 0.72f).roundToInt())
            trackpadView?.let { view ->
                runCatching { windowManager.updateViewLayout(view, params) }
            }
        }
        keyboardParams?.let { params ->
            keyboardView?.let { view ->
                runCatching { windowManager.updateViewLayout(view, params) }
            }
        }
    }

    private fun applyFullscreenOverlayWindowAttributes(params: WindowManager.LayoutParams) {
        params.gravity = Gravity.TOP or Gravity.START
        params.x = 0
        params.y = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            params.fitInsetsTypes = 0
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun applyScreenPadPassthroughOnMain(passthrough: Boolean): Boolean {
        val spView = screenPadView ?: return false
        val sParams = screenPadParams ?: return false
        val ws = UhidBusEngine.workspaceState.value
        val active = ws.screenTrackpadMode && ws.overlayRunning
        val effectivePassthrough = passthrough || !active
        val desiredFlags = if (effectivePassthrough) {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }
        val desiredVisibility = when {
            !active -> View.GONE
            effectivePassthrough -> View.INVISIBLE
            else -> View.VISIBLE
        }
        if (sParams.flags != desiredFlags || spView.visibility != desiredVisibility) {
            sParams.flags = desiredFlags
            spView.visibility = desiredVisibility
            runCatching { windowManager.updateViewLayout(spView, sParams) }
            return true
        }
        return false
    }

    private fun updateDisplayMetrics() {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val (wPx, hPx) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width().toFloat() to bounds.height().toFloat()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels.toFloat() to metrics.heightPixels.toFloat()
        }
        screenWidthPx = wPx.coerceAtLeast(360f)
        screenHeightPx = hPx.coerceAtLeast(360f)
        screenWidthDp = screenWidthPx / density
        screenHeightDp = screenHeightPx / density
        isLandscape = screenWidthPx > screenHeightPx
        UhidBusEngine.updateGuiderBounds(screenWidthPx, screenHeightPx)
        UhidBusEngine.syncFromAndroidContext(this, applySensitivityIfSynced = true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            UhidBusEngine.setOverlayRunning(false)
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundCompat()

        if (screenPadView == null && cursorView == null && trackpadView == null && keyboardView == null) {
            attachOverlays()
        }
        UhidBusEngine.setOverlayRunning(true)
        return START_STICKY
    }

    override fun onDestroy() {
        detachOverlays()
        UhidBusEngine.setTrackpadHidden(false)
        UhidBusEngine.setOverlayRunning(false)
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingTrackpadService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.overlay_stop_action), stopIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun attachOverlays() {
        updateDisplayMetrics()

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // 1. Bottom-most Window: Transparent Full-Screen Trackpad Surface (added FIRST so bar, keyboard, and cursor stay on top)
        val sParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).also { applyFullscreenOverlayWindowAttributes(it) }
        screenPadParams = sParams

        val sOwner = OverlayLifecycleOwner().apply { performAttach() }
        screenPadLifecycleOwner = sOwner
        screenPadView = ComposeView(this).apply {
            visibility = View.GONE
            setViewTreeLifecycleOwner(sOwner)
            setViewTreeSavedStateRegistryOwner(sOwner)
            setViewTreeViewModelStoreOwner(sOwner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                RishPadTheme {
                    val wsState by UhidBusEngine.workspaceState.collectAsStateWithLifecycle()
                    val screenPadActive = wsState.screenTrackpadMode && wsState.overlayRunning

                    LaunchedEffect(screenPadActive) {
                        if (screenPadActive) {
                            applyScreenPadPassthroughOnMain(passthrough = false)
                        } else {
                            UhidBusEngine.setScreenPadTouchActive(false)
                            applyScreenPadPassthroughOnMain(passthrough = true)
                        }
                    }

                    if (screenPadActive) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            VirtualTrackpadSurface(
                                compact = false,
                                fillMaxHeightMode = true,
                                transparentScreenMode = true,
                                isScreenPadOverlay = true,
                                sizePreset = wsState.sizePreset,
                                nativeConfig = wsState.nativeConfig,
                                longPressToHoldEnabled = wsState.trackpadLongPressEnabled,
                                twoClickSwipeEnabled = wsState.twoClickSwipeEnabled,
                                multiTouchModeEnabled = wsState.multiTouchModeEnabled,
                                testTagName = "screen_overlay_trackpad"
                            )
                        }
                    }
                }
            }
        }
        windowManager.addView(screenPadView, sParams)
        UhidBusEngine.registerScreenPadController(screenPadPassthroughController)

        // 2. Draggable Floating Trackpad / Compact Control Bar / Minimized Pill (sits ABOVE screenPadView)
        val tParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screenWidthPx * 0.05f).roundToInt()
            y = (screenHeightPx * if (isLandscape) 0.08f else 0.14f).roundToInt()
        }
        trackpadParams = tParams

        val tOwner = OverlayLifecycleOwner().apply { performAttach() }
        trackpadLifecycleOwner = tOwner
        trackpadView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(tOwner)
            setViewTreeSavedStateRegistryOwner(tOwner)
            setViewTreeViewModelStoreOwner(tOwner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                RishPadTheme {
                    FloatingTrackpadCard(
                        isLandscape = isLandscape,
                        screenWidthDp = screenWidthDp,
                        screenHeightDp = screenHeightDp,
                        onDragWindow = { dx, dy ->
                            tParams.x = (tParams.x + dx.roundToInt()).coerceIn(0, (screenWidthPx * 0.85f).roundToInt())
                            tParams.y = (tParams.y + dy.roundToInt()).coerceIn(0, (screenHeightPx * 0.85f).roundToInt())
                            runCatching { windowManager.updateViewLayout(trackpadView, tParams) }
                        },
                        onClose = { stopSelf() }
                    )
                }
            }
        }
        windowManager.addView(trackpadView, tParams)

        // 3. Dedicated Mobile Gboard-style Bottom-Docked Full-Width Keyboard Overlay (100% independent of trackpad hiding)
        val kParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            x = 0
            y = 0
        }
        keyboardParams = kParams

        val kOwner = OverlayLifecycleOwner().apply { performAttach() }
        keyboardLifecycleOwner = kOwner
        keyboardView = ComposeView(this).apply {
            visibility = View.GONE
            setViewTreeLifecycleOwner(kOwner)
            setViewTreeSavedStateRegistryOwner(kOwner)
            setViewTreeViewModelStoreOwner(kOwner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                RishPadTheme {
                    val kbdState by UhidBusEngine.keyboardState.collectAsStateWithLifecycle()
                    val shouldShowKeyboard = kbdState.virtualKeyboardOpen

                    LaunchedEffect(shouldShowKeyboard) {
                        val kbView = keyboardView ?: return@LaunchedEffect
                        if (shouldShowKeyboard) {
                            kParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH
                            kbView.visibility = View.VISIBLE
                            runCatching { windowManager.updateViewLayout(kbView, kParams) }
                        } else {
                            kParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH
                            runCatching { windowManager.updateViewLayout(kbView, kParams) }
                            delay(190)
                            if (!UhidBusEngine.keyboardState.value.virtualKeyboardOpen) {
                                kbView.visibility = View.GONE
                            }
                        }
                    }

                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        VirtualKeyboardDeck(
                            visible = shouldShowKeyboard,
                            activeModifiersMask = kbdState.activeModifiersMask,
                            activeHeldKeys = kbdState.activeHeldKeys,
                            lastHoldDurationMs = kbdState.lastHoldDurationMs,
                            compact = isLandscape,
                            dockedBottom = true,
                            sizePreset = kbdState.sizePreset,
                            nativeConfig = kbdState.nativeConfig,
                            showQuickTextInput = false,
                            onDismissKeyboard = { UhidBusEngine.setVirtualKeyboardOpen(false) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = (920f * kbdState.sizePreset.uiScale).coerceIn(780f, 1120f).dp)
                        )
                    }
                }
            }
        }
        windowManager.addView(keyboardView, kParams)

        // 4. Top-most Non-touchable Virtual Mouse Guider Cursor Overlay (uses graphicsLayer via GuiderCursorOverlay)
        val cParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).also { applyFullscreenOverlayWindowAttributes(it) }
        cursorParams = cParams

        val cOwner = OverlayLifecycleOwner().apply { performAttach() }
        cursorLifecycleOwner = cOwner
        cursorView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(cOwner)
            setViewTreeSavedStateRegistryOwner(cOwner)
            setViewTreeViewModelStoreOwner(cOwner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                cursorWindowOriginX = loc[0].toFloat()
                cursorWindowOriginY = loc[1].toFloat()
            }
            setContent {
                RishPadTheme {
                    val wsState by UhidBusEngine.workspaceState.collectAsStateWithLifecycle()
                    val nativeOsCursorActive =
                        wsState.bridgeMode == DaemonBridgeMode.KERN_UHID &&
                            wsState.preferNativeDefaultCursor &&
                            wsState.kernelInputDeviceId > 0 &&
                            !wsState.multiTouchModeEnabled
                    if (!nativeOsCursorActive) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            GuiderCursorOverlay(
                                stageWidthPx = screenWidthPx,
                                stageHeightPx = screenHeightPx,
                                originOffsetX = cursorWindowOriginX,
                                originOffsetY = cursorWindowOriginY,
                                showCoordPill = wsState.bridgeMode != DaemonBridgeMode.A11Y_BRIDGE,
                                nativeDefaultStyle = true
                            )
                        }
                    }
                }
            }
        }
        windowManager.addView(cursorView, cParams)
    }

    private fun detachOverlays() {
        UhidBusEngine.registerScreenPadController(null)
        UhidBusEngine.setScreenPadTouchActive(false)
        mainHandler.removeCallbacksAndMessages(null)
        screenPadView?.let { runCatching { windowManager.removeView(it) } }
        trackpadView?.let { runCatching { windowManager.removeView(it) } }
        keyboardView?.let { runCatching { windowManager.removeView(it) } }
        cursorView?.let { runCatching { windowManager.removeView(it) } }
        screenPadLifecycleOwner?.performDetach()
        trackpadLifecycleOwner?.performDetach()
        keyboardLifecycleOwner?.performDetach()
        cursorLifecycleOwner?.performDetach()
        screenPadView = null
        trackpadView = null
        keyboardView = null
        cursorView = null
        screenPadParams = null
        cursorParams = null
        trackpadParams = null
        keyboardParams = null
        screenPadLifecycleOwner = null
        trackpadLifecycleOwner = null
        keyboardLifecycleOwner = null
        cursorLifecycleOwner = null
    }

    companion object {
        const val ACTION_STOP = "com.example.overlay.ACTION_STOP"
        private const val CHANNEL_ID = "rishpad_uhid_overlay"
        private const val NOTIFICATION_ID = 4041

        fun start(context: Context) {
            val intent = Intent(context, FloatingTrackpadService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingTrackpadService::class.java))
        }
    }
}

@Composable
private fun FloatingTrackpadCard(
    isLandscape: Boolean,
    screenWidthDp: Float,
    screenHeightDp: Float,
    onDragWindow: (Float, Float) -> Unit,
    onClose: () -> Unit
) {
    val wsState by UhidBusEngine.workspaceState.collectAsStateWithLifecycle()

    // State B: Trackpad Hidden -> Floating pill with independent Trackpad, Screen Pad, and Keyboard toggles
    if (wsState.trackpadHidden) {
        Surface(
            modifier = Modifier
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDragWindow(dragAmount.x, dragAmount.y)
                    }
                }
                .border(
                    width = 1.dp,
                    color = if (wsState.screenTrackpadMode) EmeraldSignal else CyanElectric.copy(alpha = 0.7f),
                    shape = CircleShape
                ),
            color = ObsidianBg.copy(alpha = 0.94f),
            shape = CircleShape,
            shadowElevation = 10.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mouse,
                    contentDescription = "Show floating trackpad",
                    tint = CyanElectric,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { UhidBusEngine.setTrackpadHidden(false) }
                )
                Icon(
                    imageVector = if (wsState.screenTrackpadMode) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = "Toggle screen trackpad",
                    tint = if (wsState.screenTrackpadMode) EmeraldSignal else TextPrimary,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { UhidBusEngine.toggleScreenTrackpadMode() }
                )
                // Keyboard toggle works independently WITHOUT unhiding the trackpad
                Icon(
                    imageVector = Icons.Rounded.Keyboard,
                    contentDescription = stringResource(R.string.cd_keyboard_toggle),
                    tint = if (wsState.virtualKeyboardOpen) EmeraldSignal else TextPrimary,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { UhidBusEngine.toggleVirtualKeyboard() }
                )
                Icon(
                    imageVector = Icons.Rounded.OpenInFull,
                    contentDescription = "Expand floating trackpad",
                    tint = TextMuted,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { UhidBusEngine.setTrackpadHidden(false) }
                )
            }
        }
        return
    }

    // State A: Full-Screen Trackpad Mode Active -> Compact floating top control bar
    if (wsState.screenTrackpadMode) {
        val barWidthDp = (screenWidthDp * 0.92f).coerceIn(290f, 520f)
        Surface(
            modifier = Modifier
                .width(barWidthDp.dp)
                .border(1.dp, EmeraldSignal.copy(alpha = 0.75f), RoundedCornerShape(16.dp)),
            color = ObsidianBg.copy(alpha = 0.92f),
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 14.dp
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianSurfaceElevated)
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                onDragWindow(dragAmount.x, dragAmount.y)
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragIndicator,
                        contentDescription = stringResource(R.string.cd_drag_handle),
                        tint = EmeraldSignal,
                        modifier = Modifier.size(18.dp)
                    )
                    Icon(
                        imageVector = Icons.Rounded.TouchApp,
                        contentDescription = null,
                        tint = EmeraldSignal,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "SCREEN PAD ON",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = EmeraldSignal,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { UhidBusEngine.toggleMultiTouchMode() }
                            .border(
                                1.dp,
                                if (wsState.multiTouchModeEnabled) Color(0xFFA78BFA) else ObsidianOutline,
                                RoundedCornerShape(8.dp)
                            )
                            .testTag("overlay_screen_pad_multitouch_toggle"),
                        color = if (wsState.multiTouchModeEnabled) Color(0xFFA78BFA).copy(alpha = 0.22f) else ObsidianSurfaceHigh,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = "Toggle 10-finger multi-touch mode",
                                tint = if (wsState.multiTouchModeEnabled) Color(0xFFA78BFA) else TextSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "10F",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (wsState.multiTouchModeEnabled) Color(0xFFA78BFA) else TextSecondary
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { UhidBusEngine.setScreenTrackpadMode(false) }
                            .border(1.dp, AmberPulse.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                            .testTag("overlay_exit_screen_pad_button"),
                        color = AmberPulse.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FullscreenExit,
                                contentDescription = "Exit screen trackpad",
                                tint = AmberPulse,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Exit Pad",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AmberPulse
                            )
                        }
                    }
                    IconButton(
                        onClick = { UhidBusEngine.setTrackpadHidden(true) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = stringResource(R.string.cd_minimize_overlay),
                            tint = TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close_overlay),
                            tint = TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Compact mouse buttons + independent keyboard button
                val lmbActive = (wsState.activeButtonsMask and UhidProtocol.MOUSE_BTN_LEFT) != 0
                val mmbActive = (wsState.activeButtonsMask and UhidProtocol.MOUSE_BTN_MIDDLE) != 0
                val rmbActive = (wsState.activeButtonsMask and UhidProtocol.MOUSE_BTN_RIGHT) != 0
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MouseHoldKey(
                        label = "LMB",
                        active = lmbActive,
                        buttonHeight = 36.dp,
                        modifier = Modifier.weight(1f),
                        onPressChange = { down -> UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_LEFT, down) }
                    )
                    MouseHoldKey(
                        label = "MMB",
                        active = mmbActive,
                        buttonHeight = 36.dp,
                        modifier = Modifier.weight(0.75f),
                        onPressChange = { down -> UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_MIDDLE, down) }
                    )
                    MouseHoldKey(
                        label = "RMB",
                        active = rmbActive,
                        buttonHeight = 36.dp,
                        modifier = Modifier.weight(1f),
                        onPressChange = { down -> UhidBusEngine.setMouseButton(UhidProtocol.MOUSE_BTN_RIGHT, down) }
                    )
                    Surface(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { UhidBusEngine.toggleVirtualKeyboard() }
                            .border(
                                1.dp,
                                if (wsState.virtualKeyboardOpen) CyanElectric else ObsidianOutline,
                                RoundedCornerShape(10.dp)
                            ),
                        color = if (wsState.virtualKeyboardOpen) CyanElectric else ObsidianSurfaceHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Keyboard,
                                contentDescription = stringResource(R.string.cd_keyboard_toggle),
                                tint = if (wsState.virtualKeyboardOpen) ObsidianBg else CyanElectric,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "KBD",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (wsState.virtualKeyboardOpen) ObsidianBg else CyanElectric
                            )
                        }
                    }
                }
            }
        }
        return
    }

    // State C: Normal Floating Trackpad Card
    val scale = wsState.sizePreset.uiScale
    val cardWidthDp = if (isLandscape) {
        (screenWidthDp * 0.48f * scale).coerceIn(290f, (screenWidthDp * 0.72f).coerceAtLeast(320f))
    } else {
        (screenWidthDp * 0.88f * scale).coerceIn(280f, (screenWidthDp * 0.96f).coerceAtLeast(320f))
    }
    val maxCardHeightDp = (screenHeightDp * 0.68f).coerceAtLeast(190f)

    Surface(
        modifier = Modifier
            .width(cardWidthDp.dp)
            .heightIn(max = maxCardHeightDp.dp)
            .border(1.dp, ObsidianOutline, RoundedCornerShape(20.dp)),
        color = ObsidianBg.copy(alpha = 0.95f),
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 16.dp
    ) {
        Column(
            modifier = Modifier
                .padding(10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Draggable Title Grip + Screen Pad Mode + Independent Trackpad Hide + Close
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianSurfaceElevated)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onDragWindow(dragAmount.x, dragAmount.y)
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.DragIndicator,
                    contentDescription = stringResource(R.string.cd_drag_handle),
                    tint = CyanElectric,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "RishPad · UHID Guider",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    OverlayHudSubline(bridgeLabel = wsState.bridgeMode.label)
                }
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { UhidBusEngine.toggleMultiTouchMode() }
                        .border(
                            1.dp,
                            if (wsState.multiTouchModeEnabled) Color(0xFFA78BFA) else ObsidianOutline,
                            RoundedCornerShape(8.dp)
                        )
                        .testTag("overlay_multitouch_toggle"),
                    color = if (wsState.multiTouchModeEnabled) Color(0xFFA78BFA).copy(alpha = 0.22f) else ObsidianSurfaceHigh,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "10F",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (wsState.multiTouchModeEnabled) Color(0xFFA78BFA) else TextSecondary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = { UhidBusEngine.setScreenTrackpadMode(true) },
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("overlay_screen_pad_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = stringResource(R.string.cd_screen_trackpad_toggle),
                        tint = CyanElectric,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { UhidBusEngine.setTrackpadHidden(true) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = stringResource(R.string.cd_minimize_overlay),
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close_overlay),
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            VirtualTrackpadSurface(
                compact = true,
                heightDp = if (isLandscape) {
                    (screenHeightDp * 0.34f * scale).coerceIn(96f, 190f).dp
                } else {
                    wsState.sizePreset.floatingTrackpadHeightDp.dp
                },
                sizePreset = wsState.sizePreset,
                nativeConfig = wsState.nativeConfig,
                longPressToHoldEnabled = wsState.trackpadLongPressEnabled,
                twoClickSwipeEnabled = wsState.twoClickSwipeEnabled,
                multiTouchModeEnabled = wsState.multiTouchModeEnabled,
                testTagName = "floating_overlay_trackpad"
            )

            MouseButtonAndKeyboardBar(
                activeButtonsMask = wsState.activeButtonsMask,
                keyboardOpen = wsState.virtualKeyboardOpen,
                onToggleKeyboard = { UhidBusEngine.toggleVirtualKeyboard() },
                compact = true,
                sizePreset = wsState.sizePreset
            )
        }
    }
}

@Composable
private fun OverlayHudSubline(bridgeLabel: String) {
    val hudState by UhidBusEngine.hudState.collectAsStateWithLifecycle()
    Text(
        text = "$bridgeLabel · ${hudState.packetsSent} pkts",
        fontFamily = JetBrainsMonoFamily,
        style = MaterialTheme.typography.labelSmall,
        color = EmeraldSignal
    )
}
