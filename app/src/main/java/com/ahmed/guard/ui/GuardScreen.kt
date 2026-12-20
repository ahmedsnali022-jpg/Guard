package com.ahmed.guard.ui

import android.app.admin.DeviceAdminInfo
import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmed.guard.AppRule
import com.ahmed.guard.AppRules
import com.ahmed.guard.Attribution
import com.ahmed.guard.BlockEngine
import com.ahmed.guard.InstallWindow
import com.ahmed.guard.Rules
import com.ahmed.guard.DnsVpnService
import com.ahmed.guard.Pin
import com.ahmed.guard.Policy
import com.ahmed.guard.R
import com.ahmed.guard.Rule
import com.ahmed.guard.Store
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SwitchRow(
    val key: String,
    val titleRes: Int,
    val descRes: Int?,
    /** The value the switch has before he has ever touched it. */
    val defaultOn: Boolean = true,
)

val NETWORK_KEYS = listOf(Store.VPN_LOCK, Store.DNS_LOCK, Store.DNS_FILTER)
val INSTALL_KEYS = listOf(
    Store.BLOCK_ALL_INSTALLS,
    Store.BLOCK_SIDELOAD,
    Store.HIDE_STORES,
    Store.BLOCK_ALL_UNINSTALL,
    Store.BLOCK_APPS_CONTROL,
)

val SWITCHES = listOf(
    SwitchRow(Store.VPN_LOCK, R.string.sw_vpn_lock, R.string.sw_vpn_lock_desc),
    SwitchRow(Store.DNS_LOCK, R.string.sw_dns_lock, R.string.sw_dns_lock_desc),
    SwitchRow(Store.BLOCK_SIDELOAD, R.string.sw_block_sideload, R.string.sw_block_sideload_desc),
    SwitchRow(
        Store.BLOCK_ALL_INSTALLS,
        R.string.sw_block_all_installs,
        R.string.sw_block_all_installs_desc,
        defaultOn = false,
    ),
    SwitchRow(Store.HIDE_STORES, R.string.sw_hide_stores, R.string.sw_hide_stores_desc),
    SwitchRow(Store.BLOCK_USERS, R.string.sw_block_users, R.string.sw_block_users_desc),
    SwitchRow(Store.BLOCK_SAFE_MODE, R.string.sw_block_safe_mode, null),
    SwitchRow(Store.BLOCK_FACTORY_RESET, R.string.sw_block_factory_reset, null),
    SwitchRow(Store.BLOCK_DEV_OPTIONS, R.string.sw_block_dev_options, R.string.sw_block_dev_options_desc),
    SwitchRow(Store.BLOCK_CLOCK, R.string.sw_block_clock, R.string.sw_block_clock_desc, defaultOn = false),
    SwitchRow(Store.BLOCK_TETHERING, R.string.sw_block_tethering, null),
    SwitchRow(Store.BLOCK_APPS_CONTROL, R.string.sw_block_apps_control, R.string.sw_block_apps_control_desc),
    SwitchRow(Store.VPN_LOCKDOWN, R.string.sw_lockdown, R.string.sw_lockdown_desc, defaultOn = false),
    SwitchRow(Store.SHIELD_ON, R.string.shield_switch, R.string.shield_switch_desc),
    SwitchRow(Store.RULES_ACTIVE, R.string.rules_active, R.string.rules_active_desc),
    SwitchRow(Store.FULL_TUNNEL, R.string.sw_full_tunnel, R.string.sw_full_tunnel_desc, defaultOn = false),
)

data class GuardState(
    val owner: Boolean = false,
    val component: String = "",
    val values: Map<String, Boolean> = emptyMap(),
    val enforced: Map<String, Policy.Enforced> = emptyMap(),
    val domains: List<String> = emptyList(),
    val protectedApps: Set<String> = emptySet(),
    val lockUntil: Long = 0L,
    val transferReadyAt: Long = 0L,
    val vpn: String = "",
    val dns: String = "",
    val filterRunning: Boolean = false,
    /** The DNS server the shield sends allowed lookups to; empty means the network's own. */
    val upstream: String = "",
    /** Apps the general rules do not apply to. */
    val excludedApps: Set<String> = emptySet(),
    /** Apps the DNS filter is told to ignore, as he chose them. */
    val filterSkip: Set<String> = emptySet(),
    /** The battery exemption, as the phone reports it. */
    val batteryExempt: Boolean = false,
    /** The last read-back from the phone: restrictions in force, own data held. */
    val phone: com.ahmed.guard.Policy.PhoneState? = null,
    val error: String? = null,
    val pinSet: Boolean = false,
    /** The lock mechanism he chose: password, time, none, or empty when nothing is chosen. */
    val lockMechanism: String = "",
    /** The period he picked for the time mechanism, in milliseconds. */
    val lockDurationMs: Long = 0L,
    val transferTargets: List<Pair<String, String>> = emptyList(),
    val vpnPackage: String = "",
    /** The always-on VPN the phone reports right now, which is the only truth. */
    val vpnCurrent: String? = null,
    /** The setting is frozen as it is, without this app naming an app. */
    val vpnLockOnly: Boolean = false,
    /**
     * The one fact the picker marks: empty means nothing holds the slot, "lock" means
     * the slot is frozen as it is, anything else is the package holding it. One value,
     * so the marker and the line above it can never disagree.
     */
    val vpnChoice: String = "",
    val vpnApps: List<Pair<String, String>> = emptyList(),
    val dnsHost: String = "",
    /** What Private DNS is set to on the phone right now, read from the system. */
    val dnsMode: String = "",
    val dnsLiveHost: String = "",
    /** A policy forbids changing it, whoever set the policy. */
    val dnsLocked: Boolean = false,
    /** The lock is this app's own Lock Private DNS switch. */
    val dnsLockOnly: Boolean = false,
    /** What Private DNS is set to: off, auto or host. */
    val dnsModeChoice: String = "host",
    /** The last refused Private DNS write, in one line. */
    val dnsNotice: String? = null,
    /** What the full tunnel did on its last attempt, if it did anything worth telling. */
    val tunnelNotice: String? = null,
    val blockedApps: Set<String> = emptySet(),
    val hideBlocked: Boolean = false,
    val autoBlocked: List<Triple<String, Long, String>> = emptyList(),
    val storeSummary: String = "",
    val problems: List<String> = emptyList(),
    val ownerReport: List<Pair<String, String>> = emptyList(),
    val installWindowUntil: Long = 0L,
    val installWindowMinutes: Long = 0L,
    val newAppAction: String = "lock",
    val appRules: Map<String, AppRule> = emptyMap(),
    val usageAllowed: Boolean = false,
    val userControlApps: Set<String> = emptySet(),
    /** Admins other than this app, whose restrictions survive a handover. */
    val foreignAdmins: List<String> = emptyList(),
    val userControlRefused: Set<String> = emptySet(),
    /** True when this phone refuses uninstall for a no-clear app too. */
    val noClearBlocksUninstall: Boolean = false,
    val userControlNeedsGlobal: Boolean = false,
    val userControlUnsupported: Boolean = false,
    val enabled: Boolean = true,
    val uninstallSummary: String = "",
    val installedApps: List<Pair<String, String>> = emptyList(),
    val rules: List<Rule> = emptyList(),
    val attribution: String = "",
    val attributionOk: Boolean = false,
) {
    val timeLocked: Boolean get() = lockUntil > System.currentTimeMillis()

    /** The label of whatever the phone names as its always-on VPN, or the package name. */
    fun vpnHolderLabel(): String {
        val holder = vpnCurrent ?: return ""
        return vpnApps.firstOrNull { it.first == holder }?.second ?: holder
    }
}

private fun label(ctx: Context, pkg: String): String = try {
    val pm = ctx.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
} catch (e: Exception) {
    pkg
}

/**
 * The one line that says what Private DNS is doing right now. Two states, because
 * they are two different things: set by hand to a host, or frozen by a policy.
 */
/**
 * The label for the always-on VPN row. Built from the same single value the picker
 * marks, so the row and the dialog cannot disagree.
 */
@Composable
fun vpnChoiceLabel(state: GuardState): String = when (state.vpnChoice) {
    "" -> stringResource(R.string.vpn_off_title)
    "lock" -> stringResource(R.string.lock_only)
    else -> state.vpnApps.firstOrNull { it.first == state.vpnChoice }?.second ?: state.vpnChoice
}

/**
 * The label for the Private DNS row. Read from the phone, not from what the app asked
 * for: the stored specifier survives a switch to Off, so it can never be trusted on
 * its own.
 */
@Composable
fun dnsChoiceLabel(state: GuardState): String {
    val live = when (state.dnsMode) {
        "off" -> stringResource(R.string.dns_off_mode)
        "opportunistic" -> stringResource(R.string.dns_auto_mode)
        "hostname" -> state.dnsLiveHost.ifBlank { stringResource(R.string.dns_auto_mode) }
        else -> stringResource(R.string.dns_unknown)
    }
    return if (state.dnsLocked) "${stringResource(R.string.lock_only)}: $live" else live
}

