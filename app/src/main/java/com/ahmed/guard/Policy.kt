package com.ahmed.guard

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.UserManager
import android.util.Log

/**
 * Every policy Guard enforces as device owner, and the read-back of what the
 * system actually applied. apply() is idempotent and is called on every launch,
 * on boot, and the moment ownership arrives.
 */
object Policy {
    private const val TAG = "guard.policy"

    private const val ADD_CLONE_PROFILE = "no_add_clone_profile"     // Android 14
    private const val ADD_PRIVATE_PROFILE = "no_add_private_profile" // Android 15

    @Volatile
    var lastError: String? = null

    private val applyFailures = java.util.Collections.synchronizedList(ArrayList<String>())
    private val readFailures = java.util.Collections.synchronizedList(ArrayList<String>())

    /** Every policy call that threw during the last apply, with its exception text. */
    fun failures(): List<String> = synchronized(applyFailures) { applyFailures.toList() }

    /** The last Private DNS write that did not land, in one line, or null. */
    @Volatile
    var dnsNotice: String? = null

    /** Every live read that threw since the screen was last built. */
    fun readErrors(): List<String> = synchronized(readFailures) { readFailures.toList() }

    fun beginRead() {
        synchronized(readFailures) { readFailures.clear() }
    }

    /** How many packages the global uninstall block has walked. */
    @Volatile
    var uninstallBlockedCount: Int = 0

    /** What the last uninstall reconcile did, in one line, for the Diagnostics screen. */
    @Volatile
    var uninstallReport: String? = null

    /**
     * Takes the uninstall block off every app on the phone except Guard and the Protect
     * list, and turns off the "every app" switch that put it there. This is the manual
     * version of the reconcile, for when the automatic one is somehow still not landing:
     * it ignores every stored note and every switch, and reads only the phone.
     * Must be called off the main thread.
     */
    fun forceClearUninstallBlocks(ctx: Context): String {
        if (!isDeviceOwner(ctx)) return "not device owner"
        val d = dpm(ctx)
        val a = admin(ctx)
        val wasAll = Store.bool(ctx, Store.BLOCK_ALL_UNINSTALL)
        Store.setBool(ctx, Store.BLOCK_ALL_UNINSTALL, false)
        val installed = runCatching {
            ctx.packageManager.getInstalledApplications(0).map { it.packageName }
        }.getOrDefault(emptyList())
        val keep = Store.protectedApps(ctx) + ctx.packageName
        var cleared = 0
        var failed = 0
        for (p in installed) {
            if (p in keep) continue
            runCatching { d.setUninstallBlocked(a, p, false) }
                .onSuccess { cleared++ }
                .onFailure { failed++ }
        }
        for (p in keep) runCatching { d.setUninstallBlocked(a, p, true) }
        Store.setUninstallApplied(ctx, keep)
        uninstallBlockedCount = keep.size
        val still = installed.count { runCatching { d.isUninstallBlocked(a, it) }.getOrDefault(false) }
        val report = "cleared " + cleared + ", failed " + failed + ", kept " + keep.size +
            ", phone still holds " + still + if (wasAll) ", every-app switch turned off" else ""
        uninstallReport = report
        return report
    }

    /** Set when the DNS server he chose did not answer and the network's own was used. */
    @Volatile
    var upstreamNotice: String? = null

    /** What the full tunnel did on its last attempt, shown on the DNS screen. */
    @Volatile
    var tunnelNotice: String? = null

    /** Why the watchdog service could not run, if it could not. */
    @Volatile
    var watchError: String? = null

    fun admin(ctx: Context): ComponentName = ComponentName(ctx, GuardAdmin::class.java)

    fun dpm(ctx: Context): DevicePolicyManager =
        ctx.getSystemService(DevicePolicyManager::class.java)

    fun isDeviceOwner(ctx: Context): Boolean = try {
        dpm(ctx).isDeviceOwnerApp(ctx.packageName)
    } catch (e: Exception) {
        false
    }

    /** The component string Ahmed pastes into Andoff's Transfer ownership. */
    fun adminComponent(ctx: Context): String =
        "${ctx.packageName}/${GuardAdmin::class.java.name}"

