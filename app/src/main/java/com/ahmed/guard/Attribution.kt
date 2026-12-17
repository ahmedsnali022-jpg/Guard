package com.ahmed.guard

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Process
import android.system.OsConstants
import android.util.Log
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Which app sent a DNS query.
 *
 * The packet comes out of the tunnel from the system resolver, but since Android
 * 11 AOSP's resolver hands the socket to the asking app (resolv_tag_socket does
 * fchown with the app's uid), so getConnectionOwnerUid on the query's 5-tuple
 * names the app. Some manufacturer builds turn that off with the OEM switch
 * enforceDnsUid, which stamps every lookup with AID_DNS; when that happens the
 * counters below show it and the rules screen says attribution is unavailable.
 */
object Attribution {
    private const val TAG = "guard.attribution"

    /** The uid the resolver uses when enforceDnsUid is enabled. */
    const val AID_DNS = 1051

    val named = AtomicLong(0)
    val unnamed = AtomicLong(0)

    private val labelCache = ConcurrentHashMap<Int, String>()
    private val packageCache = ConcurrentHashMap<Int, List<String>>()

    fun uidOf(
        cm: ConnectivityManager,
        srcIp: ByteArray,
        srcPort: Int,
        dstIp: ByteArray,
        dstPort: Int,
    ): Int {
        return try {
            val local = InetSocketAddress(InetAddress.getByAddress(srcIp), srcPort)
            val remote = InetSocketAddress(InetAddress.getByAddress(dstIp), dstPort)
            val uid = cm.getConnectionOwnerUid(OsConstants.IPPROTO_UDP, local, remote)
            if (uid <= 0 || uid == AID_DNS) {
                unnamed.incrementAndGet()
                Process.INVALID_UID
            } else {
                named.incrementAndGet()
                uid
            }
        } catch (e: Exception) {
            Log.w(TAG, "owner uid", e)
            unnamed.incrementAndGet()
            Process.INVALID_UID
        }
    }

    fun packagesFor(ctx: Context, uid: Int): List<String> {
        if (uid <= 0) return emptyList()
        packageCache[uid]?.let { return it }
        val pm = ctx.packageManager
        val packages = try {
            pm.getPackagesForUid(uid)?.toList() ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
        packageCache[uid] = packages
        return packages
    }

    fun label(ctx: Context, uid: Int): String {
        if (uid <= 0) return "system"
        labelCache[uid]?.let { return it }
        val pm = ctx.packageManager
        val packages = packagesFor(ctx, uid)
        val label = when {
            packages.isEmpty() -> "uid $uid"
            else -> try {
                pm.getApplicationLabel(pm.getApplicationInfo(packages.first(), 0)).toString()
            } catch (e: PackageManager.NameNotFoundException) {
                packages.first()
            }
        }
        labelCache[uid] = label
        return label
    }

    /** True when this phone actually names the app behind a lookup. */
    fun available(): Boolean = named.get() == 0L || unnamed.get() * 4 < named.get() * 3

    fun summary(): String = "${named.get()} named, ${unnamed.get()} not named"
}
