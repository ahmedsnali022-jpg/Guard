package com.ahmed.guard

import android.content.Context
import android.os.UserManager

/**
 * One block of text that asks the phone, not Guard's own notes, who controls it and what
 * it is refusing. Every row Guard shows is Guard's reading of the phone; this is the raw
 * reading itself, so a refusal can be named instead of guessed at.
 *
 * Everything here is binder work over the whole package list, so it must be called off
 * the main thread.
 */
object Diagnostics {

    fun text(ctx: Context): String {
        val sb = StringBuilder()
        val dpm = runCatching { Policy.dpm(ctx) }.getOrNull()
        val admin = Policy.admin(ctx)

        sb.appendLine("DEVICE OWNER")
        sb.appendLine("  guard is owner: " + Policy.isDeviceOwner(ctx))
        sb.appendLine("  owner package: " + ownerPackage(ctx, dpm))
        sb.appendLine("  profile owner: " + profileOwner(ctx, dpm))
        sb.appendLine("  guard admin active: " + runCatching { dpm?.isAdminActive(admin) }.getOrDefault(false))
        sb.appendLine()

        sb.appendLine("ADMIN APPS")
        val admins = runCatching { dpm?.activeAdmins }.getOrNull()
        if (admins.isNullOrEmpty()) {
            sb.appendLine("  none")
        } else {
            for (a in admins) sb.appendLine("  " + a.packageName)
        }
        sb.appendLine("  family link installed: " + hasFamilyLink(ctx))
        sb.appendLine()

        sb.appendLine("RESTRICTIONS ON THE PHONE")
        val restrictions = runCatching {
            ctx.getSystemService(UserManager::class.java)?.userRestrictions
        }.getOrNull()
        val on = restrictions?.keySet()?.sorted()?.filter {
            runCatching { restrictions.getBoolean(it) }.getOrDefault(false)
        }.orEmpty()
        if (on.isEmpty()) sb.appendLine("  none")
        else for (key in on) sb.appendLine("  $key")
        sb.appendLine()

        // What the phone itself says about every app on it. This is the answer to "why
        // will it not uninstall", and it cannot be wrong the way a stored list can.
        val installed = Store.firstInstallTimes(ctx).keys.sorted()
        sb.appendLine("APPS THE PHONE REFUSES TO UNINSTALL (" + installed.size + " installed)")
        val refused = installed.filter {
            runCatching { dpm?.isUninstallBlocked(admin, it) ?: false }.getOrDefault(false)
        }
        if (refused.isEmpty()) sb.appendLine("  none")
        else {
            for (pkg in refused.take(40)) sb.appendLine("  " + pkg)
            if (refused.size > 40) sb.appendLine("  and " + (refused.size - 40) + " more")
        }
        sb.appendLine()

        val hidden = installed.filter {
            runCatching { dpm?.isApplicationHidden(admin, it) ?: false }.getOrDefault(false)
        }
        sb.appendLine("APPS HIDDEN BY GUARD")
        if (hidden.isEmpty()) sb.appendLine("  none") else for (pkg in hidden) sb.appendLine("  " + pkg)
        sb.appendLine()

        val held = installed.filter {
            runCatching { dpm?.isPackageSuspended(admin, it) ?: false }.getOrDefault(false)
        }
        sb.appendLine("DECISIONS ON ARRIVING APPS")
        val decisions = Store.autoBlocked(ctx)
        if (decisions.isEmpty()) sb.appendLine("  none")
        else for ((pkg, at, outcome) in decisions.take(40)) {
            sb.appendLine("  " + pkg + " · " + outcome + " · " + ago(at) + " ago")
        }
        sb.appendLine("  total decisions: " + decisions.size)
        sb.appendLine("  held by new apps: " + Store.heldByNewApps(ctx).size + " apps")
        sb.appendLine("  let go by hand: " + (Store.released(ctx).size) + " apps")
        sb.appendLine()

        sb.appendLine("SUSPENSIONS LEFT BY ANOTHER ADMIN")
        sb.appendLine("  " + (Policy.foreignSuspensions ?: "none found"))
        sb.appendLine()

        sb.appendLine("APPS HELD (SUSPENDED) BY GUARD")
        if (held.isEmpty()) sb.appendLine("  none") else for (pkg in held) sb.appendLine("  " + pkg)
        sb.appendLine()

        sb.appendLine("DNS CACHE")
        sb.appendLine("  " + Upstream.describe())
        sb.appendLine()

        sb.appendLine("NEW APPS WATCHER")
        sb.appendLine("  choice: " + Store.newAppAction(ctx))
        val chosenAt = Store.newAppActionAt(ctx)
        sb.appendLine("  choice set: " + if (chosenAt <= 0L) "never written" else ago(chosenAt) + " ago")
        sb.appendLine("  watcher service: " + if (WatchService.running) "running" else "not running")
        sb.appendLine("  watch error: " + (Policy.watchError ?: "none"))
        sb.appendLine("  arrival receiver: " + NewApps.arrivalWatcherRegistered)
        sb.appendLine("  checks run: " + NewApps.lastPollCount)
        val lastPoll = NewApps.lastPollAt
        sb.appendLine(
            "  last check: " + if (lastPoll <= 0L) "never"
            else ago(lastPoll) + " ago"
        )
        sb.appendLine(
            "  last app seen: " + if (NewApps.lastSeenPkg.isBlank()) "none"
            else NewApps.lastSeenPkg + " (" + ago(NewApps.lastSeenAt) + " ago)"
        )
        sb.appendLine("  last decision: " + NewApps.lastDecision.ifBlank { "none" })
        val since = Store.newAppSince(ctx)
        sb.appendLine("  counting new since: " + if (since <= 0L) "not set" else ago(since) + " ago")
        sb.appendLine("  apps known then: " + Store.snapshot(ctx).size)
        sb.appendLine()
        sb.appendLine("UNINSTALL SWITCHES")
        sb.appendLine("  every-app switch: " + Store.bool(ctx, Store.BLOCK_ALL_UNINSTALL))
        sb.appendLine("  protect list: " + Store.protectedApps(ctx).size + " apps")
        sb.appendLine("  no-clear list: " + (Store.userControlApplied(ctx)).size + " apps")
        sb.appendLine("  no-clear also blocks uninstall here: " + Store.noClearBlocksUninstall(ctx))
        sb.appendLine("  note says: " + Store.uninstallApplied(ctx).size + " packages")
        sb.appendLine("  last reconcile: " + (Policy.uninstallReport ?: "not run since this build"))
        return sb.toString()
    }

