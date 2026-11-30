package com.example.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.R
import com.example.uhid.UhidBusEngine
import com.example.ui.components.MouseButtonAndKeyboardBar
import com.example.ui.components.VirtualKeyboardDeck
import com.example.ui.components.VirtualMouseCursor
import com.example.ui.components.VirtualTrackpadSurface
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.RishPadTheme
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlin.math.roundToInt

class FloatingTrackpadService : Service() {

    private lateinit var windowManager: WindowManager
    private var cursorView: ComposeView? = null
    private var trackpadView: ComposeView? = null
    private var cursorLifecycleOwner: OverlayLifecycleOwner? = null
    private var trackpadLifecycleOwner: OverlayLifecycleOwner? = null
    private var trackpadParams: WindowManager.LayoutParams? = null
    private var minimized by mutableStateOf(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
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

        if (cursorView == null && trackpadView == null) {
            attachOverlays()
        }
        UhidBusEngine.setOverlayRunning(true)
        return START_STICKY
    }

    override fun onDestroy() {
        detachOverlays()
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
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        val screenW = metrics.widthPixels.toFloat().coerceAtLeast(360f)
        val screenH = metrics.heightPixels.toFloat().coerceAtLeast(640f)
        UhidBusEngine.updateGuiderBounds(screenW, screenH)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // 1. Non-touchable full-screen Virtual Mouse Guider Cursor Overlay
        val cursorParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )

        val cOwner = OverlayLifecycleOwner().apply { performAttach() }
        cursorLifecycleOwner = cOwner
        cursorView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(cOwner)
            setViewTreeSavedStateRegistryOwner(cOwner)
            setViewTreeViewModelStoreOwner(cOwner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                RishPadTheme {
                    val state by UhidBusEngine.state.collectAsStateWithLifecycle()
                    val nativeOsCursorActive =
                        state.bridgeMode == com.example.uhid.DaemonBridgeMode.KERN_UHID &&
                            state.preferNativeDefaultCursor
                    if (!nativeOsCursorActive) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            VirtualMouseCursor(
                                xPx = state.cursorNormX * screenW,
                                yPx = state.cursorNormY * screenH,
                                activeButtonsMask = state.activeButtonsMask,
                                clickPulseId = state.lastClickPulseId,
                                clickLabel = state.lastClickLabel,
                                showCoordPill = state.bridgeMode != com.example.uhid.DaemonBridgeMode.A11Y_BRIDGE,
                                nativeDefaultStyle = true
                            )
                        }
                    }
                }
            }
        }
        windowManager.addView(cursorView, cursorParams)

        // 2. Draggable Floating Trackpad + Keyboard Button Overlay
        val tParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (metrics.widthPixels * 0.06f).roundToInt()
            y = (metrics.heightPixels * 0.48f).roundToInt()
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
                        minimized = minimized,
                        onToggleMinimize = { minimized = !minimized },
                        onDragWindow = { dx, dy ->
                            tParams.x += dx.roundToInt()
                            tParams.y += dy.roundToInt()
                            runCatching { windowManager.updateViewLayout(trackpadView, tParams) }
                        },
                        onClose = { stopSelf() }
                    )
                }
            }
        }
        windowManager.addView(trackpadView, tParams)
    }

    private fun detachOverlays() {
        cursorView?.let { runCatching { windowManager.removeView(it) } }
        trackpadView?.let { runCatching { windowManager.removeView(it) } }
        cursorLifecycleOwner?.performDetach()
        trackpadLifecycleOwner?.performDetach()
        cursorView = null
        trackpadView = null
        cursorLifecycleOwner = null
        trackpadLifecycleOwner = null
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
    minimized: Boolean,
    onToggleMinimize: () -> Unit,
    onDragWindow: (Float, Float) -> Unit,
    onClose: () -> Unit
) {
    val state by UhidBusEngine.state.collectAsStateWithLifecycle()

    if (minimized) {
        Surface(
            modifier = Modifier
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDragWindow(dragAmount.x, dragAmount.y)
                    }
                }
                .border(1.dp, CyanElectric.copy(alpha = 0.7f), CircleShape),
            color = ObsidianBg.copy(alpha = 0.94f),
            shape = CircleShape,
            shadowElevation = 10.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mouse,
                    contentDescription = "Expand floating trackpad",
                    tint = CyanElectric,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { onToggleMinimize() }
                )
                Icon(
                    imageVector = Icons.Rounded.Keyboard,
                    contentDescription = stringResource(R.string.cd_keyboard_toggle),
                    tint = if (state.virtualKeyboardOpen) EmeraldSignal else TextPrimary,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable {
                            UhidBusEngine.setVirtualKeyboardOpen(true)
                            onToggleMinimize()
                        }
                )
                Icon(
                    imageVector = Icons.Rounded.OpenInFull,
                    contentDescription = "Expand",
                    tint = TextMuted,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { onToggleMinimize() }
                )
            }
        }
        return
    }

    Surface(
        modifier = Modifier
            .width(324.dp)
            .border(1.dp, ObsidianOutline, RoundedCornerShape(20.dp)),
        color = ObsidianBg.copy(alpha = 0.95f),
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 16.dp
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Draggable Title Grip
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
                    Text(
                        text = "${state.bridgeMode.label} · ${state.packetsSent} pkts",
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldSignal
                    )
                }
                IconButton(
                    onClick = onToggleMinimize,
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
                lastDx = state.lastMouseDx,
                lastDy = state.lastMouseDy,
                lastReportHex = state.lastReportHex,
                compact = true,
                testTagName = "floating_overlay_trackpad"
            )

            MouseButtonAndKeyboardBar(
                activeButtonsMask = state.activeButtonsMask,
                keyboardOpen = state.virtualKeyboardOpen,
                onToggleKeyboard = { UhidBusEngine.toggleVirtualKeyboard() },
                compact = true
            )

            VirtualKeyboardDeck(
                visible = state.virtualKeyboardOpen,
                activeModifiersMask = state.activeModifiersMask,
                compact = true,
                showQuickTextInput = false
            )
        }
    }
}