/**
 * The only case worth a line: a DoT host with the lock on. A host answers before the
 * tunnel, so the rules never see the query. Nothing here suggests unlocking.
 */
@Composable
fun dnsWarning(mode: String, host: String, locked: Boolean): String? =
    if (locked && mode == "hostname" && host.isNotBlank()) {
        stringResource(R.string.dns_warn_host_locked, host)
    } else {
        null
    }

/** The DNS the filter is answering with, in the words he reads everywhere else. */
private fun dnsInUse(state: GuardState): String =
    if (state.upstream.isEmpty()) "the network's own DNS" else state.upstream

/** The one line the DNS Shield row on the home screen carries. */
fun shieldRowSub(state: GuardState): String = when {
    state.filterRunning && state.upstream.isNotEmpty() -> "On, DNS ${state.upstream}"
    state.filterRunning -> "On, the network's own DNS"
    state.vpnCurrent == null -> "Off, nothing holds the VPN"
    else -> "Off, ${state.vpnHolderLabel()} holds the VPN"
}

/** And the one the Network row carries: the two locks, nothing else. */
fun netRowSub(state: GuardState): String = when {
    state.values[Store.DNS_LOCK] == true && state.values[Store.VPN_LOCK] == true ->
        "DNS locked, VPN locked"
    state.values[Store.DNS_LOCK] == true -> "DNS locked"
    state.values[Store.VPN_LOCK] == true -> "VPN locked"
    else -> "Both unlocked"
}

/** Installed apps that can hold the always-on VPN slot: Guard first, then every VpnService. */
private fun vpnApps(ctx: Context): List<Pair<String, String>> {
    val found = ArrayList<Pair<String, String>>()
    found.add(ctx.packageName to (label(ctx, ctx.packageName) + " (this app)"))
    try {
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val services = pm.queryIntentServices(Intent("android.net.VpnService"), 0)
        for (si in services) {
            val pkg = si.serviceInfo?.packageName ?: continue
            if (pkg == ctx.packageName) continue
            if (found.none { it.first == pkg }) found.add(pkg to label(ctx, pkg))
        }
    } catch (e: Exception) {
        // only Guard
    }
    // The stored choice is only listed while it is actually installed. Otherwise a
    // stale package from an earlier app would sit in the list forever.
    val current = Store.vpnPackage(ctx)
    val installed = runCatching { ctx.packageManager.getApplicationInfo(current, 0) }.isSuccess
    if (installed && found.none { it.first == current }) found.add(current to label(ctx, current))
    return found
}

fun loadState(ctx: Context): GuardState {
    Policy.beginRead()
    val targets = ArrayList<Pair<String, String>>()
    try {
        val pm = ctx.packageManager
        val intent = Intent(DeviceAdminReceiver.ACTION_DEVICE_ADMIN_ENABLED)
        @Suppress("DEPRECATION")
        val receivers = pm.queryBroadcastReceivers(intent, PackageManager.GET_META_DATA)
        for (ri in receivers) {
            val ai = ri.activityInfo ?: continue
            if (ai.packageName == ctx.packageName) continue
            val info = try {
                DeviceAdminInfo(ctx, ri)
            } catch (e: Exception) {
                continue
            }
            if (!info.supportsTransferOwnership()) continue
            val component = "${ai.packageName}/${ai.name}"
            if (targets.none { it.first == component }) {
                targets.add(component to info.loadLabel(pm).toString())
            }
        }
    } catch (e: Exception) {
        // no targets
    }

    val apps = AppListCache.get(ctx)

    val rulesNow = AppRules.all(ctx)
    val usageOk = BlockEngine.usageAllowed(ctx)
    val vpnCurrent = if (Policy.isDeviceOwner(ctx)) {
        runCatching { Policy.dpm(ctx).getAlwaysOnVpnPackage(Policy.admin(ctx)) }.getOrNull()
    } else {
        null
    }
    val dnsMode = runCatching {
        android.provider.Settings.Global.getString(ctx.contentResolver, "private_dns_mode")
    }.getOrNull().orEmpty()
    val dnsLiveHost = runCatching {
        android.provider.Settings.Global.getString(ctx.contentResolver, "private_dns_specifier")
    }.getOrNull().orEmpty()
    val dnsLocked = Policy.dnsSettingLocked(ctx)
    // An armed transfer that was never used closes itself, so it cannot sit open.
    val armedAt = Store.transferReadyAt(ctx)
    if (armedAt > 0L && System.currentTimeMillis() >= armedAt + Store.TRANSFER_OPEN_MS) {
        Store.setTransferReadyAt(ctx, 0L)
    }

    return GuardState(
        owner = Policy.isDeviceOwner(ctx),
        component = Policy.adminComponent(ctx),
        values = SWITCHES.associate { it.key to Store.bool(ctx, it.key, it.defaultOn) }
            // The lockdown row shows what the phone holds, not what was asked for.
            .toMutableMap()
            .also { it[Store.VPN_LOCKDOWN] = Policy.lockdownLive(ctx) },
        enforced = SWITCHES.associate { it.key to Policy.stateOf(ctx, it.key) },
        domains = Store.domains(ctx).sorted(),
        protectedApps = Store.protectedApps(ctx),
        lockUntil = Store.lockUntil(ctx),
        lockDurationMs = Store.lockDurationMs(ctx),
        transferReadyAt = Store.transferReadyAt(ctx),
        vpn = Policy.vpnSummary(ctx),
        dns = Policy.dnsSummary(ctx),
        // The truth is both: our service alive and this app holding the always-on slot.
        filterRunning = DnsVpnService.running && vpnCurrent == ctx.packageName,
        filterSkip = Store.filterSkip(ctx),
        upstream = Store.upstream(ctx),
        excludedApps = Store.excludedApps(ctx),
        batteryExempt = com.ahmed.guard.Power.exempt(ctx),
        phone = Policy.phoneState,
        error = Policy.lastError,
        pinSet = Pin.isSet(ctx),
        lockMechanism = Store.lockMechanism(ctx),
        transferTargets = targets,
        installedApps = apps,
        vpnPackage = Store.vpnPackage(ctx),
        vpnCurrent = vpnCurrent,
        vpnLockOnly = Store.vpnLockOnly(ctx),
        vpnChoice = when {
            Store.vpnLockOnly(ctx) -> "lock"
            vpnCurrent != null -> vpnCurrent
            Store.bool(ctx, Store.VPN_LOCK) -> Store.vpnPackage(ctx)
            else -> ""
        },
        vpnApps = vpnApps(ctx),
        dnsHost = Store.dnsHost(ctx),
        dnsMode = dnsMode,
        dnsLiveHost = dnsLiveHost,
        dnsLocked = dnsLocked,
        dnsLockOnly = Store.dnsLockOnly(ctx),
        dnsModeChoice = Store.dnsMode(ctx),
        dnsNotice = Policy.dnsNotice,
        tunnelNotice = Policy.tunnelNotice,
        blockedApps = Store.blockedApps(ctx),
        hideBlocked = Store.bool(ctx, Store.HIDE_BLOCKED, false),
        autoBlocked = Store.autoBlocked(ctx),
        storeSummary = Policy.storeSummary(ctx),
        problems = Policy.failures() + Policy.readErrors() + listOfNotNull(
            BlockEngine.clockNotice,
            if (!com.ahmed.guard.Power.exempt(ctx)) {
                "Android may freeze Guard in the background, and an app installed while the phone sleeps can slip past. Allow it to run without battery limits."
            } else {
                null
            },
            Policy.phoneState?.takeIf { !it.ownDataHeld || !it.ownUninstallBlocked }?.let {
                "The phone is not protecting Guard itself: its data can be cleared or it can be uninstalled from Settings."
            },
            if (!usageOk && rulesNow.values.any { it.mode == com.ahmed.guard.BlockMode.BUDGET }) {
                "Daily minutes are not being counted: Device owner has no Usage access, so no minute limit can fire today."
            } else {
                null
            },
        ),
        ownerReport = Policy.ownerReport(ctx),
        installWindowUntil = Store.installWindowUntil(ctx),
        installWindowMinutes = InstallWindow.minutesLeft(ctx),
        newAppAction = Store.newAppAction(ctx),
        appRules = rulesNow,
        usageAllowed = usageOk,
        userControlApps = Store.userControlApps(ctx),
        foreignAdmins = Policy.otherAdmins(ctx).map { it.packageName },
        userControlNeedsGlobal = Store.userControlNeedsGlobal(ctx),
        userControlRefused = Store.userControlRefused(ctx),
        noClearBlocksUninstall = Store.noClearBlocksUninstall(ctx),
        userControlUnsupported = Store.userControlUnsupported(ctx),
        enabled = Store.bool(ctx, Store.ENABLED, true),
        uninstallSummary = Policy.uninstallSummary(ctx),
        rules = Rules.all(ctx),
        attribution = Attribution.summary(),
        attributionOk = Attribution.available(),
    )
}

