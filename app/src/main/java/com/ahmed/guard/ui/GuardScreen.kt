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
import com.ahmed.guard.Attribution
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

class SwitchRow(val key: String, val titleRes: Int, val descRes: Int?)

val NETWORK_KEYS = listOf(Store.VPN_LOCK, Store.DNS_LOCK)
val INSTALL_KEYS = listOf(
    Store.BLOCK_SIDELOAD,
    Store.BLOCK_STORE,
    Store.AUTO_REMOVE_NEW,
    Store.BLOCK_ALL_UNINSTALL,
    Store.BLOCK_APPS_CONTROL,
)

val SWITCHES = listOf(
    SwitchRow(Store.VPN_LOCK, R.string.sw_vpn_lock, R.string.sw_vpn_lock_desc),
    SwitchRow(Store.DNS_LOCK, R.string.sw_dns_lock, R.string.sw_dns_lock_desc),
    SwitchRow(Store.BLOCK_SIDELOAD, R.string.sw_block_sideload, R.string.sw_block_sideload_desc),
    SwitchRow(Store.BLOCK_STORE, R.string.sw_block_store, R.string.sw_block_store_desc),
    SwitchRow(Store.AUTO_REMOVE_NEW, R.string.sw_auto_remove, R.string.sw_auto_remove_desc),
    SwitchRow(Store.BLOCK_ALL_UNINSTALL, R.string.sw_block_uninstall_all, R.string.sw_block_uninstall_all_desc),
    SwitchRow(Store.BLOCK_USERS, R.string.sw_block_users, R.string.sw_block_users_desc),
    SwitchRow(Store.BLOCK_SAFE_MODE, R.string.sw_block_safe_mode, null),
    SwitchRow(Store.BLOCK_FACTORY_RESET, R.string.sw_block_factory_reset, null),
    SwitchRow(Store.BLOCK_DEV_OPTIONS, R.string.sw_block_dev_options, R.string.sw_block_dev_options_desc),
    SwitchRow(Store.BLOCK_CLOCK, R.string.sw_block_clock, R.string.sw_block_clock_desc),
    SwitchRow(Store.BLOCK_TETHERING, R.string.sw_block_tethering, null),
    SwitchRow(Store.BLOCK_APPS_CONTROL, R.string.sw_block_apps_control, R.string.sw_block_apps_control_desc),
)

data class GuardState(
    val owner: Boolean = false,
    val component: String = "",
    val values: Map<String, Boolean> = emptyMap(),
    val enforced: Map<String, Boolean> = emptyMap(),
    val domains: List<String> = emptyList(),
    val protectedApps: Set<String> = emptySet(),
    val lockUntil: Long = 0L,
    val transferReadyAt: Long = 0L,
    val vpn: String = "",
    val dns: String = "",
    val filterRunning: Boolean = false,
    val error: String? = null,
    val pinSet: Boolean = false,
    val transferTargets: List<Pair<String, String>> = emptyList(),
    val vpnPackage: String = "",
    val vpnApps: List<Pair<String, String>> = emptyList(),
    val dnsHost: String = "",
    val blockedApps: Set<String> = emptySet(),
    val hideBlocked: Boolean = false,
    val autoBlocked: List<Pair<String, Long>> = emptyList(),
    val storeSummary: String = "",
    val uninstallSummary: String = "",
    val installedApps: List<Pair<String, String>> = emptyList(),
    val rules: List<Rule> = emptyList(),
    val attribution: String = "",
    val attributionOk: Boolean = false,
) {
    val timeLocked: Boolean get() = lockUntil > System.currentTimeMillis()
}

private fun label(ctx: Context, pkg: String): String = try {
    val pm = ctx.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
} catch (e: Exception) {
    pkg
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
    val current = Store.vpnPackage(ctx)
    if (found.none { it.first == current }) found.add(current to current)
    return found
}

