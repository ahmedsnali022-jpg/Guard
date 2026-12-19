package com.ahmed.guard

import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Local DNS filter. Only its own DNS address is routed through the tunnel;
 * every other byte of traffic takes the normal path. Blocked names get
 * NXDOMAIN, allowed ones are forwarded to the real network's resolvers.
 *
 * Always-on VPN is configured with lockdown OFF, so this service carries DNS
 * and nothing else. That is deliberate: with lockdown on, a DNS-only tunnel
 * would cut every other connection on the phone.
 */
class DnsVpnService : VpnService() {

    companion object {
        const val ACTION_STOP = "com.ahmed.guard.action.STOP"
        const val ACTION_RESTART = "com.ahmed.guard.action.RESTART"
        const val VPN_ADDRESS = "10.111.222.1"
        const val VPN_DNS = "10.111.222.2"
        private const val PREF_DOMAINS = "domains"
        private const val PREF_RULES = "rules"
        private const val MTU = 16384
        private const val TAG = "guard.vpn"

        @Volatile
        var running = false
            private set
    }

    private val lock = Any()
    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null

    @Volatile
    private var active = false

    /** Set when the forwarder could not come up: this run of the filter stays DNS-only. */
    @Volatile
    private var fallbackToDns = false

    @Volatile
    private var rules: RuleSet = RuleSet.EMPTY

    /** Which Rules.version the snapshot above was built from. */
    private val loadedVersion = java.util.concurrent.atomic.AtomicInteger(-1)

    private val cm: ConnectivityManager by lazy { getSystemService(ConnectivityManager::class.java) }

    private val pool = Executors.newFixedThreadPool(8)

