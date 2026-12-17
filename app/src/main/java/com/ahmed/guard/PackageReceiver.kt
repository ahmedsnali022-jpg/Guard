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

    /** Silent uninstall through the device owner path. */
    private fun uninstall(context: Context, pkg: String): Boolean = runCatching {
        // A global uninstall block would refuse this, so lift it for this one package.
        if (Policy.isDeviceOwner(context)) {
            runCatching {
                Policy.dpm(context).setUninstallBlocked(Policy.admin(context), pkg, false)
            }
        }
        val installer = context.packageManager.packageInstaller
        val intent = android.content.Intent(context, PackageReceiver::class.java)
            .putExtra("uninstalled", pkg)
        val sender = android.app.PendingIntent.getBroadcast(
            context,
            pkg.hashCode(),
            intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        ).intentSender
        installer.uninstall(pkg, sender)
        true
    }.getOrDefault(false)

    private fun lock(
        context: Context,
        dpm: android.app.admin.DevicePolicyManager,
        admin: android.content.ComponentName,
        pkg: String,
    ): Boolean = runCatching {
        dpm.setPackagesSuspended(admin, arrayOf(pkg), true)
        Store.setSuspendedBefore(context, Store.suspendedBefore(context) + pkg)
        true
    }.getOrDefault(false)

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
            // The snapshot is only ever taken when he turns the switch on, so an app
            // that arrives while the watcher sleeps is never added to it.
            val snapshot = Store.snapshot(context)
            if (snapshot.isNotEmpty() && pkg !in snapshot) {
                val now = System.currentTimeMillis()
                val preferRemove = Store.newAppAction(context) == "remove"
                var done = ""
                if (preferRemove) {
                    done = if (uninstall(context, pkg)) "removed" else {
                        if (lock(context, dpm, admin, pkg)) "locked, uninstall refused" else "could not remove or lock"
                    }
                } else {
                    done = if (lock(context, dpm, admin, pkg)) "locked" else {
                        if (uninstall(context, pkg)) "removed, lock refused" else "could not lock or remove"
                    }
                }
                Store.addAutoBlocked(context, pkg, now, done)
            }
        }
    }
}