private fun fmt(millis: Long): String =
    SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(millis))

@Composable
fun GuardScreen(
    state: GuardState,
    unlocked: Boolean,
    onUnlock: (String) -> Pin.Result,
    onToggle: (String, Boolean) -> Unit,
    onAddDomain: (String) -> Boolean,
    onRemoveDomain: (String) -> Unit,
    onToggleProtected: (String, Boolean) -> Unit,
    onSetPassword: (String, String) -> String?,
    onChooseMechanism: (String) -> Unit,
    onLockFor: (Long) -> Unit,
    onCopyComponent: () -> Unit,
    onRequestTransfer: () -> Unit,
    onTransferTo: (String) -> Unit,
    onRelease: () -> Unit,
    onOpenRules: (Boolean) -> Unit,
    onToggleFilterSkip: (String) -> Unit = {},
    onOpenLog: () -> Unit,
    onOpenShield: () -> Unit = {},
    onOpenNetwork: () -> Unit = {},
    onOpenAdvanced: () -> Unit = {},
    crash: String? = null,
    onCopyCrash: () -> Unit = {},
    onDismissCrash: () -> Unit = {},
    onSetVpnPackage: (String) -> String? = { null },
    onSetDnsHost: (String) -> Unit = {},
    onSetDnsMode: (String) -> Unit = {},
    onToggleBlocked: (String, Boolean) -> Unit = { _, _ -> },
    onToggleHideBlocked: (Boolean) -> Unit = {},
    onClearAutoBlocked: () -> Unit = {},
    onReleaseHeld: (String) -> Unit = {},
    onOpenInstallWindow: () -> Unit = {},
    onImportSettings: () -> Unit = {},
    onToggleBlockAllUninstall: (Boolean) -> Unit = {},
    onRefresh: () -> Unit = {},
    onOpenApps: () -> Unit = {},
    onClearInherited: () -> Unit = {},
    onOpenBatterySettings: () -> Unit = {},
    onOpenProtect: () -> Unit = {},
    onPickNewAppAction: () -> Unit = {},
    onRemoveForeignAdmins: () -> Unit = {},
    onDnsLockOnly: () -> Unit = {},
    onVpnLockOnly: () -> Unit = {},
    onCancelTransfer: () -> Unit = {},
    onConfirmPassword: (String) -> String? = { null },
    onVpnOff: () -> Unit = {},
) {
    if (crash != null) {
        AlertDialog(
            onDismissRequest = onDismissCrash,
            title = { Text(stringResource(R.string.crash_title), color = Danger) },
            text = {
                Column(
                    Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())
                ) {
                    Text(stringResource(R.string.crash_hint), color = TextDim, fontSize = 12.sp)
                    Text(
                        crash,
                        color = TextMain,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onCopyCrash) { Text(stringResource(R.string.copy)) }
            },
            dismissButton = {
                TextButton(onClick = onDismissCrash) { Text(stringResource(R.string.close)) }
            },
        )
    }
    Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
        if (!unlocked && state.pinSet) {
            LockScreen(onUnlock = onUnlock)
        } else {
            Column(Modifier.fillMaxSize()) {
            GuardTopBar(
                title = stringResource(R.string.app_name),
                onLog = onOpenLog,
                onRules = { onOpenRules(true) },
            )
            Content(
                modifier = Modifier.weight(1f),
                state = state,
                onToggle = onToggle,
                onAddDomain = onAddDomain,
                onRemoveDomain = onRemoveDomain,
                onToggleProtected = onToggleProtected,
                onSetPassword = onSetPassword,
                onChooseMechanism = onChooseMechanism,
                onLockFor = onLockFor,
                onCopyComponent = onCopyComponent,
                onRequestTransfer = onRequestTransfer,
                onTransferTo = onTransferTo,
                onRelease = onRelease,
                onOpenRules = onOpenRules,
                onToggleFilterSkip = onToggleFilterSkip,
                onOpenLog = onOpenLog,
                onOpenShield = onOpenShield,
                onOpenNetwork = onOpenNetwork,
                onOpenAdvanced = onOpenAdvanced,
                onSetVpnPackage = onSetVpnPackage,
                onSetDnsHost = onSetDnsHost,
                onSetDnsMode = onSetDnsMode,
                onToggleBlocked = onToggleBlocked,
                onToggleHideBlocked = onToggleHideBlocked,
                onClearAutoBlocked = onClearAutoBlocked,
                onReleaseHeld = onReleaseHeld,
                onOpenInstallWindow = onOpenInstallWindow,
                onImportSettings = onImportSettings,
                onToggleBlockAllUninstall = onToggleBlockAllUninstall,
                onRefresh = onRefresh,
                onOpenApps = onOpenApps,
                onClearInherited = onClearInherited,
                onOpenBatterySettings = onOpenBatterySettings,
                onOpenProtect = onOpenProtect,
                onPickNewAppAction = onPickNewAppAction,
                onRemoveForeignAdmins = onRemoveForeignAdmins,
                onDnsLockOnly = onDnsLockOnly,
                onVpnLockOnly = onVpnLockOnly,
                onCancelTransfer = onCancelTransfer,
                onConfirmPassword = onConfirmPassword,
                onVpnOff = onVpnOff,
            )
            }
        }
    }
}

