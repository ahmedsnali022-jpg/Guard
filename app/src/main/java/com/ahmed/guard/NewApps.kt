package com.ahmed.guard

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/**
 * What happens to an app that arrives on the phone: off, block, lock or remove.
 * A second, narrower row covers apps that arrived from a store only, and leaves
 * updates alone.
 *
 * Two mechanisms, because the obvious one does not work. The system does not
 * deliver PACKAGE_ADDED to a manifest receiver for an app targeting Android 8 or
 * newer, so the receiver is registered at runtime from the foreground service,
 * which makes the reaction near instant while that service is up. A poll of the
 * package list every 15 seconds is the safety net for an install that lands while
 * the service is down or asleep.
 */
object NewApps {

    /** How often the safety net looks at the package list. */
    const val POLL_MS = 15_000L

    fun action(ctx: Context): String = Store.newAppAction(ctx)

    /**
     * Nothing to watch any more. Installs are refused by the device owner restriction
     * before they happen, and the window is the only way in, so an app that arrives is
     * one he meant to install. The machinery below stays because the uninstall result
     * path and the log still read it, but no switch turns it on.
     */
    fun newAppsActive(ctx: Context): Boolean = action(ctx) != Store.NEW_APP_OFF

    /** The store row is gone: it was a watcher, and the install block replaced it. */
    fun storeRow(ctx: Context): Boolean = false

    /** The watcher has work to do: an arriving app is locked, removed, or a store install is caught. */
    fun watching(ctx: Context): Boolean = newAppsActive(ctx) || storeRow(ctx)

    /** Installs themselves are blocked, so nothing new should arrive at all. */
    fun blocking(ctx: Context): Boolean = action(ctx) == Store.NEW_APP_BLOCK

    /** What was on the phone when the choice was made. Anything else is new. */
    fun takeSnapshot(ctx: Context) {
        Store.setSnapshot(ctx, Store.allPackages(ctx))
    }

    /** Decides what to do with one arriving package. */
    fun handle(ctx: Context, pkg: String) {
        if (pkg == ctx.packageName) return
        if (!Policy.isDeviceOwner(ctx)) return
        val newApps = newAppsActive(ctx)
        val storeOnly = storeRow(ctx)
        if (!newApps && !storeOnly) return
        var snapshot = Store.snapshot(ctx)
        if (snapshot.isEmpty()) {
            // No list of what was already here: take it now, with this app left out, so
            // an app that arrives while Guard has no list is still new. Without this the
            // app would be written into the list of old ones and never looked at again.
            val taken = Store.allPackages(ctx) - pkg
            Store.setSnapshot(ctx, taken)
            snapshot = taken
        }
        if (pkg in snapshot) return
        // One Guard removed is gone. If it comes back, it is new again, so only a
        // package Guard is still holding (suspended) is skipped. Before this, a
        // reinstall of a removed app was never looked at a second time.
        val prior = Store.autoBlocked(ctx).firstOrNull { it.first == pkg }
        if (prior != null && !prior.third.startsWith("remov")) return

        // The store row is narrower than the New apps choice: it covers an app that
        // arrived from a store, and nothing else. When Android will not name the
        // installer, Guard stops the app anyway rather than letting it run, and the
        // list says "installer unknown" so that the guess is visible.
        var note = ""
        if (!newApps) {
            when (fromStore(ctx, pkg)) {
                false -> return
                true -> note = ", from a store"
                null -> note = ", installer unknown"
            }
        }
        // The New apps choice names the action. If it is Off or Block, the store row
        // still has to do something, and locking leaves the app installed.
        val chosen = if (newApps) action(ctx) else Store.NEW_APP_LOCK

        val dpm = Policy.dpm(ctx)
        val admin = Policy.admin(ctx)
        val now = System.currentTimeMillis()
        // Blocked outright: held like Lock, and the uninstall block on top, so there is
        // no way back from inside the app. Lock leaves that road open on purpose.
        if (chosen == Store.NEW_APP_BLOCK_FULL) {
            val held = lock(ctx, dpm, admin, pkg)
            Store.protect(ctx, pkg)
            runCatching { dpm.setUninstallBlocked(admin, pkg, true) }
            val outcome = if (held) "blocked completely" else "blocked, could not hold"
            Store.addAutoBlocked(ctx, pkg, now, outcome)
            RequestLog.add(
                LogEntry(now, "new app blocked", pkg, "new apps", outcome)
            )
            return
        }
        val outcome = if (chosen == Store.NEW_APP_REMOVE) {
            when {
                uninstall(ctx, pkg) -> "removing$note"
                lock(ctx, dpm, admin, pkg) -> "locked$note, remove refused"
                else -> "could not remove or lock"
            }
        } else {
            when {
                lock(ctx, dpm, admin, pkg) -> "locked$note"
                uninstall(ctx, pkg) -> "removing$note, lock refused"
                else -> "could not lock or remove"
            }
        }
        Store.addAutoBlocked(ctx, pkg, now, outcome)
        // The log screen says what Guard did to an arriving app and when, so nothing
        // it removes is silent.
        RequestLog.add(
            LogEntry(
                time = now,
                host = if (outcome.startsWith("remov")) "new app removed" else "new app held",
                app = pkg,
                layer = "new apps",
                pattern = outcome,
            )
        )
    }

