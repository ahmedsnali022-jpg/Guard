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

    /** The phone writes the install time itself; a few seconds of slack covers a tick. */
    private const val SLACK_MS = 5_000L

    // What the last look at the package list saw. The New apps row reads this, so the
    // watcher can be judged without installing anything: a time that keeps moving is a
    // watcher that is alive, and a package name here is an app it actually saw arrive.
    @Volatile
    var lastPollAt = 0L

    @Volatile
    var lastPollCount = 0

    @Volatile
    var lastSeenPkg = ""

    @Volatile
    var lastSeenAt = 0L

    @Volatile
    var lastDecision = ""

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

    /**
     * The outcomes that mean Guard is actually holding the app. "blocked, could not hold"
     * is deliberately not one of them: nothing is stopped, so nothing may be locked away
     * on the strength of it either.
     */
    fun isHeldOutcome(outcome: String): Boolean =
        outcome == "blocked completely" || outcome == "blocked completely (hidden)"

    /** Every package Guard is holding because it arrived new, read from the decisions. */
    fun heldDecisions(ctx: Context): Set<String> =
        Store.autoBlocked(ctx).filter { isHeldOutcome(it.third) }.map { it.first }.toSet()

    /** Installs themselves are blocked, so nothing new should arrive at all. */
    fun blocking(ctx: Context): Boolean = action(ctx) == Store.NEW_APP_BLOCK

    /** What was on the phone when the choice was made. Anything else is new. */
    fun takeSnapshot(ctx: Context) {
        Store.setSnapshot(ctx, Store.allPackages(ctx))
        // The list is a fallback now. The real answer to "is this new" is the install
        // time the phone records, anchored to this moment.
        Store.setNewAppSince(ctx, System.currentTimeMillis())
    }

    /**
     * Is this package newer than the New apps choice? The phone's own record of when the
     * app first appeared is the answer, because the list Guard keeps is not the same as
     * "installed now": it also holds apps that are uninstalled with their data kept and
     * apps that are hidden. A fresh install of an app he once removed was in that list,
     * so it was treated as old and the choice did nothing. That is the bug this replaces.
     */
    private fun isNew(ctx: Context, pkg: String, known: Map<String, Long>? = null): Boolean {
        // An app he let go by hand stays let go, even though it arrived after the choice.
        if (pkg in Store.released(ctx)) return false
        val since = Store.newAppSince(ctx)
        val installedAt = (known ?: Store.firstInstallTimes(ctx))[pkg]
        if (since > 0L && installedAt != null) return installedAt >= since - SLACK_MS
        val snapshot = Store.snapshot(ctx)
        if (snapshot.isEmpty()) return false
        return pkg !in snapshot
    }

    /** Decides what to do with one arriving package. */
    fun handle(ctx: Context, pkg: String, installedAt: Map<String, Long>? = null) {
        if (pkg == ctx.packageName) return
        if (!Policy.isDeviceOwner(ctx)) return
        val newApps = newAppsActive(ctx)
        val storeOnly = storeRow(ctx)
        if (!newApps && !storeOnly) return
        val dpm = Policy.dpm(ctx)
        val admin = Policy.admin(ctx)
        // One Guard removed is gone, and a reinstall of it is new again. Only a package
        // Guard is still holding (suspended right now) is skipped, and that is read from
        // the phone rather than from the stored note, so a release makes it eligible.
        val prior = Store.autoBlocked(ctx).firstOrNull { it.first == pkg }
        if (prior != null) {
            val held = runCatching { dpm.isPackageSuspended(admin, pkg) }.getOrDefault(false) ||
                runCatching { dpm.isApplicationHidden(admin, pkg) }.getOrDefault(false)
            // The two watchers (the service and the process) can both see the same
            // arrival within a second of each other, and one arrival must not be decided
            // twice. After that, a reinstall is a new arrival again.
            val justNow = System.currentTimeMillis() - prior.second < 15_000L
            if (held || justNow) return
            // A decision already written for this same install is not written again.
            // This is what used to put a released app straight back on the list: the
            // install time still says "new", so every pass re-decided it.
            // Only a real hold is final for this install. "blocked, could not hold" is
            // tried again on the next pass instead of being permanent.
            if (isHeldOutcome(prior.third)) {
                // Unknown install time counts as the same install: never decide twice on
                // a guess. Only a reinstall clearly later than the decision reopens it.
                val installedAt = (installedAt ?: Store.firstInstallTimes(ctx))[pkg] ?: 0L
                if (installedAt <= prior.second + 60_000L) return
            }
        }
        if (Store.newAppSince(ctx) <= 0L) {
            // Nothing to compare against yet: anchor on now, with this app left out, so an
            // app that arrives before Guard has a baseline is still treated as new.
            Store.setSnapshot(ctx, Store.allPackages(ctx) - pkg)
            Store.setNewAppSince(ctx, System.currentTimeMillis())
        }
        if (!isNew(ctx, pkg, installedAt)) return
        lastSeenPkg = pkg
        lastSeenAt = System.currentTimeMillis()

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

        val now = System.currentTimeMillis()
        // Blocked outright: held like Lock, and the uninstall block on top, so there is
        // no way back from inside the app. Lock leaves that road open on purpose.
        if (chosen == Store.NEW_APP_BLOCK_FULL) {
            val held = hold(ctx, dpm, admin, pkg)
            // Not the Protect list: that list is his own, and putting a blocked app in it
            // made the app look like a protection he chose and made it re-register every
            // time he took the entry out. The Blocked list and the uninstall block are
            // enough, and the reconcile keeps the block alive from the decision below.
            // Only a package that is really held gets locked: an app that is running must
            // not be made unremovable on the strength of a hold that failed.
            if (held) runCatching { dpm.setUninstallBlocked(admin, pkg, true) }
            val outcome = when {
                runCatching { dpm.isPackageSuspended(admin, pkg) }.getOrDefault(false) ->
                    "blocked completely"
                runCatching { dpm.isApplicationHidden(admin, pkg) }.getOrDefault(false) ->
                    "blocked completely (hidden)"
                else -> "blocked, could not hold"
            }
            lastDecision = outcome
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
        lastDecision = outcome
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
        // A phone that inherited the choice from an older build has no anchor. Set one
        // now, so everything already on the phone is old and everything after is new.
        if (Store.newAppSince(ctx) <= 0L) Store.setNewAppSince(ctx, System.currentTimeMillis())
        if (Store.snapshot(ctx).isNotEmpty()) return
        Store.setSnapshot(ctx, Store.allPackages(ctx))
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

    /**
     * Lets one held app go: unsuspended, uninstall block lifted, entry dropped, and marked
     * as let go so the next pass does not decide it again. The way back out for a single
     * app, instead of releasing everything at once.
     */
    fun releaseOne(ctx: Context, pkg: String): Boolean {
        if (!Policy.isDeviceOwner(ctx)) return false
        val dpm = Policy.dpm(ctx)
        val admin = Policy.admin(ctx)
        runCatching { dpm.setPackagesSuspended(admin, arrayOf(pkg), false) }
        runCatching { dpm.setApplicationHidden(admin, pkg, false) }
        runCatching { dpm.setUninstallBlocked(admin, pkg, false) }
        Store.removeHeldNewApp(ctx, pkg)
        Store.setSuspendedBefore(ctx, Store.suspendedBefore(ctx) - pkg)
        Store.unprotect(ctx, pkg)
        Store.removeAutoBlocked(ctx, pkg)
        Store.addReleased(ctx, pkg)
        RequestLog.note("released " + pkg)
        return true
    }

    /**
     * An older build wrote every blocked app into the Protect list. That is why a blocked
     * app showed up there as "no uninstall", and why taking the entry out looked like it
     * came back. The decision list owns those now, so the Protect list is cleaned once.
     */
    fun cleanupProtectList(ctx: Context) {
        for (pkg in heldDecisions(ctx)) Store.unprotect(ctx, pkg)
    }

    /**
     * A package that is gone is forgotten, so a fresh install of it is decided again
     * without him re-picking the choice. His rule: anything installed after the choice
     * falls under it; a reinstall is a new install.
     */
    fun forget(ctx: Context, pkg: String) {
        Store.removeReleased(ctx, pkg)
        Store.removeHeldNewApp(ctx, pkg)
        Store.setSuspendedBefore(ctx, Store.suspendedBefore(ctx) - pkg)
        Store.removeAutoBlocked(ctx, pkg)
    }

    /**
     * Forgets every remembered package that is no longer on the phone.
     *
     * Two things make this careful. The list it is given must be the one that includes
     * hidden and uninstalled-with-data packages, because an app Guard hid stops answering
     * a plain query and would otherwise look removed on the very next pass. And a list
     * that comes back short, at boot or during a slow scan, must not be read as a wave of
     * removals: below a sane size nothing is pruned, and every candidate is confirmed on
     * its own before anything is deleted.
     */
    fun pruneGone(ctx: Context, present: Set<String>) {
        if (present.size < 10) return
        fun gone(pkg: String): Boolean = pkg !in present && !stillThere(ctx, pkg)
        for (pkg in Store.released(ctx)) if (gone(pkg)) Store.removeReleased(ctx, pkg)
        for (pkg in Store.heldByNewApps(ctx)) if (gone(pkg)) Store.removeHeldNewApp(ctx, pkg)
        for ((pkg, _, _) in Store.autoBlocked(ctx)) if (gone(pkg)) Store.removeAutoBlocked(ctx, pkg)
    }

    /** Asks the package manager directly, including hidden and uninstalled-with-data. */
    private fun stillThere(ctx: Context, pkg: String): Boolean = runCatching {
        ctx.packageManager.getPackageInfo(
            pkg,
            android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES,
        )
        true
    }.getOrDefault(false)

    /** Compares the phone's package list with the snapshot and handles what is new. */
    fun poll(ctx: Context) {
        if (!Policy.isDeviceOwner(ctx)) return
        // Counted before the watching check, so a dump can tell "the choice is off"
        // apart from "nothing is running". Those are different problems.
        lastPollAt = System.currentTimeMillis()
        lastPollCount++
        if (!watching(ctx)) return
        // Never look at the list without an anchor: with none, every app on the phone
        // would count as new, which would lock the whole phone the first time it ran.
        if (Store.newAppSince(ctx) <= 0L) ensureSnapshot(ctx)
        if (Store.newAppSince(ctx) <= 0L) Store.setNewAppSince(ctx, System.currentTimeMillis())
        // Installed now, with the time each one arrived. This is the list that matters:
        // it cannot contain an app that is gone.
        val installed = Store.firstInstallTimes(ctx)
        if (installed.isEmpty()) return
        // Anything that left the phone is forgotten here too, not only on the removal
        // broadcast: a hold for an app that is gone would otherwise be counted forever.
        // allPackages, not the plain installed list: a package Guard hid is missing from
        // the plain list, and pruning on that would drop a live hold.
        runCatching { pruneGone(ctx, Store.allPackages(ctx)) }
        for (pkg in installed.keys) {
            if (pkg == ctx.packageName) continue
            runCatching { handle(ctx, pkg, installed) }
        }
    }

    private var arrivalReceiver: android.content.BroadcastReceiver? = null

    @Volatile
    var arrivalWatcherRegistered = false
        private set

    /**
     * The fast path: the system's own "a package arrived" broadcast. Android 8 stopped
     * delivering it to a receiver declared in the manifest, so it is registered while
     * this process lives. The 15 second poll is what covers the time it does not.
     */
    fun registerArrivalWatcher(ctx: Context): Boolean {
        if (arrivalReceiver != null) return true
        val filter = android.content.IntentFilter(Intent.ACTION_PACKAGE_ADDED)
            .apply { addDataScheme("package") }
        val receiver = PackageReceiver()
        val ok = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                ctx.registerReceiver(receiver, filter)
            }
            true
        }.getOrDefault(false)
        if (ok) {
            arrivalReceiver = receiver
            arrivalWatcherRegistered = true
        }
        return ok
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
        val held = Store.heldByNewApps(ctx)
        var released = 0
        for (pkg in held) {
            runCatching {
                Policy.dpm(ctx).setPackagesSuspended(Policy.admin(ctx), arrayOf(pkg), false)
                Policy.dpm(ctx).setApplicationHidden(Policy.admin(ctx), pkg, false)
                Policy.dpm(ctx).setUninstallBlocked(Policy.admin(ctx), pkg, false)
                Store.unprotect(ctx, pkg)
                Store.addReleased(ctx, pkg)
                released++
            }
        }
        // Anything else still on the decision list is let go too, or it would come back.
        for (entry in Store.autoBlocked(ctx)) {
            runCatching {
                Policy.dpm(ctx).setPackagesSuspended(Policy.admin(ctx), arrayOf(entry.first), false)
                Policy.dpm(ctx).setApplicationHidden(Policy.admin(ctx), entry.first, false)
                Policy.dpm(ctx).setUninstallBlocked(Policy.admin(ctx), entry.first, false)
                Store.unprotect(ctx, entry.first)
                Store.addReleased(ctx, entry.first)
            }
        }
        Store.setHeldByNewApps(ctx, emptySet())
        Store.clearAutoBlocked(ctx)
        if (released > 0) RequestLog.note("released $released held apps")
        return released
    }

    /**
     * Stops an app opening. Suspension is the right mechanism, but the phone is asked
     * afterwards whether it took it: setPackagesSuspended returns the packages it could
     * not suspend and this used to be read as success, which is how BLOCK COMPLETELY
     * ended up doing nothing but locking uninstall. If suspension was refused, the app is
     * hidden instead, which also takes it off the launcher and stops it running.
     */
    private fun hold(
        ctx: Context,
        dpm: android.app.admin.DevicePolicyManager,
        admin: android.content.ComponentName,
        pkg: String,
    ): Boolean {
        runCatching { dpm.setPackagesSuspended(admin, arrayOf(pkg), true) }
        var ok = runCatching { dpm.isPackageSuspended(admin, pkg) }.getOrDefault(false)
        if (!ok && flaggedSuspended(ctx, pkg)) {
            // Suspended already, by an admin that is gone. The phone keeps the name of
            // whoever suspended it first, which is why its dialog still says Andoff, and
            // a second suspend call does not take the name over. Let it go and take it
            // again, so the block belongs to Guard and is named Guard.
            runCatching { dpm.setPackagesSuspended(admin, arrayOf(pkg), false) }
            runCatching { dpm.setPackagesSuspended(admin, arrayOf(pkg), true) }
            ok = runCatching { dpm.isPackageSuspended(admin, pkg) }.getOrDefault(false)
        }
        if (ok) {
            Store.addHeldNewApp(ctx, pkg)
            return true
        }
        val hidden = runCatching { dpm.setApplicationHidden(admin, pkg, true) }.getOrDefault(false)
        if (hidden) Store.addHeldNewApp(ctx, pkg)
        return hidden
    }

    /** True when the phone has this package suspended, whoever suspended it. */
    private fun flaggedSuspended(ctx: Context, pkg: String): Boolean = runCatching {
        (ctx.packageManager.getApplicationInfo(
            pkg,
            android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES,
        ).flags and android.content.pm.ApplicationInfo.FLAG_SUSPENDED) != 0
    }.getOrDefault(false)

    private fun lock(
        ctx: Context,
        dpm: android.app.admin.DevicePolicyManager,
        admin: android.content.ComponentName,
        pkg: String,
    ): Boolean = hold(ctx, dpm, admin, pkg)
}