    /**
     * Applies every switch. The VPN is handled first: Andoff's lockdown arrives
     * with the ownership transfer, and until it is cleared the phone has no
     * internet at all.
     */
    @Synchronized
    fun apply(ctx: Context) {
        if (!isDeviceOwner(ctx)) return
        if (!Store.bool(ctx, Store.ENABLED, true)) {
            relax(ctx)
            return
        }
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        val pkg = ctx.packageName
        lastError = null
        synchronized(applyFailures) { applyFailures.clear() }

        // 1. Always-on VPN, lockdown ALWAYS false. The slot can hold any VPN app
        // he picks, not only Guard.
        runCatching {
            val want = Store.bool(ctx, Store.VPN_LOCK)
            val lockOnly = Store.vpnLockOnly(ctx)
            // No app is ever put in the slot behind his back. Guard taking the slot was
            // tried and it fought the picker: choosing another app was reverted in the
            // same call that saved it. The slot is whatever the VPN row says, and Guard
            // filters only while it holds it.
            // While a layer is on, the filter is the VPN: the slot is ours whether or
            // not he has also locked it. Before this, turning the lock off cleared the
            // slot and the app went on saying Running with no VPN at all.
            val layerOn = Store.bool(ctx, Store.DNS_FILTER, true) &&
                (Store.bool(ctx, Store.SHIELD_ON, true) || Store.bool(ctx, Store.RULES_ACTIVE, false))
            val target = if (layerOn && !lockOnly) pkg else Store.vpnPackage(ctx)
            val current = dpm.getAlwaysOnVpnPackage(admin)
            val lockdown = try {
                dpm.isAlwaysOnVpnLockdownEnabled(admin)
            } catch (e: Exception) {
                false
            }
            // Lockdown is never set while the filter is DNS-only: with this tunnel
            // carrying nothing but DNS, lockdown cuts every other connection the moment
            // the filter stops, which is not a protection anyone can live with. The
            // switch stays on the screen and says so; a full tunnel is what would make it
            // safe, and that is not built.
            val desired = false
            when {
                // Off and no layer running: give the slot back.
                !want && !layerOn -> if (current != null) dpm.setAlwaysOnVpnPackage(admin, null, false)
                // Lock only: keep whatever VPN is already in the slot, and never force
                // one. The setting is frozen by the restriction below, which is the
                // whole point of this choice.
                lockOnly -> {
                    if (current != null && lockdown) {
                        dpm.setAlwaysOnVpnPackage(admin, current, desired)
                    }
                }
                // A named app is the target, whether the slot is empty or holds another.
                current != target || lockdown != desired ->
                    dpm.setAlwaysOnVpnPackage(admin, target, desired)
            }
            if (want) dpm.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_VPN)
            else dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_VPN)
        }.onFailure { fail("VPN", it) }

        // 2. Private DNS: Off, Automatic, or a DoT host, then locked against changes.
        // The lock and the mode are separate on purpose: Off plus locked is the state
        // where the rules work and nothing can change the setting behind them.
        runCatching {
            val want = Store.bool(ctx, Store.DNS_LOCK)
            val lockOnly = Store.dnsLockOnly(ctx)
            val mode = Store.dnsMode(ctx)
            val host = Store.dnsHost(ctx)
            if (!lockOnly) {
                when (mode) {
                    Store.DNS_MODE_OFF -> {
                        if (dpm.getGlobalPrivateDnsMode(admin) != DevicePolicyManager.PRIVATE_DNS_MODE_OFF) {
                            // "Off" is not in the public SDK, so it is tried in order and
                            // each attempt is only believed after the mode reads back as
                            // Off. If none of them take, Automatic is the closest reachable
                            // mode and that is said in one sentence.
                            val off = setPrivateDnsOff(dpm, admin)
                            if (!off) {
                                dpm.setGlobalPrivateDnsModeOpportunistic(admin)
                                fail(
                                    "Private DNS",
                                    IllegalStateException(
                                        "this phone did not accept Off, so Automatic was set instead",
                                    ),
                                )
                            }
                        }
                    }
                    Store.DNS_MODE_HOST -> if (host.isNotBlank()) {
                        val already = dpm.getGlobalPrivateDnsMode(admin) ==
                            DevicePolicyManager.PRIVATE_DNS_MODE_PROVIDER_HOSTNAME &&
                            dpm.getGlobalPrivateDnsHost(admin) == host
                        if (!already) {
                            val result = dpm.setGlobalPrivateDnsModeSpecifiedHost(admin, host)
                            if (result != DevicePolicyManager.PRIVATE_DNS_SET_NO_ERROR) {
                                // Leave DNS working rather than pin him to a resolver that does not answer.
                                dnsNotice = "The phone refused $host: ${privateDnsError(result)}."
                                fail("Private DNS", IllegalStateException(privateDnsError(result)))
                            } else {
                                dnsNotice = null
                            }
                        }
                    }
                    else -> {
                        if (dpm.getGlobalPrivateDnsMode(admin) !=
                            DevicePolicyManager.PRIVATE_DNS_MODE_OPPORTUNISTIC
                        ) {
                            dpm.setGlobalPrivateDnsModeOpportunistic(admin)
                        }
                        dnsNotice = null
                    }
                }
            }
            if (want) dpm.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
            else dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
        }.onFailure { fail("Private DNS", it) }

        // 3. Install restrictions. Off means all three are cleared, whoever set them.
        val windowOpen = Store.installWindowOpen(ctx)
        val blockSideload = Store.bool(ctx, Store.BLOCK_SIDELOAD) && !windowOpen
        // The outside-store switch is deliberately narrow: Play keeps working.
        restrict(dpm, admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES, blockSideload)
        if (!blockSideload) {
            takeOver(dpm, admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)
        }
        // The "all installs" switch is the only broad one, and it is cleared whenever it is off.
        restrict(dpm, admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY, false)
        takeOver(dpm, admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY)
        val blockUsers = Store.bool(ctx, Store.BLOCK_USERS)
        restrict(dpm, admin, UserManager.DISALLOW_ADD_USER, blockUsers)
        restrict(dpm, admin, UserManager.DISALLOW_ADD_MANAGED_PROFILE, blockUsers)
        if (Build.VERSION.SDK_INT >= 34) restrict(dpm, admin, ADD_CLONE_PROFILE, blockUsers)
        if (Build.VERSION.SDK_INT >= 35) restrict(dpm, admin, ADD_PRIVATE_PROFILE, blockUsers)

        restrict(dpm, admin, UserManager.DISALLOW_SAFE_BOOT, Store.bool(ctx, Store.BLOCK_SAFE_MODE))
        restrict(dpm, admin, UserManager.DISALLOW_FACTORY_RESET, Store.bool(ctx, Store.BLOCK_FACTORY_RESET))
        restrict(dpm, admin, UserManager.DISALLOW_DEBUGGING_FEATURES, Store.bool(ctx, Store.BLOCK_DEV_OPTIONS))
        restrict(
            dpm,
            admin,
            UserManager.DISALLOW_CONFIG_DATE_TIME,
            Store.bool(ctx, Store.BLOCK_CLOCK, false),
        )
        restrict(dpm, admin, UserManager.DISALLOW_CONFIG_TETHERING, Store.bool(ctx, Store.BLOCK_TETHERING))
        if (Build.VERSION.SDK_INT >= 33) {
            restrict(dpm, admin, UserManager.DISALLOW_WIFI_TETHERING, Store.bool(ctx, Store.BLOCK_TETHERING))
        }
        restrict(dpm, admin, UserManager.DISALLOW_APPS_CONTROL, Store.bool(ctx, Store.BLOCK_APPS_CONTROL))

        // 4. Block: the one value that stops installs themselves. It also stops
        // Play updates, which is why the 15 minute window exists.
        // Two ways to the same restriction: the explicit Block all installs row, and
        // the New apps choice set to Block. Either one makes Android refuse the install.
        val blockStore = (Store.bool(ctx, Store.BLOCK_ALL_INSTALLS) || NewApps.blocking(ctx)) && !windowOpen
        restrict(dpm, admin, UserManager.DISALLOW_INSTALL_APPS, blockStore)
        if (!blockStore) takeOver(dpm, admin, UserManager.DISALLOW_INSTALL_APPS)
        if (windowOpen) InstallWindow.schedule(ctx, Store.installWindowUntil(ctx))
        // The admin from the app this one replaced can still be active after the
        // transfer. It is not the owner any more, and while it is there Android can name
        // it in its own dialogs and in Settings. One owner, one admin record.
        runCatching {
            val previous = ComponentName("app.plucky.dpc", "app.plucky.dpc.PluckyDAR")
            if (dpm.isAdminActive(previous)) dpm.removeActiveAdmin(previous)
        }
        // Nothing should be blocked from installing: clear anything an earlier
        // owner left, including its admin record if it is still holding a block.
        if (!blockStore && !blockSideload) runCatching { clearInheritedBlocks(ctx) }

        // 4b. Optional: hide the store apps entirely.
        runCatching {
            val hide = Store.bool(ctx, Store.HIDE_STORES) && !windowOpen
            // A hidden package disappears from package queries, so the known list is
            // what makes turning the switch off able to find it again.
            // Include anything currently hidden, which is invisible to package queries.
            // Never a package New apps is holding: this loop unhides and unsuspends what
            // it finds on every pass, and a hold done by hiding would be undone here
            // while its decision still read "blocked completely".
            val stores = (Store.knownStores(ctx) + (hiddenPackages(ctx) - Store.heldByNewApps(ctx)))
                .distinct()
            if (hide) Store.rememberStores(ctx, stores)
            for (store in stores) {
                runCatching { dpm.setApplicationHidden(admin, store, hide) }.onFailure { fail(store, it) }
                if (!hide) {
                    // It may also have been suspended, by Guard or by whoever owned the phone before.
                    runCatching { dpm.setPackagesSuspended(admin, arrayOf(store), false) }
                        .onFailure { fail(store, it) }
                }
            }
        }.onFailure { fail("Stores", it) }

        // 4c. The filter itself, now that the slot is ours: start it so a fresh install,
        // a reboot or a taken slot does not wait for the next alarm.
        if (Store.vpnPackage(ctx) == pkg) runCatching { GuardApp.startFilter(ctx) }

        // 5. Apps blocked right now: the manual list plus every rule that is
        // active at this minute. One engine owns the decision.
        runCatching { BlockEngine.reconcile(ctx) }.onFailure { fail("Blocked apps", it) }
        runCatching { WatchService.sync(ctx) }.onFailure { fail("Watchdog", it) }

        // 6. Uninstall block, reconciled both ways. The old code only ever SET the block,
        // so an app taken off the list stayed blocked forever while the screen showed it
        // unticked. Now the phone is brought in line with the list: set on what is on it,
        // taken off what left it. This is what lets him uninstall an app again.
        runCatching {
            val blockAll = Store.bool(ctx, Store.BLOCK_ALL_UNINSTALL)
            val installed = ctx.packageManager.getInstalledApplications(0).map { it.packageName }
            Store.pruneProtected(ctx, installed.toSet())
            // A blocked-completely app keeps its uninstall block from the decision list,
            // not from the Protect list, so the Protect list stays his own.
            runCatching { NewApps.cleanupProtectList(ctx) }
            // Only a package Guard is actually holding keeps its uninstall block. A
            // "could not hold" outcome used to be treated the same, which is how apps
            // ended up unremovable while nothing was stopping them from running.
            val blockedFull = NewApps.heldDecisions(ctx)
            val wanted = if (blockAll) installed.toSet() + pkg
            else Store.protectedApps(ctx) + blockedFull + pkg
            // The stored list is a note, not the truth. The phone is asked which packages
            // it is actually refusing to uninstall, because a note that went missing left
            // every app on the phone un-uninstallable while the row read None, and nothing
            // ever lifted it: only dropping device ownership did. That is the state he
            // kept getting stuck in, so the reconcile now starts from the phone.
            Thread {
                val d = dpm
                val a = admin
                val onPhone = installed.filter {
                    runCatching { d.isUninstallBlocked(a, it) }.getOrDefault(false)
                }.toSet()
                val toSet = wanted - onPhone
                val toClear = onPhone - wanted
                var failed = 0
                for (gone in toClear) {
                    runCatching { d.setUninstallBlocked(a, gone, false) }.onFailure { failed++ }
                }
                for (keep in toSet) {
                    runCatching { d.setUninstallBlocked(a, keep, true) }.onFailure { failed++ }
                }
                Store.setUninstallApplied(ctx, wanted)
                uninstallBlockedCount = wanted.size
                // One line kept for the Diagnostics screen: what the phone held, what the
                // list wanted, and what was written. Without it the next question is
                // again "why did it not clear", which has already cost him hours.
                uninstallReport = "every-app switch: " + blockAll +
                    ", list wants " + wanted.size +
                    ", phone had " + onPhone.size +
                    ", cleared " + toClear.size +
                    ", set " + toSet.size +
                    (if (failed > 0) ", failed " + failed else "")
            }.start()
            Store.setUninstallAllApplied(ctx, blockAll)
        }.onFailure { fail("Uninstall", it) }

        // 7. Protected apps keep their permissions: every dangerous permission they
        // already hold becomes policy-owned, so Settings cannot take it away.
        // Permission pinning is gone: it cannot cover Usage access, battery optimisation
        // or accessibility. Anything it left behind is handed back once, then forgotten.
        runCatching { releasePinsOnce(ctx, dpm, admin) }.onFailure { fail("Permissions", it) }
        // Apps he does not want cleared or force-stopped. The whole list is sent
        // every time, so a reboot or a re-apply puts it back exactly as it was.
        // One-time cleanup for a restriction an older build armed by itself. It also stops
        // every uninstall on the phone, and leaving it on made uninstalling impossible until
        // device ownership was dropped. The flag below was only ever set by that old path.
        runCatching {
            if (Store.userControlNeedsGlobal(ctx) && Store.bool(ctx, Store.BLOCK_APPS_CONTROL)) {
                Store.setBool(ctx, Store.BLOCK_APPS_CONTROL, false)
                Store.setUserControlNeedsGlobal(ctx, false)
            }
        }
        runCatching { applyUserControl(ctx, dpm, admin) }.onFailure { fail("App protection", it) }
        // A suspension recorded against an admin that is gone still blocks the app.
        runCatching { releaseForeignSuspensions(ctx) }.onFailure { fail("Suspension", it) }
        // Some phones refuse uninstall for a package whose only protection is no-clear.
        // Detect it once and say it, so the two switches are not silently the same switch.
        runCatching {
            val onlyNoClear = Store.userControlApplied(ctx) - Store.protectedApps(ctx) - pkg
            val tied = onlyNoClear.isNotEmpty() &&
                onlyNoClear.any { runCatching { dpm.isUninstallBlocked(admin, it) }.getOrDefault(false) }
            Store.setNoClearBlocksUninstall(ctx, tied)
        }

        // 8. Guard can never be uninstalled. Step 6 covers it too; this is the belt that
        // keeps it true even if the list is emptied while the app is running.
        runCatching { dpm.setUninstallBlocked(admin, pkg, true) }.onFailure { fail("Uninstall", it) }

        // The last step of every apply: ask the phone what it now holds, so the screen
        // shows the phone's answer and never what this app meant to write.
        refresh(ctx)
    }

    /**
     * What the phone reports right now. Every value here is read back from the
     * system, so a restriction that did not land, or one somebody else removed, shows
     * up instead of being assumed.
     */
    data class PhoneState(
        val at: Long,
        val restrictions: Int,
        val vpnPackage: String?,
        val vpnLockdown: Boolean,
        val dnsMode: Int,
        val ownDataHeld: Boolean,
        val ownUninstallBlocked: Boolean,
    )

    @Volatile
    var phoneState: PhoneState? = null

    fun refresh(ctx: Context) {
        phoneState = readBack(ctx)
    }

    private fun readBack(ctx: Context): PhoneState? {
        if (!isDeviceOwner(ctx)) return null
        val d = dpm(ctx)
        val a = admin(ctx)
        val pkg = ctx.packageName
        val restrictions = runCatching {
            @Suppress("DEPRECATION")
            d.getUserRestrictions(a).keySet().size
        }.getOrElse {
            synchronized(readFailures) { readFailures.add("Restrictions: ${it.javaClass.simpleName}") }
            0
        }
        val vpn = runCatching { d.getAlwaysOnVpnPackage(a) }.getOrNull()
        val lockdown = runCatching { d.isAlwaysOnVpnLockdownEnabled(a) }.getOrDefault(false)
        val dnsMode = runCatching { d.getGlobalPrivateDnsMode(a) }
            .getOrElse {
                synchronized(readFailures) { readFailures.add("Private DNS: ${it.javaClass.simpleName}") }
                DevicePolicyManager.PRIVATE_DNS_MODE_UNKNOWN
            }
        val held = runCatching {
            if (Build.VERSION.SDK_INT >= 30) d.getUserControlDisabledPackages(a).contains(pkg) else false
        }.getOrDefault(false)
        val uninstallBlocked = runCatching { d.isUninstallBlocked(a, pkg) }.getOrDefault(false)
        return PhoneState(
            at = System.currentTimeMillis(),
            restrictions = restrictions,
            vpnPackage = vpn,
            vpnLockdown = lockdown,
            dnsMode = dnsMode,
            ownDataHeld = held,
            ownUninstallBlocked = uninstallBlocked,
        )
    }

    private fun restrict(
        dpm: DevicePolicyManager,
        admin: ComponentName,
        key: String,
        wanted: Boolean,
    ) {
        runCatching {
            if (wanted) dpm.addUserRestriction(admin, key) else dpm.clearUserRestriction(admin, key)
        }.onFailure { fail(key, it) }
    }

    /** The master Off: leave the phone as if Guard were not there. */
    private fun relax(ctx: Context) {
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        synchronized(applyFailures) { applyFailures.clear() }
        lastError = null

        runCatching { dpm.setAlwaysOnVpnPackage(admin, null, false) }.onFailure { fail("VPN", it) }
        for (key in listOf(
            UserManager.DISALLOW_CONFIG_VPN,
            UserManager.DISALLOW_CONFIG_PRIVATE_DNS,
            UserManager.DISALLOW_INSTALL_APPS,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY,
            UserManager.DISALLOW_ADD_USER,
            UserManager.DISALLOW_ADD_MANAGED_PROFILE,
            UserManager.DISALLOW_SAFE_BOOT,
            UserManager.DISALLOW_FACTORY_RESET,
            UserManager.DISALLOW_DEBUGGING_FEATURES,
            UserManager.DISALLOW_CONFIG_DATE_TIME,
            UserManager.DISALLOW_CONFIG_TETHERING,
            UserManager.DISALLOW_WIFI_TETHERING,
            UserManager.DISALLOW_APPS_CONTROL,
            ADD_CLONE_PROFILE,
            ADD_PRIVATE_PROFILE,
        )) {
            runCatching { dpm.clearUserRestriction(admin, key) }.onFailure { fail(key, it) }
        }
        runCatching { dpm.setGlobalPrivateDnsModeOpportunistic(admin) }.onFailure { fail("Private DNS", it) }
        runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                dpm.setUserControlDisabledPackages(admin, emptyList())
            }
        }
        Store.setUserControlRefused(ctx, emptySet())
        runCatching { BlockEngine.releaseAll(ctx) }.onFailure { fail("Suspended apps", it) }
        for (entry in Store.pinnedPerms(ctx)) {
            val cut = entry.indexOf('|')
            if (cut <= 0) continue
            runCatching {
                dpm.setPermissionGrantState(
                    admin,
                    entry.substring(0, cut),
                    entry.substring(cut + 1),
                    DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT,
                )
            }
        }
        Store.setPinnedPerms(ctx, emptySet())
        for (store in Store.knownStores(ctx)) {
            runCatching { dpm.setApplicationHidden(admin, store, false) }.onFailure { fail(store, it) }
            runCatching { dpm.setPackagesSuspended(admin, arrayOf(store), false) }.onFailure { fail(store, it) }
        }
        val packages = runCatching {
            ctx.packageManager.getInstalledApplications(0).map { it.packageName }
        }.getOrDefault(emptyList())
        Thread {
            for (p in packages) runCatching { dpm.setUninstallBlocked(admin, p, false) }
            Store.setUninstallAllApplied(ctx, false)
        }.start()
        GuardApp.stopFilter(ctx)
        // Anything an earlier owner left behind goes too.
        runCatching { clearInheritedBlocks(ctx) }.onFailure { fail("Inherited", it) }
    }

    /** Packages the device policy currently hides. Hidden apps do not answer queries. */
    fun hiddenPackages(ctx: Context): List<String> {
        if (!isDeviceOwner(ctx)) return emptyList()
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        val all = runCatching {
            ctx.packageManager.getInstalledApplications(android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES)
                .map { it.packageName }
        }.getOrDefault(emptyList())
        return all.filter { pkg ->
            pkg != ctx.packageName &&
                runCatching { dpm.isApplicationHidden(admin, pkg) }.getOrDefault(false)
        }
    }

    /**
     * Clears anything an earlier owner left behind: the three install
     * restrictions, and the old owner's admin record if it is still active.
     */
    @Suppress("DEPRECATION")
    fun clearInheritedBlocks(ctx: Context) {
        if (!isDeviceOwner(ctx)) return
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        val um = ctx.getSystemService(UserManager::class.java)
        // Anything hidden or suspended by whoever came before. Not what Guard is holding
        // for a new app, though: this runs on every pass, and it was the second thing
        // that let a blocked app go.
        val hidden = hiddenPackages(ctx) - Store.heldByNewApps(ctx)
        for (pkg in hidden) {
            runCatching { dpm.setApplicationHidden(admin, pkg, false) }.onFailure { fail(pkg, it) }
            runCatching { dpm.setPackagesSuspended(admin, arrayOf(pkg), false) }.onFailure { fail(pkg, it) }
        }
        for (key in listOf(
            UserManager.DISALLOW_INSTALL_APPS,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY,
        )) {
            if (!um.hasUserRestriction(key)) continue
            takeOver(dpm, admin, key)
            if (um.hasUserRestriction(key)) {
                // Still enforced by someone else: drop that admin's record.
                val andoff = ComponentName("app.plucky.dpc", "app.plucky.dpc.PluckyDAR")
                if (runCatching { dpm.isAdminActive(andoff) }.getOrDefault(false)) {
                    runCatching { dpm.removeActiveAdmin(andoff) }
                }
            }
        }
    }

    /**
     * A restriction set by the previous owner keeps its attribution after a
     * transfer, and a plain clear can leave it in place. Adding it under Guard's
     * own admin first, then clearing it, makes the record Guard's and removes it.
     */
    private fun takeOver(dpm: DevicePolicyManager, admin: ComponentName, key: String) {
        runCatching { dpm.addUserRestriction(admin, key) }
        runCatching { dpm.clearUserRestriction(admin, key) }
    }

    /**
     * Stops the user clearing an app's data or force-stopping it, per package.
     * Android 11 and newer only. A refusal is recorded rather than swallowed, so
     * the screen can say the phone would not do it instead of showing it as on.
     */
    private fun applyUserControl(
        ctx: Context,
        dpm: DevicePolicyManager,
        admin: ComponentName,
    ) {
        // Its own package always goes in: the password, every list, every rule and the
        // lock state live in this app's data, so a system Clear storage here would undo
        // the whole protection in one tap.
        val wanted = Store.userControlApps(ctx) + ctx.packageName
        if (Build.VERSION.SDK_INT < 30) {
            Store.setUserControlRefused(ctx, wanted)
            return
        }
        // The set call returns nothing, so the phone is asked what it now holds. A
        // package that is not in the answer is refused, not protected.
        var applied = attemptUserControl(dpm, admin, wanted)
        // This used to switch the phone-wide restriction on by itself to make the per-app
        // lock work. That restriction also stops every uninstall on the phone, so it turned
        // a per-app promise into a whole-phone lock without a word on screen. It is never
        // armed here now: the screen says the per-app lock is not honoured on this phone and
        // offers the switch, and he decides.
        if (wanted.isNotEmpty() && !wanted.all { it in applied } && !Store.bool(ctx, Store.BLOCK_APPS_CONTROL)) {
            Store.setUserControlNeedsGlobal(ctx, true)
        } else if (wanted.all { it in applied }) {
            Store.setUserControlNeedsGlobal(ctx, false)
        }
        // The app's own entry is an implementation detail, so it is not reported as
        // one of his protected apps.
        Store.setUserControlApplied(ctx, applied - ctx.packageName)
        val refused = wanted - applied
        Store.setUserControlRefused(ctx, refused)
        // Every package refused, with nothing applied at all: this phone does not offer it.
        Store.setUserControlUnsupported(
            ctx,
            wanted.isNotEmpty() && applied.isEmpty() && refused.isNotEmpty(),
        )
    }

    /** Sets the list and returns what the phone reports holding afterwards. */
    private fun attemptUserControl(
        dpm: DevicePolicyManager,
        admin: ComponentName,
        wanted: Set<String>,
    ): Set<String> = runCatching {
        dpm.setUserControlDisabledPackages(admin, wanted.toList())
        dpm.getUserControlDisabledPackages(admin).toSet()
    }.getOrElse { emptySet() }

    /** What the last sweep for a suspension left by another admin did. */
    @Volatile
    var foreignSuspensions: String? = null

    private var lastForeignReport: String? = null

    /**
     * Clears a suspension that Guard did not set.
     *
     * A suspension is recorded against the admin that performed it, so one Andoff left
     * behind before the ownership transfer survives it: `isPackageSuspended(ourAdmin, …)`
     * answers false for it, Guard's own cleanup never sees it, and the phone keeps showing
     * "blocked by <that admin>" when the app is opened. The package flags are the only
     * place that state is visible, so they are what this reads. Anything Guard is holding,
     * or that the rule engine wants blocked, is left alone.
     */
    fun releaseForeignSuspensions(ctx: Context) {
        if (!isDeviceOwner(ctx)) return
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        // Everything Guard is allowed to keep suspended: the arriving-app holds, the
        // manual block list, what the rule engine has already suspended (a schedule
        // window or a spent budget lives only there, never in blockedApps), a decision
        // written but not yet noted, and Guard itself.
        val keep = Store.heldByNewApps(ctx) +
            Store.blockedApps(ctx) +
            Store.suspendedBefore(ctx) +
            NewApps.heldDecisions(ctx) +
            ctx.packageName
        val apps = runCatching {
            ctx.packageManager.getInstalledApplications(
                android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES,
            )
        }.getOrDefault(emptyList())
        val foreign = apps.filter { app ->
            (app.flags and android.content.pm.ApplicationInfo.FLAG_SUSPENDED) != 0 &&
                app.packageName !in keep
        }.map { it.packageName }
        if (foreign.isEmpty()) {
            foreignSuspensions = null
            return
        }
        for (pkg in foreign) {
            runCatching { dpm.setPackagesSuspended(admin, arrayOf(pkg), false) }
        }
        // A call that returned is not a suspension that lifted, so the flag is read back.
        val still = runCatching {
            ctx.packageManager.getInstalledApplications(
                android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES,
            )
        }.getOrDefault(emptyList()).filter { app ->
            app.packageName in foreign &&
                (app.flags and android.content.pm.ApplicationInfo.FLAG_SUSPENDED) != 0
        }.map { it.packageName }
        val report = "released " + (foreign.size - still.size) + " of " + foreign.size +
            ": " + foreign.take(6).joinToString(", ") +
            if (still.isEmpty()) "" else " · still suspended: " + still.take(6).joinToString(", ")
        foreignSuspensions = report
        // Said once per change, not on every pass: this runs every few minutes and the log
        // is a 500 line ring shared with the DNS entries.
        if (report != lastForeignReport) {
            lastForeignReport = report
            RequestLog.note("suspension left by another admin: " + report)
        }
    }

    /** What the phone says about lockdown, falling back to the stored choice. */
    fun lockdownLive(ctx: Context): Boolean = runCatching {
        dpm(ctx).isAlwaysOnVpnLockdownEnabled(admin(ctx))
    }.getOrElse { Store.bool(ctx, Store.VPN_LOCKDOWN, false) }

    /** Hands any pinned permission back to normal user control, once, and clears the flags. */
    private fun releasePinsOnce(ctx: Context, dpm: DevicePolicyManager, admin: ComponentName) {
        if (Store.bool(ctx, "pins_released", false)) return
        for (entry in Store.pinnedPerms(ctx)) {
            val cut = entry.indexOf('|')
            if (cut <= 0) continue
            runCatching {
                dpm.setPermissionGrantState(
                    admin,
                    entry.substring(0, cut),
                    entry.substring(cut + 1),
                    DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT,
                )
            }
        }
        Store.setPinnedPerms(ctx, emptySet())
        Store.prefs(ctx).edit().remove("pinned_apps").commit()
        Store.setBool(ctx, "pins_released", true)
    }

    private fun privateDnsError(result: Int): String = when (result) {
        DevicePolicyManager.PRIVATE_DNS_SET_ERROR_FAILURE_SETTING ->
            "the system refused the setting while another user or work profile exists on the phone"
        DevicePolicyManager.PRIVATE_DNS_SET_ERROR_HOST_NOT_SERVING ->
            "that host does not answer DNS over TLS, so the phone would have no DNS"
        else -> "the system refused the setting (code $result)"
    }

    private fun fail(what: String, e: Throwable) {
        Log.w(TAG, what, e)
        // The screen gets a sentence, not a class name. The detail goes to the log.
        val detail = e.message?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
        RequestLog.add(
            LogEntry(
                time = System.currentTimeMillis(),
                host = "$what failed: ${e.javaClass.simpleName}$detail",
                app = "",
                layer = "protection",
                pattern = null,
            )
        )
        val message = if (e.message.isNullOrBlank()) "$what failed" else "$what: ${e.message}"
        lastError = if (lastError == null) message else "${lastError}; $message"
        synchronized(applyFailures) { applyFailures.add(message) }
    }

    // ---------- read-back ----------

    /** What the screen may claim about one switch. */
    enum class Enforced { YES, NO, NEEDS_OWNER, NOT_GUARDS, PAUSED }

    /**
     * Reads the live state of one policy from the system and compares it with
     * Guard's own switch. "Enforced" is only ever claimed when Guard's switch is
     * on and the system confirms the policy is actually active.
     */
    /**
     * A rule is only worth something while Private DNS cannot be changed, so the lock
     * follows the rules: the first rule turns it on, and the log says why.
     */
    fun ensureDnsLockForRules(ctx: Context): Boolean {
        if (!isDeviceOwner(ctx)) return false
        val hasRules = Rules.all(ctx).isNotEmpty() || Store.domains(ctx).isNotEmpty()
        if (!hasRules || Store.bool(ctx, Store.DNS_LOCK)) return false
        // Off plus locked: nothing resolves ahead of the tunnel, and nothing can change
        // the setting. That is the pair the rules need.
        Store.setDnsMode(ctx, Store.DNS_MODE_OFF)
        Store.setDnsLockOnly(ctx, false)
        Store.setBool(ctx, Store.DNS_LOCK, true)
        RequestLog.add(
            LogEntry(
                time = System.currentTimeMillis(),
                host = "Private DNS locked because rules exist",
                app = "",
                layer = "protection",
                pattern = null,
            )
        )
        return true
    }

    /**
     * Tries every route to Private DNS Off that a device owner has, in order, and
     * returns true only when the phone reads back as Off:
     * 1. the platform method, called directly where the build exposes it;
     * 2. the global setting through the device-policy API;
     * 3. an empty specifier with Automatic, which some builds report as Off.
     */
    private fun setPrivateDnsOff(dpm: DevicePolicyManager, admin: ComponentName): Boolean {
        fun isOff() = runCatching {
            dpm.getGlobalPrivateDnsMode(admin) == DevicePolicyManager.PRIVATE_DNS_MODE_OFF
        }.getOrDefault(false)

        // 1. The platform method, when it exists and is reachable.
        runCatching {
            val m = dpm.javaClass.getMethod("setGlobalPrivateDnsModeOff", ComponentName::class.java)
            m.invoke(dpm, admin)
        }
        if (isOff()) return true

        // 2. The settings the policy API allows a device owner to write.
        runCatching {
            dpm.setGlobalSetting(
                admin,
                // The key itself is not public, so it is written by name.
                "private_dns_mode",
                "off",
            )
            dpm.setGlobalSetting(
                admin,
                "private_dns_specifier",
                "",
            )
        }
        if (isOff()) return true

        // 3. Automatic with an empty specifier, then read back.
        runCatching { dpm.setGlobalPrivateDnsModeOpportunistic(admin) }
        runCatching {
            dpm.setGlobalSetting(
                admin,
                "private_dns_specifier",
                "",
            )
        }
        return isOff()
    }

    /** True when a policy forbids changing Private DNS, whoever set it. */
    fun dnsSettingLocked(ctx: Context): Boolean = runCatching {
        ctx.getSystemService(UserManager::class.java)
            .hasUserRestriction(UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
    }.getOrDefault(false)

    /**
     * Points the always-on slot at one package and says in words why Android
     * refused, so the picker can show the reason instead of closing on nothing.
     */
    fun setVpnTarget(ctx: Context, pkg: String): String? {
        if (!isDeviceOwner(ctx)) {
            return "This app is not the device owner, so it cannot set the always-on VPN."
        }
        val pm = ctx.packageManager
        if (runCatching { pm.getApplicationInfo(pkg, 0) }.isFailure) {
            return "$pkg is not installed on this phone."
        }
        val offers = runCatching {
            @Suppress("DEPRECATION")
            pm.queryIntentServices(android.content.Intent("android.net.VpnService"), 0)
                .any { it.serviceInfo?.packageName == pkg }
        }.getOrDefault(false)
        if (!offers) return "$pkg has no VPN service, so Android will not accept it here."
        return try {
            dpm(ctx).setAlwaysOnVpnPackage(admin(ctx), pkg, false)
            null
        } catch (e: Exception) {
            val why = e.message?.take(120)?.replace('\n', ' ')
            "Android refused: ${e.javaClass.simpleName}" + if (why != null) ": $why" else ""
        }
    }

    /**
     * Every switch whose off direction leaves the phone less protected. It is the one list:
     * a switch added later either goes in here, or it is a switch whose off costs nothing.
     * Turning any of these ON is never gated.
     */
    private val GATED_OFF = setOf(
        Store.ENABLED,
        Store.DNS_FILTER,
        Store.SHIELD_ON,
        Store.RULES_ACTIVE,
        Store.VPN_LOCK,
        Store.DNS_LOCK,
        Store.VPN_LOCKDOWN,
        Store.FULL_TUNNEL,
        Store.BLOCK_ALL_INSTALLS,
        Store.BLOCK_SIDELOAD,
        Store.HIDE_STORES,
        Store.BLOCK_ALL_UNINSTALL,
        Store.BLOCK_APPS_CONTROL,
        Store.BLOCK_USERS,
        Store.BLOCK_SAFE_MODE,
        Store.BLOCK_FACTORY_RESET,
        Store.BLOCK_DEV_OPTIONS,
        Store.BLOCK_TETHERING,
        Store.BLOCK_CLOCK,
        Store.HIDE_BLOCKED,
    )

    /** Turning this switch off needs the password. */
    fun gatedOff(key: String): Boolean = key in GATED_OFF

    fun stateOf(ctx: Context, key: String): Enforced {
        if (!isDeviceOwner(ctx)) return Enforced.NEEDS_OWNER
        val wanted = Store.bool(ctx, key, key != Store.BLOCK_STORE_INSTALLS)
        // The two watcher rows hold no device restriction of their own, so nothing
        // outside Guard can be enforcing them. They are on exactly when the switch is
        // on and the watcher is running, and "not set by Guard" cannot apply to them.
        if (key == Store.BLOCK_STORE_INSTALLS || key == Store.AUTO_REMOVE_NEW) {
            return if (wanted && WatchService.running) Enforced.YES else Enforced.NO
        }
        // The two layers are what the running filter is doing, not a restriction.
        if (key == Store.SHIELD_ON || key == Store.RULES_ACTIVE) {
            return if (wanted && DnsVpnService.running) Enforced.YES else Enforced.NO
        }
        // Two controls can hold the install refusal: this switch, and the New apps choice.
        // Reading only the switch made the row say "not set by Device owner" while Guard
        // itself was holding it, and that sent him looking for a culprit that was not there.
        if (key == Store.BLOCK_ALL_INSTALLS && !wanted && NewApps.blocking(ctx)) {
            return Enforced.YES
        }
        val live = try {
            liveEnforced(ctx, key)
        } catch (e: Exception) {
            synchronized(readFailures) {
                readFailures.add("$key: ${e.javaClass.simpleName} ${e.message.orEmpty()}".trim())
            }
            false
        }
        return when {
            wanted && live -> Enforced.YES
            !wanted && live -> Enforced.NOT_GUARDS
            else -> Enforced.NO
        }
    }

    /** The system's own answer for this policy, with no reference to our switch. */
    private fun liveEnforced(ctx: Context, key: String): Boolean {
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        val um = ctx.getSystemService(UserManager::class.java)
        return when (key) {
            // The slot is pinned when the phone names this app as its always-on VPN and
            // the setting cannot be changed. Lockdown is its own row and its own value;
            // folding it in here made this row read "not enforced" while the phone was
            // doing exactly what the switch said.
            Store.VPN_LOCK -> if (Store.vpnLockOnly(ctx)) {
                um.hasUserRestriction(UserManager.DISALLOW_CONFIG_VPN)
            } else {
                dpm.getAlwaysOnVpnPackage(admin) == Store.vpnPackage(ctx) &&
                    um.hasUserRestriction(UserManager.DISALLOW_CONFIG_VPN)
            }
            // The lock is in force when the phone refuses to let Private DNS be changed,
            // whatever the mode happens to be. The address itself has its own row, read
            // live, so this row can never claim an address that is not set.
            Store.DNS_LOCK -> um.hasUserRestriction(UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
            // Lockdown is real only when the phone holds a named app and says it is on.
            Store.VPN_LOCKDOWN ->
                dpm.getAlwaysOnVpnPackage(admin) != null &&
                    dpm.isAlwaysOnVpnLockdownEnabled(admin)
            // Not a device-policy restriction: the real test is whether the filter runs.
            Store.DNS_FILTER -> DnsVpnService.running
            Store.HIDE_STORES -> {
                val stores = Store.storePackages(ctx)
                stores.isNotEmpty() && stores.all {
                    runCatching { dpm.isApplicationHidden(admin, it) }.getOrDefault(false)
                }
            }
            // The uninstall switch is per-app under the hood, so test a real app.
            Store.BLOCK_ALL_UNINSTALL -> {
                val sample = runCatching {
                    ctx.packageManager.getInstalledApplications(0)
                        .firstOrNull {
                            (it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 &&
                                it.packageName != ctx.packageName
                        }?.packageName
                }.getOrNull()
                sample != null && runCatching { dpm.isUninstallBlocked(admin, sample) }.getOrDefault(false)
            }
            // A watcher: the receiver that does the work ships in the manifest.
            Store.AUTO_REMOVE_NEW -> true
            // The store row is a watcher too: it is only real while the service is up.
            Store.BLOCK_STORE_INSTALLS -> WatchService.running
            Store.HIDE_BLOCKED -> {
                val blocked = Store.blockedApps(ctx)
                blocked.isEmpty() || blocked.all {
                    runCatching { dpm.isApplicationHidden(admin, it) }.getOrDefault(false)
                }
            }
            else -> um.hasUserRestriction(userRestrictionFor(key))
        }
    }


    private fun userRestrictionFor(key: String): String = when (key) {
        Store.BLOCK_SIDELOAD -> UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES
        Store.BLOCK_ALL_INSTALLS -> UserManager.DISALLOW_INSTALL_APPS
        Store.BLOCK_USERS -> UserManager.DISALLOW_ADD_USER
        Store.BLOCK_SAFE_MODE -> UserManager.DISALLOW_SAFE_BOOT
        Store.BLOCK_FACTORY_RESET -> UserManager.DISALLOW_FACTORY_RESET
        Store.BLOCK_DEV_OPTIONS -> UserManager.DISALLOW_DEBUGGING_FEATURES
        Store.BLOCK_CLOCK -> UserManager.DISALLOW_CONFIG_DATE_TIME
        Store.BLOCK_TETHERING -> UserManager.DISALLOW_CONFIG_TETHERING
        Store.BLOCK_APPS_CONTROL -> UserManager.DISALLOW_APPS_CONTROL
        else -> key
    }

    /**
     * Who Android says is responsible right now: the owner, and for each live
     * install restriction the admin the system will name in its own dialog.
     */
    @Suppress("DEPRECATION")
    /** Admins that are not this app: the ones whose restrictions can outlive a handover. */
    fun otherAdmins(ctx: Context): List<ComponentName> = runCatching {
        val mine = admin(ctx)
        dpm(ctx).activeAdmins.orEmpty().filter { it != mine }
    }.getOrDefault(emptyList())

    /**
     * Removes every admin that is not this app. As device owner this is allowed, and it is
     * the only way to drop a restriction another admin set: user restrictions are a union
     * across admins, so clearing our own copy of one leaves theirs standing. A handover
     * leaves exactly that mess behind, and it can block installs phone-wide.
     */
    fun removeOtherAdmins(ctx: Context): Int {
        if (!isDeviceOwner(ctx)) return 0
        var removed = 0
        for (other in otherAdmins(ctx)) {
            runCatching {
                dpm(ctx).removeActiveAdmin(other)
                removed++
            }
        }
        return removed
    }

    fun ownerReport(ctx: Context): List<Pair<String, String>> {
        if (!isDeviceOwner(ctx)) {
            // Not the owner: name every active admin, because the one holding the phone is
            // in that list, and "blocked by an admin" is unanswerable without it.
            val admins = runCatching {
                dpm(ctx).activeAdmins?.joinToString(", ") { it.packageName }.orEmpty()
            }.getOrNull().orEmpty()
            return listOf(
                "Device owner" to "no",
                "Active admins" to admins.ifEmpty { "none" },
            )
        }
        val dpm = dpm(ctx)
        val out = ArrayList<Pair<String, String>>()
        // Only the owner can call this, so the owner is us.
        out.add("Device owner" to ctx.packageName)
        val um = ctx.getSystemService(UserManager::class.java)
        val restrictions = listOf(
            UserManager.DISALLOW_INSTALL_APPS to "Install apps",
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES to "Unknown sources",
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY to "Unknown sources (all)",
        )
        for ((key, label) in restrictions) {
            if (!um.hasUserRestriction(key)) continue
            val admin = runCatching {
                dpm.createAdminSupportIntent(key)
                    ?.getParcelableExtra<ComponentName>("android.app.extra.DEVICE_ADMIN")
            }.getOrNull()
            out.add(label to (admin?.packageName ?: "no admin named"))
        }
        val andoff = ComponentName("app.plucky.dpc", "app.plucky.dpc.PluckyDAR")
        val active = runCatching { dpm.isAdminActive(andoff) }.getOrDefault(false)
        out.add("Andoff admin" to if (active) "still active" else "not active")
        return out
    }

    fun storeSummary(ctx: Context): String {
        if (!isDeviceOwner(ctx)) return "not device owner"
        val hidden = hiddenPackages(ctx)
        if (hidden.isEmpty()) return "stores open"
        val names = hidden.take(3).joinToString(", ")
        return "hidden: $names" + if (hidden.size > 3) " and ${hidden.size - 3} more" else ""
    }

    fun uninstallSummary(ctx: Context): String {
        if (!isDeviceOwner(ctx)) return "not device owner"
        val all = Store.bool(ctx, Store.BLOCK_ALL_UNINSTALL)
        val installed = ctx.packageManager.getInstalledApplications(0).map { it.packageName }.toSet()
        val protectedCount = Store.protectedApps(ctx).count { it in installed }
        // The two things that can refuse an uninstall, named separately. "every app" with the
        // switch off is a leftover, and that difference is what took two evenings to find.
        val appsControl = runCatching {
            ctx.getSystemService(android.os.UserManager::class.java)
                .hasUserRestriction(android.os.UserManager.DISALLOW_APPS_CONTROL)
        }.getOrDefault(false)
        val count = when {
            all && uninstallBlockedCount > 0 -> "every app ($uninstallBlockedCount walked)"
            all -> "every app"
            protectedCount > 0 -> "$protectedCount apps"
            else -> "none"
        }
        return if (appsControl) "$count, apps control on" else count
    }

    fun vpnSummary(ctx: Context): String {
        if (!isDeviceOwner(ctx)) return "needs device owner"
        return try {
            val pkg = dpm(ctx).getAlwaysOnVpnPackage(admin(ctx)) ?: return "off"
            val pm = ctx.packageManager
            runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
        } catch (e: Exception) {
            "unknown"
        }
    }

    fun dnsSummary(ctx: Context): String {
        if (!isDeviceOwner(ctx)) return "needs device owner"
        return try {
            val mode = dpm(ctx).getGlobalPrivateDnsMode(admin(ctx))
            when (mode) {
                DevicePolicyManager.PRIVATE_DNS_MODE_PROVIDER_HOSTNAME -> "pinned"
                DevicePolicyManager.PRIVATE_DNS_MODE_OPPORTUNISTIC -> "automatic"
                else -> "off"
            }
        } catch (e: Exception) {
            "unknown"
        }
    }
}
