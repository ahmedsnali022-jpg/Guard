package com.ahmed.guard

import android.content.Context
import android.os.SystemClock
import java.util.Calendar

/**
 * Counts foreground time ourselves on the monotonic clock, because the system's
 * usage totals lag by seconds and at a one minute budget that is the whole
 * allowance. The system number is kept as a floor, so Guard never undercounts
 * time it missed while it was not running.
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

    fun markForeground(ctx: Context, pkg: String) {
        rollIfNewDay(ctx, pkg)
        val prefs = p(ctx, "")
        if (prefs.getLong(keyStart(pkg), 0L) == 0L) {
            prefs.edit().putLong(keyStart(pkg), SystemClock.elapsedRealtime()).commit()
        }
    }

    fun markBackground(ctx: Context, pkg: String) {
        rollIfNewDay(ctx, pkg)
        val prefs = p(ctx, "")
        val start = prefs.getLong(keyStart(pkg), 0L)
        if (start <= 0L) return
        val add = (SystemClock.elapsedRealtime() - start).coerceAtLeast(0L)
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

    /** Our count or the system's, whichever is larger. */
    fun usedMs(ctx: Context, pkg: String): Long {
        val own = ownMs(ctx, pkg)
        val system = BlockEngine.systemUsedTodayMs(ctx, pkg) ?: 0L
        return maxOf(own, system)
    }
}
