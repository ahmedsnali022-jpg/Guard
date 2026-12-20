package com.ahmed.guard

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import java.util.Calendar

/**
 * The one place that decides whether an app is blocked right now. The manual
 * blocked list and the schedules both feed it, and it is the only code that
 * suspends and releases apps.
 */
object BlockEngine {

    fun blockedNow(ctx: Context, pkg: String, rule: AppRule, now: Long): Boolean = when (rule.mode) {
        BlockMode.OFF -> false
        BlockMode.ALWAYS -> true
        BlockMode.SCHEDULE -> inWindow(rule, now)
        // Our own clock decides. The system total only ever seeds it, so a
        // lagging total cannot keep an app open past its allowance.
        BlockMode.BUDGET -> UsageClock.ownMs(ctx, pkg) >= rule.minutes * 60_000L
    }

    private fun inWindow(rule: AppRule, now: Long): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val day = cal.get(Calendar.DAY_OF_WEEK)
        val minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val start = rule.start
        val end = rule.end
        val dayOk = rule.days.isEmpty() || rule.days.contains(day)
        if (start == end) return dayOk
        return if (start < end) {
            dayOk && minute >= start && minute < end
        } else {
            // Wraps midnight: the evening part belongs to the chosen day, the
            // morning part belongs to the day the window started on.
            val eveningDay = if (minute >= start) day else previousDay(day)
            val dayMatches = rule.days.isEmpty() || rule.days.contains(eveningDay)
            dayMatches && (minute >= start || minute < end)
        }
    }

    private fun previousDay(day: Int): Int = if (day == Calendar.SUNDAY) Calendar.SATURDAY else day - 1

    /**
     * Foreground time today for every app, or null when usage access is missing.
     * One query per pass, because one answer seeds several packages.
     */
    fun systemTotalsToday(ctx: Context): Map<String, Long>? {
        if (!usageAllowed(ctx)) return null
        val usm = ctx.getSystemService(UsageStatsManager::class.java) ?: return null
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val stats = runCatching {
            usm.queryAndAggregateUsageStats(start, System.currentTimeMillis())
        }.getOrNull() ?: return null
        return stats.mapValues { it.value.totalTimeInForeground }
    }

    fun usageAllowed(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = runCatching {
            ops.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                ctx.packageName,
            )
        }.getOrDefault(AppOpsManager.MODE_ERRORED)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Everything that should be suspended right now. */
    fun effective(ctx: Context): Set<String> {
        val out = HashSet(Store.blockedApps(ctx))
        val rules = AppRules.all(ctx)
        seedBudgets(ctx, rules)
        val now = System.currentTimeMillis()
        for ((pkg, rule) in rules) {
            if (rule.mode != BlockMode.OFF && blockedNow(ctx, pkg, rule, now)) out.add(pkg)
        }
        return out
    }

    /**
     * Nothing is seeded from the system any more. Its totals are per calendar day,
     * and the minute path is not allowed to depend on the calendar at all: the app's
     * own monotonic count is the whole of the truth.
     */
    private fun seedBudgets(ctx: Context, rules: Map<String, AppRule>) {
        // Intentionally empty. Kept so the call site and the reason stay visible.
    }

    private const val KEY_LAST_WALL = "last_wall_ms"
    private const val BACK_JUMP_MS = 120_000L

    @Volatile
    var clockNotice: String? = null

    /** Releases everything Guard suspended or hid, for the master Off. */
    @Synchronized
    fun releaseAll(ctx: Context) {
        if (!Policy.isDeviceOwner(ctx)) return
        val dpm = Policy.dpm(ctx)
        val admin = Policy.admin(ctx)
        val suspended = Store.suspendedBefore(ctx) + Store.heldByNewApps(ctx)
        if (suspended.isNotEmpty()) {
            runCatching { dpm.setPackagesSuspended(admin, suspended.toTypedArray(), false) }
        }
        for (p in suspended + Store.blockedApps(ctx)) {
            runCatching { dpm.setApplicationHidden(admin, p, false) }
        }
        Store.setSuspendedBefore(ctx, emptySet())
        Store.setHeldByNewApps(ctx, emptySet())
    }

    /** Suspends what should be suspended and releases what should not be. */
    @Synchronized
    fun reconcile(ctx: Context) {
        if (!Policy.isDeviceOwner(ctx)) return
        // A clock that jumps backwards must never open an app early: keep what is
        // blocked right now and say so, rather than trusting the new wall time.
        val nowWall = System.currentTimeMillis()
        val lastWall = Store.prefs(ctx).getLong(KEY_LAST_WALL, 0L)
        val jumpedBack = lastWall > 0L && nowWall < lastWall - BACK_JUMP_MS
        Store.prefs(ctx).edit().putLong(KEY_LAST_WALL, nowWall).commit()
        if (jumpedBack) {
            clockNotice = "The clock moved back to " +
                java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.US).format(java.util.Date(nowWall)) +
                ". Blocked apps were left blocked rather than reopened early."
            return
        }
        // The arriving-app holds are part of what must stay suspended. Without them the
        // rule engine sees a package it never blocked and releases it on the next pass,
        // which is exactly how a blocked new app came back about a minute later.
        val want = effective(ctx) + NewApps.heldDecisions(ctx)
        val before = Store.suspendedBefore(ctx)
        // What New apps is holding is not this engine's to release. It used to be, because
        // both wrote one set, and that is exactly why a blocked new app came back to life
        // about a minute after it was caught.
        val heldByNew = Store.heldByNewApps(ctx)
        val toSuspend = want - before
        val toRelease = (before - want) - heldByNew
        val dpm = Policy.dpm(ctx)
        val admin = Policy.admin(ctx)
        if (toSuspend.isNotEmpty()) {
            runCatching { dpm.setPackagesSuspended(admin, toSuspend.toTypedArray(), true) }
        }
        if (toRelease.isNotEmpty()) {
            runCatching { dpm.setPackagesSuspended(admin, toRelease.toTypedArray(), false) }
        }
        // Hiding follows the manual list only, never a schedule: an app that comes
        // back at 07:00 should not have to reappear on the launcher.
        val hide = Store.bool(ctx, Store.HIDE_BLOCKED, false)
        val decided = NewApps.heldDecisions(ctx)
        for (p in (want - Store.blockedApps(ctx)) - heldByNew - decided) {
            runCatching { dpm.setApplicationHidden(admin, p, false) }
        }
        for (p in Store.blockedApps(ctx)) {
            runCatching { dpm.setApplicationHidden(admin, p, hide) }
        }
        Store.setSuspendedBefore(ctx, want - heldByNew)
    }
}
