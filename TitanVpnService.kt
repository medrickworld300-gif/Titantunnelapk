package com.titan.tunnel.core.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.titan.tunnel.MainActivity
import com.titan.tunnel.R
import com.titan.tunnel.TitanApp
import com.titan.tunnel.core.engine.EngineConfigBuilder
import com.titan.tunnel.core.engine.EngineContext
import com.titan.tunnel.core.engine.EngineFactory
import com.titan.tunnel.core.engine.EngineUnavailableException
import com.titan.tunnel.core.engine.TunnelEngine
import com.titan.tunnel.core.integration.IntegrationRegistry
import com.titan.tunnel.core.integration.IntegrationSpec
import com.titan.tunnel.core.log.LogBus
import com.titan.tunnel.core.model.Profile
import com.titan.tunnel.core.model.TrafficStats
import com.titan.tunnel.core.model.TunnelPhase
import com.titan.tunnel.core.model.TunnelStatus
import com.titan.tunnel.data.AppSettings
import com.titan.tunnel.data.DnsMode
import com.titan.tunnel.data.SplitMode
import com.titan.tunnel.util.Format
import com.titan.tunnel.util.NetProbe
import com.titan.tunnel.util.RootDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class TitanVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.titan.tunnel.action.START"
        const val ACTION_STOP = "com.titan.tunnel.action.STOP"
        const val EXTRA_PROFILE_ID = "profile_id"
        private const val CHANNEL_ID = "titan_tunnel"
        private const val NOTIF_ID = 1
        private const val TAG = "VpnService"
        private const val TUN_ADDRESS_V4 = "10.8.0.2"
        private const val TUN_ADDRESS_V6 = "fd00:8::2"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()

    private var tun: ParcelFileDescriptor? = null
    private var engine: TunnelEngine? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var netCallback: ConnectivityManager.NetworkCallback? = null

    private var connectJob: Job? = null
    private var statsJob: Job? = null
    private var keepAliveJob: Job? = null
    private var reconnectJob: Job? = null

    @Volatile private var networkLost = false
    private var currentProfileId: String? = null

    // ───────────────────────── Cycle de vie ─────────────────────────

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.notif_channel_name), NotificationManager.IMPORTANCE_LOW
        ).apply { setShowBadge(false) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopTunnel()
            ACTION_START -> {
                val id = intent?.getStringExtra(EXTRA_PROFILE_ID)
                promoteToForeground(TunnelPhase.CONNECTING)
                if (id == null) fail(getString(R.string.err_profile_missing)) else launchConnect(id)
            }
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        LogBus.w(TAG, "Permission VPN révoquée par le système")
        stopTunnel()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // ───────────────────────── Connexion ─────────────────────────

    private fun launchConnect(profileId: String) {
        connectJob?.cancel()
        connectJob = scope.launch { mutex.withLock { doConnect(profileId) } }
    }

    private suspend fun doConnect(profileId: String) {
        teardownResources()
        currentProfileId = profileId
        val app = TitanApp.instance
        val settings = app.settingsRepo.settings.first()
        val profile = app.profileRepo.get(profileId)
        if (profile == null) {
            fail(getString(R.string.err_profile_missing)); return
        }

        val previous = VpnController.status.value
        val phase = if (previous.phase == TunnelPhase.RECONNECTING) TunnelPhase.RECONNECTING else TunnelPhase.CONNECTING
        VpnController.status.value = TunnelStatus(phase, profile.name)
        LogBus.i(TAG, "Connexion : ${profile.name} (${profile.protocol.label}, ${profile.server}:${profile.port})")

        preflight(profile)?.let { fail(it); return }

        try {
            val modules = IntegrationRegistry.resolve(
                settings.enabledIntegrations + profile.integrations, settings.integrationHosts
            )
            modules.forEach { LogBus.i("Integration", "${it.name} actif — ${it.tuning.note}".trimEnd(' ', '—')) }

            val keepAlive = (modules.mapNotNull { it.tuning.keepAliveSec } + settings.keepAliveSec).min()
            val mtu = (modules.mapNotNull { it.tuning.mtu } + settings.mtu).min()
            if (settings.dnsMode == DnsMode.DOT) {
                LogBus.w("DNS", "DoT non pris en charge par Xray : repli sur DoH/IP")
            }

            val newEngine = EngineFactory.create(profile)
            engine = newEngine
            val config = EngineConfigBuilder.build(profile, settings, modules, keepAlive)

            if (!newEngine.simulated) {
                tun = buildTun(settings, modules, mtu)
                    ?: throw IllegalStateException(getString(R.string.err_vpn_denied))
            }
            newEngine.start(
                EngineContext(
                    tunFd = tun?.fd ?: -1,
                    configJson = config,
                    protect = { protect(it) },
                    socksPort = settings.socksPort,
                    mtu = mtu
                )
            )

            VpnController.status.value =
                TunnelStatus(TunnelPhase.CONNECTED, profile.name, connectedSince = System.currentTimeMillis())
            LogBus.ok(TAG, "Tunnel actif via ${newEngine.name} (MTU $mtu, keep-alive ${keepAlive}s)")

            if (settings.wakeLock) acquireWakeLock()
            startStatsLoop(newEngine)
            if (!newEngine.simulated) startKeepAlive(settings, keepAlive)
            watchNetwork(settings)
        } catch (e: CancellationException) {
            throw e
        } catch (e: EngineUnavailableException) {
            LogBus.e(TAG, e.message.orEmpty())
            fail(getString(R.string.err_engine_missing))
        } catch (e: Throwable) {
            LogBus.e(TAG, "Échec de connexion : ${e.message}")
            fail(e.message ?: e.javaClass.simpleName)
        }
    }

    /** Vérifie expiration et verrous de la configuration avant d'ouvrir le tunnel. */
    private fun preflight(profile: Profile): String? {
        profile.expiresAt?.let {
            if (it < System.currentTimeMillis()) return getString(R.string.err_expired)
        }
        if (profile.locks.blockRooted && RootDetector.isRooted()) return getString(R.string.err_rooted)
        if (profile.locks.mobileDataOnly && !onCellular()) return getString(R.string.err_mobile_only)
        return null
    }

    private fun onCellular(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    }

    private fun buildTun(
        settings: AppSettings,
        modules: List<IntegrationSpec>,
        mtu: Int
    ): ParcelFileDescriptor? {
        val b = Builder()
            .setSession(getString(R.string.app_name))
            .setMtu(mtu)
            .setBlocking(false)
            .addAddress(TUN_ADDRESS_V4, 30)
            .addRoute("0.0.0.0", 0)
            .setConfigureIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
                )
            )
        if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
        if (settings.ipv6) {
            b.addAddress(TUN_ADDRESS_V6, 126)
            b.addRoute("::", 0)
        }
        settings.dnsIps().forEach { b.addDnsServer(it) }

        // Split tunneling. Les applications des intégrations actives sont toujours tunnelisées.
        val integrationApps = modules.flatMap { it.packages }.toSet()
        when (settings.splitMode) {
            SplitMode.ALLOW_LIST -> {
                val apps = settings.splitPackages + integrationApps
                if (apps.isEmpty()) {
                    LogBus.w("Split", "Liste blanche vide : toutes les applications sont tunnelisées")
                    b.addDisallowedApplication(packageName)
                } else {
                    apps.forEach { runCatching { b.addAllowedApplication(it) } }
                    LogBus.i("Split", "Liste blanche : ${apps.size} application(s)")
                }
            }
            SplitMode.DENY_LIST -> {
                val excluded = (settings.splitPackages - integrationApps) + packageName
                excluded.forEach { runCatching { b.addDisallowedApplication(it) } }
                LogBus.i("Split", "Liste noire : ${excluded.size - 1} application(s) exclue(s)")
            }
            SplitMode.OFF -> b.addDisallowedApplication(packageName)
        }
        return b.establish()
    }

    // ───────────────────────── Surveillance ─────────────────────────

    private fun startStatsLoop(e: TunnelEngine) {
        statsJob?.cancel()
        statsJob = scope.launch {
            var prev = e.totals()
            var prevAt = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(1000)
                val now = SystemClock.elapsedRealtime()
                val cur = e.totals()
                val dt = ((now - prevAt) / 1000.0).coerceAtLeast(0.001)
                val down = ((cur.first - prev.first) / dt).toLong().coerceAtLeast(0)
                val up = ((cur.second - prev.second) / dt).toLong().coerceAtLeast(0)
                prev = cur; prevAt = now
                VpnController.traffic.value = TrafficStats(down, up, cur.first, cur.second)
                updateNotification(down, up)
            }
        }
    }

    private fun startKeepAlive(settings: AppSettings, intervalSec: Int) {
        keepAliveJob?.cancel()
        keepAliveJob = scope.launch {
            var failures = 0
            while (isActive) {
                delay(intervalSec * 1000L)
                val ms = withContext(Dispatchers.IO) { NetProbe.ping(settings.socksPort) }
                if (ms != null) {
                    failures = 0
                } else if (++failures >= 3) {
                    LogBus.w("KeepAlive", "3 sondes sans réponse : tunnel considéré perdu")
                    if (settings.autoReconnect) scheduleReconnect(settings)
                    else fail(getString(R.string.err_tunnel_lost))
                    return@launch
                } else {
                    LogBus.w("KeepAlive", "Sonde sans réponse ($failures/3)")
                }
            }
        }
    }

    private fun watchNetwork(settings: AppSettings) {
        val cm = getSystemService(ConnectivityManager::class.java)
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            private val live = linkedSetOf<Network>()

            override fun onAvailable(network: Network) {
                live += network
                setUnderlyingNetworks(arrayOf(network))
                if (networkLost) {
                    networkLost = false
                    LogBus.i("Réseau", "Réseau rétabli")
                    if (settings.autoReconnect) scheduleReconnect(settings)
                }
            }

            override fun onLost(network: Network) {
                live -= network
                if (live.isEmpty()) {
                    networkLost = true
                    LogBus.w("Réseau", "Connectivité perdue")
                    VpnController.status.update {
                        if (it.phase == TunnelPhase.CONNECTED) it.copy(phase = TunnelPhase.RECONNECTING) else it
                    }
                } else {
                    setUnderlyingNetworks(live.toTypedArray())
                }
            }
        }
        cm.registerNetworkCallback(request, cb)
        netCallback = cb
    }

    private fun scheduleReconnect(settings: AppSettings) {
        val id = currentProfileId ?: return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            VpnController.status.update { it.copy(phase = TunnelPhase.RECONNECTING) }
            LogBus.w(TAG, "Reconnexion dans ${settings.reconnectIntervalSec}s")
            delay(settings.reconnectIntervalSec * 1000L)
            launchConnect(id)
        }
    }

    // ───────────────────────── Arrêt ─────────────────────────

    private fun stopTunnel() {
        reconnectJob?.cancel()
        connectJob?.cancel()
        scope.launch {
            mutex.withLock {
                VpnController.status.update { it.copy(phase = TunnelPhase.DISCONNECTING) }
                teardownResources()
                VpnController.status.value = TunnelStatus(TunnelPhase.DISCONNECTED)
                VpnController.traffic.value = TrafficStats()
                LogBus.i(TAG, "Tunnel arrêté")
            }
            ServiceCompat.stopForeground(this@TitanVpnService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun fail(message: String) {
        scope.launch {
            reconnectJob?.cancel()
            teardownResources()
            VpnController.traffic.value = TrafficStats()
            VpnController.status.value =
                TunnelStatus(TunnelPhase.ERROR, VpnController.status.value.profileName, error = message)
            ServiceCompat.stopForeground(this@TitanVpnService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private suspend fun teardownResources() {
        statsJob?.cancel(); statsJob = null
        keepAliveJob?.cancel(); keepAliveJob = null
        netCallback?.let {
            runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) }
        }
        netCallback = null
        networkLost = false
        runCatching { engine?.stop() }
        engine = null
        runCatching { tun?.close() }
        tun = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TitanTunnel:tunnel").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    // ───────────────────────── Notification ─────────────────────────

    private fun promoteToForeground(phase: TunnelPhase) {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(phase, 0, 0), type)
    }

    private fun updateNotification(down: Long, up: Long) {
        val phase = VpnController.status.value.phase
        getSystemService(NotificationManager::class.java)
            .notify(NOTIF_ID, buildNotification(phase, down, up))
    }

    private fun buildNotification(phase: TunnelPhase, down: Long, up: Long): Notification {
        val status = VpnController.status.value
        val title = getString(
            when (phase) {
                TunnelPhase.CONNECTED -> R.string.notif_title_connected
                TunnelPhase.RECONNECTING -> R.string.notif_title_reconnecting
                else -> R.string.notif_title_connecting
            }
        )
        val text = if (phase == TunnelPhase.CONNECTED) {
            val elapsed = (System.currentTimeMillis() - status.connectedSince) / 1000
            getString(R.string.notif_text, Format.speed(down), Format.speed(up), Format.duration(elapsed))
        } else getString(R.string.notif_wait)

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, TitanVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_vpn_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(status.profileName)
            .setColor(ContextCompat.getColor(this, R.color.titan_cyan))
            .setContentIntent(open)
            .addAction(0, getString(R.string.notif_disconnect), stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }
}