@Composable
private fun Content(
    modifier: Modifier = Modifier,
    state: GuardState,
    onToggle: (String, Boolean) -> Unit,
    onAddDomain: (String) -> Boolean,
    onRemoveDomain: (String) -> Unit,
    onToggleProtected: (String, Boolean) -> Unit,
    onSetPassword: (String, String) -> String?,
    onChooseMechanism: (String) -> Unit,
    onLockFor: (Long) -> Unit,
    onCopyComponent: () -> Unit,
    onRequestTransfer: () -> Unit,
    onTransferTo: (String) -> Unit,
    onRelease: () -> Unit,
    onOpenRules: (Boolean) -> Unit,
    onToggleFilterSkip: (String) -> Unit = {},
    onOpenLog: () -> Unit,
    onOpenShield: () -> Unit,
    onOpenNetwork: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onSetVpnPackage: (String) -> String?,
    onSetDnsHost: (String) -> Unit,
    onSetDnsMode: (String) -> Unit,
    onToggleBlocked: (String, Boolean) -> Unit,
    onToggleHideBlocked: (Boolean) -> Unit,
    onClearAutoBlocked: () -> Unit,
    onReleaseHeld: (String) -> Unit,
    onOpenInstallWindow: () -> Unit,
    onImportSettings: () -> Unit,
    onToggleBlockAllUninstall: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onOpenApps: () -> Unit,
    onClearInherited: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenProtect: () -> Unit,
    onPickNewAppAction: () -> Unit,
    onRemoveForeignAdmins: () -> Unit = {},
    onDnsLockOnly: () -> Unit,
    onVpnLockOnly: () -> Unit,
    onCancelTransfer: () -> Unit,
    onConfirmPassword: (String) -> String?,
    onVpnOff: () -> Unit,
) {
    val ctx = LocalContext.current
    val editable = !state.timeLocked && state.owner
    var showPin by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }
    var showUninstall by remember { mutableStateOf(false) }
    var showTransfer by remember { mutableStateOf(false) }
    var showBlocked by remember { mutableStateOf(false) }
    // Handing over or dropping device owner asks for the password every time.
    var pendingAction by remember { mutableStateOf("") }
    var showPasswordPrompt by remember { mutableStateOf(false) }

    LazyColumn(modifier = modifier.fillMaxWidth()) {
        item {
            ActionRow(
                label = stringResource(R.string.import_settings_title),
                sub = stringResource(R.string.import_settings_sub),
                info = stringResource(R.string.import_settings_hint),
                action = stringResource(R.string.import_settings_action),
                enabled = editable,
                onClick = onImportSettings,
            )
        }

        if (!state.pinSet) {
            // Said once, at the top, with the fix one tap away.
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Banner(stringResource(R.string.no_password_banner))
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        SmallButton(stringResource(R.string.password_set), { showPin = true }, editable)
                    }
                }
            }
        }
        item {
            MasterRow(
                enabled = state.enabled,
                editable = editable,
                onToggle = { onToggle(Store.ENABLED, it) },
            )
        }

        item { SectionLabel(stringResource(R.string.section_apps)) }
        items(SWITCHES.filter { it.key in INSTALL_KEYS }) { row ->
            SwitchCard(row, state, editable, onToggle)
        }
        if (state.userControlNeedsGlobal && state.values[Store.BLOCK_APPS_CONTROL] != true) {
            item {
                // Said out loud, with the cost in the same line: this switch also stops
                // every uninstall on the phone. He decides, never the app.
                StatusActionRow(
                    label = stringResource(R.string.apps_control_needed),
                    info = stringResource(R.string.apps_control_needed_hint),
                    action = stringResource(R.string.turn_on),
                    enabled = editable,
                    onClick = { onToggle(Store.BLOCK_APPS_CONTROL, true) },
                )
            }
        }
        if (state.foreignAdmins.isNotEmpty()) {
            item {
                // A restriction set by a previous owner keeps applying after the handover,
                // because restrictions are a union across admins. One button ends it.
                StatusActionRow(
                    label = stringResource(R.string.foreign_admins, state.foreignAdmins.joinToString(", ")),
                    info = stringResource(R.string.foreign_admins_hint),
                    action = stringResource(R.string.clean_up),
                    enabled = editable,
                    onClick = onRemoveForeignAdmins,
                )
            }
        }
        item {
            // What happens to an app that arrives: off, block, lock or remove. The picker
            // itself is the dialog on the main screen; this is the way in to it.
            val newAppsBase = when (com.ahmed.guard.Store.newAppAction(ctx)) {
                com.ahmed.guard.Store.NEW_APP_BLOCK -> stringResource(R.string.new_apps_block_sub)
                com.ahmed.guard.Store.NEW_APP_LOCK -> stringResource(R.string.new_apps_lock_sub)
                com.ahmed.guard.Store.NEW_APP_BLOCK_FULL -> stringResource(R.string.new_apps_block_full_sub)
                com.ahmed.guard.Store.NEW_APP_REMOVE -> stringResource(R.string.new_apps_remove_sub)
                else -> stringResource(R.string.new_apps_off_sub)
            }
            // The choice is only worth anything if something is watching. This says
            // whether the watcher is up and when it last looked, so the row answers the
            // question without installing an app to find out.
            val watched = com.ahmed.guard.NewApps.watching(ctx)
            val seen = com.ahmed.guard.NewApps.lastPollAt
            val suffix = when {
                !watched -> ""
                !com.ahmed.guard.WatchService.running -> stringResource(R.string.new_apps_watcher_off)
                seen <= 0L -> stringResource(R.string.new_apps_check_pending)
                else -> stringResource(
                    R.string.new_apps_checked,
                    ((System.currentTimeMillis() - seen) / 1000L).coerceAtLeast(0L).toInt(),
                )
            }
            ActionRow(
                label = stringResource(R.string.new_apps_title),
                sub = newAppsBase + suffix,
                info = stringResource(R.string.new_apps_hint),
                action = stringResource(R.string.change),
                enabled = editable,
                onClick = onPickNewAppAction,
            )
        }
        item {
            ActionRow(
                label = stringResource(R.string.section_blocked),
                sub = stringResource(
                    R.string.blocked_summary,
                    state.blockedApps.size +
                        state.autoBlocked.size +
                        state.appRules.values.count { it.mode != com.ahmed.guard.BlockMode.OFF },
                ),
                info = stringResource(R.string.blocked_hint),
                action = stringResource(R.string.manage),
                enabled = true,
                onClick = onOpenApps,
            )
        }
        item {
            SwitchCard(
                row = SwitchRow(Store.HIDE_BLOCKED, R.string.hide_blocked, R.string.hide_blocked_desc),
                state = state,
                editable = editable,
                onToggle = onToggle,
            )
        }
        item {
            ActionRow(
                label = stringResource(R.string.protect_row_title),
                // The same number the Protect screen shows: no-uninstall plus no-clear.
                // The row used to count one of the two, so it read None while the screen
                // behind it said one app was protected.
                sub = run {
                    val noClear = state.userControlApps - state.userControlRefused
                    // Exactly the Protect screen's own count: one app with both flags is
                    // one app, not two.
                    val total = state.installedApps.count {
                        it.first in state.protectedApps || it.first in noClear
                    }
                    when {
                        state.values[Store.BLOCK_ALL_UNINSTALL] == true ->
                            stringResource(R.string.uninstall_all_sub)
                        total == 0 -> stringResource(R.string.uninstall_none_sub)
                        state.noClearBlocksUninstall ->
                            stringResource(R.string.protect_summary_no_clear_tied, total)
                        else -> stringResource(R.string.protect_summary, total)
                    }
                },
                info = stringResource(R.string.protect_row_hint),
                action = stringResource(R.string.manage),
                enabled = true,
                onClick = onOpenProtect,
            )
        }

        item { SectionLabel(stringResource(R.string.shield_screen_title)) }
        item {
            ActionRow(
                label = stringResource(R.string.shield_screen_title),
                sub = shieldRowSub(state),
                info = stringResource(R.string.shield_hint),
                action = stringResource(R.string.open),
                enabled = true,
                onClick = onOpenShield,
            )
        }

        item { SectionLabel(stringResource(R.string.net_title)) }
        item {
            ActionRow(
                label = stringResource(R.string.net_title),
                sub = netRowSub(state),
                info = stringResource(R.string.net_hint),
                action = stringResource(R.string.open),
                enabled = true,
                onClick = onOpenNetwork,
            )
        }

        item { SectionLabel(stringResource(R.string.rules_global_title)) }
        item {
            ActionRow(
                label = stringResource(R.string.rules_all_apps),
                sub = stringResource(R.string.rules_count, state.rules.count { it.scope == null }),
                action = stringResource(R.string.open),
                enabled = true,
                onClick = { onOpenRules(true) },
            )
        }
        item {
            ActionRow(
                label = stringResource(R.string.log_title),
                // The real number of apps on the lists, not the count of blocked opens it
                // used to show. That number read 0 while apps were blocked, which is the
                // kind of thing that makes the whole screen look wrong.
                sub = stringResource(
                    R.string.blocked_count_label,
                    state.blockedApps.size + state.autoBlocked.size,
                ),
                action = stringResource(R.string.open),
                enabled = true,
                onClick = onOpenLog,
            )
        }

        item { SectionLabel(stringResource(R.string.section_device)) }
        items(
            SWITCHES.filter {
                it.key !in NETWORK_KEYS && it.key !in INSTALL_KEYS &&
                    it.key != Store.VPN_LOCKDOWN && it.key != Store.FULL_TUNNEL
            },
        ) { row ->
            SwitchCard(row, state, editable, onToggle)
        }
        item {
            ActionRow(
                label = stringResource(R.string.advanced_title),
                sub = stringResource(R.string.advanced_hint),
                action = stringResource(R.string.open),
                enabled = true,
                onClick = onOpenAdvanced,
            )
        }
        item {
            ActionRow(
                label = stringResource(R.string.battery_title),
                sub = if (Store.bool(ctx, "battery_hint_done", false))
                    stringResource(R.string.battery_done)
                else stringResource(R.string.battery_sub),
                info = stringResource(R.string.battery_hint),
                action = stringResource(R.string.open),
                enabled = true,
                onClick = onOpenBatterySettings,
            )
        }
        item {
            LockCard(
                state = state,
                editable = editable,
                onChooseMechanism = { mech ->
                    onChooseMechanism(mech)
                    // Choosing a password when none is set opens the field at once.
                    if (mech == Store.MECH_PASSWORD && !state.pinSet) showPin = true
                },
                onSetPassword = { showPin = true },
                onLockFor = onLockFor,
            )
        }
        item { SectionLabel(stringResource(R.string.status_sec_app)) }
        item {
            StatusRow(
                label = stringResource(R.string.status_owner),
                // The package name, not just yes: "who is the owner" has to be answerable
                // from this screen, because every stuck permission question starts there.
                value = if (state.owner) "yes \u00b7 ${ctx.packageName}" else stringResource(R.string.status_no),
                info = stringResource(R.string.info_owner),
                valueColor = if (state.owner) Good else Danger,
                mono = state.owner,
            )
        }
        item {
            StatusRow(
                label = stringResource(R.string.status_component),
                value = state.component,
                info = stringResource(R.string.info_component),
                mono = true,
                action = stringResource(R.string.copy),
                onAction = onCopyComponent,
                stackValue = true,
            )
        }
        item {
            val ready = state.transferReadyAt > 0L && System.currentTimeMillis() >= state.transferReadyAt
            val waiting = state.transferReadyAt > 0L && !ready
            val armed = state.transferReadyAt
            val byPassword = state.lockMechanism == Store.MECH_PASSWORD
            val byTime = state.lockMechanism == Store.MECH_TIME
            StatusActionRow(
                label = stringResource(R.string.status_transfer),
                info = stringResource(R.string.info_transfer),
                note = when {
                    byPassword && !state.pinSet -> stringResource(R.string.transfer_set_password)
                    state.timeLocked -> stringResource(R.string.transfer_locked_state, fmt(state.lockUntil))
                    waiting -> stringResource(R.string.transfer_wait, fmt(armed))
                    ready -> stringResource(
                        R.string.transfer_open_left,
                        fmt(armed + Store.TRANSFER_OPEN_MS),
                    )
                    byPassword -> stringResource(R.string.transfer_by_password)
                    byTime -> stringResource(R.string.transfer_by_time, durationLabel(state.lockDurationMs))
                    else -> stringResource(R.string.transfer_no_lock)
                },
                action = when {
                    ready -> stringResource(R.string.transfer_now)
                    byTime -> stringResource(R.string.transfer_in, durationLabel(state.lockDurationMs))
                    else -> stringResource(R.string.transfer_now_short)
                },
                // Only the password mechanism needs a password. The timer and the
                // unlocked case are one tap from here.
                enabled = editable && (ready || !waiting) && (!byPassword || state.pinSet),
                onClick = {
                    if (byPassword) {
                        pendingAction = if (ready) "transfer" else "arm"
                        showPasswordPrompt = true
                    } else if (ready) {
                        showTransfer = true
                    } else {
                        onRequestTransfer()
                    }
                },
            )
        }
        if (state.transferReadyAt > 0L) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    SmallButton(stringResource(R.string.transfer_cancel), onCancelTransfer, editable)
                }
            }
        }
        item {
            val ready = state.transferReadyAt > 0L && System.currentTimeMillis() >= state.transferReadyAt
            StatusActionRow(
                label = stringResource(R.string.status_release),
                info = stringResource(R.string.info_release),
                note = if (!state.pinSet) stringResource(R.string.transfer_set_password) else null,
                action = stringResource(R.string.release),
                enabled = state.pinSet && ready && editable,
                onClick = {
                    pendingAction = "release"
                    showPasswordPrompt = true
                },
            )
        }

        item { SectionLabel(stringResource(R.string.status_sec_leftovers)) }
        item {
            StatusActionRow(
                label = stringResource(R.string.clear_inherited_title),
                info = stringResource(R.string.clear_inherited_hint),
                action = stringResource(R.string.clear_inherited_action),
                enabled = editable,
                onClick = onClearInherited,
            )
        }

        item { SectionLabel(stringResource(R.string.section_status)) }
        item { StatusBlock(state) }
        item { Spacer(Modifier.height(28.dp)) }
    }

    if (showPin) {
        PasswordDialog(
            hasPassword = state.pinSet,
            onDismiss = { showPin = false },
            onSave = { old, fresh ->
                val problem = onSetPassword(old, fresh)
                if (problem == null) showPin = false
                problem
            },
        )
    }

    if (showUninstall) {
        UninstallPickerDialog(
            all = state.values[Store.BLOCK_ALL_UNINSTALL] == true,
            apps = state.installedApps,
            selected = state.protectedApps,
            onToggleAll = onToggleBlockAllUninstall,
            onToggle = onToggleProtected,
            onDismiss = {
                showUninstall = false
                onRefresh()
            },
        )
    }

    if (showBlocked) {
        AppPickerDialog(
            apps = state.installedApps,
            selected = state.blockedApps,
            onToggle = onToggleBlocked,
            onDismiss = {
                showBlocked = false
                onRefresh()
            },
        )
    }
    if (showApps) {
        AppPickerDialog(
            apps = state.installedApps,
            selected = state.protectedApps,
            onToggle = onToggleProtected,
            onDismiss = {
                showApps = false
                onRefresh()
            },
        )
    }

    if (showPasswordPrompt) {
        PasswordPromptDialog(
            onDismiss = { showPasswordPrompt = false },
            onConfirm = { password ->
                val problem = onConfirmPassword(password)
                if (problem == null) {
                    showPasswordPrompt = false
                    when (pendingAction) {
                        "arm" -> onRequestTransfer()
                        "transfer" -> showTransfer = true
                        "release" -> onRelease()
                    }
                    pendingAction = ""
                }
                problem
            },
        )
    }

    if (showTransfer) {
        TransferPickerDialog(
            targets = state.transferTargets,
            onPick = {
                onTransferTo(it)
                showTransfer = false
            },
            onDismiss = { showTransfer = false },
        )
    }
}

