package com.ahmed.guard

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle

/**
 * Device administration entry point. Andoff hands ownership over to this
 * receiver through its Transfer ownership button.
 */
class GuardAdmin : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Policy.apply(context)
    }

    /**
     * Runs the moment Andoff's ownership arrives. Everything Andoff had set is
     * migrated here, including its always-on VPN with lockdown, so the first
     * thing that must happen is clearing lockdown or the phone stays offline.
     */
    override fun onTransferOwnershipComplete(context: Context, bundle: PersistableBundle?) {
        super.onTransferOwnershipComplete(context, bundle)
        Policy.apply(context)
        GuardApp.startFilter(context)
    }
}
