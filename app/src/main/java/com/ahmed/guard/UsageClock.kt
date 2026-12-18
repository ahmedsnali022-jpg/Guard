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
    private fun p(ctx: Context, key: String) = Store.prefs(ctx)

    private fun keyAcc(pkg: String) = "usage_acc_$pkg"
    private fun keyStart(pkg: String) = "usage_start_$pkg"
    private fun keyWinTotal(pkg: String) = "usage_win_$pkg"
    private fun keyWinLast(pkg: String) = "usage_win_last_$pkg"

    private const val WINDOW_MS = 24L * 60L * 60L * 1000L

    /**
     * Moves the budget window on, using nothing but elapsed time since boot. The
     * window rolls when a full 24 hours of elapsed time have passed, never when the
     * calendar date changes, so moving the clock or the date cannot reopen an app.
     *
     * A reboot restarts the elapsed clock. That can only lose time, never add it, so
     * the window continues where it was instead of resetting.
     */
    private fun advanceWindow(prefs: android.content.SharedPreferences, pkg: String) {
        val now = SystemClock.elapsedRealtime()
        val last = prefs.getLong(keyWinLast(pkg), 0L)
        var total = prefs.getLong(keyWinTotal(pkg), 0L)
        if (last > 0L && now >= last) total += now - last
        var rolled = false
        if (total >= WINDOW_MS) {
            total = 0L
            rolled = true
        }
        val edit = prefs.edit()
            .putLong(keyWinTotal(pkg), total)
            .putLong(keyWinLast(pkg), now)
        if (rolled) {
            edit.putLong(keyAcc(pkg), 0L).putLong(keyStart(pkg), 0L)
        }
        edit.commit()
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

    fun markForeground(ctx: Context, pkg: String) {
        val prefs = p(ctx, "")
        advanceWindow(prefs, pkg)
        if (prefs.getLong(keyStart(pkg), 0L) == 0L) {
            prefs.edit().putLong(keyStart(pkg), SystemClock.elapsedRealtime()).commit()
        }
    }

    fun markBackground(ctx: Context, pkg: String) {
        val prefs = p(ctx, "")
        advanceWindow(prefs, pkg)
        val start = prefs.getLong(keyStart(pkg), 0L)
        if (start <= 0L) return
        val add = (SystemClock.elapsedRealtime() - start).coerceAtLeast(0L)
        prefs.edit()
            .putLong(keyAcc(pkg), prefs.getLong(keyAcc(pkg), 0L) + add)
            .putLong(keyStart(pkg), 0L)
            .commit()
    }

    /** Our own count in this window, including the run in progress. */
    fun ownMs(ctx: Context, pkg: String): Long {
        val prefs = p(ctx, "")
        advanceWindow(prefs, pkg)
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
        val prefs = p(ctx, "")
        advanceWindow(prefs, pkg)
        if (prefs.getLong(keyAcc(pkg), 0L) != 0L) return
        if (prefs.getLong(keyStart(pkg), 0L) != 0L) return
        prefs.edit().putLong(keyAcc(pkg), systemMs).commit()
    }
}
