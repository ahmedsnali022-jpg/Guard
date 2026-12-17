package com.ahmed.guard

import android.content.Context

/** How one app is blocked. */
enum class BlockMode { OFF, ALWAYS, SCHEDULE, BUDGET }

/**
 * One app's rule. start and end are minutes from midnight, days are
 * Calendar.DAY_OF_WEEK values (1 = Sunday), minutes is the daily allowance.
 */
data class AppRule(
    val mode: BlockMode = BlockMode.OFF,
    val start: Int = 23 * 60,
    val end: Int = 7 * 60,
    val days: Set<Int> = emptySet(),
    val minutes: Int = 30,
) {
    fun serialize(pkg: String): String =
        "$pkg|${mode.name}|$start|$end|${days.joinToString(",")}|$minutes"

    companion object {
        fun parse(raw: String): Pair<String, AppRule>? {
            val parts = raw.split('|')
            if (parts.size != 6) return null
            val pkg = parts[0].takeIf { it.isNotBlank() } ?: return null
            val mode = runCatching { BlockMode.valueOf(parts[1]) }.getOrDefault(BlockMode.OFF)
            val start = parts[2].toIntOrNull() ?: 23 * 60
            val end = parts[3].toIntOrNull() ?: 7 * 60
            val days = parts[4].split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
            val minutes = parts[5].toIntOrNull() ?: 30
            return pkg to AppRule(mode, start, end, days, minutes)
        }
    }
}

/** Every app rule, in one place, so the manual list and the schedules share it. */
object AppRules {
    private const val KEY = "app_rules"

    fun all(ctx: Context): Map<String, AppRule> {
        val raw = Store.prefs(ctx).getStringSet(KEY, null) ?: return emptyMap()
        val out = HashMap<String, AppRule>()
        for (entry in raw) {
            val parsed = AppRule.parse(entry) ?: continue
            out[parsed.first] = parsed.second
        }
        return out
    }

    fun get(ctx: Context, pkg: String): AppRule = all(ctx)[pkg] ?: AppRule()

    fun set(ctx: Context, pkg: String, rule: AppRule) {
        val current = all(ctx).toMutableMap()
        if (rule.mode == BlockMode.OFF) current.remove(pkg) else current[pkg] = rule
        val raw = HashSet(current.map { (p, r) -> r.serialize(p) })
        Store.prefs(ctx).edit().putStringSet(KEY, raw).commit()
    }

    fun clear(ctx: Context, pkg: String) = set(ctx, pkg, AppRule())
}
