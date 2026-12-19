package com.ahmed.guard

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.SystemClock
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress

/**
 * Leitet erlaubte Anfragen an die DNS-Server des echten Netzes weiter
 * (WLAN oder Mobilfunk). Fällt das aus, springt Quad9 ein.
 */
class Upstream {

    private class Route(val network: Network?, val servers: List<InetAddress>)

    @Volatile private var cached: Route? = null
    @Volatile private var cachedAt = 0L
    @Volatile private var cachedCustom: List<InetAddress> = emptyList()
    @Volatile private var cachedCustomText = ""

    fun resolve(service: VpnService, query: ByteArray): ByteArray? {
        // His own DNS server first, whatever it is: an address, or a name resolved once
        // and kept. If it does not answer, the network's own resolvers answer instead, so
        // a wrong address costs a line on the screen and never his internet.
        val custom = custom(service)
        val wanted = Store.upstream(service)
        for (server in custom) {
            val answer = ask(service, null, server, query)
            if (answer != null) {
                Policy.upstreamNotice = null
                return answer
            }
        }
        if (wanted.isNotEmpty()) {
            Policy.upstreamNotice =
                "Your DNS server ($wanted) did not answer, so the network's own DNS was used."
        }
        val route = route(service)
        for (server in route.servers) {
            val answer = ask(service, route.network, server, query)
            if (answer != null) return answer
        }
        cached = null   // Netz hat sich vermutlich geändert, beim nächsten Mal neu ermitteln
        return null
    }

    private fun ask(service: VpnService, network: Network?, server: InetAddress, query: ByteArray): ByteArray? {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket()
            service.protect(socket)
            network?.bindSocket(socket)
            socket.soTimeout = 3000
            socket.send(DatagramPacket(query, query.size, InetSocketAddress(server, 53)))
            val buf = ByteArray(65535)
            val reply = DatagramPacket(buf, buf.size)
            socket.receive(reply)
            // Antwort muss zur Anfrage passen (gleiche ID)
            if (reply.length < 12 || buf[0] != query[0] || buf[1] != query[1]) return null
            return buf.copyOf(reply.length)
        } catch (e: IOException) {
            return null
        } catch (e: RuntimeException) {
            return null
        } finally {
            socket?.close()
        }
    }

    /** The server he typed, parsed or looked up once. Empty when the field is empty. */
    private fun custom(ctx: Context): List<InetAddress> {
        val text = Store.upstream(ctx)
        if (text.isEmpty()) {
            cachedCustomText = ""
            cachedCustom = emptyList()
            return emptyList()
        }
        if (text == cachedCustomText) return cachedCustom
        val list = runCatching { InetAddress.getAllByName(text).toList() }.getOrDefault(emptyList())
        cachedCustomText = text
        cachedCustom = list
        return list
    }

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
         * address, or a name with a dot in it. Checked before saving so a typo is caught
         * where he can see it, not later in a line about the network.
         */
        fun valid(text: String): Boolean {
            val t = text.trim()
            if (t.isEmpty()) return true
            val v4 = t.split('.')
            if (v4.size == 4 && v4.all { part ->
                    part.isNotEmpty() && part.length <= 3 && part.all { it.isDigit() } &&
                        part.toInt() in 0..255
                }
            ) {
                return true
            }
            if (t.contains(':')) {
                return t.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
            }
            if (t.length > 253 || !t.contains('.')) return false
            return t.split('.').all { label ->
                label.isNotEmpty() && label.length <= 63 &&
                    label.first().isLetterOrDigit() && label.last().isLetterOrDigit() &&
                    label.all { it.isLetterOrDigit() || it == '-' }
            }
        }

        private val FALLBACK: List<InetAddress> = listOf(
            InetAddress.getByAddress(byteArrayOf(9, 9, 9, 9)),
            InetAddress.getByAddress(byteArrayOf(149.toByte(), 112, 112, 112)),
        )
    }
}
