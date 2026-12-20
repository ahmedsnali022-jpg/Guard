package com.ahmed.guard

import android.content.Context
import android.content.Intent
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

    /** Always-on VPN with lockdown: no network at all while the VPN is down. */
    const val VPN_LOCKDOWN = "vpn_lockdown"
    const val DNS_LOCK = "dns_lock"
    const val DNS_FILTER = "dns_filter"
    const val BLOCK_SIDELOAD = "block_sideload"
    /** New apps that arrived from a store, and only those. Off unless he turns it on. */
    const val BLOCK_STORE_INSTALLS = "block_store_installs"

    /** The real block: Android itself refuses every install while this is on. */
    const val BLOCK_ALL_INSTALLS = "block_all_installs"
    const val BLOCK_USERS = "block_users"
    const val BLOCK_SAFE_MODE = "block_safe_mode"
    const val BLOCK_FACTORY_RESET = "block_factory_reset"
    const val BLOCK_DEV_OPTIONS = "block_dev_options"
    const val BLOCK_CLOCK = "block_clock"
    const val BLOCK_TETHERING = "block_tethering"
    const val BLOCK_APPS_CONTROL = "block_apps_control"
    const val ENABLED = "guard_enabled"
    const val BLOCK_STORE = "block_store"
    const val HIDE_STORES = "hide_stores"
    const val AUTO_REMOVE_NEW = "auto_remove_new"
    const val BLOCK_ALL_UNINSTALL = "block_all_uninstall"
    const val HIDE_BLOCKED = "hide_blocked"

    private const val KEY_DOMAINS = "domains"
    private const val KEY_PROTECTED = "protected"
    private const val KEY_BLOCKED_APPS = "blocked_apps"
    private const val KEY_SUSPENDED_BEFORE = "suspended_before"
    private const val KEY_SNAPSHOT = "snapshot"
    private const val KEY_AUTO_BLOCKED = "auto_blocked"
    private const val KEY_UNINSTALL_APPLIED = "uninstall_applied"
    private const val KEY_UNINSTALL_ALL = "uninstall_all_applied"
    private const val KEY_LOCK_DURATION = "lock_duration_ms"
    private const val KEY_INSTALL_WINDOW = "install_window_until"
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

    /** Drops packages that are no longer installed, so a count can never include one. */
    fun pruneProtected(ctx: Context, installed: Set<String>) {
        val current = protectedApps(ctx)
        val kept = current.intersect(installed)
        if (kept.size != current.size) {
            prefs(ctx).edit().putStringSet(KEY_PROTECTED, HashSet(kept)).commit()
        }
    }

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

    // The DNS server the shield sends allowed lookups to. Empty means the network's own,
    // which is what the app did before there was a field for it.
    private const val KEY_UPSTREAM = "upstream_dns"

    fun upstream(ctx: Context): String =
        prefs(ctx).getString(KEY_UPSTREAM, "").orEmpty().trim()

    fun setUpstream(ctx: Context, value: String) {
        prefs(ctx).edit().putString(KEY_UPSTREAM, value.trim()).commit()
    }

    // What Private DNS should be: off, automatic, or pinned to a host. Off is the
    // mode the filter needs, because a DoT host resolves before the tunnel sees it.
    const val DNS_MODE_OFF = "off"
    const val DNS_MODE_AUTO = "auto"
    const val DNS_MODE_HOST = "host"

    fun dnsMode(ctx: Context): String {
        val stored = prefs(ctx).getString("dns_mode", null)
        if (stored == DNS_MODE_OFF || stored == DNS_MODE_AUTO || stored == DNS_MODE_HOST) return stored
        // An install from before this choice existed had a host pinned.
        return DNS_MODE_HOST
    }

    fun setDnsMode(ctx: Context, value: String) {
        prefs(ctx).edit().putString("dns_mode", value).commit()
    }

    /** Lock the setting without choosing a provider. */
    fun dnsLockOnly(ctx: Context): Boolean = prefs(ctx).getBoolean("dns_lock_only", false)

    fun setDnsLockOnly(ctx: Context, value: Boolean) {
        prefs(ctx).edit().putBoolean("dns_lock_only", value).commit()
    }

    /** Lock the VPN slot without choosing an app. */
    fun vpnLockOnly(ctx: Context): Boolean = prefs(ctx).getBoolean("vpn_lock_only", false)

    fun setVpnLockOnly(ctx: Context, value: Boolean) {
        prefs(ctx).edit().putBoolean("vpn_lock_only", value).commit()
    }

    private val HOST = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")

    /** A DoT hostname: lowercase letters, digits and hyphens, at least one dot. */
    fun normalizeHost(input: String): String? {
        val s = input.trim().lowercase().trim('.')
        if (s.length !in 4..253) return null
        return if (HOST.matches(s)) s else null
    }

    // Apps blocked entirely: suspended, and hidden too when that option is on.

    fun blockedApps(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_BLOCKED_APPS, null)?.toSet() ?: emptySet()

    fun block(ctx: Context, pkg: String) = editSet(ctx, KEY_BLOCKED_APPS) { it.add(pkg) }

    fun unblock(ctx: Context, pkg: String) = editSet(ctx, KEY_BLOCKED_APPS) { it.remove(pkg) }

    /** What was suspended last time, so an app taken off the list can be released again. */
    fun suspendedBefore(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_SUSPENDED_BEFORE, null)?.toSet() ?: emptySet()

    fun setSuspendedBefore(ctx: Context, values: Set<String>) {
        prefs(ctx).edit().putStringSet(KEY_SUSPENDED_BEFORE, HashSet(values)).commit()
    }

    // The app list at the moment "remove new apps" was turned on.

    fun snapshot(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_SNAPSHOT, null)?.toSet() ?: emptySet()

    fun setSnapshot(ctx: Context, values: Set<String>) {
        prefs(ctx).edit().putStringSet(KEY_SNAPSHOT, HashSet(values)).commit()
    }

    // The moment the New apps choice was written. Anything the phone says was installed
    // after it is a new app. This is the anchor, because a list of package names cannot
    // tell a fresh install from an app that was removed with its data kept.
    private const val KEY_NEW_APP_SINCE = "new_app_since"

    fun newAppSince(ctx: Context): Long = prefs(ctx).getLong(KEY_NEW_APP_SINCE, 0L)

    fun setNewAppSince(ctx: Context, at: Long) {
        prefs(ctx).edit().putLong(KEY_NEW_APP_SINCE, at).commit()
    }

    /**
     * Every package installed right now, with the time the phone says it first arrived.
     * Unlike allPackages this one leaves out anything that is not installed, which is
     * what makes a reinstall of a removed app visible as a new app.
     */
    fun firstInstallTimes(ctx: Context): Map<String, Long> = try {
        val pm = ctx.packageManager
        pm.getInstalledApplications(0).mapNotNull { app ->
            runCatching { app.packageName to pm.getPackageInfo(app.packageName, 0).firstInstallTime }
                .getOrNull()
        }.toMap()
    } catch (e: Exception) {
        emptyMap()
    }

    /** Apps the new-install handler suspended: "package|timestamp". */
    fun autoBlocked(ctx: Context): List<Triple<String, Long, String>> =
        (prefs(ctx).getStringSet(KEY_AUTO_BLOCKED, null) ?: emptySet())
            .mapNotNull { entry ->
                val parts = entry.split('|')
                if (parts.size < 2) null
                else Triple(parts[0], parts[1].toLongOrNull() ?: 0L, parts.getOrElse(2) { "removed" })
            }
            .sortedByDescending { it.second }

    fun addAutoBlocked(ctx: Context, pkg: String, at: Long, action: String = "removed") =
        editSet(ctx, KEY_AUTO_BLOCKED) { set ->
            // One row per package. A set keyed on the timestamp let the same arrival be
            // written again and again, and the list read as ten decisions where there
            // was one.
            set.removeAll { it.substringBefore('|') == pkg }
            set.add("$pkg|$at|$action")
        }

    /** Rewrites the outcome for a package already in the list, keeping its time. */
    fun updateAutoBlocked(ctx: Context, pkg: String, action: String) {
        val current = autoBlocked(ctx)
        val existing = current.firstOrNull { it.first == pkg }
        val at = existing?.second ?: System.currentTimeMillis()
        val set = current.filter { it.first != pkg }
            .map { "${it.first}|${it.second}|${it.third}" }
            .toHashSet()
        set.add("$pkg|$at|$action")
        prefs(ctx).edit().putStringSet(KEY_AUTO_BLOCKED, set).commit()
    }

    const val NEW_APP_OFF = "off"
    const val NEW_APP_BLOCK = "block"
    const val NEW_APP_LOCK = "lock"
    /** Held and blocked outright: no release path in the app at all. */
    const val NEW_APP_BLOCK_FULL = "blockfull"
    const val NEW_APP_REMOVE = "remove"

    /**
     * What happens to an app that arrives: off, block, lock or remove. One choice,
     * one place. Older installs stored a boolean switch plus a remove/lock string,
     * so both are read once to land on the matching value.
     */
    fun newAppAction(ctx: Context): String {
        val p = prefs(ctx)
        val stored = p.getString("new_app_action", null)
        if (stored == NEW_APP_OFF || stored == NEW_APP_BLOCK ||
            stored == NEW_APP_LOCK || stored == NEW_APP_REMOVE ||
            stored == NEW_APP_BLOCK_FULL
        ) {
            return stored
        }
        // The old "Block all installs" switch is gone. A phone that only had it on
        // lands on Off, because its one unique effect was blocking updates, which
        // is the thing he did not want. The key is then forgotten for good.
        val hadOldBlock = p.getBoolean(BLOCK_STORE, false)
        if (hadOldBlock) p.edit().remove(BLOCK_STORE).commit()
        if (p.contains(AUTO_REMOVE_NEW)) {
            return if (p.getBoolean(AUTO_REMOVE_NEW, true)) NEW_APP_LOCK else NEW_APP_OFF
        }
        if (hadOldBlock) return NEW_APP_OFF
        return NEW_APP_LOCK
    }

    fun setNewAppAction(ctx: Context, action: String) {
        prefs(ctx).edit()
            .putString("new_app_action", action)
            .putLong("new_app_action_at", System.currentTimeMillis())
            .remove("released_by_hand")
            .commit()
    }

    /** When the New apps choice was last written. Zero if it never was. */
    fun newAppActionAt(ctx: Context): Long = prefs(ctx).getLong("new_app_action_at", 0L)

    /** Drops one entry, so a released app is not decided again by the next pass. */
    fun removeAutoBlocked(ctx: Context, pkg: String) {
        val current = autoBlocked(ctx).filter { it.first != pkg }
            .map { "${it.first}|${it.second}|${it.third}" }
            .toHashSet()
        prefs(ctx).edit().putStringSet(KEY_AUTO_BLOCKED, current).commit()
    }

    // Apps held because they arrived new. Kept apart from the rule engine's own set on
    // purpose: while both shared one key, the rule engine's pass released every new-app
    // hold within seconds, because from its point of view those packages were on nobody's
    // block list. Two owners, two sets.
    private const val KEY_HELD_NEW = "held_by_new_apps"

    fun heldByNewApps(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_HELD_NEW, null)?.toSet() ?: emptySet()

    fun addHeldNewApp(ctx: Context, pkg: String) = editSet(ctx, KEY_HELD_NEW) { it.add(pkg) }

    fun removeHeldNewApp(ctx: Context, pkg: String) = editSet(ctx, KEY_HELD_NEW) { it.remove(pkg) }

    fun setHeldByNewApps(ctx: Context, values: Set<String>) {
        prefs(ctx).edit().putStringSet(KEY_HELD_NEW, HashSet(values)).commit()
    }

    // Apps he let go by hand. A released app is installed after the choice was made, so
    // the install time alone would call it new again and block it a second time. This is
    // the one thing that outranks that rule, and a new choice clears it.
    private const val KEY_RELEASED = "released_by_hand"

    fun released(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_RELEASED, null)?.toSet() ?: emptySet()

    fun addReleased(ctx: Context, pkg: String) = editSet(ctx, KEY_RELEASED) { it.add(pkg) }

    fun removeReleased(ctx: Context, pkg: String) = editSet(ctx, KEY_RELEASED) { it.remove(pkg) }

    fun clearReleased(ctx: Context) {
        prefs(ctx).edit().remove(KEY_RELEASED).commit()
    }

    fun clearAutoBlocked(ctx: Context) {
        prefs(ctx).edit().remove(KEY_AUTO_BLOCKED).commit()
    }

    // A short window during which Guard's own install block is lifted, so Guard can be updated.

    const val KEY_WINDOW = "install_window"

    /** Wall deadline, for display. */
    fun installWindowUntil(ctx: Context): Long = Monotonic.wallDeadline(ctx, KEY_WINDOW)

    fun setInstallWindowUntil(ctx: Context, at: Long) {
        val left = at - System.currentTimeMillis()
        if (left > 0) Monotonic.set(ctx, KEY_WINDOW, left) else Monotonic.clear(ctx, KEY_WINDOW)
    }

    fun installWindowOpen(ctx: Context): Boolean = Monotonic.remaining(ctx, KEY_WINDOW) > 0

    /** The packages whose uninstall we blocked last time, so we can take it back off them. */
    fun uninstallApplied(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_UNINSTALL_APPLIED, null)?.toSet() ?: emptySet()

    fun setUninstallApplied(ctx: Context, value: Set<String>) {
        prefs(ctx).edit().putStringSet(KEY_UNINSTALL_APPLIED, value).commit()
    }

    /** Whether the global uninstall block has already been walked over every package. */
    fun uninstallAllApplied(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_UNINSTALL_ALL, false)

    fun setUninstallAllApplied(ctx: Context, value: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_UNINSTALL_ALL, value).commit()
    }

    /**
     * Every package on the phone, used as the "what was here" snapshot. Hidden
     * packages are included on purpose: a hidden app does not answer a plain query,
     * so leaving it out would make unhiding the store look like a new install.
     */
    fun allPackages(ctx: Context): Set<String> = try {
        ctx.packageManager
            .getInstalledApplications(android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES)
            .map { it.packageName }
            .toSet()
    } catch (e: Exception) {
        emptySet()
    }

    private const val KEY_STORES = "known_stores"
    private const val KEY_PINNED_PERMS = "pinned_perms"

    private const val KEY_PINNED_APPS = "pinned_apps"

    private const val KEY_USER_CONTROL = "user_control_apps"
    private const val KEY_USER_CONTROL_REFUSED = "user_control_refused"

    /** Apps the user may not clear the data of or force-stop. */
    fun userControlApps(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_USER_CONTROL, null)?.toSet() ?: emptySet()

    fun setUserControlApps(ctx: Context, values: Set<String>) {
        prefs(ctx).edit().putStringSet(KEY_USER_CONTROL, HashSet(values)).commit()
    }

    private const val KEY_USER_CONTROL_APPLIED = "user_control_applied"
    private const val KEY_APPS_CONTROL_REFUSED = "apps_control_refused"
    private const val KEY_UC_NEEDS_GLOBAL = "user_control_needs_global"
    private const val KEY_UC_UNSUPPORTED = "user_control_unsupported"

    /** What the phone reported back as holding the no-clear policy. */
    fun userControlApplied(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_USER_CONTROL_APPLIED, null)?.toSet() ?: emptySet()

    fun setUserControlApplied(ctx: Context, values: Set<String>) {
        prefs(ctx).edit().putStringSet(KEY_USER_CONTROL_APPLIED, HashSet(values)).commit()
    }

    /** This phone only honours the per-app list while the global restriction is on. */
    /** He turned the phone-wide apps-control restriction off himself. Never re-arm it. */
    fun appsControlRefused(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_APPS_CONTROL_REFUSED, false)

    fun setAppsControlRefused(ctx: Context, value: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_APPS_CONTROL_REFUSED, value).commit()
    }

    fun userControlNeedsGlobal(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_UC_NEEDS_GLOBAL, false)

    fun setUserControlNeedsGlobal(ctx: Context, value: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_UC_NEEDS_GLOBAL, value).commit()
    }

    /** This phone refused every package, so the tick is not offered at all. */
    fun userControlUnsupported(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_UC_UNSUPPORTED, false)

    fun setUserControlUnsupported(ctx: Context, value: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_UC_UNSUPPORTED, value).commit()
    }

    /** What the phone refused the last time the list was applied. */
    // Set by the policy pass when the phone refuses uninstall for a package whose only
    // protection is no-clear. Some ROMs tie the two together; this is how the screen can
    // say so instead of letting him find out by trying.
    private const val KEY_NO_CLEAR_BLOCKS_UNINSTALL = "no_clear_blocks_uninstall"

    fun noClearBlocksUninstall(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_NO_CLEAR_BLOCKS_UNINSTALL, false)

    fun setNoClearBlocksUninstall(ctx: Context, value: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_NO_CLEAR_BLOCKS_UNINSTALL, value).commit()
    }

    fun userControlRefused(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_USER_CONTROL_REFUSED, null)?.toSet() ?: emptySet()

    fun setUserControlRefused(ctx: Context, values: Set<String>) {
        prefs(ctx).edit().putStringSet(KEY_USER_CONTROL_REFUSED, HashSet(values)).commit()
    }

    /** Apps whose permissions Guard pins. */
    fun pinnedApps(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_PINNED_APPS, null)?.toSet() ?: emptySet()

    fun pinApp(ctx: Context, pkg: String) = editSet(ctx, KEY_PINNED_APPS) { it.add(pkg) }

    fun unpinApp(ctx: Context, pkg: String) = editSet(ctx, KEY_PINNED_APPS) { it.remove(pkg) }

    /** Permissions Guard has pinned for protected apps: "package|permission". */
    fun pinnedPerms(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_PINNED_PERMS, null)?.toSet() ?: emptySet()

    fun setPinnedPerms(ctx: Context, values: Set<String>) {
        prefs(ctx).edit().putStringSet(KEY_PINNED_PERMS, HashSet(values)).commit()
    }

    /** Well known store packages, named in advance because a hidden app cannot be found by query. */
    private val DEFAULT_STORES = listOf(
        "com.android.vending",
        "com.google.android.apps.youtube.music",
        "com.amazon.venezia",
        "com.sec.android.app.samsungapps",
        "com.huawei.appmarket",
        "com.xiaomi.market",
    )

    /** Store packages we have hidden before, so they can be found again while hidden. */
    fun knownStores(ctx: Context): List<String> {
        val stored = prefs(ctx).getStringSet(KEY_STORES, null)?.toList() ?: emptyList()
        return (stored + storePackages(ctx) + DEFAULT_STORES).distinct()
    }

    fun rememberStores(ctx: Context, packages: List<String>) {
        val current = prefs(ctx).getStringSet(KEY_STORES, null)?.toMutableSet() ?: mutableSetOf()
        current.addAll(packages)
        prefs(ctx).edit().putStringSet(KEY_STORES, current).commit()
    }

    /** Apps that can install other apps: Play Store and any other market app. */
    fun storePackages(ctx: Context): List<String> {
        val found = ArrayList<String>()
        try {
            val pm = ctx.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MARKET)
            @Suppress("DEPRECATION")
            for (ri in pm.queryIntentActivities(intent, 0)) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg != ctx.packageName && pkg !in found) found.add(pkg)
            }
        } catch (e: Exception) {
            // none found
        }
        return found
    }

    // Lock: a time period during which nothing inside can change.

    // Which lock mechanism he chose. Nothing is chosen until he chooses one.

    const val MECH_PASSWORD = "password"
    const val MECH_TIME = "time"
    const val MECH_NONE = "none"

    /** The chosen mechanism, or empty when he has not chosen yet. */
    fun lockMechanism(ctx: Context): String {
        val stored = prefs(ctx).getString("lock_mechanism", null)
        if (stored == MECH_PASSWORD || stored == MECH_TIME || stored == MECH_NONE) return stored
        return when {
            Pin.isSet(ctx) -> MECH_PASSWORD
            isTimeLocked(ctx) -> MECH_TIME
            else -> ""
        }
    }

    fun setLockMechanism(ctx: Context, value: String) {
        prefs(ctx).edit().putString("lock_mechanism", value).commit()
    }

    const val KEY_LOCK = "time_lock"

    /** Wall deadline, for display. */
    fun lockUntil(ctx: Context): Long = Monotonic.wallDeadline(ctx, KEY_LOCK)

    /** The length he chose for the time mechanism, in milliseconds. */
    fun lockDurationMs(ctx: Context): Long = prefs(ctx).getLong(KEY_LOCK_DURATION, 0L)

    fun setLockDurationMs(ctx: Context, millis: Long) {
        prefs(ctx).edit().putLong(KEY_LOCK_DURATION, millis).commit()
    }

    fun setLockUntil(ctx: Context, at: Long) {
        val left = at - System.currentTimeMillis()
        if (left > 0) Monotonic.set(ctx, KEY_LOCK, left) else Monotonic.clear(ctx, KEY_LOCK)
    }

    fun isTimeLocked(ctx: Context): Boolean = Monotonic.remaining(ctx, KEY_LOCK) > 0

    /** How long an armed transfer stays usable once the wait is over. */
    const val TRANSFER_OPEN_MS = 10L * 60_000L

    // Transfers away are allowed only after this moment.

    fun transferReadyAt(ctx: Context): Long = prefs(ctx).getLong(KEY_TRANSFER_READY, 0L)

    fun setTransferReadyAt(ctx: Context, at: Long) {
        prefs(ctx).edit().putLong(KEY_TRANSFER_READY, at).commit()
    }

    /** Off by default: the full tunnel is a test until it has been seen working. */
    const val FULL_TUNNEL = "full_tunnel"

    /** The rule layer on or off. One layer runs at a time, never both. */
    const val RULES_ACTIVE = "rules_active"

    /** The shield layer on or off. Turning it on turns the rules off, and the reverse. */
    const val SHIELD_ON = "shield_on"

    /** Apps the general rules do not apply to. Their own rules still do. */
    private const val KEY_EXCLUDED = "excluded_apps"

    fun excludedApps(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_EXCLUDED, null)?.toSet() ?: emptySet()

    fun toggleExcluded(ctx: Context, pkg: String) {
        val now = excludedApps(ctx).toMutableSet()
        if (!now.remove(pkg)) now.add(pkg)
        prefs(ctx).edit().putStringSet(KEY_EXCLUDED, now).commit()
    }

    private const val KEY_FILTER_SKIP = "filter_skip"

    /** Apps the DNS filter does not see at all. Empty by default: he decides. */
    fun filterSkip(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_FILTER_SKIP, null)?.toSet() ?: emptySet()

    /** Flips one app in the skip list and answers whether it is now skipped. */
    fun toggleFilterSkip(ctx: Context, pkg: String): Boolean {
        val now = filterSkip(ctx).toMutableSet()
        val added = if (now.contains(pkg)) { now.remove(pkg); false } else { now.add(pkg); true }
        prefs(ctx).edit().putStringSet(KEY_FILTER_SKIP, now).commit()
        return added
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
