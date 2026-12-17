package com.ahmed.guard

import android.content.Context
import android.os.SystemClock

/**
 * Deadlines that a date change cannot move. The real deadline is kept against
 * SystemClock.elapsedRealtime, which only runs forward and resets on reboot; the
 * wall deadline is kept for display and as the reboot fallback.
 */
object Monotonic {
    private const val TOLERANCE_MS = 5_000L

    /** Boot base = wall time minus elapsed time at the moment we wrote. */
    private fun bootBase(): Long = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    fun set(ctx: Context, key: String, durationMs: Long) {
        val p = Store.prefs(ctx).edit()
        p.putLong("${key}_mono", SystemClock.elapsedRealtime() + durationMs)
        p.putLong("${key}_boot", bootBase())
        p.putLong("${key}_wall", System.currentTimeMillis() + durationMs)
        p.commit()
    }

    fun clear(ctx: Context, key: String) {
        Store.prefs(ctx).edit()
            .remove("${key}_mono")
            .remove("${key}_boot")
            .remove("${key}_wall")
            .commit()
    }

    /**
     * Milliseconds left. Within one boot this is pure elapsed time, so changing
     * the date changes nothing. After a reboot the monotonic deadline is gone and
     * the wall deadline is used instead; that is the one case where the clock can
     * still influence the result.
     */
    fun remaining(ctx: Context, key: String): Long {
        val p = Store.prefs(ctx)
        val mono = p.getLong("${key}_mono", 0L)
        val boot = p.getLong("${key}_boot", 0L)
        val wall = p.getLong("${key}_wall", 0L)
        if (mono <= 0L) return 0L
        val sameBoot = kotlin.math.abs(bootBase() - boot) <= TOLERANCE_MS
        val left = if (sameBoot) {
            mono - SystemClock.elapsedRealtime()
        } else {
            wall - System.currentTimeMillis()
        }
        return if (left > 0) left else 0L
    }

    /** The wall-clock deadline, for display only. */
    fun wallDeadline(ctx: Context, key: String): Long {
        val left = remaining(ctx, key)
        return if (left > 0) System.currentTimeMillis() + left else 0L
    }
}
