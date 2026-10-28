package app.gedachtgemacht.riegel

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log

/**
 * Sorgt dafür, dass gesperrte Apps nicht auf dem Gerät bleiben:
 * installierte Apps werden still deinstalliert, vorinstallierte Systemapps versteckt.
 * Funktioniert nur als Device Owner.
 */
object AppGuard {
    const val EXTRA_PKG = "app.gedachtgemacht.riegel.extra.PKG"
    private const val TAG = "riegel.guard"

    /** Ohne diese Pakete wird das Gerät unbedienbar, deshalb sind sie nie sperrbar. */
    private val FIXED = setOf(
        "android",
        "com.android.settings",
        "com.android.systemui",
        "com.android.phone",
        "com.android.shell",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.networkstack",
        "com.google.android.networkstack",
        "com.google.android.gms",
        "com.google.android.gsf",
    )

    fun isProtected(ctx: Context, pkg: String): Boolean {
        if (pkg == ctx.packageName || pkg in FIXED) return true
        if (pkg.startsWith("com.android.providers.")) return true
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        val launcher = ctx.packageManager
            .resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
        return pkg == launcher
    }

    fun sweep(ctx: Context) {
        if (!Policy.isDeviceOwner(ctx)) return
        for (pkg in Store.apps(ctx)) enforce(ctx, pkg)
    }

    fun enforce(ctx: Context, pkg: String) {
        if (!Policy.isDeviceOwner(ctx) || isProtected(ctx, pkg)) return
        val info = appInfo(ctx, pkg) ?: return
        val system = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val installed = (info.flags and ApplicationInfo.FLAG_INSTALLED) != 0
        if (system) {
            hide(ctx, pkg)
            return
        }
        if (!installed || isHidden(ctx, pkg)) return
        uninstall(ctx, pkg)
    }

    /** App wurde von der Liste genommen: falls versteckt, wieder einblenden. */
    fun release(ctx: Context, pkg: String) {
        if (!Policy.isDeviceOwner(ctx)) return
        runCatching { Policy.dpm(ctx).setApplicationHidden(Policy.admin(ctx), pkg, false) }
            .onFailure { Log.w(TAG, "unhide $pkg", it) }
    }

    fun hide(ctx: Context, pkg: String) {
        runCatching {
            val dpm = Policy.dpm(ctx)
            val admin = Policy.admin(ctx)
            if (!dpm.isApplicationHidden(admin, pkg)) dpm.setApplicationHidden(admin, pkg, true)
        }.onFailure { Log.w(TAG, "hide $pkg", it) }
    }

    private fun isHidden(ctx: Context, pkg: String): Boolean =
        runCatching { Policy.dpm(ctx).isApplicationHidden(Policy.admin(ctx), pkg) }.getOrDefault(false)

    private fun uninstall(ctx: Context, pkg: String) {
        try {
            val intent = Intent(ctx, UninstallResultReceiver::class.java).putExtra(EXTRA_PKG, pkg)
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= 31) flags = flags or PendingIntent.FLAG_MUTABLE
            val pending = PendingIntent.getBroadcast(ctx, pkg.hashCode(), intent, flags)
            ctx.packageManager.packageInstaller.uninstall(pkg, pending.intentSender)
        } catch (e: Exception) {
            Log.w(TAG, "uninstall $pkg", e)
            hide(ctx, pkg)
        }
    }

    @Suppress("DEPRECATION")
    private fun appInfo(ctx: Context, pkg: String): ApplicationInfo? =
        try {
            ctx.packageManager.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
}