fun loadState(ctx: Context): GuardState {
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

    val apps = ArrayList<Pair<String, String>>()
    try {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val list = pm.queryIntentActivities(main, 0)
        for (ri in list) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == ctx.packageName) continue
            if (apps.none { it.first == pkg }) apps.add(pkg to label(ctx, pkg))
        }
        apps.sortBy { it.second.lowercase() }
    } catch (e: Exception) {
        // no apps
    }

    return GuardState(
        owner = Policy.isDeviceOwner(ctx),
        component = Policy.adminComponent(ctx),
        values = SWITCHES.associate { it.key to Store.bool(ctx, it.key) },
        enforced = SWITCHES.associate { it.key to Policy.enforced(ctx, it.key) },
        domains = Store.domains(ctx).sorted(),
        protectedApps = Store.protectedApps(ctx),
        lockUntil = Store.lockUntil(ctx),
        transferReadyAt = Store.transferReadyAt(ctx),
        vpn = Policy.vpnSummary(ctx),
        dns = Policy.dnsSummary(ctx),
        filterRunning = DnsVpnService.running,
        error = Policy.lastError,
        pinSet = Pin.isSet(ctx),
        transferTargets = targets,
        installedApps = apps,
        vpnPackage = Store.vpnPackage(ctx),
        vpnApps = vpnApps(ctx),
        dnsHost = Store.dnsHost(ctx),
        blockedApps = Store.blockedApps(ctx),
        hideBlocked = Store.bool(ctx, Store.HIDE_BLOCKED, false),
        autoBlocked = Store.autoBlocked(ctx),
        storeSummary = Policy.storeSummary(ctx),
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
    onSetPin: (String) -> Unit,
    onLockFor: (Long) -> Unit,
    onCopyComponent: () -> Unit,
    onRequestTransfer: () -> Unit,
    onTransferTo: (String) -> Unit,
    onRelease: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenLog: () -> Unit,
    crash: String? = null,
    onCopyCrash: () -> Unit = {},
    onDismissCrash: () -> Unit = {},
    onSetVpnPackage: (String) -> Unit = {},
    onSetDnsHost: (String) -> Unit = {},
    onToggleBlocked: (String, Boolean) -> Unit = { _, _ -> },
    onToggleHideBlocked: (Boolean) -> Unit = {},
    onClearAutoBlocked: () -> Unit = {},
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
            Content(
                state = state,
                onToggle = onToggle,
                onAddDomain = onAddDomain,
                onRemoveDomain = onRemoveDomain,
                onToggleProtected = onToggleProtected,
                onSetPin = onSetPin,
                onLockFor = onLockFor,
                onCopyComponent = onCopyComponent,
                onRequestTransfer = onRequestTransfer,
                onTransferTo = onTransferTo,
                onRelease = onRelease,
                onOpenRules = onOpenRules,
                onOpenLog = onOpenLog,
                onSetVpnPackage = onSetVpnPackage,
                onSetDnsHost = onSetDnsHost,
                onToggleBlocked = onToggleBlocked,
                onToggleHideBlocked = onToggleHideBlocked,
                onClearAutoBlocked = onClearAutoBlocked,
            )
        }
    }
}

