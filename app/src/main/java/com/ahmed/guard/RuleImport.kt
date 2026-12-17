package com.ahmed.guard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads a list of hostnames out of whatever file he picked.
 *
 * Plain text and hosts files keep the original rules: one entry per line, the
 * second word on a hosts line, # comments, blank lines ignored. CSV and JSON are
 * recognised by their content. Anything unrecognised, including binary, falls
 * back to the text reader so nothing regresses.
 */
object RuleImport {

    enum class Format(val label: String) {
        TEXT("text"),
        HOSTS("hosts"),
        CSV("csv"),
        JSON("json"),
    }

    data class Result(
        val read: Int,
        val added: Int,
        val duplicates: Int,
        val rejected: Int,
        val format: Format,
        val action: Action,
    ) {
        fun summary(): String {
            val mode = if (action == Action.BLOCK) "Blocked" else "Allowed"
            return "$read read, $added added, $duplicates already there, $rejected rejected - ${format.label}, $mode"
        }
    }

    /** Column and key names that mean "this is the hostname". */
    private val HOST_KEYS = setOf(
        "domain", "domains", "host", "hosts", "hostname", "hostnames",
        "url", "urls", "site", "sites", "website", "websites",
    )

    private val IPV4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    private val HOSTS_PREFIXES = listOf("0.0.0.0", "127.0.0.1", "::1", "::")

    /**
     * scope null imports for every app; a package name fills that one app's list.
     * action is what he chose before picking the file.
     */
    fun importText(
        ctx: Context,
        text: String,
        scope: String? = null,
        action: Action = Action.BLOCK,
    ): Result {
        val clean = text.removePrefix("\uFEFF")
        val (candidates, format) = collect(clean)
        val patterns = ArrayList<String>()
        var rejected = 0
        for (candidate in candidates) {
            val pattern = candidatePattern(candidate)
            if (pattern == null) rejected++ else patterns.add(pattern)
        }
        val rules = patterns.distinct().map { Rule(action, scope, it) }
        val duplicates = rules.size - Rules.addAll(ctx, rules)
        return Result(candidates.size, rules.size - duplicates, duplicates, rejected, format, action)
    }

