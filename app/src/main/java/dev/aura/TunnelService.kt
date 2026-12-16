package dev.aura

import android.app.*
import android.content.Context
import android.content.Intent
import android.net.*
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

fun Context.installed(id: String) = runCatching {
    packageManager.getApplicationInfo(id, 0).enabled
}.getOrDefault(false)

class TunnelService : VpnService() {
    companion object {
        const val START = "dev.aura.START"
        const val STOP = "dev.aura.STOP"
        val status = MutableStateFlow(Status(Phase.IDLE))
        private const val CHANNEL = "tunnel"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val manager by lazy { getSystemService(ConnectivityManager::class.java)!! }
    private val notifications by lazy { getSystemService(NotificationManager::class.java)!! }
    private val networks = mutableMapOf<Network, Boolean>()
    private val active = MutableStateFlow<Network?>(null)
    private var job: Job? = null
    private var watching = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                networks[network] = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            } else networks.remove(network)
            choose()
        }

        override fun onLost(network: Network) {
            networks.remove(network)
            choose()
        }

        private fun choose() {
            active.value = networks.entries.maxByOrNull { if (it.value) 1 else 0 }?.key
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != START) {
            finish(Status(Phase.IDLE))
            return START_NOT_STICKY
        }
        if (job != null) return START_NOT_STICKY
        val requested = intent.getStringExtra("route").orEmpty()
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "VPN", NotificationManager.IMPORTANCE_LOW))
        update(Status(Phase.SEARCH, "Проверяем сеть"))
        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
            manager.registerNetworkCallback(request, callback, Handler(mainLooper))
            watching = true
            job = scope.launch {
                try {
                    val discovery = Discovery()
                    active.collectLatest { network ->
                        if (network == null) {
                            update(Status(Phase.RETRY, "Ждём доступную сеть"))
                            delay(60000)
                            error("Offline")
                        }
                        connect(network, requested, discovery)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    finish(Status(Phase.ERROR, "Сеть недоступна или серверы не ответили"))
                }
            }
        } catch (_: Exception) {
            finish(Status(Phase.ERROR, "Не удалось проверить сеть"))
        }
        return START_NOT_STICKY
    }

    private suspend fun connect(network: Network, requested: String, discovery: Discovery) {
        val tried = mutableSetOf<String>()
        var attempts = 0
        while (attempts < MAX_ATTEMPTS) {
            currentCoroutineContext().ensureActive()
            if (prepare(this) != null || runCatching { routeTarget(requested, ::installed) }.isFailure) {
                finish(Status(Phase.ERROR, "Проверьте разрешение VPN и выбранное приложение"))
                return
            }
            if (attempts > 0) {
                update(Status(Phase.RETRY, "Новая попытка · ${attempts + 1} из $MAX_ATTEMPTS"))
                delay(backoff(attempts - 1))
            }
            attempts++
            var selected: Server? = null
            var since = 0L
            try {
                update(Status(Phase.SEARCH, "VPN Gate · проверяем отклик"))
                val probe = discovery.select(network, tried)
                val server = probe.server
                selected = server
                tried.add(server.id)
                val name = "${server.country}  ·  ${server.ip}  ·  ${probe.millis} мс TCP"
                update(Status(Phase.CONNECTING, "Проверяем сертификат", name))
                Engine(this, requested).run(server) {
                    withContext(Dispatchers.Main.immediate) {
                        since = SystemClock.elapsedRealtime()
                        discovery.record(server, true)
                        update(Status(Phase.ONLINE, if (requested == "all") "Всё устройство" else "Только TikTok", name))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Never forward native errors, profiles or keys to logs or notifications.
            }
            currentCoroutineContext().ensureActive()
            if (since != 0L && SystemClock.elapsedRealtime() - since > 60000) {
                attempts = 1
                tried.clear()
            } else selected?.let { discovery.record(it, false) }
        }
        error("Attempts exhausted")
    }

    fun establish(requested: String, ip: String, mtu: Int): ParcelFileDescriptor {
        val target = routeTarget(requested, ::installed)
        val builder = Builder().setSession("AURA VPN").setMtu(mtu)
            .addAddress(ip, 32).addRoute("0.0.0.0", 0)
            .addDnsServer("9.9.9.9").addDnsServer("149.112.112.112")
        // No IPv6 address, DNS, route or allowFamily: Android blocks this family.
        if (target != null) builder.addAllowedApplication(target)
        return checkNotNull(builder.establish())
    }

    private fun update(value: Status) {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1,
            Intent(this, TunnelService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val notice = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.aura).setContentTitle("AURA · ${value.phase.title}")
            .setContentText(value.detail).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "Отключить", stop).build()).build()
        startForeground(1, notice)
        status.value = value
    }

    private fun finish(result: Status) {
        job?.cancel()
        if (watching) manager.unregisterNetworkCallback(callback)
        watching = false
        status.value = result
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        scope.launch { finish(Status(Phase.ERROR, "Разрешение VPN отозвано")) }
    }

    override fun onDestroy() {
        scope.cancel()
        if (watching) manager.unregisterNetworkCallback(callback)
        if (status.value.running) status.value = Status(Phase.IDLE)
        super.onDestroy()
    }
}