    private fun ownerPackage(ctx: Context, dpm: android.app.admin.DevicePolicyManager?): String {
        val name = runCatching {
            ctx.getSystemService(android.app.admin.DevicePolicyManager::class.java)
                ?.let { d ->
                    val method = d.javaClass.getMethod("getDeviceOwnerComponentOnAnyUser")
                    (method.invoke(d) as? android.content.ComponentName)?.packageName
                }
        }.getOrNull()
        if (!name.isNullOrBlank()) return name
        return if (Policy.isDeviceOwner(ctx)) ctx.packageName else "none"
    }

    private fun profileOwner(ctx: Context, dpm: android.app.admin.DevicePolicyManager?): String {
        val name = runCatching {
            ctx.getSystemService(android.app.admin.DevicePolicyManager::class.java)
                ?.let { d ->
                    val method = d.javaClass.getMethod("getProfileOwner")
                    (method.invoke(d) as? android.content.ComponentName)?.packageName
                }
        }.getOrNull()
        return name ?: "none"
    }

    private fun hasFamilyLink(ctx: Context): Boolean = runCatching {
        ctx.packageManager.getPackageInfo("com.google.android.apps.kids.familylink", 0)
        true
    }.getOrDefault(false)

    private fun ago(at: Long): String {
        val s = ((System.currentTimeMillis() - at) / 1000L).coerceAtLeast(0L)
        return when {
            s < 60 -> "$s s"
            s < 3600 -> "${s / 60} min"
            s < 86400 -> "${s / 3600} h"
            else -> "${s / 86400} d"
        }
    }
}