@Composable
private fun Content(
    state: GuardState,
    onToggle: (String, Boolean) -> Unit,
    onAddDomain: (String) -> Boolean,
    onRemoveDomain: (String) -> Unit,
    onToggleProtected: (String, Boolean) -> Unit,
    onSetPin: (String) -> Unit,
    onLockFor: (Long) -> Unit,
    onCopyComponent: () -> Unit,
    onRequestTransfer: () -> Unit,
    onTransferTo: (String) -> Unit,
    onRelease: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenLog: () -> Unit,
    onSetVpnPackage: (String) -> Unit,
    onSetDnsHost: (String) -> Unit,
    onToggleBlocked: (String, Boolean) -> Unit,
    onToggleHideBlocked: (Boolean) -> Unit,
    onClearAutoBlocked: () -> Unit,
) {
    val ctx = LocalContext.current
    val editable = !state.timeLocked && state.owner
    var showPin by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }
    var showTransfer by remember { mutableStateOf(false) }
    var showBlocked by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HeroHeader(state, Modifier.padding(top = 20.dp))
        }

        if (!state.owner) {
            item {
                SectionCard {
                    Text(
                        stringResource(R.string.not_owner_hint),
                        color = TextDim,
                        fontSize = 13.sp,
                    )
                    Text(
                        state.component,
                        color = Accent,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                    )
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        SmallButton(stringResource(R.string.copy), onCopyComponent)
                    }
                }
            }
        }

        if (state.timeLocked) {
            item {
                SectionCard {
                    Text(
                        stringResource(R.string.lock_state_locked, fmt(state.lockUntil)),
                        color = Danger,
                        fontFamily = Mono,
                        fontSize = 14.sp,
                    )
                    Text(stringResource(R.string.lock_hint), color = TextDim, fontSize = 12.sp)
                }
            }
        }

        item { SectionLabel(stringResource(R.string.section_network)) }
        items(SWITCHES.filter { it.key in NETWORK_KEYS }) { row ->
            SwitchCard(row, state, editable, onToggle)
        }
        item { VpnAppCard(state, editable, onSetVpnPackage) }
        item { PrivateDnsCard(state, editable, onSetDnsHost, onToggle) }

        item { SectionLabel(stringResource(R.string.section_installs)) }
        items(SWITCHES.filter { it.key in INSTALL_KEYS }) { row ->
            SwitchCard(row, state, editable, onToggle)
        }
        item {
            BlockedAppsCard(
                state = state,
                editable = editable,
                onToggleHide = onToggleHideBlocked,
                onClearAuto = onClearAutoBlocked,
                onManage = { showBlocked = true },
            )
        }
        item {
            SectionCard {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(stringResource(R.string.section_protected), color = TextMain, fontSize = 15.sp)
                        Text(
                            stringResource(R.string.protected_summary, state.protectedApps.size),
                            color = TextDim,
                            fontSize = 12.sp,
                        )
                    }
                    SmallButton(stringResource(R.string.manage), { showApps = true }, editable)
                }
            }
        }

        item { SectionLabel(stringResource(R.string.section_device)) }
        items(SWITCHES.filter { it.key !in NETWORK_KEYS && it.key !in INSTALL_KEYS }) { row ->
            SwitchCard(row, state, editable, onToggle)
        }

        item { SectionLabel(stringResource(R.string.section_dns)) }
        item { DomainsCard(state, editable, onAddDomain, onRemoveDomain) }

        item { SectionLabel(stringResource(R.string.section_rules)) }
        item {
            SectionCard {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.rules_title), color = TextMain, fontSize = 15.sp)
                        Text(
                            stringResource(R.string.rules_count, state.rules.size),
                            color = TextDim,
                            fontSize = 12.sp,
                        )
                    }
                    SmallButton(stringResource(R.string.open), onOpenRules)
                }
                HorizontalDivider(color = Line)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.log_title), color = TextMain, fontSize = 15.sp)
                        Text(
                            stringResource(R.string.blocked_count_label, com.ahmed.guard.RequestLog.blockedTotal.get()),
                            color = TextDim,
                            fontSize = 12.sp,
                        )
                    }
                    SmallButton(stringResource(R.string.open), onOpenLog)
                }
            }
        }

        item { SectionLabel(stringResource(R.string.section_lock)) }
        item {
            LockCard(
                state = state,
                editable = editable,
                onSetPin = { showPin = true },
                onLockFor = onLockFor,
            )
        }

        item { SectionLabel(stringResource(R.string.section_transfer)) }
        item {
            TransferCard(
                state = state,
                editable = editable,
                onCopy = onCopyComponent,
                onRequest = onRequestTransfer,
                onOpen = { showTransfer = true },
                onRelease = onRelease,
            )
        }

        item { SectionLabel(stringResource(R.string.section_status)) }
        item {
            SectionCard {
                KeyValueRow(stringResource(R.string.status_vpn), state.vpn)
                KeyValueRow(stringResource(R.string.status_dns), state.dns)
                KeyValueRow(stringResource(R.string.status_stores), state.storeSummary)
                KeyValueRow(stringResource(R.string.status_uninstall), state.uninstallSummary)
                KeyValueRow(
                    stringResource(R.string.status_new_apps),
                    stringResource(R.string.auto_blocked_count, state.autoBlocked.size),
                    if (state.autoBlocked.isEmpty()) TextDim else Danger,
                )
                KeyValueRow(
                    stringResource(R.string.status_filter),
                    stringResource(if (state.filterRunning) R.string.filter_running else R.string.filter_stopped),
                    if (state.filterRunning) Good else TextDim,
                )
                state.error?.let {
                    HorizontalDivider(color = Line)
                    KeyValueRow(stringResource(R.string.last_error), it, Danger)
                }
            }
        }

        item { Text("", fontSize = 1.sp, modifier = Modifier.padding(bottom = 24.dp)) }
    }

    if (showPin) {
        PinDialog(
            hasPin = state.pinSet,
            onDismiss = { showPin = false },
            onSave = {
                onSetPin(it)
                showPin = false
            },
        )
    }

    if (showBlocked) {
        AppPickerDialog(
            apps = state.installedApps,
            selected = state.blockedApps,
            onToggle = onToggleBlocked,
            onDismiss = { showBlocked = false },
        )
    }
    if (showApps) {
        AppPickerDialog(
            apps = state.installedApps,
            selected = state.protectedApps,
            onToggle = onToggleProtected,
            onDismiss = { showApps = false },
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
private fun SwitchCard(
    row: SwitchRow,
    state: GuardState,
    editable: Boolean,
    onToggle: (String, Boolean) -> Unit,
) {
    val value = state.values[row.key] == true
    val enforced = state.enforced[row.key] == true
    val desc = row.descRes
    var showInfo by remember { mutableStateOf(false) }
    SectionCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(row.titleRes), color = TextMain, fontSize = 15.sp)
                    if (desc != null) {
                        Spacer(Modifier.width(6.dp))
                        InfoDot { showInfo = true }
                    }
                }
                Text(
                    stringResource(
                        when {
                            !state.owner -> R.string.not_owner
                            enforced -> R.string.enforced
                            else -> R.string.not_enforced
                        }
                    ),
                    color = androidx.compose.animation.animateColorAsState(
                        targetValue = if (enforced) Good else TextDim,
                        label = "switchState",
                    ).value,
                    fontFamily = Mono,
                    fontSize = 11.sp,
                )
            }
            Switch(
                checked = value,
                onCheckedChange = { onToggle(row.key, it) },
                enabled = editable,
            )
        }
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
private fun InfoDot(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(CircleShape)
            .border(1.dp, Line, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("i", color = TextDim, fontSize = 11.sp)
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
    onSetPin: () -> Unit,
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
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SmallButton(stringResource(if (state.pinSet) R.string.pin_change else R.string.pin_set), onSetPin, true)
        }
        if (state.pinSet) Text(stringResource(R.string.pin_desc), color = TextDim, fontSize = 12.sp)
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
}

