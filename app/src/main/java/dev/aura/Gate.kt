package dev.aura

import java.io.InputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.util.Base64

class Server(val ip: String, val port: Int, val country: String, val profile: String) {
    val id get() = "$ip:$port"
}

fun InputStream.bounded(max: Int): ByteArray {
    val buffer = ByteArray(8192)
    val out = java.io.ByteArrayOutputStream()
    while (true) {
        val n = read(buffer)
        if (n < 0) return out.toByteArray()
        require(out.size() + n <= max)
        out.write(buffer, 0, n)
    }
}

object Gate {
    const val LIMIT = 4 * 1024 * 1024
    const val HEADER = "#HostName,IP,Score,Ping,Speed,CountryLong,CountryShort,NumVpnSessions,Uptime,TotalUsers,TotalTraffic,LogType,Operator,Message,OpenVPN_ConfigData_Base64"
    private val base64 = Base64.getDecoder()
    private val pem = Regex("[A-Za-z0-9+/]{1,96}={0,2}")
    private val ciphers = setOf("AES-128-CBC", "AES-256-GCM", "AES-128-GCM", "CHACHA20-POLY1305")
    private val simple = setOf("nobind", "persist-key", "persist-tun", "resolv-retry infinite",
        "verb 3", "push-peer-info", "remote-cert-tls server", "tls-version-min 1.2")

    fun parse(csv: String): List<Server> {
        require(csv.length <= LIMIT)
        val rows = csv.lineSequence().iterator()
        require(rows.next().trimStart('\uFEFF') == "*vpn_servers")
        require(rows.next().trimEnd(',') == HEADER)
        return rows.asSequence().takeWhile { it != "*" }.take(512).mapNotNull { row ->
            runCatching {
                require(row.length in 30..65536)
                val fields = fields(row)
                require(fields.size == 15)
                val ip = fields[1]
                require(publicIp(ip) && fields[6].matches(Regex("[A-Z]{2}")))
                val raw = base64.decode(fields.last())
                require(raw.size in 1..45000)
                val (port, config) = sanitize(ip, raw.toString(Charsets.UTF_8))
                Server(ip, port, fields[6], config)
            }.getOrNull()
        }.distinctBy { it.id }.take(100).toList()
    }

    private fun fields(row: String): List<String> = buildList {
        var quoted = false
        val field = StringBuilder()
        for (c in row) when {
            c == '"' -> quoted = !quoted
            c == ',' && !quoted -> {
                add(field.toString())
                require(size <= 14)
                field.clear()
            }
            else -> field.append(c)
        }
        require(!quoted)
        add(field.toString())
    }

    private fun publicIp(ip: String): Boolean {
        val parts = ip.split('.')
        require(parts.size == 4 && parts.all { it.toInt() in 0..255 && it.toInt().toString() == it })
        val (a, b, c) = parts.map(String::toInt)
        return a in 1..223 && a != 10 && a != 127 && !(a == 169 && b == 254) &&
            !(a == 100 && b in 64..127) && !(a == 172 && b in 16..31) &&
            !(a == 192 && (b == 168 || b == 0 || b == 88 && c == 99)) &&
            !(a == 198 && (b in 18..19 || b == 51 && c == 100)) &&
            !(a == 203 && b == 0 && c == 113)
    }

    // Never pass the feed through to OpenVPN. Only the validated port, IP and PEMs survive.
    fun sanitize(ip: String, text: String): Pair<Int, String> {
        require(publicIp(ip) && text.length <= 45000 && '\u0000' !in text)
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.iterator()
        val blocks = mutableMapOf<String, String>()
        val flags = mutableSetOf<String>()
        var port = 0
        while (lines.hasNext()) {
            val line = lines.next()
            if (line.isEmpty() || line.startsWith('#') || line.startsWith(';')) continue
            val tokens = line.split(Regex("[ \\t]+"))
            val clean = tokens.joinToString(" ")
            when {
                clean in simple -> Unit
                clean in listOf("client", "dev tun", "proto tcp", "proto tcp-client",
                    "cipher AES-128-CBC", "auth SHA1") -> require(flags.add(clean))
                tokens.first() == "data-ciphers" -> require(tokens.size == 2 &&
                    tokens[1].split(':').all { it in ciphers })
                tokens.first() == "remote" -> {
                    require(tokens.size == 3 && tokens[1] == ip && port == 0)
                    port = tokens[2].toInt()
                    require(port in 1..65535)
                }
                clean in listOf("<ca>", "<cert>", "<key>") -> {
                    val name = clean.drop(1).dropLast(1)
                    require(name !in blocks)
                    val begin = lines.next()
                    val type = begin.removePrefix("-----BEGIN ").removeSuffix("-----")
                    require(begin == "-----BEGIN $type-----")
                    if (name == "key") require(type in listOf("RSA PRIVATE KEY", "PRIVATE KEY"))
                    else require(type == "CERTIFICATE")
                    val data = StringBuilder()
                    while (true) {
                        val part = lines.next()
                        if (part == "-----END $type-----") break
                        require(pem.matches(part))
                        data.append(part)
                    }
                    require(lines.next() == "</$name>")
                    val der = base64.decode(data.toString())
                    require(der.size in 128..8192)
                    if (name != "key") CertificateFactory.getInstance("X.509")
                        .generateCertificate(der.inputStream())
                    if (name == "ca") {
                        // ISRG Root X1, used by opengw.net
                        val hash = MessageDigest.getInstance("SHA-256").digest(der)
                        require(hash.contentEquals(base64.decode("lrzsBiZJdvN0YHeazyjFp8/oo8Cq4RqP/O4FwL3fCMY=")))
                    }
                    blocks[name] = "$clean\n$begin\n" + data.chunked(64).joinToString("\n") +
                        "\n-----END $type-----\n</$name>\n"
                }
                else -> error("Unsupported profile")
            }
        }
        require(port > 0 && "client" in flags && "dev tun" in flags &&
            flags.count { it.startsWith("proto ") } == 1 && blocks.size == 3)
        return port to """
            client
            dev tun
            proto tcp-client
            remote $ip $port
            nobind
            connect-retry-max 1
            connect-timeout 8
            auth SHA1
            data-ciphers AES-256-GCM:AES-128-GCM:AES-128-CBC
            data-ciphers-fallback AES-128-CBC
            remote-cert-tls server
            verify-x509-name opengw.net name
            tls-version-min 1.2
            script-security 0
            allow-compression no
            route-nopull
            ping 10
            ping-restart 40
            verb 1
        """.trimIndent() + "\n" + blocks.values.joinToString("")
    }
}
