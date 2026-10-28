package app.gedachtgemacht.riegel

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.util.Log

/**
 * Alles, was riegel. als Geräteverwaltung (Device Owner) durchsetzt.
 * Ohne Device Owner tut [apply] nichts.
 */
object Policy {
    private const val TAG = "riegel.policy"

    /** Chromium-Browser, die Richtlinien per Managed Configuration lesen. */
    private val BROWSERS = listOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "com.microsoft.emmx",
    )

    /** Stores, die beim Sperren der Stores stillgelegt werden. Nicht installierte Pakete schaden nicht. */
    private val STORES = arrayOf(
        "com.android.vending",
        "com.sec.android.app.samsungapps",
        "org.fdroid.fdroid",
        "com.aurora.store",
    )

    fun admin(ctx: Context): ComponentName = ComponentName(ctx, RiegelAdmin::class.java)

    fun dpm(ctx: Context): DevicePolicyManager =
        ctx.getSystemService(DevicePolicyManager::class.java)

    fun isDeviceOwner(ctx: Context): Boolean =
        try {
            dpm(ctx).isDeviceOwnerApp(ctx.packageName)
        } catch (e: Exception) {
            false
        }

    /** Sperren, die nur im verriegelten Zustand gelten. */
    private fun lockRestrictions(): List<String> {
        val list = mutableListOf(
            UserManager.DISALLOW_SAFE_BOOT,
            UserManager.DISALLOW_FACTORY_RESET,
            UserManager.DISALLOW_CONFIG_VPN,
            UserManager.DISALLOW_CONFIG_PRIVATE_DNS,
            UserManager.DISALLOW_DEBUGGING_FEATURES,
            UserManager.DISALLOW_ADD_USER,
            UserManager.DISALLOW_ADD_MANAGED_PROFILE,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY,
        )
        // Klon-Profile (Android 14) und Private Space (Android 15) würden die Sperren umgehen.
        if (Build.VERSION.SDK_INT >= 34) list += "no_add_clone_profile"
        if (Build.VERSION.SDK_INT >= 35) list += "no_add_private_profile"
        return list
    }

    /** Bringt das Gerät in den Zustand, den die Einstellungen beschreiben. Mehrfach aufrufen ist ok. */
    @Synchronized
    fun apply(ctx: Context) {
        if (!isDeviceOwner(ctx)) return
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        val pkg = ctx.packageName

        // 1. Website-Filter dauerhaft an (Always-on VPN)
        runCatching {
            val lockdown = Store.lockdown(ctx)
            if (dpm.getAlwaysOnVpnPackage(admin) != pkg || dpm.isAlwaysOnVpnLockdownEnabled(admin) != lockdown) {
                dpm.setAlwaysOnVpnPackage(admin, pkg, lockdown)
            }
        }.onFailure { Log.w(TAG, "Always-on VPN", it) }

        // 2. Privates DNS auf Standard, sonst liefe DNS an unserem Filter vorbei
        runCatching {
            if (dpm.getGlobalPrivateDnsMode(admin) != DevicePolicyManager.PRIVATE_DNS_MODE_OPPORTUNISTIC) {
                dpm.setGlobalPrivateDnsModeOpportunistic(admin)
            }
        }.onFailure { Log.w(TAG, "Private DNS", it) }

        // 3. Chrome und Edge: Sperrliste und kein eigenes DNS-over-HTTPS
        applyBrowsers(ctx)

        // 4. Riegel zu oder offen
        val locked = Store.isLocked(ctx)
        for (r in lockRestrictions()) {
            runCatching {
                if (locked) dpm.addUserRestriction(admin, r) else dpm.clearUserRestriction(admin, r)
            }.onFailure { Log.w(TAG, "Restriction $r", it) }
        }
        runCatching { dpm.setUninstallBlocked(admin, pkg, locked) }
            .onFailure { Log.w(TAG, "Uninstall block", it) }

        // 5. App-Stores: stilllegen und Installieren grundsätzlich verbieten
        val stores = Store.storesBlocked(ctx)
        runCatching { dpm.setPackagesSuspended(admin, STORES, stores) }
            .onFailure { Log.w(TAG, "Stores suspend", it) }
        runCatching {
            if (stores) dpm.addUserRestriction(admin, UserManager.DISALLOW_INSTALL_APPS)
            else dpm.clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_APPS)
        }.onFailure { Log.w(TAG, "Install restriction", it) }

        // 6. Gesperrte Apps entfernen oder verstecken
        AppGuard.sweep(ctx)
    }

    private fun applyBrowsers(ctx: Context) {
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        val bundle = Bundle().apply {
            putString("DnsOverHttpsMode", "off")
            putStringArray("URLBlocklist", Store.domains(ctx).sorted().toTypedArray())
        }
        for (b in BROWSERS) {
            runCatching { dpm.setApplicationRestrictions(admin, b, bundle) }
                .onFailure { Log.w(TAG, "Browser $b", it) }
        }
    }

    /**
     * Notausgang: hebt alle Sperren auf, blendet versteckte Apps wieder ein
     * und gibt die Geräteverwaltung ab. Danach lässt sich riegel. normal deinstallieren.
     */
    @Suppress("DEPRECATION")
    fun relinquish(ctx: Context) {
        if (!isDeviceOwner(ctx)) return
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        val pkg = ctx.packageName

        Store.setLocked(ctx, false)
        for (r in lockRestrictions()) runCatching { dpm.clearUserRestriction(admin, r) }
        runCatching { dpm.setUninstallBlocked(admin, pkg, false) }
        for (p in Store.apps(ctx)) runCatching { dpm.setApplicationHidden(admin, p, false) }
        for (b in BROWSERS) runCatching { dpm.setApplicationRestrictions(admin, b, Bundle()) }
        runCatching { dpm.setPackagesSuspended(admin, STORES, false) }
        runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_APPS) }
        runCatching { dpm.setAlwaysOnVpnPackage(admin, null, false) }
        runCatching { dpm.clearDeviceOwnerApp(pkg) }
            .onFailure { Log.w(TAG, "clearDeviceOwnerApp", it) }
    }
}