@Composable
internal fun SwitchCard(
    row: SwitchRow,
    state: GuardState,
    editable: Boolean,
    onToggle: (String, Boolean) -> Unit,
) {
    val value = state.values[row.key] == true
    val enforced = state.enforced[row.key] ?: Policy.Enforced.NO
    val desc = row.descRes
    var showInfo by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(row.titleRes), color = Color.White, fontSize = 18.sp)
                    if (desc != null) {
                        Spacer(Modifier.width(8.dp))
                        InfoDot { showInfo = true }
                    }
                }
                val (statusText, statusColor) = if (
                    (row.key == Store.AUTO_REMOVE_NEW || row.key == Store.BLOCK_STORE_INSTALLS) &&
                        enforced == Policy.Enforced.YES
                ) {
                    stringResource(R.string.auto_remove_watching) to Good
                } else if (row.key == Store.VPN_LOCKDOWN && enforced == Policy.Enforced.YES) {
                    // Never green: with a DNS-only filter, lockdown stops the rest of the
                    // internet the moment the filter stops. The row must say the cost.
                    stringResource(R.string.lockdown_warning) to Accent
                } else if (row.key == Store.VPN_LOCKDOWN && value && enforced != Policy.Enforced.YES) {
                    stringResource(R.string.lockdown_off_notice) to TextDim
                } else if (row.key == Store.SHIELD_ON && !value && state.values[Store.RULES_ACTIVE] == true) {
                    stringResource(R.string.layer_rules_running) to TextDim
                } else if (row.key == Store.RULES_ACTIVE && !value && state.values[Store.SHIELD_ON] == true) {
                    stringResource(R.string.layer_shield_running) to TextDim
                } else if (row.key == Store.DNS_FILTER || row.key == Store.SHIELD_ON ||
                    row.key == Store.RULES_ACTIVE
                ) {
                    // Read from the phone: a layer is only running when the filter is up
                    // and this app holds the always-on slot. Never from the stored switch.
                    if (state.filterRunning) stringResource(R.string.shield_running) to Good
                    else stringResource(R.string.shield_not_running) to TextDim
                } else if (row.key == Store.VPN_LOCK && enforced == Policy.Enforced.YES) {
                    stringResource(R.string.shield_locked) to Good
                } else when (enforced) {
                    Policy.Enforced.YES -> stringResource(R.string.enforced) to Good
                    Policy.Enforced.NOT_GUARDS -> stringResource(R.string.enforced_elsewhere) to Accent
                    Policy.Enforced.YES -> if (row.key == Store.BLOCK_ALL_INSTALLS &&
                        state.values[Store.BLOCK_ALL_INSTALLS] != true
                    ) {
                        // The switch is off, so the New apps choice is the one refusing.
                        stringResource(R.string.enforced_by_new_apps) to Accent
                    } else if (value) {
                        stringResource(R.string.status_yes) to Good
                    } else {
                        stringResource(R.string.status_no) to TextDim
                    }
                    Policy.Enforced.NEEDS_OWNER -> stringResource(R.string.not_owner) to TextDim
                    Policy.Enforced.PAUSED -> stringResource(R.string.enforced_paused) to Accent
                    Policy.Enforced.NO -> stringResource(R.string.not_enforced) to TextDim
                }
                if (value && Policy.gatedOff(row.key)) {
                    // Said on the row itself, so the prompt is never a surprise.
                    Text(
                        stringResource(R.string.off_needs_password),
                        color = TextDim,
                        fontSize = 12.sp,
                    )
                }
                Text(
                    statusText,
                    color = androidx.compose.animation.animateColorAsState(
                        targetValue = statusColor,
                        label = "switchState",
                    ).value,
                    fontSize = 13.sp,
                )
            }
            Spacer(Modifier.width(12.dp))
            PillSwitch(checked = value, enabled = editable, onChange = { onToggle(row.key, it) })
        }
        FlatDivider()
    }
    if (showInfo && desc != null) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(stringResource(row.titleRes)) },
            text = { Text(stringResource(desc), color = TextMain, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }
}

/** The small "i" that opens a switch explanation, so rows stay one line. */
@Composable
fun InfoDot(onClick: () -> Unit) {
    // A 48dp target with an 18dp glyph inside it, so a tap lands on the dot and not
    // on the title beside it.
    Box(
        modifier = Modifier.size(48.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(1.dp, TextMain, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("i", color = TextMain, fontSize = 12.sp)
        }
    }
}

@Composable
private fun DomainsCard(
    state: GuardState,
    editable: Boolean,
    onAddDomain: (String) -> Boolean,
    onRemoveDomain: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    SectionCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    invalid = false
                },
                label = { Text(stringResource(R.string.add_domain_hint)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            SmallButton(stringResource(R.string.add), {
                if (editable && onAddDomain(text)) {
                    text = ""
                } else {
                    invalid = true
                }
            }, editable)
        }
        if (invalid) Text(stringResource(R.string.domain_invalid), color = Danger, fontSize = 12.sp)
        if (state.domains.isEmpty()) {
            Text(stringResource(R.string.no_domains), color = TextDim, fontSize = 12.sp)
        } else {
            state.domains.forEach { domain ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(domain, color = TextMain, fontFamily = Mono, fontSize = 13.sp)
                    SmallButton(stringResource(R.string.remove), { onRemoveDomain(domain) }, editable)
                }
            }
        }
    }
}

