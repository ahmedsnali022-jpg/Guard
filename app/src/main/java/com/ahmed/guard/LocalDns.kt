package com.ahmed.guard

import android.util.Log
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The same DNS answers, served on loopback for full-tunnel mode.
 *
 * In that mode the forwarder owns the tun, so Guard cannot read DNS off the tunnel
 * itself. hev-socks5-tunnel's mapdns hands every lookup to this address instead, and
 * the answers come from DnsVpnService.answerBytes, the same code the DNS-only filter
 * uses, so the phone-wide list, the safe-search rewrites and the log are identical in
 * both modes.
 */
class LocalDns(private val service: DnsVpnService, private val port: Int) {
    private val TAG = "guard.localdns"
    private val running = AtomicBoolean(false)
    private var socket: DatagramSocket? = null
    private var thread: Thread? = null

    fun start(): Boolean {
        if (running.get()) return true
        return try {
            socket = DatagramSocket(null).apply {
                reuseAddress = true
                bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
                soTimeout = 1000
            }
            running.set(true)
            thread = Thread({ loop() }, "guard-localdns").also { it.isDaemon = true; it.start() }
            true
        } catch (e: Exception) {
            Log.w(TAG, "start", e)
            false
        }
    }

    fun stop() {
        running.set(false)
        runCatching { socket?.close() }
        socket = null
        thread?.interrupt()
        thread = null
    }

    private fun loop() {
        val buf = ByteArray(4096)
        while (running.get()) {
            val packet = DatagramPacket(buf, buf.size)
            try {
                socket?.receive(packet)
            } catch (e: Exception) {
                continue
            }
            val dns = packet.data.copyOfRange(packet.offset, packet.offset + packet.length)
            val name = DnsPacket.questionName(dns) ?: continue
            val type = DnsPacket.questionType(dns)
            // The forwarder hides which app asked: attribution is lost in this mode, so a
            // per-app rule cannot be applied to a lookup. Everything else still is.
            val answer = runCatching { service.answerBytes(dns, name, type, "phone", emptyList()) }
                .getOrNull() ?: continue
            runCatching {
                socket?.send(DatagramPacket(answer, answer.size, packet.address, packet.port))
            }
        }
    }
}
