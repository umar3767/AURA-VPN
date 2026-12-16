package dev.aura

import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class AuraTest {
    private val ip = "219.100.37.25"
    private val ca = javaClass.getResourceAsStream("/ISRG_Root_X1.pem")!!.bufferedReader().readText().trim()
    // Structural test only. Dummy key bytes cannot establish a tunnel.
    private val sample = """
        client
        dev tun
        proto tcp
        remote $ip 443
        cipher AES-128-CBC
        auth SHA1
        <ca>
        $ca

        </ca>
        <cert>
        $ca
        </cert>
        <key>
        -----BEGIN PRIVATE KEY-----
        ${"A".repeat(256).chunked(64).joinToString("\n")}
        -----END PRIVATE KEY-----
        </key>
    """.trimIndent()

    private fun csv(data: String) = "*vpn_servers\r\n${Gate.HEADER}\r\n" +
        "test,$ip,1,2,3,Japan,JP,1,2,3,4,log,host,\"a,b\",$data\r\n*\r\n"

    @Test fun quotedCsvAndSafeRebuild() {
        val encoded = Base64.getEncoder().encodeToString(sample.toByteArray())
        val result = Gate.parse(csv(encoded)).single()
        assertEquals("$ip:443", result.id)
        assertTrue(result.profile.contains("verify-x509-name opengw.net name"))
        assertTrue(result.profile.contains("remote-cert-tls server"))
        assertTrue(result.profile.contains("tls-version-min 1.2"))
    }

    @Test fun rejectInvalidRecords() {
        assertTrue(Gate.parse(csv("!!")).isEmpty())
        assertTrue(Gate.parse(csv("QUJD")).isEmpty())
        assertTrue(Gate.parse(csv("A".repeat(66000))).isEmpty())
        assertThrows(Exception::class.java) { Gate.parse("<html>") }
        assertThrows(Exception::class.java) { ByteArray(101).inputStream().bounded(100) }
    }

    @Test fun rejectUntrustedDirectives() {
        for (line in listOf("up /bin/sh", "plugin evil", "ca ../ca", "config extra",
            "tls-cert-profile insecure", "remote evil 443", "verify-x509-name bad name",
            "auth-user-pass file", "script-security 2", "management socket unix", "proto udp")) {
            assertThrows(line, Exception::class.java) { Gate.sanitize(ip, "$sample\n$line") }
        }
    }

    @Test fun rejectMalformedBlocksAndDestinations() {
        for (profile in listOf(sample.replace("</ca>", ""), sample.replace("443", "65536"),
            sample.replace(ip, "127.0.0.1"), sample.replace("MIIFaz", "MIIFaa"),
            sample.replace("proto tcp", "proto udp"), sample.replace("<key>", "key /tmp/key"))) {
            assertThrows(Exception::class.java) { Gate.sanitize(ip, profile) }
        }
        for (host in listOf("10.0.0.1", "169.254.169.254", "127.0.0.1", "192.168.1.1", "0xFF")) {
            assertThrows(Exception::class.java) { Gate.sanitize(host, sample.replace(ip, host)) }
        }
    }

    @Test fun reachabilityAndRealSuccess() {
        val s = Server(ip, 443, "JP", "")
        val results = rank(listOf(Probe(s, -1, 9, 0), Probe(s, 20, 0, 1),
            Probe(s, 140, 1, 0), Probe(s, 30, 0, 0)))
        assertEquals(listOf(140L, 30L, 20L), results.map { it.millis })
    }

    @Test fun boundedBackoffAndExpiry() {
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L), (0 until MAX_ATTEMPTS - 1).map(::backoff))
        assertFalse(fresh(-1))
        assertTrue(fresh(899999))
        assertFalse(fresh(900000))
    }

    @Test fun neverFallbackToAll() {
        assertNull(routeTarget("all") { false })
        assertEquals(packages.first(), routeTarget(packages.first()) { true })
        assertThrows(Exception::class.java) { routeTarget(packages.first()) { false } }
        assertThrows(Exception::class.java) { routeTarget("unknown") { true } }
    }

    @Test fun connectionRequiresTunAndEngine() {
        val s = Session()
        s.state("1,TCP_CONNECT,,,,")
        assertFalse(s.online)
        assertThrows(Exception::class.java) { s.state("1,CONNECTED,SUCCESS") }
        s.protected = true
        s.tunnel = true
        assertThrows(Exception::class.java) { s.state("1,CONNECTED,ERROR") }
        s.state("1,CONNECTED,SUCCESS,10.0.0.1")
        assertTrue(s.online)
        s.state("2,RECONNECTING,ping-restart")
        assertFalse(s.online)
        assertTrue(s.stopped)
    }

    @Test fun cancelRejectsLateEvents() {
        val s = Session()
        s.protected = true
        s.tunnel = true
        s.stop()
        assertThrows(Exception::class.java) { s.state("1,CONNECTED,SUCCESS") }
        assertFalse(s.online)
    }
}