@Composable
private fun LockCard(
    state: GuardState,
    editable: Boolean,
    onChooseMechanism: (String) -> Unit,
    onSetPassword: () -> Unit,
    onLockFor: (Long) -> Unit,
) {
    val day = 24L * 60L * 60L * 1000L
    SectionCard {
        Text(
            if (state.timeLocked) {
                stringResource(R.string.lock_state_locked, fmt(state.lockUntil))
            } else {
                stringResource(R.string.lock_state_open)
            },
            color = if (state.timeLocked) Danger else TextMain,
            fontFamily = Mono,
            fontSize = 14.sp,
        )
        Text(stringResource(R.string.lock_hint), color = TextDim, fontSize = 12.sp)
        // One mechanism at a time, and only its own controls are shown.
        MechanismRow(
            title = stringResource(R.string.lock_mech_password),
            subtitle = stringResource(R.string.lock_mech_password_sub),
            chosen = state.lockMechanism == Store.MECH_PASSWORD,
            editable = editable,
        ) { onChooseMechanism(Store.MECH_PASSWORD) }
        if (state.lockMechanism == Store.MECH_PASSWORD) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SmallButton(
                    stringResource(if (state.pinSet) R.string.password_change else R.string.password_set),
                    onSetPassword,
                    true,
                )
            }
            if (state.pinSet) Text(stringResource(R.string.pin_desc), color = TextDim, fontSize = 12.sp)
        }
        MechanismRow(
            title = stringResource(R.string.lock_mech_time),
            subtitle = stringResource(R.string.lock_mech_time_sub),
            chosen = state.lockMechanism == Store.MECH_TIME,
            editable = editable,
        ) { onChooseMechanism(Store.MECH_TIME) }
        if (state.lockMechanism == Store.MECH_TIME) {
            Text(stringResource(R.string.lock_for), color = TextDim, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SmallButton(stringResource(R.string.lock_week), { onLockFor(7 * day) }, editable)
                SmallButton(stringResource(R.string.lock_month), { onLockFor(30 * day) }, editable)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SmallButton(stringResource(R.string.lock_three_months), { onLockFor(90 * day) }, editable)
                SmallButton(stringResource(R.string.lock_six_months), { onLockFor(180 * day) }, editable)
            }
        }
        MechanismRow(
            title = stringResource(R.string.lock_mech_none),
            subtitle = stringResource(R.string.lock_mech_none_sub),
            chosen = state.lockMechanism == Store.MECH_NONE,
            editable = editable,
        ) { onChooseMechanism(Store.MECH_NONE) }
    }
}

/** One of the three lock mechanisms: filled dot and accent title when it is in force. */
@Composable
private fun MechanismRow(
    title: String,
    subtitle: String,
    chosen: Boolean,
    editable: Boolean,
    onClick: () -> Unit,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        titleColor = if (chosen) Accent else Color.White,
        onClick = if (editable) onClick else null,
        trailing = {
            Text(
                if (chosen) "\u25CF" else "\u25CB",
                color = if (chosen) Accent else TextDim,
                fontSize = 18.sp,
            )
        },
    )
}

/** Asks for the password before a step that loosens protection. */
@Composable
internal fun PasswordPromptDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> String?,
) {
    var password by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.password_ask_title)) },
        text = {
            Column {
                PasswordField(password, { password = it }, stringResource(R.string.enter_pin))
                problem?.let {
                    Text(it, color = Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    problem = if (password.isEmpty()) {
                        "Enter your password."
                    } else {
                        onConfirm(password)
                    }
                },
            ) { Text(stringResource(R.string.password_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.pin_cancel)) }
        },
    )
}

/**
 * Setting or changing the lock password. Any characters, four to a hundred and
 * twenty eight, typed twice, with the current one first when one is already set.
 */
@Composable
private fun PasswordDialog(
    hasPassword: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String) -> String?,
) {
    var old by remember { mutableStateOf("") }
    var fresh by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (hasPassword) R.string.password_change else R.string.password_set))
        },
        text = {
            Column {
                if (hasPassword) {
                    PasswordField(old, { old = it }, stringResource(R.string.password_current))
                }
                PasswordField(fresh, { fresh = it }, stringResource(R.string.password_new))
                PasswordField(confirm, { confirm = it }, stringResource(R.string.password_confirm))
                problem?.let {
                    Text(it, color = Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    problem = when {
                        hasPassword && old.isEmpty() -> "Enter your current password."
                        fresh.length < com.ahmed.guard.Pin.MIN_LEN ||
                            fresh.length > com.ahmed.guard.Pin.MAX_LEN -> "Use 4 to 128 characters."
                        fresh != confirm -> "The two passwords do not match."
                        else -> onSave(old, fresh)
                    }
                },
            ) { Text(stringResource(R.string.password_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.pin_cancel)) }
        },
    )
}