    /** The strings that might be hostnames, plus what the file looked like. */
    fun collect(text: String): Pair<List<String>, Format> {
        val trimmed = text.trim()
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            val fromJson = parseJson(trimmed)
            if (fromJson != null) return fromJson to Format.JSON
        }
        val lines = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
        if (lines.isEmpty()) return emptyList<String>() to Format.TEXT
        if (lines.any { line -> HOSTS_PREFIXES.any { line.startsWith(it) } }) {
            return lines.mapNotNull { hostsEntry(it) } to Format.HOSTS
        }
        val delimiter = csvDelimiter(lines)
        if (delimiter != null) return csvCandidates(lines, delimiter) to Format.CSV
        return lines.mapNotNull { textEntry(it) } to Format.TEXT
    }

    // ---- plain text and hosts files -------------------------------------

    private fun hostsEntry(line: String): String? =
        if (HOSTS_PREFIXES.any { line.startsWith(it) }) {
            line.split(Regex("\\s+")).getOrNull(1)
        } else {
            line.split(Regex("\\s+")).firstOrNull()
        }

    private fun textEntry(line: String): String? =
        line.substringBefore('#').trim().split(Regex("\\s+")).firstOrNull()

    // ---- csv ------------------------------------------------------------

    /** The delimiter this file is written with, or null when it is not csv. */
    private fun csvDelimiter(lines: List<String>): Char? {
        val sample = lines.take(20)
        for (delimiter in listOf(',', ';', '\t')) {
            val counts = sample.map { line -> splitRow(line, delimiter).size }
            val multi = counts.count { it > 1 }
            if (multi == 0) continue
            if (multi < (sample.size + 1) / 2) continue
            val header = splitRow(sample.first(), delimiter).map { it.trim().lowercase() }
            val named = header.any { it in HOST_KEYS }
            // A header naming the host column is proof; otherwise most rows have
            // to look like several cells, which a plain hostname list does not.
            if (named || sample.all { splitRow(it, delimiter).size == counts.first() }) return delimiter
        }
        return null
    }

    private fun csvCandidates(lines: List<String>, delimiter: Char): List<String> {
        val rows = lines.map { splitRow(it, delimiter) }
        val header = rows.firstOrNull()
        val column = header?.indexOfFirst { it.trim().lowercase() in HOST_KEYS } ?: -1
        val body = if (column >= 0) rows.drop(1) else rows
        val out = ArrayList<String>(body.size)
        for (row in body) {
            val cell = if (column >= 0) {
                row.getOrNull(column)
            } else {
                row.firstOrNull { looksLikeHost(it) }
            }
            // An empty entry keeps a row with nothing usable in the counts.
            out.add(cell ?: "")
        }
        return out
    }

    /** Splits one csv row, honouring quotes and doubled quotes. */
    private fun splitRow(line: String, delimiter: Char): List<String> {
        val out = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> {
                    cell.append('"')
                    i++
                }
                c == '"' -> quoted = !quoted
                c == delimiter && !quoted -> {
                    out.add(cell.toString())
                    cell.setLength(0)
                }
                else -> cell.append(c)
            }
            i++
        }
        out.add(cell.toString())
        return out
    }

    // ---- json -----------------------------------------------------------

    /** Null when this is not JSON, so the caller falls back to text. */
    private fun parseJson(text: String): List<String>? = try {
        val out = ArrayList<String>()
        if (text.startsWith("[")) {
            val array = JSONArray(text)
            for (i in 0 until array.length()) {
                when (val value = array.opt(i)) {
                    is String -> out.add(value)
                    is JSONObject -> out.addAll(objectValues(value))
                    is JSONArray -> out.addAll(arrayValues(value))
                    else -> out.add("")
                }
            }
        } else {
            val obj = JSONObject(text)
            val keys = obj.keys().asSequence().toList()
            val hostKey = keys.firstOrNull { it.lowercase() in HOST_KEYS }
            if (hostKey != null) {
                out.addAll(valuesOf(obj.opt(hostKey)))
            } else {
                // An object keyed by hostname.
                out.addAll(keys)
            }
        }
        out
    } catch (t: Throwable) {
        null
    }

    private fun objectValues(obj: JSONObject): List<String> {
        val key = obj.keys().asSequence().firstOrNull { it.lowercase() in HOST_KEYS }
        return if (key == null) listOf("") else valuesOf(obj.opt(key))
    }

    private fun arrayValues(array: JSONArray): List<String> =
        (0 until array.length()).mapNotNull { array.opt(it) as? String }

    private fun valuesOf(value: Any?): List<String> = when (value) {
        is String -> listOf(value)
        is JSONArray -> arrayValues(value)
        else -> listOf("")
    }

    // ---- one candidate to one rule pattern -------------------------------

    /** Strips scheme, path, query and port, then hands it to the rule cleaner. */
    private fun candidatePattern(raw: String): String? {
        var s = raw.trim()
        if (s.isEmpty()) return null
        s = s.substringAfter("://")
        s = s.substringBefore('/').substringBefore('?').substringBefore('#')
        s = s.substringAfter('@')
        val firstColon = s.indexOf(':')
        if (firstColon > 0 && s.lastIndexOf(':') == firstColon) s = s.substring(0, firstColon)
        return Rules.normalizePattern(s)
    }

    /** True for something that reads as a hostname rather than a count or a date. */
    private fun looksLikeHost(raw: String): Boolean {
        val pattern = candidatePattern(raw) ?: return false
        if (pattern == "**" || pattern.contains('*')) return true
        if (!pattern.contains('.')) return false
        if (IPV4.matches(pattern)) return false
        return pattern.any { it.isLetter() }
    }
}
