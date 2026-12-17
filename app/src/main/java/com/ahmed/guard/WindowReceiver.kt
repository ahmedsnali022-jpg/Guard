package com.ahmed.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** The update window has run out: put Guard's install block back. */
class WindowReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Store.installWindowOpen(context)) InstallWindow.close(context)
        else InstallWindow.schedule(context, Store.installWindowUntil(context))
    }
}
