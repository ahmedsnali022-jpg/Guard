package app.gedachtgemacht.riegel

import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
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
 * Lokaler DNS-Filter. Es wird nur die eigene DNS-Adresse durch den Tunnel geleitet,
 * der restliche Verkehr läuft ganz normal. Nichts verlässt das Gerät über fremde Server.
 */
class DnsVpnService : VpnService() {

    companion object {
        const val ACTION_STOP = "app.gedachtgemacht.riegel.action.STOP"
        const val VPN_ADDRESS = "10.111.222.1"
        const val VPN_DNS = "10.111.222.2"
        private const val MTU = 16384
        private const val TAG = "riegel.vpn"

        @Volatile
        var running = false
            private set
    }

    private val lock = Any()
    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null

    @Volatile private var active = false
    @Volatile private var blocklist = Blocklist(emptySet())

    private val pool = Executors.newFixedThreadPool(8)
    private val upstream = Upstream()

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Store.KEY_DOMAINS) reload()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            // Als Device Owner bleibt der Filter an, egal wer das Stoppen anfordert.
            if (!Policy.isDeviceOwner(this)) {
                shutdown()
                stopSelf()
                return START_NOT_STICKY
            }
            return START_STICKY
        }
        startTunnel()
        return START_STICKY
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
        blocklist = Blocklist(Store.domains(this) + Blocklist.LOOPHOLES)
    }

    private fun startTunnel() {
        synchronized(lock) {
            if (tun != null) return
            reload()
            Store.prefs(this).registerOnSharedPreferenceChangeListener(prefListener)

            val builder = Builder()
                .setSession("riegel.")
                .addAddress(VPN_ADDRESS, 32)
                .addDnsServer(VPN_DNS)
                .addRoute(VPN_DNS, 32)
                .setMtu(MTU)
                .setBlocking(false)
                .setMetered(false)
            // Eigene Anfragen an die echten DNS-Server gehen am Tunnel vorbei.
            try {
                builder.addDisallowedApplication(packageName)
            } catch (e: PackageManager.NameNotFoundException) {
                Log.w(TAG, "addDisallowedApplication", e)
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
            worker = Thread({ readLoop(pfd) }, "riegel-dns").also { it.start() }
        }
    }

    private fun shutdown() {
        synchronized(lock) {
            active = false
            running = false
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

                // Nicht blockierend: liefert 0, sobald nichts mehr anliegt.
                while (active) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    val query = DnsPacket.parseQuery(buf, n) ?: continue
                    pool.execute { answer(query, output) }
                }
            }
        } catch (e: Exception) {
            if (active) Log.w(TAG, "read loop", e)
        }
    }

    private fun answer(q: DnsPacket.Query, output: FileOutputStream) {
        val blocked = blocklist.isBlocked(q.name)
        val dns: ByteArray =
            (if (blocked) DnsPacket.nxdomain(q.dns) else upstream.resolve(this, q.dns)) ?: return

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