    /**
     * Takes the "what was already here" list when the choice needs one and none was
     * taken. Without this a phone that inherited the choice from an older build has an
     * empty list, and an empty list makes every arriving app look old, so the rule
     * silently does nothing. Called when the watcher starts, never from the arrival
     * path: an app that has already landed must not be written into the list of old ones.
     */
    fun ensureSnapshot(ctx: Context) {
        if (!watching(ctx)) return
        if (Store.snapshot(ctx).isNotEmpty()) return
        takeSnapshot(ctx)
    }

    /**
     * Who installed this package. Every store Guard knows about is named here, and
     * the market-category query catches a store that is not on the list.
     * null means Android would not say.
     */
    fun fromStore(ctx: Context, pkg: String): Boolean? {
        val installer = installerOf(ctx, pkg)
        if (installer.isNullOrBlank()) return null
        if (installer in STORE_INSTALLERS) return true
        val markets = runCatching { Store.storePackages(ctx) }.getOrDefault(emptyList<String>())
        if (installer in markets) return true
        if (installer in runCatching { Store.knownStores(ctx) }.getOrDefault(emptyList<String>())) return true
        return false
    }

    private fun installerOf(ctx: Context, pkg: String): String? = runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            ctx.packageManager.getInstallSourceInfo(pkg).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            ctx.packageManager.getInstallerPackageName(pkg)
        }
    }.getOrNull()

    /** Store packages by name, because a hidden store does not answer a package query. */
    private val STORE_INSTALLERS = setOf(
        "com.android.vending",
        "com.google.android.finsky",
        "com.sec.android.app.samsungapps",
        "com.huawei.appmarket",
        "com.xiaomi.market",
        "com.amazon.venezia",
        "com.oppo.market",
        "com.heytap.market",
        "com.vivo.appstore",
        "com.bbk.appstore",
        "com.transsion.phoenix",
        "com.aurora.store",
        "org.fdroid.fdroid",
    )

    /** The installer's own report on how an uninstall ended, so the log is true. */
    fun onUninstallResult(ctx: Context, pkg: String, status: Int, message: String?) {
        if (status == PackageInstaller.STATUS_SUCCESS) {
            Store.updateAutoBlocked(ctx, pkg, "removed")
            return
        }
        val reason = message?.take(60)?.replace('|', ' ')?.trim()
        val locked = lock(ctx, Policy.dpm(ctx), Policy.admin(ctx), pkg)
        val text = when {
            locked && reason != null -> "locked, remove failed: $reason"
            locked -> "locked, remove failed"
            reason != null -> "remove failed: $reason"
            else -> "remove failed"
        }
        Store.updateAutoBlocked(ctx, pkg, text)
    }

    /** Compares the phone's package list with the snapshot and handles what is new. */
    fun poll(ctx: Context) {
        if (!Policy.isDeviceOwner(ctx)) return
        if (!watching(ctx)) return
        val snapshot = Store.snapshot(ctx)
        if (snapshot.isEmpty()) return
        for (pkg in Store.allPackages(ctx)) {
            if (pkg == ctx.packageName || pkg in snapshot) continue
            runCatching { handle(ctx, pkg) }
        }
    }

    /** Silent uninstall through the device owner path. */
    private fun uninstall(ctx: Context, pkg: String): Boolean = runCatching {
        // A global uninstall block would refuse this, so lift it for this one package.
        if (Policy.isDeviceOwner(ctx)) {
            runCatching { Policy.dpm(ctx).setUninstallBlocked(Policy.admin(ctx), pkg, false) }
        }
        val intent = Intent(ctx, PackageReceiver::class.java).putExtra("uninstalled", pkg)
        val sender = PendingIntent.getBroadcast(
            ctx,
            pkg.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ).intentSender
        ctx.packageManager.packageInstaller.uninstall(pkg, sender)
        true
    }.getOrDefault(false)

    /**
     * Lets go of every app New apps held: unsuspends it, so it can be opened again, and
     * clears the list. This is the password side of LOCK WITH PASSWORD: the app stays shut
     * until someone who knows the password releases it here.
     * @return how many were released.
     */
    fun releaseAll(ctx: Context): Int {
        if (!Policy.isDeviceOwner(ctx)) return 0
        val held = Store.suspendedBefore(ctx)
        var released = 0
        for (pkg in held) {
            runCatching {
                Policy.dpm(ctx).setPackagesSuspended(Policy.admin(ctx), arrayOf(pkg), false)
                released++
            }
        }
        Store.setSuspendedBefore(ctx, emptySet())
        Store.clearAutoBlocked(ctx)
        if (released > 0) RequestLog.note("released $released held apps")
        return released
    }

    private fun lock(
        ctx: Context,
        dpm: android.app.admin.DevicePolicyManager,
        admin: android.content.ComponentName,
        pkg: String,
    ): Boolean = runCatching {
        dpm.setPackagesSuspended(admin, arrayOf(pkg), true)
        Store.setSuspendedBefore(ctx, Store.suspendedBefore(ctx) + pkg)
        true
    }.getOrDefault(false)
}
