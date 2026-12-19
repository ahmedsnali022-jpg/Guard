package com.ahmed.guard.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock

/**
 * The launchable apps, with their names, worked out once and kept.
 *
 * Asking the package manager for every app's label is the slowest thing the screen does,
 * and it used to happen on the main thread on every reload, which is how the app came to
 * hang. The list is now built off the main thread once, kept for a minute, and dropped
 * when a package changes.
 */
object AppListCache {
    private const val TTL_MS = 60_000L

    @Volatile private var cached: List<Pair<String, String>> = emptyList()
    @Volatile private var at = 0L

    fun clear() {
        at = 0L
    }

    fun get(ctx: Context): List<Pair<String, String>> {
        val now = SystemClock.elapsedRealtime()
        val kept = cached
        if (kept.isNotEmpty() && now - at < TTL_MS) return kept
        val pm = ctx.packageManager
        val seen = HashSet<String>()
        val out = ArrayList<Pair<String, String>>()
        try {
            val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            val list = pm.queryIntentActivities(main, 0)
            for (ri in list) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == ctx.packageName) continue
                if (!seen.add(pkg)) continue
                val name = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (e: Exception) {
                    pkg
                }
                out.add(pkg to name)
            }
            out.sortBy { it.second.lowercase() }
        } catch (e: Exception) {
            // An empty list is better than a crash; the cache simply stays empty.
        }
        cached = out
        at = now
        return out
    }
}
