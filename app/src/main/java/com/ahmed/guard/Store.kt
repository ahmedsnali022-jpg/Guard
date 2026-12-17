package com.ahmed.guard

import android.content.Context
import android.content.SharedPreferences
import java.net.IDN

/**
 * All of Guard's settings in one place. Stored in SharedPreferences, which the
 * device owner's own app keeps even if the user tries to clear data.
 */
object Store {
    private const val FILE = "guard"

    // Switches
    const val VPN_LOCK = "vpn_lock"
    const val DNS_LOCK = "dns_lock"
    const val DNS_FILTER = "dns_filter"
    const val BLOCK_SIDELOAD = "block_sideload"
    const val BLOCK_USERS = "block_users"
    const val BLOCK_SAFE_MODE = "block_safe_mode"
    const val BLOCK_FACTORY_RESET = "block_factory_reset"
    const val BLOCK_DEV_OPTIONS = "block_dev_options"
    const val BLOCK_CLOCK = "block_clock"
    const val BLOCK_TETHERING = "block_tethering"
    const val BLOCK_APPS_CONTROL = "block_apps_control"

    private const val KEY_DOMAINS = "domains"
    private const val KEY_PROTECTED = "protected"
    private const val KEY_LOCK_UNTIL = "lock_until"
    private const val KEY_TRANSFER_READY = "transfer_ready"

    fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun bool(ctx: Context, key: String, def: Boolean = true): Boolean =
        prefs(ctx).getBoolean(key, def)

    fun setBool(ctx: Context, key: String, value: Boolean) {
        prefs(ctx).edit().putBoolean(key, value).commit()
    }

    // Blocked domains. A blocked domain always covers every subdomain.

    fun domains(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_DOMAINS, null)?.toSet() ?: emptySet()

    fun addDomains(ctx: Context, values: Collection<String>) =
        editSet(ctx, KEY_DOMAINS) { it.addAll(values) }

    fun removeDomain(ctx: Context, value: String) =
        editSet(ctx, KEY_DOMAINS) { it.remove(value) }

    // Apps whose uninstall is blocked.

    fun protectedApps(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_PROTECTED, null)?.toSet() ?: emptySet()

    fun protect(ctx: Context, pkg: String) = editSet(ctx, KEY_PROTECTED) { it.add(pkg) }

    fun unprotect(ctx: Context, pkg: String) = editSet(ctx, KEY_PROTECTED) { it.remove(pkg) }

    // Which app holds the always-on VPN slot. Guard by default.

    private const val KEY_VPN_PACKAGE = "vpn_package"

    fun vpnPackage(ctx: Context): String =
        prefs(ctx).getString(KEY_VPN_PACKAGE, null)?.takeIf { it.isNotBlank() } ?: ctx.packageName

    fun setVpnPackage(ctx: Context, pkg: String) {
        prefs(ctx).edit().putString(KEY_VPN_PACKAGE, pkg).commit()
    }

    // The DoT hostname Guard pins when the DNS lock is on. Empty means no pin.

    private const val KEY_DNS_HOST = "dns_host"
    const val DEFAULT_DNS_HOST = "5f89c5.dns.nextdns.io"

    fun dnsHost(ctx: Context): String =
        prefs(ctx).getString(KEY_DNS_HOST, null) ?: DEFAULT_DNS_HOST

    fun setDnsHost(ctx: Context, host: String) {
        prefs(ctx).edit().putString(KEY_DNS_HOST, host).commit()
    }

    private val HOST = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")

    /** A DoT hostname: lowercase letters, digits and hyphens, at least one dot. */
    fun normalizeHost(input: String): String? {
        val s = input.trim().lowercase().trim('.')
        if (s.length !in 4..253) return null
        return if (HOST.matches(s)) s else null
    }

    // Lock: a time period during which nothing inside can change.

    fun lockUntil(ctx: Context): Long = prefs(ctx).getLong(KEY_LOCK_UNTIL, 0L)

    fun setLockUntil(ctx: Context, at: Long) {
        prefs(ctx).edit().putLong(KEY_LOCK_UNTIL, at).commit()
    }

    fun isTimeLocked(ctx: Context): Boolean = lockUntil(ctx) > System.currentTimeMillis()

    // Transfers away are allowed only after this moment.

    fun transferReadyAt(ctx: Context): Long = prefs(ctx).getLong(KEY_TRANSFER_READY, 0L)

    fun setTransferReadyAt(ctx: Context, at: Long) {
        prefs(ctx).edit().putLong(KEY_TRANSFER_READY, at).commit()
    }

    private fun editSet(ctx: Context, key: String, change: (MutableSet<String>) -> Unit) {
        val p = prefs(ctx)
        val set = HashSet<String>(p.getStringSet(key, null) ?: emptySet())
        change(set)
        p.edit().putStringSet(key, set).commit()
    }

    private val PACKAGE = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    fun isValidPackage(s: String): Boolean = PACKAGE.matches(s.trim())

    /**
     * Turns "https://www.Example.com/@x?y=1" into "example.com".
     * Blocking a domain always blocks all of its subdomains.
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