    /** Re-checks app rules every minute while the filter is up, so schedules and
     *  minute budgets fire even if no alarm is delivered. */
    private var ticker: Thread? = null
    private val upstream = Upstream()

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == PREF_DOMAINS || key == PREF_RULES) reload()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RESTART) {
            // The per-app list and the mode are fixed when the tunnel is established, so a
            // change to either needs a fresh connection, and a restart is also a fresh
            // attempt at the full tunnel when he has just asked for it.
            //
            // This is the service's main thread, the same one that draws the app. Building
            // the tunnel here, and waiting for the forwarder to come up, froze the screen
            // for seconds every time a switch was flipped. It runs on the worker pool.
            fallbackToDns = false
            pool.execute {
                runCatching {
                    shutdown()
                    startTunnel()
                }
            }
            return START_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            // As device owner the filter stays on while Guard is the app he chose for the
            // slot. Once he picks another app, stopping it has to work, or the two apps
            // fight over the tunnel.
            if (!Policy.isDeviceOwner(this) || Store.vpnPackage(this) != packageName) {
                shutdown()
                stopSelf()
                return START_NOT_STICKY
            }
            return START_STICKY
        }
        pool.execute { runCatching { startTunnel() } }
        return START_STICKY
    }

    private fun startTicker() {
        if (ticker != null) return
        val t = Thread {
            while (active) {
                runCatching { BlockEngine.reconcile(this) }
                // The filter is the process Android keeps alive for him, because the
                // VPN is always on, so it also sweeps for a new app. The runtime
                // receiver in the watcher is the fast path; this is the one that holds
                // when the watcher itself is dead.
                val watching = NewApps.watching(this)
                if (watching) runCatching { NewApps.poll(this) }
                try {
                    Thread.sleep(if (watching) NewApps.POLL_MS else 60_000L)
                } catch (e: InterruptedException) {
                    return@Thread
                }
            }
        }
        t.isDaemon = true
        t.start()
        ticker = t
    }

    override fun onRevoke() {
        shutdown()
        super.onRevoke()
    }

    override fun onDestroy() {
        shutdown()
        pool.shutdownNow()
        super.onDestroy()
    }

    private fun reload() {
        rules = Rules.build(this)
        loadedVersion.set(Rules.version.get())
        // One line in the log, so "my rule did nothing" can be answered from the screen:
        // how many rules were loaded, and whether the rule layer is on at all.
        val count = Rules.all(this).count { it.scope == null }
        val on = Store.bool(this, Store.RULES_ACTIVE, true)
        RequestLog.note("rules: $count general, layer ${if (on) "on" else "OFF"}")
    }

    /** The snapshot, rebuilt the moment the rules change, whatever the listener does. */
    private fun liveRules(): RuleSet {
        if (loadedVersion.get() != Rules.version.get()) reload()
        return rules
    }

    private fun startTunnel() {
        synchronized(lock) {
            if (tun != null) return
            reload()
            Store.prefs(this).registerOnSharedPreferenceChangeListener(prefListener)

            val full = Store.bool(this, Store.FULL_TUNNEL, false) && !fallbackToDns
            val builder = Builder()
                .setSession("Device owner")
                .addAddress(VPN_ADDRESS, 32)
                .addDnsServer(VPN_DNS)
                .setMtu(MTU)
                .setBlocking(false)
                .setMetered(false)
            // DNS-only carries just our resolver; the full tunnel carries every packet and
            // the forwarder moves the rest, which is what makes Lockdown safe to offer.
            if (full) builder.addRoute("0.0.0.0", 0) else builder.addRoute(VPN_DNS, 32)
            // Guard's own lookups go past the tunnel, straight to the real resolvers.
            try {
                builder.addDisallowedApplication(packageName)
            } catch (e: PackageManager.NameNotFoundException) {
                Log.w(TAG, "addDisallowedApplication", e)
            }
            // Apps he chose to skip: they use the network exactly as if Guard were not
            // running, so nothing filters their lookups. A disallowed list cannot be
            // mixed with an allowed one, which is why this is the shape.
            for (skip in Store.filterSkip(this)) {
                if (skip == packageName) continue
                runCatching { builder.addDisallowedApplication(skip) }
                    .onFailure { Log.w(TAG, "skip $skip", it) }
            }

            val pfd = try {
                builder.establish()
            } catch (e: Exception) {
                Log.w(TAG, "establish", e)
                null
            }
            if (pfd == null) {
                Store.prefs(this).unregisterOnSharedPreferenceChangeListener(prefListener)
                stopSelf()
                return
            }
            tun = pfd
            active = true
            running = true
            // The 15 MB table is copied out of assets on first run and mapped: done off
            // this thread so a query is never held up by it, and idempotent afterwards.
            Thread { BigList.load(this) }.start()
            if (full) {
                // Transactional: the forwarder either comes up, or the tunnel is thrown
                // away and rebuilt as the DNS-only one. His internet never depends on the
                // forwarder being correct.
                val up = runCatching { FullTunnel.start(this, pfd.fd) }.getOrDefault(false)
                if (!up) {
                    Policy.tunnelNotice =
                        "Full tunnel failed to start (${FullTunnel.state}). The DNS-only filter is running."
                    fallbackToDns = true
                    shutdown()
                    startTunnel()
                    return
                }
                Policy.tunnelNotice = null
            } else {
                // Only a plain DNS-only start clears the line: the rebuild after a failed
                // attempt runs through here too, and must keep the reason on screen.
                if (!fallbackToDns) Policy.tunnelNotice = null
                worker = Thread({ readLoop(pfd) }, "guard-dns").also { it.start() }
            }
            startTicker()
        }
    }

    private fun shutdown() {
        synchronized(lock) {
            runCatching { FullTunnel.stop() }
            active = false
            running = false
            ticker?.interrupt()
            ticker = null
            runCatching { Store.prefs(this).unregisterOnSharedPreferenceChangeListener(prefListener) }
            worker?.interrupt()
            worker = null
            runCatching { tun?.close() }
            tun = null
        }
    }

    private fun readLoop(pfd: ParcelFileDescriptor) {
        val fd = pfd.fileDescriptor
        val input = FileInputStream(fd)
        val output = FileOutputStream(fd)
        val buf = ByteArray(MTU)
        val pollFd = StructPollfd()
        pollFd.fd = fd
        pollFd.events = OsConstants.POLLIN.toShort()

        try {
            while (active) {
                val ready = try {
                    Os.poll(arrayOf(pollFd), 1000)
                } catch (e: ErrnoException) {
                    if (e.errno == OsConstants.EINTR) continue
                    throw e
                }
                if (!active) break
                if (ready <= 0) continue
                val revents = pollFd.revents.toInt()
                if ((revents and (OsConstants.POLLERR or OsConstants.POLLHUP or OsConstants.POLLNVAL)) != 0) break
                if ((revents and OsConstants.POLLIN) == 0) continue

                while (active) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    val query = DnsPacket.parseQuery(buf, n)
                    if (query == null) {
                        // Silence here was the bug: a packet we cannot read was dropped, the
                        // resolver fell back to the network's DNS, and nothing was filtered
                        // or logged. Now it is named, counted and visible on the log screen.
                        RequestLog.unparsed(DnsPacket.describe(buf, n))
                        continue
                    }
                    pool.execute {
                        runCatching { answer(query, output) }
                            .onFailure { RequestLog.failed(query.name, it.javaClass.simpleName) }
                    }
                }
            }
        } catch (e: Exception) {
            if (active) Log.w(TAG, "read loop", e)
        }
    }

    private class Decision(val action: Action, val layer: String, val pattern: String?, val app: String)

    private fun decide(q: DnsPacket.Query): Decision {
        val uid = Attribution.uidOf(cm, q.srcIp, q.srcPort, q.dstIp, q.dstPort)
        val packages = if (uid > 0) Attribution.packagesFor(this, uid) else emptyList()
        val app = if (uid > 0) Attribution.label(this, uid) else "system"
        val verdict = liveRules().verdict(q.name, packages)
        return Decision(verdict.action, verdict.layer, verdict.pattern, app)
    }

    /**
     * DNS in, DNS out. Shared by the tunnel reader (DNS-only mode) and the loopback
     * responder (full-tunnel mode, where the forwarder owns the tun and hands DNS to us
     * through mapdns), so the two can never answer differently.
     */
    fun answerBytes(dnsIn: ByteArray, name: String, type: Int, app: String, packages: List<String>): ByteArray? {
        val decision = decideFor(name, packages, app)
        val blocked = decision.action == Action.BLOCK
        if (blocked) {
            RequestLog.blockedTotal.incrementAndGet()
            RequestLog.add(
                LogEntry(
                    time = System.currentTimeMillis(),
                    host = name,
                    app = decision.app,
                    layer = decision.layer,
                    pattern = decision.pattern,
                )
            )
        } else {
            RequestLog.allowedTotal.incrementAndGet()
        }
        RequestLog.sawQuery(name, System.currentTimeMillis())

        val safeHost = if (blocked) null else SafeSearch.target(name)
        val safeAnswer: ByteArray? = if (safeHost != null) {
            val safeQuery = DnsPacket.queryFor(dnsIn.copyOfRange(0, 2), safeHost, type)
            val rdata = upstream.resolve(this, safeQuery)?.let { DnsPacket.firstRdata(it, type) }
            rdata?.let { DnsPacket.rewrite(dnsIn, type, it, 60) }
        } else {
            null
        }
        if (!blocked) {
            RequestLog.add(
                LogEntry(
                    time = System.currentTimeMillis(),
                    host = name,
                    app = decision.app,
                    layer = if (safeAnswer != null) "safe search" else "allowed",
                    pattern = safeHost ?: decision.layer,
                )
            )
        }

        return when {
            safeAnswer != null -> safeAnswer
            blocked -> DnsPacket.nxdomain(dnsIn)
            else -> upstream.resolve(this, dnsIn)?.let { DnsPacket.clampTtl(it, 300) }
                ?: DnsPacket.servfail(dnsIn)
        }
    }

    /** The verdict for one name, with the app it came from when that is known. */
    private fun decideFor(name: String, packages: List<String>, app: String): Decision {
        val verdict = liveRules().verdict(name, packages)
        return Decision(verdict.action, verdict.layer, verdict.pattern, app)
    }

    private fun answer(q: DnsPacket.Query, output: FileOutputStream) {
        val decision = decide(q)
        val blocked = decision.action == Action.BLOCK
        if (blocked) {
            RequestLog.blockedTotal.incrementAndGet()
            RequestLog.add(
                LogEntry(
                    time = System.currentTimeMillis(),
                    host = q.name,
                    app = decision.app,
                    layer = decision.layer,
                    pattern = decision.pattern,
                )
            )
        } else {
            RequestLog.allowedTotal.incrementAndGet()
        }
        RequestLog.sawQuery(q.name, System.currentTimeMillis())

        // A search engine with a documented safe host is answered with that host's own
        // address, so every app on the phone gets the safe results. Short TTL, so it
        // takes effect at once and does not outlive a change.
        val safeHost = if (blocked) null else SafeSearch.target(q.name)
        val safeAnswer: ByteArray? = if (safeHost != null) {
            val safeQuery = DnsPacket.queryFor(q.dns.copyOfRange(0, 2), safeHost, q.type)
            val rdata = upstream.resolve(this, safeQuery)?.let { DnsPacket.firstRdata(it, q.type) }
            rdata?.let { DnsPacket.rewrite(q.dns, q.type, it, 60) }
        } else {
            null
        }
        if (!blocked) {
            RequestLog.add(
                LogEntry(
                    time = System.currentTimeMillis(),
                    host = q.name,
                    app = decision.app,
                    layer = if (safeAnswer != null) "safe search" else "allowed",
                    pattern = safeHost ?: decision.layer,
                )
            )
        }

        val dns: ByteArray = when {
            safeAnswer != null -> safeAnswer
            blocked -> DnsPacket.nxdomain(q.dns) ?: return
            else -> {
                val answer = upstream.resolve(this, q.dns) ?: return
                // A short TTL, so a name that lands on the list later is not served from
                // a cache that was filled before it did.
                DnsPacket.clampTtl(answer, 300)
            }
        }

        val payload: ByteArray =
            if (dns.size <= MTU - 28) dns else (DnsPacket.truncated(q.dns) ?: return)
        val packet = DnsPacket.wrap(q, payload)
        synchronized(output) {
            try {
                output.write(packet)
            } catch (e: IOException) {
                if (active) Log.w(TAG, "write", e)
            }
        }
    }
}
