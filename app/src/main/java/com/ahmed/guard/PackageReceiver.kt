package com.ahmed.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * The install and uninstall entry point.
 *
 * PACKAGE_ADDED is an implicit broadcast, and Android 8 stopped delivering those
 * to manifest receivers, so this receiver only fires when the foreground service
 * registers it at runtime. The service's package poll covers the rest. The
 * uninstall result arrives here too, because Guard asks for it with an explicit
 * broadcast, which is always delivered.
 */
class PackageReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val finished = intent.getStringExtra("uninstalled")
        if (finished != null) {
            val status = intent.getIntExtra(
                android.content.pm.PackageInstaller.EXTRA_STATUS,
                android.content.pm.PackageInstaller.STATUS_FAILURE,
            )
            val message = intent.getStringExtra(android.content.pm.PackageInstaller.EXTRA_STATUS_MESSAGE)
            NewApps.onUninstallResult(context, finished, status, message)
            return
        }
        if (intent.action != Intent.ACTION_PACKAGE_ADDED) return
        val pkg = intent.data?.schemeSpecificPart ?: return
        // A replace is an update of an app that was already here, not a new install.
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
        NewApps.handle(context, pkg)
    }
}
