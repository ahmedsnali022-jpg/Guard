package app.gedachtgemacht.riegel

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

    fun resolve(service: VpnService, query: ByteArray): ByteArray? {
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
        private val FALLBACK: List<InetAddress> = listOf(
            InetAddress.getByAddress(byteArrayOf(9, 9, 9, 9)),
            InetAddress.getByAddress(byteArrayOf(149.toByte(), 112, 112, 112)),
        )
    }
}
