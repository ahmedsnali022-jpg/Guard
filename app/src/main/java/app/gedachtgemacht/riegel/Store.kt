package app.gedachtgemacht.riegel

import android.content.Context
import android.content.SharedPreferences
import java.net.IDN

/** Alle Einstellungen von riegel. an einem Ort. */
object Store {
    private const val FILE = "riegel"

    const val KEY_APPS = "apps"
    const val KEY_DOMAINS = "domains"
    private const val KEY_LOCKED = "locked"
    private const val KEY_LOCKDOWN = "lockdown"
    private const val KEY_FILTER_WANTED = "filter_wanted"
    private const val KEY_STORES = "stores_blocked"

    fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // Gesperrte Apps (Paket-IDs)

    fun apps(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_APPS, null)?.toSet() ?: emptySet()

    fun addApps(ctx: Context, packages: Collection<String>) =
        editSet(ctx, KEY_APPS) { it.addAll(packages) }

    fun removeApp(ctx: Context, pkg: String) =
        editSet(ctx, KEY_APPS) { it.remove(pkg) }

    // Gesperrte Domains

    fun domains(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_DOMAINS, null)?.toSet() ?: emptySet()

    fun addDomains(ctx: Context, domains: Collection<String>) =
        editSet(ctx, KEY_DOMAINS) { it.addAll(domains) }

    fun removeDomain(ctx: Context, domain: String) =
        editSet(ctx, KEY_DOMAINS) { it.remove(domain) }

    // Zustand

    fun isLocked(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_LOCKED, false)

    fun setLocked(ctx: Context, locked: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_LOCKED, locked).commit()
    }

    /** Always-on VPN im Lockdown: ohne laufenden Filter gar kein Internet. */
    fun lockdown(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_LOCKDOWN, false)

    fun setLockdown(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_LOCKDOWN, on).commit()
    }

    /** App-Stores (Play Store, Galaxy Store ...) gesperrt: nichts installieren, nichts aktualisieren. */
    fun storesBlocked(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_STORES, false)

    fun setStoresBlocked(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_STORES, on).commit()
    }

    /** Nur ohne Geräteverwaltung: soll der Filter nach dem Neustart wieder laufen? */
    fun filterWanted(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_FILTER_WANTED, false)

    fun setFilterWanted(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_FILTER_WANTED, on).commit()
    }

    private fun editSet(ctx: Context, key: String, change: (MutableSet<String>) -> Unit) {
        val p = prefs(ctx)
        val set = HashSet<String>(p.getStringSet(key, null) ?: emptySet())
        change(set)
        p.edit().putStringSet(key, set).commit()
    }

    // Eingaben prüfen

    private val PACKAGE = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    fun isValidPackage(s: String): Boolean = PACKAGE.matches(s.trim())

    /**
     * Macht aus "https://www.TikTok.com/@xyz?x=1" die Domain "tiktok.com".
     * Gesperrt wird immer die Domain samt allen Subdomains.
     */
    fun normalizeDomain(input: String): String? {
        var s = input.trim().lowercase()
        if (s.isEmpty()) return null
        s = s.substringAfter("://")
        s = s.substringBefore('/').substringBefore('?').substringBefore('#')
        s = s.substringAfter('@')
        s = s.substringBefore(':')
        s = s.trim('.')
        if (s.startsWith("*.")) s = s.substring(2)
        if (s.startsWith("www.")) s = s.substring(4)
        s = try {
            IDN.toASCII(s).lowercase()
        } catch (e: IllegalArgumentException) {
            return null
        }
        val ok = s.length in 3..253 &&
            s.contains('.') &&
            !s.contains("..") &&
            s.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '.' }
        return if (ok) s else null
    }
}
