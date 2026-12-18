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
        // The watchdog pass: re-apply the whole device policy and read it back from the
        // phone, so a restriction somebody dropped is put back within minutes even if
        // the watcher was dead the whole time.
        runCatching { Policy.apply(context) }
        runCatching { BlockEngine.reconcile(context) }
        // The same alarm that re-checks the rules brings the watcher back if the
        // system killed it, and sweeps for an app that arrived while it was down.
        runCatching { WatchService.sync(context) }
        runCatching { NewApps.poll(context) }
        schedule(context)
    }

    companion object {
        private const val MINUTES = 5L

        fun schedule(ctx: Context) {
            if (!Policy.isDeviceOwner(ctx)) return
            // Armed whenever Guard owns the phone, not only when an app rule exists:
            // this alarm is what restarts the watcher after Android kills it, and with
            // no rules set it used to stop, taking the restart with it.
            if (!Store.bool(ctx, Store.ENABLED, true)) return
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
