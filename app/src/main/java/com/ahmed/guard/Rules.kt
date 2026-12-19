package com.ahmed.guard

import android.content.Context

enum class Action { BLOCK, ALLOW }

/**
 * One network rule. Scope null means "every app"; otherwise it is a package name.
 * A plain name covers the domain and every subdomain; * matches any run of
 * characters except a dot, ** matches anything. Allow beats Block inside the
 * scope that matched.
 */
data class Rule(val action: Action, val scope: String?, val pattern: String) {

    fun serialize(): String =
        "${if (action == Action.BLOCK) "b" else "a"}|${scope ?: "*"}|$pattern"

    companion object {
        fun parse(line: String): Rule? {
            val parts = line.split('|', limit = 3)
            if (parts.size != 3) return null
            val action = when (parts[0]) {
                "b" -> Action.BLOCK
                "a" -> Action.ALLOW
                else -> return null
            }
            val scope = if (parts[1] == "*") null else parts[1].takeIf { it.isNotEmpty() }
            val pattern = parts[2]
            if (pattern.isEmpty()) return null
            return Rule(action, scope, pattern)
        }
    }
}

/** A verdict plus which layer decided it, so the log can say what caught the request. */
data class Verdict(val action: Action, val layer: String, val pattern: String? = null)

class ScopeSet(
    val allowExact: Set<String>,
    val blockExact: Set<String>,
    val allowWild: List<Pair<Regex, String>>,
    val blockWild: List<Pair<Regex, String>>,
) {
    fun matchesExact(host: String): Pair<Boolean, Boolean> {
        var allow = false
        var block = false
        var name = host
        while (name.isNotEmpty()) {
            if (!allow && name in allowExact) allow = true
            if (!block && name in blockExact) block = true
            if (allow && block) break
            val dot = name.indexOf('.')
            if (dot < 0) break
            name = name.substring(dot + 1)
        }
        return allow to block
    }

    fun matchesWild(host: String): Pair<String?, String?> {
        var allow: String? = null
        var block: String? = null
        for ((regex, pattern) in allowWild) {
            if (allow == null && regex.matches(host)) allow = pattern
        }
        for ((regex, pattern) in blockWild) {
            if (block == null && regex.matches(host)) block = pattern
        }
        return allow to block
    }

    fun verdict(host: String): Pair<Action, String?>? {
        val (exactAllow, exactBlock) = matchesExact(host)
        val (wildAllow, wildBlock) = matchesWild(host)
        return when {
            exactAllow -> Action.ALLOW to host
            wildAllow != null -> Action.ALLOW to wildAllow
            exactBlock -> Action.BLOCK to host
            wildBlock != null -> Action.BLOCK to wildBlock
            else -> null
        }
    }
}

/** Immutable snapshot the DNS service reads without locking. */
class RuleSet(
    private val global: ScopeSet,
    private val perApp: Map<String, ScopeSet>,
    private val blocklist: Set<String>,
    private val dohHosts: Set<String>,
    /** Apps the general rules do not apply to. Their own rules still do. */
    private val excluded: Set<String> = emptySet(),
) {
    /**
     * packages are every package sharing the querying UID; empty when the query
     * could not be attributed to an app.
     */
    fun verdict(host: String, packages: List<String>): Verdict {
        // 1. per-app rules, the highest scope that matches
        if (packages.isNotEmpty()) {
            var allow: String? = null
            var block: String? = null
            for (pkg in packages) {
                val scope = perApp[pkg] ?: continue
                when (val v = scope.verdict(host)) {
                    null -> {}
                    else -> if (v.first == Action.ALLOW) {
                        if (allow == null) allow = v.second
                    } else {
                        if (block == null) block = v.second
                    }
                }
            }
            if (allow != null) return Verdict(Action.ALLOW, "app rule", allow)
            if (block != null) return Verdict(Action.BLOCK, "app rule", block)
        }
        // 2. global rules, unless every app asking is excluded from them
        if (packages.isNotEmpty() && packages.all { it in excluded }) {
            val under = skipGlobal(host)
            // "none" here used to read like "nothing matched", which hid the real reason:
            // this app is on the excluded list, so his own rules never applied to it.
            return if (under.action == Action.ALLOW) Verdict(Action.ALLOW, "excluded app", null) else under
        }
        when (val v = global.verdict(host)) {
            null -> {}
            else -> return Verdict(v.first, "rule", v.second)
        }
        // 3. the phone-wide table, the same one SafeWeb ships. A per-app or global
        // allow above still wins, so his own exceptions keep working.
        if (BigList.blocked(host)) return Verdict(Action.BLOCK, "phone list", host)
        // 3b. the plain domain blocklist
        if (inList(blocklist, host)) return Verdict(Action.BLOCK, "blocklist", host)
        // 4. known DNS-over-HTTPS hosts
        if (inList(dohHosts, host)) return Verdict(Action.BLOCK, "DoH list", host)
        return Verdict(Action.ALLOW, "none")
    }

    /** The layers under the rules, for an app the general rules do not apply to. */
    private fun skipGlobal(host: String): Verdict {
        if (BigList.blocked(host)) return Verdict(Action.BLOCK, "phone list", host)
        if (inList(blocklist, host)) return Verdict(Action.BLOCK, "blocklist", host)
        if (inList(dohHosts, host)) return Verdict(Action.BLOCK, "DoH list", host)
        return Verdict(Action.ALLOW, "none")
    }

    private fun inList(list: Set<String>, host: String): Boolean {
        if (list.isEmpty()) return false
        var name = host
        while (name.isNotEmpty()) {
            if (name in list) return true
            val dot = name.indexOf('.')
            if (dot < 0) return false
            name = name.substring(dot + 1)
        }
        return false
    }

    companion object {
        val EMPTY = RuleSet(
            ScopeSet(emptySet(), emptySet(), emptyList(), emptyList()),
            emptyMap(),
            emptySet(),
            emptySet(),
        )
    }
}

