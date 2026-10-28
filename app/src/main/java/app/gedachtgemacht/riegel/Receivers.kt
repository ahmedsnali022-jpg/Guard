package app.gedachtgemacht.riegel

import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.VpnService
import android.util.Log

/** Geräteverwaltung. Wird per adb als Device Owner gesetzt. */
class RiegelAdmin : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Policy.apply(context)
    }
}

/** Nach Neustart und nach Updates alles wieder durchsetzen. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Policy.apply(context)
        // Ohne Device Owner startet das System den Filter nicht selbst.
        if (!Policy.isDeviceOwner(context) && Store.filterWanted(context) && VpnService.prepare(context) == null) {
            runCatching { context.startService(Intent(context, DnsVpnService::class.java)) }
        }
    }
}

/** Ergebnis einer stillen Deinstallation. Klappt sie nicht, wird die App versteckt. */
class UninstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(AppGuard.EXTRA_PKG) ?: return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_SUCCESS || status == PackageInstaller.STATUS_PENDING_USER_ACTION) return
        Log.w("riegel.guard", "Deinstallation von $pkg fehlgeschlagen ($status), verstecke stattdessen")
        if (pkg in Store.apps(context)) AppGuard.hide(context, pkg)
    }
}
