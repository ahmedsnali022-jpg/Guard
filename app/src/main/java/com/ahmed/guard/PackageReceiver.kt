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
        // Clearing an app's data removes its permissions and anything Guard gave it.
        // This broadcast is exempt from the implicit-broadcast ban, so it arrives
        // even in the background: put the protection back and say it happened.
        if (intent.action == Intent.ACTION_PACKAGE_DATA_CLEARED) {
            com.ahmed.guard.ui.AppListCache.clear()
            val cleared = intent.data?.schemeSpecificPart ?: return
            Policy.apply(context)
            RequestLog.add(
                LogEntry(
                    time = System.currentTimeMillis(),
                    host = "app data cleared",
                    app = cleared,
                    layer = "protection",
                    pattern = null,
                )
            )
            return
        }
        // An app that leaves the phone is forgotten, so the same app installed again is
        // decided again. A replace is an update of something still here, not a removal.
        if (intent.action == Intent.ACTION_PACKAGE_FULLY_REMOVED ||
            intent.action == Intent.ACTION_PACKAGE_REMOVED
        ) {
            com.ahmed.guard.ui.AppListCache.clear()
            if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            val gone = intent.data?.schemeSpecificPart ?: return
            runCatching { NewApps.forget(context, gone) }
            return
        }
        com.ahmed.guard.ui.AppListCache.clear()
        if (intent.action != Intent.ACTION_PACKAGE_ADDED) return
        val pkg = intent.data?.schemeSpecificPart ?: return
        // A package change is exactly when a restriction can go missing, so the policy
        // is put back and read back here rather than trusted from the last write.
        runCatching { Policy.apply(context) }
        runCatching { Policy.refresh(context) }
        // A replace is normally an update of an app that was already here. It can also
        // put a package on the phone that was not there, so the decision is left to the
        // "what was already here" list rather than to EXTRA_REPLACING: one rule, one place.
        NewApps.handle(context, pkg)
    }
}
