package com.sukot.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.ProxyInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class MiliVpnService : VpnService() {

    companion object {
        private const val TAG = "MiliVpnService"
        private const val ACTION_START = "com.sukot.vpn.START"
        private const val ACTION_STOP = "com.sukot.vpn.STOP"
        private const val ACTION_REFRESH_NOTIFICATION = "com.sukot.vpn.REFRESH_NOTIFICATION"
        private const val CHANNEL_ID = "sukot"
        private const val NOTIFICATION_ID = 1

        // Sukot stability guard tuning.
        private const val KEEP_ALIVE_INTERVAL_S = 45
        private const val VERIFY_FAILURES_BEFORE_RESTART = 4
        private const val RESTART_MIN_INTERVAL_MS = 90_000L

        private const val TUN_IPV4 = "10.10.14.1"
        private const val TUN_IPV6 = "fd66:b9b:10:14::1"
        private const val TUN_DNS = "10.10.14.2"
        private const val LOCAL_HTTP_PROXY_PORT = 10808

        fun start(context: Context) {
            val intent = Intent(context, MiliVpnService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        // Re-posts the status notification, e.g. once notification permission is granted
        // (a notification posted before the grant was dropped and isn't shown later).
        fun refreshNotification(context: Context) {
            if (CoreManager.state == CoreManager.State.DISCONNECTED) return
            context.startService(Intent(context, MiliVpnService::class.java).setAction(ACTION_REFRESH_NOTIFICATION))
        }

        fun stop(context: Context) {
            if (CoreManager.state == CoreManager.State.DISCONNECTED) return
            context.startService(Intent(context, MiliVpnService::class.java).setAction(ACTION_STOP))
        }
    }

    private var tun: ParcelFileDescriptor? = null
    private val worker = Executors.newSingleThreadExecutor()

    /** Samples traffic and refreshes the notification once a second while connected. */
    private val ticker = Executors.newSingleThreadScheduledExecutor()
    private var tick: ScheduledFuture<*>? = null
    private var remark = ""

    // Stability guard (Sukot): every ~45 s a silent probe runs through the tunnel. If the
    // tunnel went dead while the physical network is fine (the classic silent drop behind
    // CGNAT/Doze, which users experience as "it disconnects every ~10 minutes"), the core
    // is rebuilt automatically — fresh TUN, fresh sockets, no user action needed.
    @Volatile
    private var keepAliveTick = 0
    private var keepAlive: ScheduledFuture<*>? = null
    private var lastRestartAt = 0L
    private var verifyFailures = 0

    private val verifier = Executors.newSingleThreadScheduledExecutor()
    private val verification = VerificationState()
    private var verificationTimer: ScheduledFuture<*>? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var physicalNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var defaultNetwork: Network? = null
    private var defaultLinkProperties: NetworkLinkSnapshot? = null

    private data class NetworkLinkSnapshot(
        val interfaceName: String?,
        val addresses: List<String>,
        val routes: List<String>,
        val dns: List<String>,
        val domains: String?,
        val mtu: Int,
    ) {
        constructor(properties: LinkProperties) : this(
            properties.interfaceName,
            properties.linkAddresses.map { it.toString() },
            properties.routes.map { it.toString() },
            properties.dnsServers.map { it.hostAddress ?: it.toString() },
            properties.domains,
            properties.mtu,
        )
    }

    /** Set by Stop, so a start it interrupts (e.g. waiting for Psiphon or Tor) isn't reported as a failure. */
    @Volatile
    private var stopRequested = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopRequested = true
            // Don't wait behind a start that is waiting for the exit (Psiphon / Tor).
            ExitProcess.stop()
            worker.execute { stopVpn() }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_REFRESH_NOTIFICATION) {
            val connected = CoreManager.state == CoreManager.State.CONNECTED
            notify(buildNotification(ConfigStore.loadOptions(this).remark, connected))
            return START_STICKY
        }
        // ACTION_START from the app/tile, or android.net.VpnService / null from always-on VPN.
        val options = ConfigStore.loadOptions(this)
        startForegroundCompat(buildNotification(options.remark, connected = false))
        stopRequested = false
        worker.execute { startVpn() }
        return START_STICKY
    }

    override fun onRevoke() {
        stopRequested = true
        worker.execute { stopVpn() }
    }

    override fun onDestroy() {
        stopRequested = true
        if (CoreManager.state != CoreManager.State.DISCONNECTED) {
            shutdownCore()
            CoreManager.setState(CoreManager.State.DISCONNECTED)
        }
        worker.shutdown()
        ticker.shutdownNow()
        verifier.shutdownNow()
        super.onDestroy()
    }

    private fun startVpn() {
        if (!CoreManager.beginVpnStart()) {
            CoreManager.setState(CoreManager.State.DISCONNECTED, "Stop the scanner before starting the VPN")
            stopSelfCompat()
            return
        }
        val config = ConfigStore.loadConfig(this)?.let { CoreLog.attach(this, it) }
        if (config == null) {
            fail("No configuration found. Open the app and connect once.")
            return
        }
        val options = ConfigStore.loadOptions(this)
        try {
            CoreManager.initEnv(this)
            // Restarting with a new config: tear down the previous session first.
            shutdownCore()
            CoreLog.clear(this)
            // Before the exit, which may connect through it.
            if (options.browserDialer) BrowserDialer.start(this)

            if (options.proxyOnly) {
                // Proxy mode: no TUN device; fd 0 tells the library not to use one.
                CoreManager.controller.start(config, 0)
                startExit(options)
                onCoreStarted(options)
                return
            }

            val builder = Builder()
                .setSession(options.remark)
                .setMtu(options.mtu)
                .addAddress(TUN_IPV4, 30)
                .addRoute("0.0.0.0", 0)
                .addDnsServer(TUN_DNS)
            // Always capture IPv6 so it cannot leak around the tunnel; the core
            // decides whether IPv6 is actually used (see the DNS queryStrategy).
            builder.addAddress(TUN_IPV6, 126).addRoute("::", 0)
            applyPerAppRules(builder, options)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
                if (options.appendHttpProxy) {
                    builder.setHttpProxy(
                        ProxyInfo.buildDirectProxy("127.0.0.1", LOCAL_HTTP_PROXY_PORT),
                    )
                }
            }
            builder.setConfigureIntent(openAppIntent())

            val fd = builder.establish()
                ?: throw IllegalStateException("VPN permission was not granted")
            tun = fd

            CoreManager.controller.start(config, fd.fd)
            startExit(options)
            onCoreStarted(options)
        } catch (e: Exception) {
            if (stopRequested) {
                shutdownCore() // stopVpn, queued next, finishes the stop
                return
            }
            Log.e(TAG, "Failed to start VPN", e)
            fail(e.message ?: e.toString())
        }
    }

    /**
     * Psiphon / Tor: started once Xray is up, since as an exit it reaches its servers through
     * Xray's psiphon-in / tor-in inbound (the Psiphon / Tor types connect directly). Blocks
     * until it's ready (the state stays Connecting).
     */
    private fun startExit(options: ConfigStore.Options) {
        val exit = options.exit ?: return
        ExitProcess.onExit = { message ->
            Log.w(TAG, "Exit ($exit) stopped: $message")
            worker.execute { if (CoreManager.state != CoreManager.State.DISCONNECTED) fail(message) }
        }
        when (exit) {
            "psiphon" -> PsiphonExit.start(this, options.exitRegion, options.exitDirect, options.psiphonConfig)
            "tor" -> TorExit.start(this, options.exitRegion, options.exitDirect, options.torBridge, options.torCustomBridges)
            else -> throw IllegalStateException("Unknown exit: $exit")
        }
    }

    private fun onCoreStarted(options: ConfigStore.Options) {
        if (stopRequested) return
        remark = options.remark
        verifyFailures = 0
        startTicker()
        startKeepAlive()
        if (options.verifyConnection) {
            verification.start()
            watchNetwork()
            checkConnection()
        } else {
            CoreManager.setState(CoreManager.State.CONNECTED)
            notify(buildNotification(remark, connected = true))
        }
    }

    private fun dispatchToWorker(action: () -> Unit) {
        try {
            worker.execute(action)
        } catch (e: RejectedExecutionException) {
            if (!stopRequested) Log.w(TAG, "VPN worker rejected an action", e)
        }
    }

    private fun watchNetwork() {
        val manager = getSystemService(ConnectivityManager::class.java)
        val physicalNetworks = PhysicalNetworks(
            manager.allNetworks.mapNotNull { network ->
                val caps = manager.getNetworkCapabilities(network)
                if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true ||
                    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) {
                    null
                } else {
                    network to manager.getLinkProperties(network)?.let(::NetworkLinkSnapshot)
                }
            }.toMap()
        )
        val physicalCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                dispatchToWorker {
                    if (physicalNetworkCallback !== this) return@dispatchToWorker
                    if (physicalNetworks.available(network) && verification.enabled) checkConnection(delayMs = 500)
                }
            }

            override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
                val snapshot = NetworkLinkSnapshot(properties)
                dispatchToWorker {
                    if (physicalNetworkCallback !== this) return@dispatchToWorker
                    if (physicalNetworks.linkChanged(network, snapshot) && verification.enabled) checkConnection(delayMs = 500)
                }
            }

            override fun onLost(network: Network) {
                dispatchToWorker {
                    if (physicalNetworkCallback !== this) return@dispatchToWorker
                    if (physicalNetworks.lost(network) && verification.enabled) checkConnection(delayMs = 500)
                }
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        physicalNetworkCallback = physicalCallback
        try {
            manager.registerNetworkCallback(request, physicalCallback)
        } catch (e: RuntimeException) {
            physicalNetworkCallback = null
            throw IllegalStateException("Cannot monitor underlying network changes", e)
        }
        val active = manager.activeNetwork
        if (active != null && manager.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) != true) {
            defaultNetwork = active
            defaultLinkProperties = manager.getLinkProperties(active)?.let(::NetworkLinkSnapshot)
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (manager.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) return
                dispatchToWorker {
                    if (networkCallback !== this || defaultNetwork == network) return@dispatchToWorker
                    defaultNetwork = network
                    defaultLinkProperties = null
                    if (verification.enabled) checkConnection(delayMs = 500)
                }
            }

            override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
                dispatchToWorker {
                    if (networkCallback !== this || defaultNetwork != network) return@dispatchToWorker
                    val previous = defaultLinkProperties
                    val current = NetworkLinkSnapshot(properties)
                    defaultLinkProperties = current
                    if (previous != null && previous != current && verification.enabled) {
                        checkConnection(delayMs = 500)
                    }
                }
            }

            override fun onLost(network: Network) {
                dispatchToWorker {
                    if (networkCallback !== this || defaultNetwork != network) return@dispatchToWorker
                    defaultNetwork = null
                    defaultLinkProperties = null
                    if (verification.enabled) checkConnection(delayMs = 500)
                }
            }
        }
        networkCallback = callback
        try {
            manager.registerDefaultNetworkCallback(callback)
        } catch (e: RuntimeException) {
            networkCallback = null
            throw IllegalStateException("Cannot monitor network changes", e)
        }
    }

    private fun checkConnection(delayMs: Long = 0) {
        if (!verification.enabled || stopRequested) return
        verifyFailures = 0
        verification.request()
        verificationTimer?.cancel(false)
        verificationTimer = null
        CoreManager.setState(CoreManager.State.CONNECTING)
        CoreManager.setDetail("Checking connection…")
        notify(buildNotification(remark, connected = false))
        if (!verification.inFlight) scheduleVerification(delayMs)
    }

    private fun scheduleVerification(delayMs: Long) {
        val generation = verification.generation
        try {
            verificationTimer = verifier.schedule({
                dispatchToWorker {
                    if (stopRequested || !verification.begin(generation)) return@dispatchToWorker
                    verificationTimer = null
                    try {
                        verifier.execute {
                            var failure: Exception? = null
                            try {
                                if (CoreManager.controller.measureDelay(CoreManager.DEFAULT_TEST_URL) < 0) {
                                    throw IllegalStateException("Internet check returned no delay")
                                }
                            } catch (e: Exception) {
                                failure = e
                            }
                            dispatchToWorker { finishVerification(generation, failure) }
                        }
                    } catch (e: RejectedExecutionException) {
                        verification.finish(generation, false)
                        if (!stopRequested) fail("Could not run the internet check: ${e.message}")
                    }
                }
            }, delayMs, TimeUnit.MILLISECONDS)
        } catch (e: RejectedExecutionException) {
            if (!stopRequested) fail("Could not schedule the internet check: ${e.message}")
        }
    }

    private fun finishVerification(generation: Long, failure: Exception?) {
        val result = verification.finish(generation, failure == null)
        if (stopRequested) return
        when (result) {
            VerificationState.Result.Ignored -> Unit
            VerificationState.Result.Connected -> {
                CoreManager.setState(CoreManager.State.CONNECTED)
                notify(buildNotification(remark, connected = true))
            }
            is VerificationState.Result.Retry -> {
                if (!result.stale) {
                    verifyFailures++
                    Log.w(TAG, "Connection failed (attempt $verifyFailures); retrying", failure)
                    CoreManager.setDetail("Failed · Retrying…")
                    notify(buildNotification(remark, connected = false))
                    // Four straight failures mean the tunnel itself is dead, not flaky:
                    // rebuild it instead of probing a corpse forever (Sukot stability guard).
                    if (verifyFailures >= VERIFY_FAILURES_BEFORE_RESTART && physicalNetworkAlive() &&
                        restartCore("verification kept failing")
                    ) {
                        return
                    }
                }
                scheduleVerification(result.delayMs)
            }
        }
    }

    private fun stopVerification() {
        verification.stop()
        verificationTimer?.cancel(false)
        verificationTimer = null
        networkCallback?.let {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it)
        }
        physicalNetworkCallback?.let {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it)
        }
        networkCallback = null
        physicalNetworkCallback = null
        defaultNetwork = null
        defaultLinkProperties = null
    }

    private fun applyPerAppRules(builder: Builder, options: ConfigStore.Options) {
        val apps = options.apps.filter { it != packageName }
        // Our own traffic (the core's outbound sockets) must never enter the tunnel.
        if (options.perAppMode == "include" && apps.isNotEmpty()) {
            apps.forEach { addApp { builder.addAllowedApplication(it) } }
        } else {
            builder.addDisallowedApplication(packageName)
            if (options.perAppMode == "exclude") {
                apps.forEach { addApp { builder.addDisallowedApplication(it) } }
            }
        }
    }

    private inline fun addApp(block: () -> Unit) {
        try {
            block()
        } catch (e: PackageManager.NameNotFoundException) {
            // App was uninstalled since it was selected; skip it.
        }
    }

    private fun stopVpn() {
        if (CoreManager.state == CoreManager.State.DISCONNECTED) {
            stopSelfCompat()
            return
        }
        CoreManager.setState(CoreManager.State.DISCONNECTING)
        shutdownCore()
        CoreManager.setState(CoreManager.State.DISCONNECTED)
        stopSelfCompat()
    }

    private fun fail(message: String) {
        shutdownCore()
        CoreManager.setState(CoreManager.State.DISCONNECTED, message)
        stopSelfCompat()
    }

    private fun startTicker() {
        TrafficMeter.reset()
        tick?.cancel(false)
        tick = ticker.scheduleWithFixedDelay({
            if (CoreManager.state != CoreManager.State.CONNECTED &&
                CoreManager.state != CoreManager.State.CONNECTING) return@scheduleWithFixedDelay
            TrafficMeter.sample()
            notify(buildNotification(remark, connected = CoreManager.state == CoreManager.State.CONNECTED))
        }, 1, 1, TimeUnit.SECONDS)
    }

    /**
     * The keep-alive watchdog. A real request through the tunnel every 45 s keeps the
     * carrier's NAT entry warm (idle tunnels are the number one cause of the silent
     * "died after a few minutes" report) and detects a dead tunnel within one interval.
     * A dead tunnel with a healthy physical network triggers [restartCore].
     */
    private fun startKeepAlive() {
        keepAlive?.cancel(false)
        keepAliveTick = 0
        keepAlive = ticker.scheduleWithFixedDelay({
            if (stopRequested || CoreManager.state != CoreManager.State.CONNECTED) {
                return@scheduleWithFixedDelay
            }
            if (++keepAliveTick % KEEP_ALIVE_INTERVAL_S != 0) return@scheduleWithFixedDelay
            try {
                verifier.execute {
                    if (stopRequested || CoreManager.state != CoreManager.State.CONNECTED) return@execute
                    val delay = try {
                        CoreManager.controller.measureDelay(CoreManager.DEFAULT_TEST_URL)
                    } catch (e: Exception) {
                        -1
                    }
                    if (delay >= 0) return@execute
                    // The tunnel did not answer. Only rebuild it when the physical network
                    // itself is reachable; otherwise the probe failure is just the Wi-Fi.
                    if (!physicalNetworkAlive()) return@execute
                    dispatchToWorker { restartCore("keep-alive probe failed") }
                }
            } catch (e: RejectedExecutionException) {
                // The verifier is shutting down; the next tick re-checks.
            }
        }, 1, 1, TimeUnit.SECONDS)
    }

    /**
     * A direct (non-tunnel) reachability check from this process. The app's own traffic
     * never enters the tunnel (applyPerAppRules excludes it), so this is the physical
     * network's health, not the tunnel's.
     */
    private fun physicalNetworkAlive(): Boolean = try {
        val conn = URL("https://www.gstatic.com/generate_204").openConnection()
            as HttpURLConnection
        conn.connectTimeout = 4000
        conn.readTimeout = 4000
        conn.instanceFollowRedirects = false
        conn.useCaches = false
        val ok = conn.responseCode == 204
        conn.disconnect()
        ok
    } catch (e: Exception) {
        false
    }

    /**
     * Rebuilds the whole tunnel (core + TUN + exit) without user interaction. Rate-limited
     * so a genuinely down network cannot cause a restart storm; each restart resets the
     * verification loop through startVpn → onCoreStarted. Returns whether it restarted.
     */
    private fun restartCore(reason: String): Boolean {
        if (stopRequested) return false
        val now = SystemClock.elapsedRealtime()
        if (now - lastRestartAt < RESTART_MIN_INTERVAL_MS) {
            Log.i(TAG, "Auto-reconnect skipped (rate limit): $reason")
            return false
        }
        lastRestartAt = now
        Log.w(TAG, "Auto-reconnecting: $reason")
        CoreManager.setDetail("Auto reconnect")
        shutdownCore()
        CoreManager.setState(CoreManager.State.CONNECTING)
        startVpn()
        return true
    }

    private fun shutdownCore() {
        stopVerification()
        tick?.cancel(false)
        tick = null
        keepAlive?.cancel(false)
        keepAlive = null
        TrafficMeter.reset()
        ExitProcess.stop()
        BrowserDialer.stop()
        try {
            if (CoreManager.controller.isRunning) CoreManager.controller.stop()
        } catch (e: Exception) {
            Log.w(TAG, "stopLoop failed", e)
        }
        try {
            tun?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Closing tun failed", e)
        }
        tun = null
    }

    private fun stopSelfCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    // region notification

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun notify(notification: Notification) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(remark: String, connected: Boolean): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "VPN status", NotificationManager.IMPORTANCE_LOW)
                )
            }
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, MiliVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        if (connected) {
            // Proxy line when collapsed; proxy and direct when expanded.
            val rate = TrafficMeter.rate
            val proxy = "Proxy  ↑ ${TrafficMeter.format(rate.proxyUp)}/s  ↓ ${TrafficMeter.format(rate.proxyDown)}/s"
            val direct = "Direct  ↑ ${TrafficMeter.format(rate.directUp)}/s  ↓ ${TrafficMeter.format(rate.directDown)}/s"
            builder
                .setContentText(proxy)
                .setStyle(Notification.BigTextStyle().bigText("$proxy\n$direct"))
                // Live connection timer in the header: "Sukot · Worker · 01:23".
                .setWhen(CoreManager.connectedAt)
                .setUsesChronometer(true)
        } else {
            val label = if (CoreManager.connectedAt > 0) "Reconnecting" else "Connecting"
            val detail = CoreManager.detail
            builder.setContentText(if (detail == null) "$label…" else "$label · $detail")
        }

        // No title: the header (app name · mode · timer) already says it all.
        return builder
            .setSmallIcon(R.drawable.ic_stat_vpn)
            .setSubText(remark)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(connected)
            .setContentIntent(openAppIntent())
            .addAction(Notification.Action.Builder(null, "Disconnect", stopIntent).build())
            .build()
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    // endregion
}
