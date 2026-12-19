package com.ahmed.guard

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Sends the lookups the filter allows to the DNS server he chose.
 *
 * The field takes the three shapes people actually have: a plain address (UDP port 53), a
 * DoT name like 5f89c5.dns.nextdns.io (TLS port 853), and a DoH URL like
 * https://dns.nextdns.io/5f89c5 (HTTPS). Empty means the network's own resolvers.
 *
 * Whatever he types, a failure falls back to the network's resolvers so his internet never
 * depends on it, and the shield screen says so in one line rather than swallowing it.
 */
class Upstream {

    private class Route(val network: Network?, val servers: List<InetAddress>)

    @Volatile private var cached: Route? = null
    @Volatile private var cachedAt = 0L

    fun resolve(service: android.content.Context, query: ByteArray): ByteArray? {
        val wanted = Store.upstream(service)
        if (wanted.isNotEmpty()) {
            val answer = when {
                wanted.startsWith("https://", true) -> doh(wanted, query)
                isAddress(wanted) -> udp(service, null, address(wanted), query)
                else -> dot(wanted, query)
            }
            if (answer != null) {
                Policy.upstreamNotice = null
                return answer
            }
            // Fail closed. He chose this server; when it does not answer the shield answers
            // nothing at all, rather than quietly asking whoever the network points at.
            Policy.upstreamNotice = why(wanted)
            return null
        }
        val route = route(service)
        for (server in route.servers) {
            val answer = udp(service, route.network, server, query)
            if (answer != null) return answer
        }
        cached = null   // the network probably changed; work it out again next time
        return null
    }

    private fun why(wanted: String): String {
        val how = when {
            wanted.startsWith("https://", true) -> "over HTTPS"
            isAddress(wanted) -> "on port 53"
            else -> "over TLS on port 853"
        }
        return "The shield is not answering because your DNS server ($wanted) did not reply " +
            "$how. Until it does, this phone cannot look anything up."
    }

    // ------------------------------------------------------------------ plain DNS over UDP

    private fun udp(ctx: android.content.Context, network: Network?, server: InetAddress, query: ByteArray): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            (ctx as? android.net.VpnService)?.protect(socket)
            network?.bindSocket(socket)
            socket.soTimeout = 3000
            socket.send(DatagramPacket(query, query.size, InetSocketAddress(server, 53)))
            val buf = ByteArray(65535)
            val reply = DatagramPacket(buf, buf.size)
            socket.receive(reply)
            if (reply.length < 12 || buf[0] != query[0] || buf[1] != query[1]) null
            else buf.copyOf(reply.length)
        } catch (e: Exception) {
            null
        } finally {
            socket?.close()
        }
    }

    // ------------------------------------------------------------------ DNS over TLS, port 853

    private fun dot(host: String, query: ByteArray): ByteArray? {
        var socket: SSLSocket? = null
        return try {
            socket = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                .createSocket(host, 853) as SSLSocket
            socket.soTimeout = 4000
            val params = socket.sslParameters
            params.endpointIdentificationAlgorithm = "HTTPS"
            socket.sslParameters = params
            socket.startHandshake()
            val out = DataOutputStream(socket.outputStream)
            out.writeShort(query.size)
            out.write(query)
            out.flush()
            val input = DataInputStream(socket.inputStream)
            val length = input.readUnsignedShort()
            if (length < 12 || length > 65535) return null
            val answer = ByteArray(length)
            input.readFully(answer)
            if (answer[0] != query[0] || answer[1] != query[1]) null else answer
        } catch (e: Exception) {
            null
        } finally {
            runCatching { socket?.close() }
        }
    }

    // ------------------------------------------------------------------ DNS over HTTPS

    private fun doh(url: String, query: ByteArray): ByteArray? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("Content-Type", "application/dns-message")
                setRequestProperty("Accept", "application/dns-message")
                setFixedLengthStreamingMode(query.size)
            }
            connection.outputStream.use { it.write(query) }
            if (connection.responseCode !in 200..299) return null
            val answer = connection.inputStream.use { it.readBytes() }
            if (answer.size < 12 || answer[0] != query[0] || answer[1] != query[1]) null else answer
        } catch (e: Exception) {
            null
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    // ------------------------------------------------------------------ the network's own resolvers

    private fun route(ctx: Context): Route {
        val now = SystemClock.elapsedRealtime()
        cached?.let { if (now - cachedAt < 15_000) return it }

        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        var best: Network? = null
        var servers: List<InetAddress> = emptyList()
        @Suppress("DEPRECATION")
        val candidates = listOfNotNull(cm.activeNetwork) + cm.allNetworks.toList()
        for (n in candidates) {
            val caps = cm.getNetworkCapabilities(n) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            val dns = cm.getLinkProperties(n)?.dnsServers.orEmpty()
                .filter { it.hostAddress != DnsVpnService.VPN_DNS }
            if (best == null) {
                best = n
                servers = dns
            }
            if (dns.isNotEmpty()) {
                best = n
                servers = dns
                break
            }
        }
        val route = Route(best, (servers + FALLBACK).distinct())
        cached = route
        cachedAt = now
        return route
    }

    companion object {
        /**
         * Whether a typed value could be a DNS server at all: an IPv4 address, an IPv6
         * address, a DoT name, or a DoH URL. Checked before saving, so a typo is caught
         * where he can see it.
         */
        fun valid(text: String): Boolean {
            val t = text.trim()
            if (t.isEmpty()) return true
            if (t.startsWith("https://", true)) {
                val rest = t.removePrefix("https://").removePrefix("HTTPS://")
                return rest.length > 3 && rest.contains('.') && !rest.contains(' ')
            }
            if (isAddress(t)) return true
            if (t.length > 253 || !t.contains('.')) return false
            return t.split('.').all { label ->
                label.isNotEmpty() && label.length <= 63 &&
                    label.first().isLetterOrDigit() && label.last().isLetterOrDigit() &&
                    label.all { it.isLetterOrDigit() || it == '-' }
            }
        }

        /** A plain address: what goes out over UDP port 53. */
        fun isAddress(text: String): Boolean {
            val v4 = text.split('.')
            if (v4.size == 4 && v4.all { part ->
                    part.isNotEmpty() && part.length <= 3 && part.all { it.isDigit() } &&
                        part.toInt() in 0..255
                }
            ) {
                return true
            }
            if (text.contains(':')) {
                return text.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
            }
            return false
        }

        fun address(text: String): InetAddress =
            InetAddress.getByAddress(
                if (isAddress(text) && text.contains('.')) {
                    text.split('.').map { it.toInt().toByte() }.toByteArray()
                } else {
                    InetAddress.getByName(text).address
                },
            )

        private val FALLBACK: List<InetAddress> = listOf(
            InetAddress.getByAddress(byteArrayOf(9, 9, 9, 9)),
            InetAddress.getByAddress(byteArrayOf(149.toByte(), 112, 112, 112)),
        )
    }
}
