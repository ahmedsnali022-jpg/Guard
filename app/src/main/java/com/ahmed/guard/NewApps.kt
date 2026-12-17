package com.ahmed.guard

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/**
 * What happens to an app that arrives on the phone: off, block, lock or remove.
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

    /** The watcher has work to do: an arriving app is locked or removed. */
    fun watching(ctx: Context): Boolean {
        val current = action(ctx)
        return current == Store.NEW_APP_LOCK || current == Store.NEW_APP_REMOVE
    }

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
        if (!watching(ctx)) return
        val snapshot = Store.snapshot(ctx)
        if (snapshot.isEmpty() || pkg in snapshot) return
        if (Store.autoBlocked(ctx).any { it.first == pkg }) return

        val dpm = Policy.dpm(ctx)
        val admin = Policy.admin(ctx)
        val now = System.currentTimeMillis()
        if (action(ctx) == Store.NEW_APP_REMOVE) {
            when {
                uninstall(ctx, pkg) -> Store.addAutoBlocked(ctx, pkg, now, "removing")
                lock(ctx, dpm, admin, pkg) -> Store.addAutoBlocked(ctx, pkg, now, "locked, remove refused")
                else -> Store.addAutoBlocked(ctx, pkg, now, "could not remove or lock")
            }
        } else {
            when {
                lock(ctx, dpm, admin, pkg) -> Store.addAutoBlocked(ctx, pkg, now, "locked")
                uninstall(ctx, pkg) -> Store.addAutoBlocked(ctx, pkg, now, "removing, lock refused")
                else -> Store.addAutoBlocked(ctx, pkg, now, "could not lock or remove")
            }
        }
    }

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
            handle(ctx, pkg)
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
