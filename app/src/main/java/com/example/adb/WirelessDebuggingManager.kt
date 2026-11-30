package com.example.adb

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.example.MainActivity
import com.example.R
import com.example.uhid.UhidBusEngine
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class WirelessPairingStage {
    IDLE,
    SEARCHING,
    SERVICE_FOUND,
    PAIRING,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class WirelessDebuggingState(
    val supported: Boolean = false,
    val wirelessAdbEnabled: Boolean = false,
    val stage: WirelessPairingStage = WirelessPairingStage.IDLE,
    val pairingHost: String? = null,
    val pairingPort: Int? = null,
    val connectHost: String? = null,
    val connectPort: Int? = null,
    val statusMessage: String = "Ready for Wireless Debugging pairing"
)

/**
 * Manages Shizuku-style Wireless Debugging discovery (`_adb-tls-pairing._tcp` & `_adb-tls-connect._tcp`)
 * and interactive RemoteInput notification pairing on Android 11+ (API 30+).
 */
object WirelessDebuggingManager {
    const val CHANNEL_ID = "rishpad_wireless_pairing"
    const val NOTIFICATION_ID = 4042
    const val KEY_PAIRING_CODE = "key_pairing_code"
    const val ACTION_PAIRING_REPLY = "com.example.adb.ACTION_PAIRING_REPLY"
    const val ACTION_PAIRING_STOP = "com.example.adb.ACTION_PAIRING_STOP"

    private const val SERVICE_TYPE_PAIRING = "_adb-tls-pairing._tcp"
    private const val SERVICE_TYPE_CONNECT = "_adb-tls-connect._tcp"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(WirelessDebuggingState())
    val state: StateFlow<WirelessDebuggingState> = _state.asStateFlow()

    private var nsdManager: NsdManager? = null
    private var pairingDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var connectDiscoveryListener: NsdManager.DiscoveryListener? = null
    private val registeredServiceCallbacks = mutableListOf<Any>()

    private data class PendingResolve(
        val mgr: NsdManager,
        val info: NsdServiceInfo,
        val onResolved: (NsdServiceInfo) -> Unit
    )

    private val resolveQueue = ConcurrentLinkedQueue<PendingResolve>()
    private val isResolvingLegacy = AtomicBoolean(false)

    fun isSupported(context: Context): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)
    }

    fun refreshSupportAndSystemFlag(context: Context) {
        val supported = isSupported(context)
        val wifiAdbOn = if (supported) {
            runCatching {
                Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0) == 1
            }.getOrDefault(false)
        } else {
            false
        }
        _state.update {
            it.copy(
                supported = supported,
                wirelessAdbEnabled = wifiAdbOn
            )
        }
        if (supported && wifiAdbOn) {
            ensureConnectDiscovery(context.applicationContext)
        }
    }

    fun ensureConnectDiscovery(context: Context) {
        if (!isSupported(context)) return
        if (connectDiscoveryListener != null) return
        val appCtx = context.applicationContext
        val mgr = appCtx.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = mgr
        val listener = createDiscoveryListener(mgr, isPairing = false, context = appCtx)
        connectDiscoveryListener = listener
        runCatching {
            mgr.discoverServices(SERVICE_TYPE_CONNECT, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            connectDiscoveryListener = null
        }
    }

    fun startPairingSession(context: Context) {
        refreshSupportAndSystemFlag(context)
        if (!isSupported(context)) {
            _state.update {
                it.copy(
                    stage = WirelessPairingStage.ERROR,
                    statusMessage = "Wireless Debugging requires Android 11+ with Wi-Fi"
                )
            }
            return
        }

        val appCtx = context.applicationContext
        stopDiscoveryOnly()

        _state.update {
            it.copy(
                stage = WirelessPairingStage.SEARCHING,
                pairingHost = null,
                pairingPort = null,
                statusMessage = "Searching for Wireless Debugging pairing service…"
            )
        }

        postPairingNotification(
            appCtx,
            title = "Searching for pairing service",
            text = "Open Developer options → Wireless debugging → Pair device with pairing code",
            enableReplyInput = false
        )

        startMdnsDiscovery(appCtx)
    }

    fun stopPairingSession(context: Context) {
        val appCtx = context.applicationContext
        stopDiscoveryOnly()
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID)
        _state.update {
            it.copy(
                stage = WirelessPairingStage.IDLE,
                statusMessage = "Pairing stopped"
            )
        }
    }

    fun submitPairingCode(
        context: Context,
        rawCode: String,
        overridePort: Int? = null,
        onComplete: (() -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        val code = rawCode.trim()
        val host = _state.value.pairingHost ?: "127.0.0.1"
        val port = overridePort ?: _state.value.pairingPort

        if (port == null || port <= 0) {
            _state.update {
                it.copy(
                    stage = WirelessPairingStage.ERROR,
                    statusMessage = "Pairing port not found yet — open 'Pair device with pairing code' or enter port"
                )
            }
            postPairingNotification(
                appCtx,
                title = "Pairing port not detected",
                text = "Tap 'Pair device with pairing code' in Wireless debugging first",
                enableReplyInput = true
            )
            onComplete?.invoke()
            return
        }

        scope.launch {
            try {
                _state.update {
                    it.copy(
                        stage = WirelessPairingStage.PAIRING,
                        statusMessage = "Pairing with $host:$port…"
                    )
                }
                postPairingNotification(
                    appCtx,
                    title = "Pairing with Wireless Debugging…",
                    text = "Authenticating TLS 1.3 + SPAKE2 on $host:$port",
                    enableReplyInput = false
                )

                val client = AdbWirelessClient(appCtx)
                when (val pairRes = client.pair(host, port, code)) {
                    is AdbOpResult.Failure -> {
                        _state.update {
                            it.copy(
                                stage = WirelessPairingStage.ERROR,
                                statusMessage = pairRes.error
                            )
                        }
                        postPairingNotification(
                            appCtx,
                            title = "Pairing failed",
                            text = pairRes.error,
                            enableReplyInput = true
                        )
                    }

                    is AdbOpResult.Success -> {
                        _state.update {
                            it.copy(
                                stage = WirelessPairingStage.CONNECTING,
                                statusMessage = "Paired! Connecting to Wireless ADB…"
                            )
                        }
                        postPairingNotification(
                            appCtx,
                            title = "Paired successfully!",
                            text = "Connecting to Wireless Debugging service to start UHID bridge…",
                            enableReplyInput = false
                        )

                        ensureConnectDiscovery(appCtx)
                        var cHost = _state.value.connectHost
                        var cPort = _state.value.connectPort
                        var attempts = 0
                        while ((cHost == null || cPort == null) && attempts < 14) {
                            delay(300)
                            cHost = _state.value.connectHost
                            cPort = _state.value.connectPort
                            attempts++
                        }

                        if (cHost != null && cPort != null) {
                            connectAndStartDaemonInternal(appCtx, cHost, cPort)
                        } else {
                            _state.update {
                                it.copy(
                                    stage = WirelessPairingStage.CONNECTED,
                                    statusMessage = "Paired! Enable Wireless Debugging & tap Connect"
                                )
                            }
                            postPairingNotification(
                                appCtx,
                                title = "Paired with Wireless Debugging",
                                text = "Make sure Wireless Debugging toggle is ON, then tap Connect in RishPad",
                                enableReplyInput = false
                            )
                        }
                    }
                }
            } finally {
                onComplete?.invoke()
            }
        }
    }

    fun connectDirect(context: Context, overridePort: Int? = null) {
        val appCtx = context.applicationContext
        val host = _state.value.connectHost ?: "127.0.0.1"
        val port = overridePort ?: _state.value.connectPort
        if (port == null || port <= 0) {
            ensureConnectDiscovery(appCtx)
            _state.update {
                it.copy(
                    stage = WirelessPairingStage.ERROR,
                    statusMessage = "Wireless Debugging port not discovered yet — toggle Wireless Debugging ON or enter port"
                )
            }
            return
        }
        scope.launch {
            connectAndStartDaemonInternal(appCtx, host, port)
        }
    }

    private suspend fun connectAndStartDaemonInternal(context: Context, host: String, port: Int) {
        _state.update {
            it.copy(
                stage = WirelessPairingStage.CONNECTING,
                statusMessage = "Starting UhidKernelDaemon via $host:$port…"
            )
        }
        val client = AdbWirelessClient(context)
        val apkPath = context.applicationInfo.sourceDir
        when (val connRes = client.connectAndStartUhidDaemon(host, port, apkPath)) {
            is AdbOpResult.Success -> {
                delay(550)
                UhidBusEngine.refreshBridgeStatus()
                UhidBusEngine.attachVirtualDevice()
                _state.update {
                    it.copy(
                        stage = WirelessPairingStage.CONNECTED,
                        statusMessage = connRes.message
                    )
                }
                postPairingNotification(
                    context,
                    title = "Wireless Debugging Connected",
                    text = "UHID / InputManager mouse & keyboard daemon is active",
                    enableReplyInput = false
                )
                stopDiscoveryOnly()
            }

            is AdbOpResult.Failure -> {
                _state.update {
                    it.copy(
                        stage = WirelessPairingStage.ERROR,
                        statusMessage = connRes.error
                    )
                }
                postPairingNotification(
                    context,
                    title = "Wireless Debugging Connect Failed",
                    text = connRes.error,
                    enableReplyInput = false
                )
            }
        }
    }

    private fun startMdnsDiscovery(context: Context) {
        val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = mgr

        val pairingListener = createDiscoveryListener(mgr, isPairing = true, context = context)
        val connectListener = createDiscoveryListener(mgr, isPairing = false, context = context)
        pairingDiscoveryListener = pairingListener
        connectDiscoveryListener = connectListener

        runCatching { mgr.discoverServices(SERVICE_TYPE_PAIRING, NsdManager.PROTOCOL_DNS_SD, pairingListener) }
        runCatching { mgr.discoverServices(SERVICE_TYPE_CONNECT, NsdManager.PROTOCOL_DNS_SD, connectListener) }
    }

    private fun createDiscoveryListener(
        mgr: NsdManager,
        isPairing: Boolean,
        context: Context
    ): NsdManager.DiscoveryListener {
        return object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
            override fun onDiscoveryStarted(serviceType: String?) = Unit
            override fun onDiscoveryStopped(serviceType: String?) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                resolveServiceCompat(mgr, serviceInfo) { resolved ->
                    val host = extractPreferredLocalHostAddress(resolved) ?: return@resolveServiceCompat
                    val port = resolved.port
                    if (port <= 0) return@resolveServiceCompat

                    if (isPairing) {
                        _state.update {
                            it.copy(
                                stage = WirelessPairingStage.SERVICE_FOUND,
                                pairingHost = host,
                                pairingPort = port,
                                statusMessage = "Pairing service found at $host:$port — enter 6-digit code in notification"
                            )
                        }
                        postPairingNotification(
                            context,
                            title = "Pairing service found (port $port)",
                            text = "Tap 'Enter pairing code' and type the 6-digit code shown on screen",
                            enableReplyInput = true
                        )
                    } else {
                        _state.update {
                            it.copy(
                                connectHost = host,
                                connectPort = port,
                                wirelessAdbEnabled = true
                            )
                        }
                    }
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                if (isPairing) {
                    _state.update { curr ->
                        if (curr.stage == WirelessPairingStage.SERVICE_FOUND) {
                            curr.copy(pairingPort = null)
                        } else {
                            curr
                        }
                    }
                }
            }
        }
    }

    private fun resolveServiceCompat(
        mgr: NsdManager,
        serviceInfo: NsdServiceInfo,
        onResolved: (NsdServiceInfo) -> Unit
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            resolveServiceApi34(mgr, serviceInfo, onResolved)
        } else {
            resolveQueue.add(PendingResolve(mgr, serviceInfo, onResolved))
            drainLegacyResolveQueue()
        }
    }

    @Suppress("DEPRECATION")
    private fun drainLegacyResolveQueue() {
        if (!isResolvingLegacy.compareAndSet(false, true)) return
        val next = resolveQueue.poll()
        if (next == null) {
            isResolvingLegacy.set(false)
            return
        }
        runCatching {
            next.mgr.resolveService(next.info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(si: NsdServiceInfo?, errorCode: Int) {
                    isResolvingLegacy.set(false)
                    if (errorCode == NsdManager.FAILURE_ALREADY_ACTIVE) {
                        scope.launch {
                            delay(150)
                            resolveQueue.add(next)
                            drainLegacyResolveQueue()
                        }
                    } else {
                        drainLegacyResolveQueue()
                    }
                }

                override fun onServiceResolved(si: NsdServiceInfo) {
                    isResolvingLegacy.set(false)
                    next.onResolved(si)
                    drainLegacyResolveQueue()
                }
            })
        }.onFailure {
            isResolvingLegacy.set(false)
            drainLegacyResolveQueue()
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun resolveServiceApi34(
        mgr: NsdManager,
        serviceInfo: NsdServiceInfo,
        onResolved: (NsdServiceInfo) -> Unit
    ) {
        val cb = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
            override fun onServiceUpdated(updated: NsdServiceInfo) {
                onResolved(updated)
            }
            override fun onServiceLost() = Unit
            override fun onServiceInfoCallbackUnregistered() = Unit
        }
        registeredServiceCallbacks.add(cb)
        runCatching {
            mgr.registerServiceInfoCallback(serviceInfo, Executors.newSingleThreadExecutor(), cb)
        }
    }

    private fun extractPreferredLocalHostAddress(info: NsdServiceInfo): String? {
        val addrs: List<InetAddress> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses
        } else {
            @Suppress("DEPRECATION")
            listOfNotNull(info.host)
        }
        if (addrs.isEmpty()) return null

        val localIps = getLocalDeviceAddresses()
        val matchingLocalV4 = addrs.firstOrNull { addr ->
            val hostIp = addr.hostAddress
            addr is Inet4Address && (addr.isLoopbackAddress || (hostIp != null && hostIp in localIps))
        }
        val anyV4 = addrs.firstOrNull { it is Inet4Address }
        return (matchingLocalV4 ?: anyV4 ?: addrs.first()).hostAddress
    }

    private fun getLocalDeviceAddresses(): Set<String> {
        val out = mutableSetOf("127.0.0.1")
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return out
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    addrs.nextElement().hostAddress?.let { out.add(it) }
                }
            }
        }
        return out
    }

    private fun stopDiscoveryOnly() {
        val mgr = nsdManager ?: return
        pairingDiscoveryListener?.let { runCatching { mgr.stopServiceDiscovery(it) } }
        connectDiscoveryListener?.let { runCatching { mgr.stopServiceDiscovery(it) } }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            registeredServiceCallbacks.forEach { cb ->
                runCatching { mgr.unregisterServiceInfoCallback(cb as NsdManager.ServiceInfoCallback) }
            }
        }
        registeredServiceCallbacks.clear()
        resolveQueue.clear()
        isResolvingLegacy.set(false)
        pairingDiscoveryListener = null
        connectDiscoveryListener = null
    }

    fun postPairingNotification(
        context: Context,
        title: String,
        text: String,
        enableReplyInput: Boolean
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.wireless_pairing_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.wireless_pairing_channel_desc)
            }
            nm.createNotificationChannel(channel)
        }

        val openAppPi = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopPi = PendingIntent.getBroadcast(
            context,
            11,
            Intent(context, AdbPairingReceiver::class.java).apply { action = ACTION_PAIRING_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openAppPi)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (enableReplyInput) {
            val remoteInput = RemoteInput.Builder(KEY_PAIRING_CODE)
                .setLabel("6-digit pairing code")
                .build()

            val replyIntent = Intent(context, AdbPairingReceiver::class.java).apply {
                action = ACTION_PAIRING_REPLY
            }
            val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val replyPi = PendingIntent.getBroadcast(context, 12, replyIntent, replyFlags)

            val replyAction = NotificationCompat.Action.Builder(
                0,
                "Enter pairing code",
                replyPi
            )
                .addRemoteInput(remoteInput)
                .setAllowGeneratedReplies(false)
                .build()

            builder.addAction(replyAction)
        }

        builder.addAction(0, "Stop", stopPi)
        runCatching { nm.notify(NOTIFICATION_ID, builder.build()) }
    }
}