object Rules {
    private const val KEY = "rules"

    /**
     * Bumped on every write. The filter rebuilds its snapshot when this moves, so a rule
     * he adds takes effect on the next lookup without depending on a listener firing.
     * A rule that is saved but not applied is worse than no rule at all.
     */
    val version = java.util.concurrent.atomic.AtomicInteger(0)

    fun all(ctx: Context): List<Rule> =
        Store.prefs(ctx).getStringSet(KEY, null)
            ?.mapNotNull { Rule.parse(it) }
            ?.sortedWith(compareBy({ it.scope != null }, { it.scope ?: "" }, { it.pattern }))
            ?: emptyList()

    fun add(ctx: Context, rule: Rule): Boolean {
        val current = all(ctx)
        if (current.any { it == rule }) return false
        val set = HashSet(current.map { it.serialize() })
        set.add(rule.serialize())
        Store.prefs(ctx).edit().putStringSet(KEY, set).commit()
        version.incrementAndGet()
        return true
    }

    fun addAll(ctx: Context, rules: List<Rule>): Int {
        val current = all(ctx).toMutableList()
        val known = current.map { it.serialize() }.toHashSet()
        var added = 0
        for (rule in rules) {
            if (known.add(rule.serialize())) {
                current.add(rule)
                added++
            }
        }
        if (added > 0) {
            Store.prefs(ctx).edit()
                .putStringSet(KEY, current.map { it.serialize() }.toHashSet())
                .commit()
            version.incrementAndGet()
        }
        return added
    }

    fun remove(ctx: Context, rule: Rule) {
        val set = all(ctx).filter { it != rule }.map { it.serialize() }.toHashSet()
        Store.prefs(ctx).edit().putStringSet(KEY, set).commit()
        version.incrementAndGet()
    }

    /** Builds the snapshot the DNS service uses. */
    fun build(ctx: Context): RuleSet {
        val rules = all(ctx)
        // The rule layer has its own switch; off, no rule is loaded at all.
        val active = rules.ifEmpty { emptyList() }
        val effective = if (Store.bool(ctx, Store.RULES_ACTIVE, true)) active else emptyList()
        val globalAllowExact = HashSet<String>()
        val globalBlockExact = HashSet<String>()
        val globalAllowWild = ArrayList<Pair<Regex, String>>()
        val globalBlockWild = ArrayList<Pair<Regex, String>>()
        val perApp = HashMap<String, MutableList<Rule>>()

        for (rule in effective) {
            val scope = rule.scope
            if (scope != null) {
                perApp.getOrPut(scope) { ArrayList() }.add(rule)
                continue
            }
            val wild = rule.pattern.contains('*')
            when {
                !wild && rule.action == Action.ALLOW -> globalAllowExact.add(rule.pattern)
                !wild -> globalBlockExact.add(rule.pattern)
                rule.action == Action.ALLOW -> globalAllowWild.add(toRegex(rule.pattern) to rule.pattern)
                else -> globalBlockWild.add(toRegex(rule.pattern) to rule.pattern)
            }
        }

        val scopes = HashMap<String, ScopeSet>()
        for ((pkg, list) in perApp) {
            val allowExact = HashSet<String>()
            val blockExact = HashSet<String>()
            val allowWild = ArrayList<Pair<Regex, String>>()
            val blockWild = ArrayList<Pair<Regex, String>>()
            for (rule in list) {
                val wild = rule.pattern.contains('*')
                when {
                    !wild && rule.action == Action.ALLOW -> allowExact.add(rule.pattern)
                    !wild -> blockExact.add(rule.pattern)
                    rule.action == Action.ALLOW -> allowWild.add(toRegex(rule.pattern) to rule.pattern)
                    else -> blockWild.add(toRegex(rule.pattern) to rule.pattern)
                }
            }
            scopes[pkg] = ScopeSet(allowExact, blockExact, allowWild, blockWild)
        }

        return RuleSet(
            global = ScopeSet(globalAllowExact, globalBlockExact, globalAllowWild, globalBlockWild),
            perApp = scopes,
            blocklist = Store.domains(ctx),
            dohHosts = Blocklist.LOOPHOLES,
            excluded = Store.excludedApps(ctx),
        )
    }

    /** Turns a pattern into an anchored regex: * stops at a dot, ** crosses dots. */
    fun toRegex(pattern: String): Regex {
        val sb = StringBuilder("^")
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '*' && i + 1 < pattern.length && pattern[i + 1] == '*' -> {
                    sb.append(".*")
                    i += 2
                }
                c == '*' -> {
                    sb.append("[^.]*")
                    i++
                }
                else -> {
                    sb.append(Regex.escape(c.toString()))
                    i++
                }
            }
        }
        sb.append('$')
        return Regex(sb.toString(), RegexOption.IGNORE_CASE)
    }

    /** Cleans what he typed into a rule pattern, or null when it is not usable. */
    fun normalizePattern(input: String): String? {
        var s = input.trim().lowercase()
        if (s.isEmpty()) return null
        s = s.substringAfter("://")
        s = s.substringBefore('/').substringBefore('?').substringBefore('#')
        s = s.substringAfter('@')
        s = s.trim().trim('.')
        if (s == "*") s = "**"
        if (s.isEmpty()) return null
        if (s.length > 253) return null
        val ok = s.all {
            it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '.' || it == '_' || it == '*'
        } && s.contains('.') || s == "**"
        if (!ok) return null
        if (s.replace("*", "").isEmpty()) return "**"
        return s
    }
}
