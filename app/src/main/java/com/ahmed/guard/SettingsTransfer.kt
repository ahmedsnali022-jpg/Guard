package com.ahmed.guard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * One file holding every setting, so a build signed with a new key can start
 * where the old one left off.
 *
 * Android will not let an app keep its data across a signature change, and Guard
 * cannot be updated in place when the key changes, so the old app has to be
 * uninstalled. This is the only way to carry his rules and switches over.
 */
object SettingsTransfer {

    private const val VERSION = 1

    /** Keys that describe this install rather than his choices. */
    private val TRANSIENT = setOf(
        "snapshot", "auto_blocked", "install_window", "install_window_until",
        "uninstall_all_applied", "lock_until", "transfer_ready", "time_lock",
        "battery_hint_done", "suspended_before", "block_store",
        // Nothing about the password leaves the phone, not even the hash.
        "pin_hash", "pin_salt", "pin_fails", "pin_wait", "pin_iter",
    )

    fun export(ctx: Context): String {
        val prefs = Store.prefs(ctx)
        val root = JSONObject()
        root.put("format", VERSION)
        root.put("app", "guard")
        root.put("exportedAt", System.currentTimeMillis())
        val bools = JSONObject()
        val strings = JSONObject()
        val sets = JSONObject()
        for ((key, value) in prefs.all) {
            if (key in TRANSIENT) continue
            when (value) {
                is Boolean -> bools.put(key, value)
                is String -> strings.put(key, value)
                is Set<*> -> {
                    val array = JSONArray()
                    for (item in value) if (item is String) array.put(item)
                    sets.put(key, array)
                }
            }
        }
        root.put("bool", bools)
        root.put("string", strings)
        root.put("set", sets)
        return root.toString(2)
    }

    /** Writes a file back in, and says what it did in one line. */
    fun restore(ctx: Context, text: String): String {
        val root = runCatching { JSONObject(text) }.getOrNull()
            ?: return "That file is not a Device owner settings file"
        if (root.optInt("format", 0) != VERSION) return "That file is from a different version"
        val edit = Store.prefs(ctx).edit()
        var count = 0
        root.optJSONObject("bool")?.let { bools ->
            for (key in bools.keys()) {
                if (key in TRANSIENT) continue
                edit.putBoolean(key, bools.optBoolean(key))
                count++
            }
        }
        root.optJSONObject("string")?.let { strings ->
            for (key in strings.keys()) {
                if (key in TRANSIENT) continue
                edit.putString(key, strings.optString(key))
                count++
            }
        }
        root.optJSONObject("set")?.let { sets ->
            for (key in sets.keys()) {
                if (key in TRANSIENT) continue
                val array = sets.optJSONArray(key) ?: continue
                val values = HashSet<String>()
                for (i in 0 until array.length()) {
                    val item = array.optString(i)
                    if (item.isNotBlank()) values.add(item)
                }
                edit.putStringSet(key, values)
                count++
            }
        }
        edit.commit()
        return "$count settings restored"
    }
}
