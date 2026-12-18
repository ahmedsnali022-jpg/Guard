package com.ahmed.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After a reboot, and after Guard updates itself, put every policy back. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Policy.apply(context)
        BlockEngine.reconcile(context)
        // The fallback sweep, before anything depends on a service starting.
        runCatching { NewApps.ensureSnapshot(context) }
        runCatching { NewApps.poll(context) }
        TickReceiver.schedule(context)
        WatchService.sync(context)
        GuardApp.startFilter(context)
    }
}
