package com.ahmed.guard

import android.content.Context
import android.util.Log
import java.io.File

/**
 * The full tunnel: every packet into the tun, hev-socks5-tunnel carries TCP and UDP to
 * the SOCKS5 server in this process, and DNS still comes from Guard through mapdns.
 *
 * Bring-up is transactional. If any part does not come up, everything started here is
 * torn down again and the caller falls back to the DNS-only filter, so his internet
 * never depends on the forwarder being correct.
 */
object FullTunnel {
    private const val TAG = "guard.tunnel"
    const val SOCKS_PORT = 10808
    const val DNS_PORT = 5353

    @Volatile
    var state: String = "off"
        private set

    private var socks: Socks5? = null
    private var dns: LocalDns? = null

    fun running(): Boolean =
        runCatching { hev.htproxy.TProxyService.TProxyIsRunning() }.getOrDefault(false)

    fun start(service: DnsVpnService, tunFd: Int): Boolean {
        stop()
        val relay = Socks5(
            SOCKS_PORT,
            protect = { socket -> service.protect(socket) },
            protectDatagram = { socket -> service.protect(socket) },
        )
        if (!relay.start()) {
            state = "failed: relay"
            return false
        }
        val local = LocalDns(service, DNS_PORT)
        if (!local.start()) {
            relay.stop()
            state = "failed: dns"
            return false
        }
        val started = runCatching {
            hev.htproxy.TProxyService.TProxyStartService(writeConfig(service), tunFd)
        }.getOrDefault(false)
        if (!started) {
            relay.stop()
            local.stop()
            state = "failed: forwarder"
            return false
        }
        // The call returns before its threads are up, so the state is asked for, not assumed.
        var up = false
        for (i in 0 until 30) {
            if (running()) { up = true; break }
            Thread.sleep(100)
        }
        if (!up) {
            runCatching { hev.htproxy.TProxyService.TProxyStopService() }
            relay.stop()
            local.stop()
            state = "failed: did not come up"
            return false
        }
        socks = relay
        dns = local
        state = "running"
        return true
    }

    fun stop() {
        runCatching { hev.htproxy.TProxyService.TProxyStopService() }
        socks?.stop()
        dns?.stop()
        socks = null
        dns = null
        state = "off"
    }

    /**
     * hev's own configuration. The tunnel carries everything; the SOCKS5 server is the
     * one this process runs; mapdns points every lookup inside the tunnel's DNS network
     * at Guard's loopback responder, so the filter still answers.
     */
    private fun writeConfig(ctx: Context): String {
        val file = File(ctx.filesDir, "hev-tunnel.yml")
        val text = """
            tunnel:
              mtu: 1500
            socks5:
              port: $SOCKS_PORT
              address: 127.0.0.1
              udp: udp
            mapdns:
              address: 127.0.0.1
              port: $DNS_PORT
              network: ${DnsVpnService.VPN_DNS}
              netmask: 255.255.255.255
              cache-size: 10000
        """.trimIndent()
        file.writeText(text)
        return file.absolutePath
    }
}