@Composable
private fun TransferCard(
    state: GuardState,
    editable: Boolean,
    onCopy: () -> Unit,
    onRequest: () -> Unit,
    onOpen: () -> Unit,
    onRelease: () -> Unit,
) {
    val now = System.currentTimeMillis()
    val ready = state.transferReadyAt > 0L && now >= state.transferReadyAt
    SectionCard {
        Text(stringResource(R.string.transfer_code_label), color = TextDim, fontSize = 12.sp)
        Text(state.component, color = Accent, fontFamily = Mono, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SmallButton(stringResource(R.string.copy), onCopy, true)
        }
        HorizontalDivider(color = Line)
        Text(stringResource(R.string.release_hint), color = TextDim, fontSize = 12.sp)
        if (state.transferReadyAt > 0L && !ready) {
            Text(
                stringResource(R.string.transfer_wait, fmt(state.transferReadyAt)),
                color = Danger,
                fontFamily = Mono,
                fontSize = 12.sp,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!ready) {
                SmallButton(stringResource(R.string.transfer_request), onRequest, editable && state.transferReadyAt == 0L)
            } else {
                SmallButton(stringResource(R.string.transfer_now), onOpen, true)
                SmallButton(stringResource(R.string.release), onRelease, true)
            }
        }
    }
}

@Composable
private fun PinDialog(hasPin: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (hasPin) R.string.pin_change else R.string.pin_set)) },
        text = {
            Column {
                PinField(pin, { pin = it }, stringResource(R.string.enter_pin))
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(pin) }, enabled = pin.length >= 4) {
                Text(stringResource(R.string.pin_save))
            }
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
                LazyColumn(modifier = Modifier.fillMaxWidth().height(360.dp).padding(top = 8.dp)) {
                    items(apps) { (pkg, name) ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = selected.contains(pkg),
                                onCheckedChange = { onToggle(pkg, it) },
                            )
                            Text(name, fontSize = 14.sp)
                        }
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

/** Brand names of the DoT resolvers offered as presets. */
val DNS_PRESETS = listOf(
    "NextDNS Protected" to "5f89c5.dns.nextdns.io",
    "NextDNS newtest" to "ba6bf7.dns.nextdns.io",
    "CleanBrowsing Family" to "family-filter-dns.cleanbrowsing.org",
    "Cloudflare Family" to "family.cloudflare-dns.com",
)

