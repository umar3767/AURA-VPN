package dev.aura

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import kotlinx.coroutines.*
import java.io.File
import java.io.FileDescriptor
import java.util.concurrent.TimeUnit

/** One child per attempt. A private filesystem socket transports management and SCM_RIGHTS. */
class Engine(private val service: TunnelService, private val target: String) {
    private val session = Session()
    private var address = ""
    private var mtu = 0
    private var pending: FileDescriptor? = null

    suspend fun run(server: Server, connected: suspend () -> Unit) = withContext(Dispatchers.IO) {
        val path = File(service.cacheDir, "mgmt-${System.nanoTime()}")
        val lib = service.applicationInfo.nativeLibraryDir
        val deadline = SystemClock.elapsedRealtime() + 25000
        try {
            LocalSocket().use { listener ->
                listener.bind(LocalSocketAddress(path.path, LocalSocketAddress.Namespace.FILESYSTEM))
                // LocalServerSocket shares listener's descriptor. LocalSocket owns its lifetime.
                val socket = LocalServerSocket(listener.fileDescriptor)
                val child = ProcessBuilder("$lib/libovpnexec.so", "--config", "stdin").apply {
                    environment()["LD_LIBRARY_PATH"] = lib
                    environment()["TMPDIR"] = service.cacheDir.absolutePath
                    redirectErrorStream(true)
                    redirectOutput(File("/dev/null"))
                }.start()
                try {
                    child.outputStream.bufferedWriter().use {
                        it.write("management ${path.path} unix\nmanagement-client\nmanagement-hold\n")
                        it.write(server.profile)
                    }
                    awaitData(listener.fileDescriptor, child, deadline)
                    socket.accept().use { peer ->
                        check(peer.peerCredentials.uid == android.os.Process.myUid())
                        communicate(peer, child, deadline, connected)
                    }
                } finally {
                    session.stop()
                    child.destroy()
                    if (!child.waitFor(500, TimeUnit.MILLISECONDS)) child.destroyForcibly()
                }
            }
        } finally {
            pending?.let { Os.close(it) }
            path.delete()
        }
        Unit
    }

    private suspend fun awaitData(descriptor: FileDescriptor, child: Process, deadline: Long) {
        val poll = arrayOf(StructPollfd().apply {
            fd = descriptor
            events = OsConstants.POLLIN.toShort()
        })
        while (true) {
            currentCoroutineContext().ensureActive()
            check(child.isAlive && (session.online || SystemClock.elapsedRealtime() < deadline))
            if (Os.poll(poll, 250) > 0) return
        }
    }

    private suspend fun communicate(peer: LocalSocket, child: Process, deadline: Long,
                                    connected: suspend () -> Unit) {
        val data = ByteArray(4096)
        val input = peer.inputStream
        val buffer = StringBuilder()
        while (!session.stopped) {
            awaitData(peer.fileDescriptor, child, deadline)
            val size = input.read(data)
            check(size > 0)
            peer.ancillaryFileDescriptors?.forEach {
                check(pending == null)
                pending = it
            }
            buffer.append(String(data, 0, size, Charsets.US_ASCII))
            require(buffer.length <= 16384)
            while ('\n' in buffer) {
                currentCoroutineContext().ensureActive()
                val end = buffer.indexOf("\n")
                val line = buffer.substring(0, end).trimEnd()
                buffer.delete(0, end + 1)
                when {
                    line.startsWith(">HOLD:") -> peer.send("state on\nhold release")
                    line.startsWith(">NEED-OK:") -> respond(peer, line)
                    line.startsWith(">STATE:") -> {
                        val before = session.online
                        session.state(line.substringAfter(':'))
                        if (session.stopped) return
                        if (!before && session.online) connected()
                    }
                    line.startsWith(">PASSWORD:") || line.startsWith(">FATAL:") ||
                        line.startsWith("ERROR:") -> error("Engine rejected session")
                }
            }
        }
    }

    private fun LocalSocket.send(command: String) = outputStream.write("$command\n".toByteArray())

    private fun respond(peer: LocalSocket, line: String) {
        val token = line.substringAfter("'").substringBefore("'")
        val info = line.substringAfter(" MSG:")
        val reply = "needok '$token' ok"
        when (token) {
            "PROTECTFD" -> {
                val fd = checkNotNull(pending)
                pending = null
                try {
                    ParcelFileDescriptor.dup(fd).use { check(service.protect(it.fd)) }
                    session.protected = true
                } finally { Os.close(fd) }
            }
            "IFCONFIG" -> {
                val parts = info.split(' ')
                address = parts[0]
                mtu = parts[2].toInt()
                require(mtu in 576..9000)
            }
            "PERSIST_TUN_ACTION" -> return peer.send("needok '$token' OPEN_BEFORE_CLOSE")
            "OPENTUN" -> {
                check(info == "tun" && session.protected && !session.tunnel)
                service.establish(target, address, mtu).use {
                    peer.setFileDescriptorsForSend(arrayOf(it.fileDescriptor))
                    try { peer.send(reply) } finally { peer.setFileDescriptorsForSend(null) }
                }
                session.tunnel = true
                return
            }
            // Routes and DNS are local policy. IPv6 is blocked by VpnService.
            "ROUTE", "ROUTE6", "IFCONFIG6", "DNSSERVER", "DNS6SERVER", "DNSDOMAIN" -> Unit
            else -> error("Unsupported management request")
        }
        peer.send(reply)
    }
}
