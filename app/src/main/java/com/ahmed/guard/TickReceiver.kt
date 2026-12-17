package com.ahmed.guard

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Re-checks every app rule, and asks to be woken again. The VPN service runs the
 * same check every minute while the filter is on; this is the fallback for when
 * it is not.
 */
class TickReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        runCatching { BlockEngine.reconcile(context) }
        schedule(context)
    }

    companion object {
        private const val MINUTES = 5L

        fun schedule(ctx: Context) {
            if (!Policy.isDeviceOwner(ctx)) return
            if (AppRules.all(ctx).isEmpty()) return
            val am = ctx.getSystemService(AlarmManager::class.java) ?: return
            val at = System.currentTimeMillis() + MINUTES * 60_000L
            val pi = PendingIntent.getBroadcast(
                ctx,
                2,
                Intent(ctx, TickReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
        }
    }
}
