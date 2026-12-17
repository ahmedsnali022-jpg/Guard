package com.ahmed.guard

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * A short window during which Guard's own install block is lifted, so the next
 * Guard build can be installed while the store block is on. It closes itself with
 * an alarm even if Guard is never opened again.
 */
object InstallWindow {
    const val MINUTES = 15L

    fun open(ctx: Context) {
        val at = System.currentTimeMillis() + MINUTES * 60_000L
        Store.setInstallWindowUntil(ctx, at)
        Policy.apply(ctx)
        schedule(ctx, at)
    }

    fun schedule(ctx: Context, at: Long) {
        if (at <= System.currentTimeMillis()) return
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(ctx, WindowReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            ctx,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Inexact on purpose: exact alarms need a permission this app does not ask for,
        // and a few minutes late only means the block stays lifted a little longer.
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    fun close(ctx: Context) {
        Store.setInstallWindowUntil(ctx, 0L)
        Policy.apply(ctx)
    }

    fun minutesLeft(ctx: Context): Long {
        val left = Store.installWindowUntil(ctx) - System.currentTimeMillis()
        return if (left <= 0) 0 else (left + 59_999L) / 60_000L
    }
}
