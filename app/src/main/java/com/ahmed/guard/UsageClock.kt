package com.ahmed.guard

import android.content.Context
import android.os.SystemClock
import java.util.Calendar

/**
 * Counts foreground time ourselves on the monotonic clock. The system's usage
 * totals update in coarse steps and lag by minutes, which is fatal at a one
 * minute budget, so they never decide anything: they only seed the count once,
 * to recover time that passed while the watcher was not running.
 */
object UsageClock {
    private fun dayKey(): String {
        val c = Calendar.getInstance()
        return "${c.get(Calendar.YEAR)}-${c.get(Calendar.DAY_OF_YEAR)}"
    }

    private fun p(ctx: Context, key: String) = Store.prefs(ctx)

    private fun keyAcc(pkg: String) = "usage_acc_$pkg"
    private fun keyStart(pkg: String) = "usage_start_$pkg"
    private fun keyDay(pkg: String) = "usage_day_$pkg"

    private fun rollIfNewDay(ctx: Context, pkg: String) {
        val prefs = p(ctx, "")
        if (prefs.getString(keyDay(pkg), null) == dayKey()) return
        prefs.edit()
            .putLong(keyAcc(pkg), 0L)
            .putLong(keyStart(pkg), 0L)
            .putString(keyDay(pkg), dayKey())
            .commit()
    }

    /**
     * An event's own wall clock time, moved onto the monotonic clock. Reading a
     * pause late can then never add time that did not pass in the foreground, and a
     * wall clock that jumped backwards can only undercount.
     */
    private fun monoAt(eventWallMs: Long): Long {
        val lag = (System.currentTimeMillis() - eventWallMs)
            .coerceIn(0L, 12L * 60L * 60L * 1000L)
        return SystemClock.elapsedRealtime() - lag
    }

    fun markForeground(ctx: Context, pkg: String, eventWallMs: Long = System.currentTimeMillis()) {
        rollIfNewDay(ctx, pkg)
        val prefs = p(ctx, "")
        if (prefs.getLong(keyStart(pkg), 0L) == 0L) {
            prefs.edit().putLong(keyStart(pkg), monoAt(eventWallMs).coerceAtLeast(1L)).commit()
        }
    }

    fun markBackground(ctx: Context, pkg: String, eventWallMs: Long = System.currentTimeMillis()) {
        rollIfNewDay(ctx, pkg)
        val prefs = p(ctx, "")
        val start = prefs.getLong(keyStart(pkg), 0L)
        if (start <= 0L) return
        val add = (monoAt(eventWallMs) - start)
            .coerceIn(0L, 24L * 60L * 60L * 1000L)
        prefs.edit()
            .putLong(keyAcc(pkg), prefs.getLong(keyAcc(pkg), 0L) + add)
            .putLong(keyStart(pkg), 0L)
            .commit()
    }

    /** Our own count for today, including the run in progress. */
    fun ownMs(ctx: Context, pkg: String): Long {
        rollIfNewDay(ctx, pkg)
        val prefs = p(ctx, "")
        val acc = prefs.getLong(keyAcc(pkg), 0L)
        val start = prefs.getLong(keyStart(pkg), 0L)
        return if (start > 0L) acc + (SystemClock.elapsedRealtime() - start) else acc
    }

    /**
     * Puts back time that passed before the watcher started today, and nothing
     * more. Once our own count has moved, the system's lagging total is never
     * consulted again, so it can never hold an app open.
     */
    fun seedFromSystem(ctx: Context, pkg: String, systemMs: Long) {
        if (systemMs <= 0L) return
        rollIfNewDay(ctx, pkg)
        val prefs = p(ctx, "")
        if (prefs.getLong(keyAcc(pkg), 0L) != 0L) return
        if (prefs.getLong(keyStart(pkg), 0L) != 0L) return
        prefs.edit().putLong(keyAcc(pkg), systemMs).commit()
    }
}
