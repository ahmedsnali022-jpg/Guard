package com.ahmed.guard

import android.util.Log
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The SOCKS5 server the forwarder dials. hev-socks5-tunnel hands every TCP and UDP flow
 * it takes off the tunnel to this, and this opens the real connection with protect(), so
 * the traffic leaves through the normal network and comes back through the tunnel.
 * Nothing here decides policy: Guard answers DNS itself; this carries only what the DNS
 * answer already allowed.
 *
 * No authentication: it listens on loopback, inside this app's own process.
 */
class Socks5(
    private val port: Int,
    private val protect: (Socket) -> Boolean,
    private val protectDatagram: (DatagramSocket) -> Boolean,
) {
    private val TAG = "guard.socks5"
    private val running = AtomicBoolean(false)
    private var server: java.net.ServerSocket? = null
    private var accept: Thread? = null

    fun start(): Boolean {
        if (running.get()) return true
        return try {
            server = java.net.ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
            }
            running.set(true)
            accept = Thread({ loop() }, "guard-socks5").also { it.isDaemon = true; it.start() }
            true
        } catch (e: Exception) {
            Log.w(TAG, "start", e)
            false
        }
    }

    fun stop() {
        running.set(false)
        runCatching { server?.close() }
        server = null
        accept?.interrupt()
        accept = null
    }

    private fun loop() {
        while (running.get()) {
            val client = try {
                server?.accept() ?: break
            } catch (e: Exception) {
                if (running.get()) Log.w(TAG, "accept", e)
                break
            }
            Thread({ serve(client) }, "guard-socks5-conn").also { it.isDaemon = true; it.start() }
        }
    }

    private fun serve(client: Socket) {
        try {
            client.tcpNoDelay = true
            val input = DataInputStream(client.getInputStream())
            val out = client.getOutputStream()
            if (!handshake(input, out)) { client.close(); return }
            val request = readRequest(input) ?: run { client.close(); return }
            when (request.command) {
                CMD_CONNECT -> connect(client, out, request)
                CMD_UDP -> associate(client, out)
                else -> { reply(out, REP_COMMAND_UNSUPPORTED, null); client.close() }
            }
        } catch (e: Exception) {
            runCatching { client.close() }
        }
    }

    private class Request(val command: Int, val host: String?, val address: InetAddress?, val port: Int)

    private fun handshake(input: DataInputStream, out: OutputStream): Boolean {
        if (input.read() != 5) return false
        val count = input.read()
        if (count <= 0) return false
        val methods = ByteArray(count).also { input.readFully(it) }
        if (methods.none { (it.toInt() and 0xFF) == 0 }) {
            out.write(byteArrayOf(5, 0xFF.toByte())); out.flush(); return false
        }
        out.write(byteArrayOf(5, 0)); out.flush()
        return true
    }

    private fun readRequest(input: DataInputStream): Request? {
        if (input.read() != 5) return null
        val command = input.read()
        if (input.read() != 0) return null
        val atyp = input.read()
        var address: InetAddress? = null
        var host: String? = null
        when (atyp) {
            1 -> address = InetAddress.getByAddress(ByteArray(4).also { input.readFully(it) })
            3 -> {
                val len = input.read()
                if (len <= 0) return null
                host = String(ByteArray(len).also { input.readFully(it) }, Charsets.US_ASCII)
            }
            4 -> address = InetAddress.getByAddress(ByteArray(16).also { input.readFully(it) })
            else -> return null
        }
        val port = (input.read() shl 8) or input.read()
        return Request(command, host, address, port)
    }

    private fun reply(out: OutputStream, code: Int, bound: InetSocketAddress?) {
        val addr = bound?.address?.address ?: byteArrayOf(0, 0, 0, 0)
        val port = bound?.port ?: 0
        val head = byteArrayOf(5, code.toByte(), 0, 1) + addr + byteArrayOf(
            ((port shr 8) and 0xFF).toByte(),
            (port and 0xFF).toByte(),
        )
        runCatching { out.write(head); out.flush() }
    }

    private fun connect(client: Socket, out: OutputStream, request: Request) {
        val remote = Socket()
        val target = try {
            InetSocketAddress(request.address ?: InetAddress.getByName(request.host), request.port)
        } catch (e: Exception) {
            reply(out, REP_HOST_UNREACHABLE, null); client.close(); return
        }
        val opened = runCatching {
            protect(remote)
            remote.tcpNoDelay = true
            remote.connect(target, 10_000)
            true
        }.getOrDefault(false)
        if (!opened) {
            reply(out, REP_CONNECTION_REFUSED, null)
            runCatching { remote.close() }
            client.close()
            return
        }
        reply(out, REP_SUCCEEDED, remote.localSocketAddress as? InetSocketAddress)
        val up = Thread({ pump(client.getInputStream(), remote.getOutputStream(), remote) }, "guard-socks5-up")
        up.isDaemon = true
        up.start()
        pump(remote.getInputStream(), out, client)
    }

    private fun pump(from: InputStream, to: OutputStream, closeWith: Socket) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = from.read(buf)
                if (n < 0) break
                to.write(buf, 0, n)
                to.flush()
            }
        } catch (e: Exception) {
            // Either side going away ends the flow.
        } finally {
            runCatching { closeWith.close() }
        }
    }

    private fun associate(client: Socket, out: OutputStream) {
        val relay = DatagramSocket()
        if (!protectDatagram(relay)) {
            reply(out, REP_GENERAL_FAILURE, null); client.close(); return
        }
        relay.soTimeout = 60_000
        reply(out, REP_SUCCEEDED, InetSocketAddress(InetAddress.getByName("127.0.0.1"), relay.localPort))
        val clientAddress = client.inetAddress
        val clientPort = client.port
        val buf = ByteArray(65535)
        try {
            while (running.get() && !client.isClosed) {
                val packet = DatagramPacket(buf, buf.size)
                relay.receive(packet)
                if (packet.address.isLoopbackAddress) {
                    val target = parseUdpHeader(packet.data, packet.length) ?: continue
                    runCatching {
                        relay.send(
                            DatagramPacket(
                                target.payload,
                                target.payload.size,
                                target.address ?: InetAddress.getByName(target.host),
                                target.port,
                            )
                        )
                    }
                } else {
                    val header = udpHeader(packet.address, packet.port)
                    val payload = packet.data.copyOfRange(0, packet.length)
                    runCatching {
                        relay.send(
                            DatagramPacket(header + payload, header.size + payload.size, clientAddress, clientPort)
                        )
                    }
                }
            }
        } catch (e: Exception) {
            // A quiet association simply ends.
        } finally {
            runCatching { relay.close() }
            runCatching { client.close() }
        }
    }

    private class UdpTarget(val host: String?, val address: InetAddress?, val port: Int, val payload: ByteArray)

    private fun parseUdpHeader(data: ByteArray, length: Int): UdpTarget? {
        if (length < 10) return null
        if (data[2].toInt() != 0) return null
        var i = 3
        val atyp = data[i].toInt() and 0xFF
        i++
        var address: InetAddress? = null
        var host: String? = null
        when (atyp) {
            1 -> { if (i + 4 > length) return null; address = InetAddress.getByAddress(data.copyOfRange(i, i + 4)); i += 4 }
            3 -> {
                if (i >= length) return null
                val len = data[i].toInt() and 0xFF
                i++
                if (i + len > length) return null
                host = String(data, i, len, Charsets.US_ASCII)
                i += len
            }
            4 -> { if (i + 16 > length) return null; address = InetAddress.getByAddress(data.copyOfRange(i, i + 16)); i += 16 }
            else -> return null
        }
        if (i + 2 > length) return null
        val port = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
        i += 2
        return UdpTarget(host, address, port, data.copyOfRange(i, length))
    }

    private fun udpHeader(address: InetAddress, port: Int): ByteArray {
        val raw = address.address
        val atyp: Byte = if (raw.size == 16) 4 else 1
        return byteArrayOf(0, 0, 0, atyp) + raw + byteArrayOf(
            ((port shr 8) and 0xFF).toByte(),
            (port and 0xFF).toByte(),
        )
    }

    companion object {
        const val CMD_CONNECT = 1
        const val CMD_UDP = 3
        const val REP_SUCCEEDED = 0
        const val REP_GENERAL_FAILURE = 1
        const val REP_HOST_UNREACHABLE = 4
        const val REP_CONNECTION_REFUSED = 5
        const val REP_COMMAND_UNSUPPORTED = 7
    }
}
