package com.ahmed.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Watches installs. Two switches depend on it: "remove new apps" suspends anything
 * that was not on the list when it was turned on, and "block uninstalling any app"
 * has to cover apps that did not exist when the switch was flipped.
 */
class PackageReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_PACKAGE_ADDED) return
        val pkg = intent.data?.schemeSpecificPart ?: return
        if (pkg == context.packageName) return
        // A replace is an update of an app that was already here, not a new install.
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
        if (!Policy.isDeviceOwner(context)) return

        val dpm = Policy.dpm(context)
        val admin = Policy.admin(context)

        if (Store.bool(context, Store.BLOCK_ALL_UNINSTALL)) {
            runCatching { dpm.setUninstallBlocked(admin, pkg, true) }
        }

        if (Store.bool(context, Store.AUTO_REMOVE_NEW)) {
            val snapshot = Store.snapshot(context)
            if (snapshot.isNotEmpty() && pkg !in snapshot) {
                runCatching {
                    dpm.setPackagesSuspended(admin, arrayOf(pkg), true)
                    Store.addAutoBlocked(context, pkg, System.currentTimeMillis())
                }
            }
        }
    }
}
