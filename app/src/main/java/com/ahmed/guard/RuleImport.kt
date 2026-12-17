package com.ahmed.guard

import android.content.Context

/**
 * Reads a blocklist file: one host per line, or hosts-file lines such as
 * "0.0.0.0 example.com" and "127.0.0.1 example.com", with # comments.
 */
object RuleImport {

    data class Result(val read: Int, val added: Int, val duplicates: Int, val rejected: Int) {
        fun summary(): String = "$read lines read, $added added, $duplicates already there, $rejected rejected"
    }

    fun parse(text: String): Pair<List<String>, Int> {
        val patterns = ArrayList<String>()
        var read = 0
        var rejected = 0
        for (raw in text.lineSequence()) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) continue
            read++
            val candidate = when {
                line.startsWith("0.0.0.0") || line.startsWith("127.0.0.1") ||
                    line.startsWith("::1") || line.startsWith("::") -> {
                    line.split(Regex("\\s+")).getOrNull(1)
                }
                else -> line.split(Regex("\\s+")).firstOrNull()
            }
            val pattern = candidate?.let { Rules.normalizePattern(it) }
            if (pattern == null) {
                rejected++
            } else {
                patterns.add(pattern)
            }
        }
        return patterns to rejected
    }

    /**
     * scope null imports for every app; a package name fills that one app's list.
     * Imported entries are always Block: the file format has no action column.
     */
    fun importText(ctx: Context, text: String, scope: String? = null): Result {
        val (patterns, rejected) = parse(text)
        val read = patterns.size + rejected
        val rules = patterns.distinct().map { Rule(Action.BLOCK, scope, it) }
        val duplicates = rules.size - Rules.addAll(ctx, rules)
        return Result(read, rules.size - duplicates, duplicates, rejected)
    }
}