@Composable
private fun VpnAppCard(
    state: GuardState,
    editable: Boolean,
    onSetVpnPackage: (String) -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }
    var vpnInfo by remember { mutableStateOf(false) }
    val current = state.vpnApps.firstOrNull { it.first == state.vpnPackage }?.second ?: state.vpnPackage
    SectionCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.padding(end = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.vpn_app_title), color = TextMain, fontSize = 15.sp)
                    Spacer(Modifier.width(6.dp))
                    InfoDot { vpnInfo = true }
                }
                Text(current, color = Accent, fontSize = 12.sp, fontFamily = Mono)
            }
            SmallButton(stringResource(R.string.change), { showPicker = true }, editable)
        }
        if (state.vpnPackage != "com.ahmed.guard") {
            Text(stringResource(R.string.vpn_app_other), color = Danger, fontSize = 12.sp)
        }
    }
    if (vpnInfo) {
        AlertDialog(
            onDismissRequest = { vpnInfo = false },
            title = { Text(stringResource(R.string.vpn_app_title)) },
            text = { Text(stringResource(R.string.vpn_app_hint), color = TextMain, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = { vpnInfo = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }
    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text(stringResource(R.string.vpn_app_title)) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    for ((pkg, name) in state.vpnApps) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetVpnPackage(pkg)
                                    showPicker = false
                                }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                name,
                                color = if (pkg == state.vpnPackage) Accent else TextMain,
                                fontSize = 14.sp,
                            )
                            if (pkg == state.vpnPackage) {
                                Text(stringResource(R.string.current), color = TextDim, fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }
}

@Composable
private fun PrivateDnsCard(
    state: GuardState,
    editable: Boolean,
    onSetDnsHost: (String) -> Unit,
    onToggle: (String, Boolean) -> Unit,
) {
    var input by remember(state.dnsHost) { mutableStateOf(state.dnsHost) }
    SectionCard {
        Text(stringResource(R.string.dns_title), color = TextMain, fontSize = 15.sp)
        Text(state.dns, color = Accent, fontFamily = Mono, fontSize = 12.sp)
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            singleLine = true,
            enabled = editable,
            label = { Text(stringResource(R.string.dns_host_label)) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SmallButton(stringResource(R.string.apply), { onSetDnsHost(input) }, editable)
            SmallButton(stringResource(R.string.dns_off), { onToggle(Store.DNS_LOCK, false) }, editable)
        }
        Text(
            stringResource(R.string.dns_presets),
            color = TextDim,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 10.dp),
        )
        for ((name, host) in DNS_PRESETS) {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, color = TextDim, fontSize = 12.sp)
                SmallButton(host, { onSetDnsHost(host) }, editable)
            }
        }
        if (state.values[Store.DNS_LOCK] == true) {
            Text(
                stringResource(R.string.dns_lock_banner),
                color = Danger,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        state.error?.let {
            Text(it, color = Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun BlockedAppsCard(
    state: GuardState,
    editable: Boolean,
    onToggleHide: (Boolean) -> Unit,
    onClearAuto: () -> Unit,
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
            for ((pkg, at) in state.autoBlocked.take(6)) {
                Text("$pkg  ${fmt(at)}", color = TextDim, fontFamily = Mono, fontSize = 11.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                SmallButton(stringResource(R.string.clear), onClearAuto, editable)
            }
        }
    }
}

/** The one thing he should see first: protected or not, and why. */
@Composable
private fun HeroHeader(state: GuardState, modifier: Modifier = Modifier) {
    val running = state.filterRunning
    val color = if (running) Good else Danger
    val title = if (running) "Protected" else "Not protected"
    val subline = when {
        running && state.rules.isNotEmpty() -> "Filter running, ${state.rules.size} rules"
        running -> "Filter running"
        !state.owner -> "Device owner is needed to apply the switches"
        else -> "Filter is off"
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = Surface1,
        border = androidx.compose.foundation.BorderStroke(1.dp, Line),
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShieldMark(color, 44.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    title,
                    color = color,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.4).sp,
                )
                Text(subline, color = TextDim, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun ShieldMark(color: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.05f)
            lineTo(w * 0.93f, h * 0.21f)
            lineTo(w * 0.93f, h * 0.50f)
            quadraticBezierTo(w * 0.93f, h * 0.82f, w * 0.50f, h * 0.96f)
            quadraticBezierTo(w * 0.07f, h * 0.82f, w * 0.07f, h * 0.50f)
            lineTo(w * 0.07f, h * 0.21f)
            close()
        }
        drawPath(path, color = color, style = Stroke(width = w * 0.075f))
        drawPath(
            Path().apply {
                moveTo(w * 0.32f, h * 0.50f)
                lineTo(w * 0.45f, h * 0.64f)
                lineTo(w * 0.70f, h * 0.36f)
            },
            color = color,
            style = Stroke(width = w * 0.075f),
        )
    }
}