@Composable
private fun AppPickerDialog(
    apps: List<Pair<String, String>>,
    selected: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.section_protected)) },
        text = {
            Column {
                Text(stringResource(R.string.app_picker_hint), color = TextDim, fontSize = 12.sp)
                // A picker, not a settings screen: only apps that are not on the list yet,
                // and a tap adds one. Every setting lives on the list this opens from.
                val remaining = apps.filter { it.first !in selected }
                if (remaining.isEmpty()) {
                    Text(
                        stringResource(R.string.picker_all_added),
                        color = TextDim,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().height(360.dp).padding(top = 8.dp)) {
                    items(remaining) { (pkg, name) ->
                        ListRow(
                            title = name,
                            subtitle = pkg,
                            icon = pkg,
                            onClick = {
                                onToggle(pkg, true)
                                onDismiss()
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
        },
    )
}

@Composable
private fun TransferPickerDialog(
    targets: List<Pair<String, String>>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.transfer_now)) },
        text = {
            Column {
                if (targets.isEmpty()) {
                    Text(stringResource(R.string.transfer_none), color = TextDim, fontSize = 13.sp)
                } else {
                    targets.forEach { (component, name) ->
                        SmallButton(name, onClick = { onPick(component) })
                        Text(component, color = TextDim, fontFamily = Mono, fontSize = 11.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

/** "1 hour", "7 days", "3 months", in words. */
fun durationLabel(millis: Long): String {
    val hours = millis / 3_600_000L
    return when {
        hours < 1L -> "1 hour"
        hours < 48L -> "$hours hours"
        else -> {
            val days = hours / 24L
            if (days >= 30L && days % 30L == 0L) "${days / 30L} months" else "$days days"
        }
    }
}

/** Brand names of the DoT resolvers offered as presets. */
val DNS_PRESETS = listOf(
    "NextDNS Protected" to "5f89c5.dns.nextdns.io",
    "NextDNS newtest" to "ba6bf7.dns.nextdns.io",
    "CleanBrowsing Family" to "family-filter-dns.cleanbrowsing.org",
    "Cloudflare Family" to "family.cloudflare-dns.com",
)

@Composable
private fun BlockedAppsCard(
    state: GuardState,
    editable: Boolean,
    onToggleHide: (Boolean) -> Unit,
    onClearAuto: () -> Unit,
    onReleaseHeld: (String) -> Unit,
    onManage: () -> Unit,
) {
    var blockedInfo by remember { mutableStateOf(false) }
    SectionCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.padding(end = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.section_blocked), color = TextMain, fontSize = 15.sp)
                    Spacer(Modifier.width(6.dp))
                    InfoDot { blockedInfo = true }
                }
                Text(
                    stringResource(R.string.blocked_summary, state.blockedApps.size),
                    color = TextDim,
                    fontSize = 12.sp,
                )
            }
            SmallButton(stringResource(R.string.manage), onManage, editable)
        }
        if (blockedInfo) {
            AlertDialog(
                onDismissRequest = { blockedInfo = false },
                title = { Text(stringResource(R.string.section_blocked)) },
                text = { Text(stringResource(R.string.blocked_hint), color = TextMain, fontSize = 14.sp) },
                confirmButton = {
                    TextButton(onClick = { blockedInfo = false }) { Text(stringResource(R.string.close)) }
                },
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.hide_blocked), color = TextMain, fontSize = 13.sp)
            Switch(checked = state.hideBlocked, onCheckedChange = onToggleHide, enabled = editable)
        }
        if (state.autoBlocked.isNotEmpty()) {
            HorizontalDivider(color = Line)
            Text(
                stringResource(R.string.auto_blocked_title),
                color = TextMain,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
            for ((pkg, at, action) in state.autoBlocked.take(6)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("$pkg  ·  $action  ·  ${fmt(at)}", color = TextDim, fontSize = 12.sp)
                    // One app at a time. The only way out used to be releasing the whole
                    // list, which is why a single app felt stuck.
                    TextButton(onClick = { onReleaseHeld(pkg) }, enabled = editable) {
                        Text(stringResource(R.string.release_one), fontSize = 12.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                SmallButton(stringResource(R.string.clear), onClearAuto, editable)
            }
        }
    }
}

/** The one thing he should see first: protected or not, and why. */
@Composable
internal fun ActionRow(
    label: String,
    sub: String? = null,
    info: String? = null,
    action: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    var showInfo by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = Color.White, fontSize = 18.sp)
                    if (info != null) {
                        Spacer(Modifier.width(8.dp))
                        InfoDot { showInfo = true }
                    }
                }
                if (sub != null) {
                    Text(sub, color = TextDim, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.width(12.dp))
            SmallButton(action, onClick, enabled)
        }
        FlatDivider()
    }
    if (showInfo && info != null) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(label) },
            text = { Text(info, color = TextMain, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }
}

/** A warning that must not be missed, so it is never behind the info dot. */
@Composable
fun Banner(text: String) {
    Column {
        Text(
            text,
            color = Danger,
            fontSize = 13.sp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        )
        FlatDivider()
    }
}

@Composable
private fun StatusBlock(state: GuardState) {
    val ctx = LocalContext.current
    var showSteps by remember { mutableStateOf(false) }
    // The phone's own answer, read on a background thread because it walks every
    // installed package, and shown as raw text so nothing is summarised away.
    var diagText by remember { mutableStateOf<String?>(null) }
    var diagBusy by remember { mutableStateOf(false) }
    if (diagBusy || diagText != null) {
        AlertDialog(
            onDismissRequest = { diagBusy = false; diagText = null },
            title = { Text(stringResource(R.string.diag_title)) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        if (diagBusy) stringResource(R.string.diag_reading) else diagText.orEmpty(),
                        color = TextMain,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    )
                    // The manual lever, for when the automatic reconcile is somehow still
                    // not landing. It reads only the phone: everything but Guard and the
                    // Protect list is let go, and the every-app switch goes off with it.
                    if (!diagBusy) {
                        TextButton(onClick = {
                            diagBusy = true
                            diagText = null
                            Thread {
                                val done = runCatching {
                                    com.ahmed.guard.Policy.forceClearUninstallBlocks(ctx)
                                }.getOrElse { "failed: " + it.javaClass.simpleName }
                                val report = runCatching { com.ahmed.guard.Diagnostics.text(ctx) }
                                    .getOrElse { done }
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    diagText = done + "\n\n" + report
                                    diagBusy = false
                                }
                            }.start()
                        }) { Text(stringResource(R.string.diag_clear_uninstall)) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val copy = diagText
                    if (copy != null) {
                        val clip = ctx.getSystemService(android.content.ClipboardManager::class.java)
                        clip?.setPrimaryClip(
                            android.content.ClipData.newPlainText("diagnostics", copy)
                        )
                    }
                }) { Text(stringResource(R.string.copy)) }
            },
            dismissButton = {
                TextButton(onClick = { diagBusy = false; diagText = null }) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }
    if (showSteps) {
        AlertDialog(
            onDismissRequest = { showSteps = false },
            title = { Text(stringResource(R.string.battery_steps_title)) },
            text = {
                Text(
                    stringResource(R.string.battery_steps_body),
                    color = TextMain,
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSteps = false
                    com.ahmed.guard.Power.request(ctx)
                }) { Text(stringResource(R.string.battery_allow)) }
            },
            dismissButton = {
                TextButton(onClick = { showSteps = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }
    Column(Modifier.fillMaxWidth()) {
        StatusRow(
            label = stringResource(R.string.status_filter),
            value = if (state.filterRunning) stringResource(R.string.status_running) else stringResource(R.string.status_stopped),
            info = stringResource(R.string.info_filter),
            valueColor = if (state.filterRunning) Good else Danger,
        )
        StatusRow(
            label = stringResource(R.string.status_vpn),
            value = state.vpn,
            info = stringResource(R.string.info_vpn),
        )
        StatusRow(
            label = stringResource(R.string.status_dns),
            value = state.dns,
            info = stringResource(R.string.info_dns),
        )
        StatusRow(
            label = stringResource(R.string.status_stores),
            value = state.storeSummary,
            info = stringResource(R.string.info_stores),
        )
        StatusRow(
            label = stringResource(R.string.status_uninstall),
            value = state.uninstallSummary,
            info = stringResource(R.string.info_uninstall),
        )
        StatusRow(
            label = stringResource(R.string.status_background),
            value = when {
                com.ahmed.guard.WatchService.running -> stringResource(R.string.status_running)
                com.ahmed.guard.Policy.watchError != null -> com.ahmed.guard.Policy.watchError ?: stringResource(R.string.status_stopped)
                com.ahmed.guard.WatchService.needsWatch(ctx) -> stringResource(R.string.status_waiting)
                else -> stringResource(R.string.status_not_needed)
            },
            info = stringResource(R.string.info_background),
        )
        val seenAt = com.ahmed.guard.RequestLog.lastAt
        val seenClock = if (seenAt > 0) java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(seenAt)) else "-"
        StatusRow(
            label = stringResource(R.string.status_seen),
            value = stringResource(
                R.string.seen_value,
                com.ahmed.guard.RequestLog.blockedTotal.get(),
                com.ahmed.guard.RequestLog.allowedTotal.get(),
                com.ahmed.guard.RequestLog.lastHost.ifBlank { "-" },
                seenClock,
            ),
            info = stringResource(R.string.info_seen),
            valueColor = if (com.ahmed.guard.RequestLog.allowedTotal.get() + com.ahmed.guard.RequestLog.blockedTotal.get() > 0) Good else Danger,
        )
        StatusRow(
            label = stringResource(R.string.status_unparsed),
            value = stringResource(
                R.string.unparsed_value,
                com.ahmed.guard.RequestLog.unparsedTotal.get(),
                com.ahmed.guard.RequestLog.errorTotal.get(),
            ),
            info = stringResource(R.string.info_unparsed),
            valueColor = if (com.ahmed.guard.RequestLog.unparsedTotal.get() +
                com.ahmed.guard.RequestLog.errorTotal.get() > 0
            ) Danger else Good,
        )
        if (state.dnsMode == "hostname") {
            StatusNote(stringResource(R.string.dns_bypass_warning, state.dnsLiveHost.ifBlank { "?" }))
        }
        StatusRow(
            label = stringResource(R.string.status_admin_service),
            value = if (com.ahmed.guard.GuardAdminService.bound) stringResource(R.string.admin_bound)
            else stringResource(R.string.admin_unbound),
            info = stringResource(R.string.info_admin_service),
            valueColor = if (com.ahmed.guard.GuardAdminService.bound) Good else Accent,
        )
        StatusRow(
            label = stringResource(R.string.status_list),
            value = com.ahmed.guard.BigList.state,
            info = stringResource(R.string.info_list),
            valueColor = if (com.ahmed.guard.BigList.loaded()) Good else Accent,
        )
        StatusRow(
            label = stringResource(R.string.status_survives),
            value = stringResource(R.string.survives_value),
            info = stringResource(R.string.info_survives),
        )
        StatusRow(
            label = stringResource(R.string.status_battery),
            value = if (state.batteryExempt) stringResource(R.string.battery_unrestricted)
            else stringResource(R.string.battery_restricted),
            info = stringResource(R.string.info_battery),
            valueColor = if (state.batteryExempt) Good else Danger,
            action = if (state.batteryExempt) null else stringResource(R.string.battery_steps),
            onAction = { showSteps = true },
        )
        state.phone?.let { phone ->
            val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date(phone.at))
            StatusRow(
                label = stringResource(R.string.status_onphone),
                value = stringResource(R.string.onphone_value, phone.restrictions, clock),
                info = stringResource(R.string.info_onphone),
                valueColor = if (phone.ownDataHeld && phone.ownUninstallBlocked) Good else Danger,
            )
        }
        // The owner row above already answers this one, so it is not repeated here.
        for ((label, value) in state.ownerReport.filter { it.first != "Device owner" }) {
            StatusRow(
                label = label,
                value = value,
                info = stringResource(R.string.info_restriction),
                mono = value.startsWith("com.") || value.startsWith("app."),
            )
        }
        for (problem in state.problems) {
            StatusNote(problem)
        }
        // The last word, and the one that settles a disagreement: what the phone itself
        // says about who controls it and what it is refusing.
        StatusRow(
            label = stringResource(R.string.diag_row),
            value = stringResource(R.string.diag_row_sub),
            info = stringResource(R.string.diag_hint),
            action = stringResource(R.string.diag_open),
            onAction = {
                diagBusy = true
                diagText = null
                Thread {
                    val report = runCatching { com.ahmed.guard.Diagnostics.text(ctx) }
                        .getOrElse { "reading failed: " + it.javaClass.simpleName }
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        diagText = report
                        diagBusy = false
                    }
                }.start()
            },
        )
    }
}

/**
 * The apps the DNS filter is told to ignore. A disallowed list, so everything is filtered
 * unless he names it; an app he has not named can never leak by omission.
 */
@Composable
private fun SkipAppsDialog(
    apps: List<Pair<String, String>>,
    skipped: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.skip_title)) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                Text(
                    stringResource(R.string.skip_explain),
                    color = TextDim,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    // The browser he actually uses first, because it is the one app whose
                    // exclusion he is likely to want; everything else in name order.
                    val ordered = apps.sortedWith(
                        compareBy(
                            {
                                when {
                                    it.first.contains("smartcookie") -> 0
                                    it.first.contains("safeweb") -> 0
                                    else -> 1
                                }
                            },
                            { it.second.lowercase() },
                        )
                    )
                    for ((pkg, name) in ordered) {
                        PickerRow(
                            title = name,
                            subtitle = pkg,
                            chosen = pkg in skipped,
                            onClick = { onToggle(pkg) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

@Composable
internal fun VpnPickerDialog(
    apps: List<Pair<String, String>>,
    choice: String,
    error: String?,
    onPick: (String) -> Unit,
    onLockOnly: () -> Unit,
    onOff: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vpn_app_title)) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                // The line and the marker are built from the same value, so they agree.
                Text(
                    stringResource(
                        R.string.vpn_choice_line,
                        when (choice) {
                            "" -> stringResource(R.string.vpn_choice_none)
                            "lock" -> stringResource(R.string.vpn_choice_lock)
                            else -> apps.firstOrNull { it.first == choice }?.second ?: choice
                        },
                    ),
                    color = TextDim,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                if (error != null) {
                    Text(
                        error,
                        color = Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                PickerRow(
                    title = stringResource(R.string.vpn_off_title),
                    subtitle = stringResource(R.string.vpn_off_sub),
                    chosen = choice == "",
                    onClick = onOff,
                )
                PickerRow(
                    title = stringResource(R.string.lock_only),
                    subtitle = stringResource(R.string.vpn_lock_only_sub),
                    chosen = choice == "lock",
                    onClick = onLockOnly,
                )
                for ((pkg, name) in apps) {
                    PickerRow(
                        title = name,
                        subtitle = pkg,
                        chosen = choice == pkg,
                        onClick = { onPick(pkg) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

/** One row of the VPN picker: marked, or plainly not, from the single choice value. */
@Composable
internal fun PickerRow(
    title: String,
    subtitle: String,
    chosen: Boolean,
    onClick: (() -> Unit)?,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        titleColor = if (chosen) Accent else Color.White,
        onClick = onClick,
        trailing = {
            Text(
                if (chosen) "\u25CF" else "\u25CB",
                color = if (chosen) Accent else TextDim,
                fontSize = 18.sp,
            )
        },
    )
}

@Composable
internal fun DnsDialog(
    current: String,
    mode: String,
    liveHost: String,
    policyLocked: Boolean,
    policyLockOurs: Boolean,
    appliedLockOnly: Boolean,
    appliedMode: String,
    editable: Boolean,
    onSet: (String) -> Unit,
    onSetMode: (String) -> Unit,
    onLockOnly: () -> Unit,
    onOff: () -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember(current) { mutableStateOf(current) }
    // One value decides the dot: "lock", the host of a preset, or empty for nothing
    // marked. It starts from what is applied and every tap moves it, so two rows can
    // never carry a dot at once.
    val applied = when {
        appliedLockOnly -> "lock"
        appliedMode == Store.DNS_MODE_OFF -> "off"
        appliedMode == Store.DNS_MODE_AUTO -> "auto"
        else -> DNS_PRESETS.firstOrNull { it.second == current }?.second ?: ""
    }
    var choice by remember(applied) { mutableStateOf(applied) }
    val lockOnly = choice == "lock"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dns_title)) },
        text = {
            // Bounded, so a long warning scrolls inside the dialog instead of running
            // under Apply and Off.
            Column(
                Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
            ) {
                // With Lock only chosen the field is the DNS the phone already has: it
                // is shown, muted and not editable, so it cannot read as a default choice.
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        choice = ""
                    },
                    singleLine = true,
                    enabled = editable && !lockOnly && choice != "off" && choice != "auto",
                    label = { Text(stringResource(R.string.dns_host_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (lockOnly) {
                    Text(
                        stringResource(R.string.dns_lock_only_field_note),
                        color = TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                } else if (choice == "off") {
                    Text(
                        stringResource(R.string.dns_none_applied),
                        color = TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                } else if (choice == "auto") {
                    Text(
                        stringResource(R.string.dns_auto_note),
                        color = TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                PickerRow(
                    title = stringResource(R.string.dns_off_mode),
                    subtitle = stringResource(R.string.dns_off_mode_sub),
                    chosen = choice == "off",
                    onClick = if (editable) ({
                        choice = "off"
                        input = ""
                    }) else null,
                )
                PickerRow(
                    title = stringResource(R.string.dns_auto_mode),
                    subtitle = stringResource(R.string.dns_auto_mode_sub),
                    chosen = choice == "auto",
                    onClick = if (editable) ({
                        choice = "auto"
                        input = ""
                    }) else null,
                )
                Text(
                    stringResource(R.string.dns_presets),
                    color = TextDim,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                )
                for ((name, host) in DNS_PRESETS) {
                    ListRow(
                        title = name,
                        subtitle = host,
                        titleColor = if (choice == host) Accent else Color.White,
                        onClick = if (editable) ({
                            choice = host
                            input = host
                        }) else null,
                        trailing = {
                            Text(
                                if (choice == host) "\u25CF" else "\u25CB",
                                color = if (choice == host) Accent else TextDim,
                                fontSize = 18.sp,
                            )
                        },
                    )
                }
                ListRow(
                    title = stringResource(R.string.lock_only),
                    subtitle = stringResource(R.string.dns_lock_only_sub),
                    titleColor = if (lockOnly) Accent else Color.White,
                    onClick = if (editable) ({
                        choice = "lock"
                        input = current
                    }) else null,
                    trailing = {
                        Text(
                            if (lockOnly) "\u25CF" else "\u25CB",
                            color = if (lockOnly) Accent else TextDim,
                            fontSize = 18.sp,
                        )
                    },
                )
                dnsWarning(mode, liveHost, policyLocked)?.let { note ->
                    Text(
                        note,
                        color = Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        SmallButton(
                            stringResource(R.string.dns_switch_off),
                            { onSetMode(Store.DNS_MODE_OFF) },
                            editable,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when (choice) {
                        "lock" -> onLockOnly()
                        "off" -> onSetMode(Store.DNS_MODE_OFF)
                        "auto" -> onSetMode(Store.DNS_MODE_AUTO)
                        else -> onSet(input.trim())
                    }
                },
                enabled = editable && (
                    choice == "lock" || choice == "off" || choice == "auto" ||
                        (input.isNotBlank() && input.trim().lowercase() != current)
                    ),
            ) { Text(stringResource(R.string.apply)) }
        },
        dismissButton = {
            TextButton(onClick = onOff) { Text(stringResource(R.string.dns_off)) }
        },
    )
}

@Composable
private fun UninstallPickerDialog(
    all: Boolean,
    apps: List<Pair<String, String>>,
    selected: Set<String>,
    onToggleAll: (Boolean) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.uninstall_row_title)) },
        text = {
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = all, onCheckedChange = onToggleAll)
                    Text(stringResource(R.string.uninstall_all_label), fontSize = 15.sp)
                }
                Text(
                    stringResource(R.string.uninstall_all_desc),
                    color = TextDim,
                    fontSize = 12.sp,
                )
                LazyColumn(modifier = Modifier.fillMaxWidth().height(320.dp).padding(top = 8.dp)) {
                    items(apps) { (pkg, name) ->
                        ListRow(
                            title = name,
                            subtitle = pkg,
                            titleColor = if (all) TextDim else Color.White,
                            onClick = if (all) null else ({ onToggle(pkg, !selected.contains(pkg)) }),
                            trailing = {
                                Checkbox(
                                    checked = all || selected.contains(pkg),
                                    onCheckedChange = { onToggle(pkg, it) },
                                    enabled = !all,
                                )
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
        },
    )
}

/** The master switch: everything Guard does, or nothing at all. */
@Composable
private fun MasterRow(enabled: Boolean, editable: Boolean, onToggle: (Boolean) -> Unit) {
    var showInfo by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.master_title),
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.width(8.dp))
                    InfoDot { showInfo = true }
                }
                Text(
                    stringResource(if (enabled) R.string.master_on else R.string.master_off),
                    color = if (enabled) Good else Danger,
                    fontSize = 13.sp,
                )
            }
            PillSwitch(checked = enabled, enabled = editable, onChange = onToggle)
        }
        FlatDivider()
    }
    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(stringResource(R.string.master_title)) },
            text = { Text(stringResource(R.string.master_hint), color = TextMain, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }
}
