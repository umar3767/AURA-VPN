package dev.aura

import android.net.Network
import android.os.SystemClock
import kotlinx.coroutines.*
import java.net.InetSocketAddress
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class Discovery {
    private var cached = emptyList<Server>()
    private var saved = 0L
    private val wins = mutableMapOf<String, Int>()
    private val losses = mutableMapOf<String, Int>()

    fun record(server: Server, success: Boolean) {
        val history = if (success) wins else losses
        history[server.id] = (history[server.id] ?: 0) + 1
    }

    private fun fetch(network: Network): List<Server> {
        val conn = network.openConnection(URL("https://www.vpngate.net/api/iphone/")) as HttpsURLConnection
        try {
            conn.connectTimeout = 7000
            conn.readTimeout = 9000
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            check(conn.responseCode == 200 && conn.contentLengthLong <= Gate.LIMIT)
            return Gate.parse(conn.inputStream.use { it.bounded(Gate.LIMIT) }.toString(Charsets.UTF_8))
                .also { check(it.isNotEmpty()) }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun select(network: Network, tried: Set<String>): Probe = withContext(Dispatchers.IO) {
        if (!fresh(SystemClock.elapsedRealtime() - saved) || cached.isEmpty()) {
            val updated = fetch(network)
            ensureActive()
            cached = updated
            saved = SystemClock.elapsedRealtime()
        }
        val candidates = cached.filterNot { it.id in tried }.shuffled()
            .sortedByDescending { wins[it.id] ?: 0 }.take(24)
        val measured = candidates.chunked(8).flatMap { batch ->
            ensureActive()
            batch.map { server ->
                async {
                    val elapsed = try {
                        network.socketFactory.createSocket().use {
                            val start = SystemClock.elapsedRealtime()
                            it.connect(InetSocketAddress(server.ip, server.port), 1500)
                            SystemClock.elapsedRealtime() - start
                        }
                    } catch (_: java.io.IOException) { -1L }
                    Probe(server, elapsed, wins[server.id] ?: 0, losses[server.id] ?: 0)
                }
            }.awaitAll()
        }
        rank(measured).firstOrNull() ?: run {
            cached = emptyList()
            error("No TCP endpoint")
        }
    }
}
