package com.ahmed.guard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmed.guard.Policy
import com.ahmed.guard.Store
import com.ahmed.guard.Upstream
import com.ahmed.guard.R

/**
 * The shield: one small tool that does what DNS Shield did. The DNS he wants, the apps
 * that go through it, it runs as the VPN, and it can be locked so nobody changes it.
 *
 * Everything else about the network (always-on, Lockdown, Private DNS) lives on its own
 * screen, because those are device owner rules, not part of the shield.
 */
@Composable
fun ShieldScreen(
    state: GuardState,
    editable: Boolean,
    onToggle: (String, Boolean) -> Unit,
    onSetUpstream: (String) -> Unit,
    onToggleSkip: (String) -> Unit,
    onOpenNetworkRules: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var showDns by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }
    val running = state.filterRunning
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenHeader(stringResource(R.string.shield_title), onBack)
        LazyColumn(Modifier.fillMaxWidth()) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(
                        stringResource(if (running) R.string.shield_state_on else R.string.shield_state_off),
                        color = if (running) Good else Danger,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    val line = when {
                        running -> stringResource(
                            R.string.shield_state_on_line,
                            if (state.upstream.isEmpty()) stringResource(R.string.shield_dns_auto)
                            else state.upstream,
                        )
                        state.vpnCurrent == null -> stringResource(R.string.vpn_filter_no_slot)
                        state.vpnCurrent != ctx.packageName ->
                            stringResource(R.string.vpn_filter_other_app, state.vpnHolderLabel())
                        else -> stringResource(R.string.vpn_filter_down)
                    }
                    Text(
                        line,
                        color = if (running) TextDim else Danger,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            item {
                SwitchCard(
                    row = SWITCHES.first { it.key == Store.DNS_FILTER },
                    state = state,
                    editable = editable,
                    onToggle = onToggle,
                )
            }
            item {
                ActionRow(
                    label = stringResource(R.string.shield_dns_row),
                    sub = if (state.upstream.isEmpty()) stringResource(R.string.shield_dns_auto)
                    else state.upstream,
                    info = stringResource(R.string.shield_dns_hint),
                    action = stringResource(R.string.change),
                    enabled = editable,
                    onClick = { showDns = true },
                )
            }
            item {
                ActionRow(
                    label = stringResource(R.string.shield_apps_row),
                    sub = if (state.filterSkip.isEmpty()) stringResource(R.string.shield_apps_all)
                    else stringResource(R.string.shield_apps_some, state.filterSkip.size),
                    info = stringResource(R.string.shield_apps_hint),
                    action = stringResource(R.string.change),
                    enabled = editable,
                    onClick = { showApps = true },
                )
            }
            item {
                SwitchCard(
                    row = SWITCHES.first { it.key == Store.VPN_LOCK },
                    state = state,
                    editable = editable,
                    onToggle = onToggle,
                )
            }
            Policy.upstreamNotice?.let { note ->
                item {
                    Text(
                        note,
                        color = Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
            }
            item {
                Text(
                    stringResource(R.string.shield_footnote),
                    color = TextDim,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            item {
                ActionRow(
                    label = stringResource(R.string.net_rules_title),
                    sub = netRulesSummary(state),
                    action = stringResource(R.string.open),
                    enabled = true,
                    onClick = onOpenNetworkRules,
                )
            }
            item { Spacer(Modifier.heightIn(min = 28.dp)) }
        }
    }

    if (showDns) {
        DnsServerDialog(
            current = state.upstream,
            onSave = {
                onSetUpstream(it)
                showDns = false
            },
            onDismiss = { showDns = false },
        )
    }
    if (showApps) {
        ShieldAppsDialog(
            apps = state.installedApps,
            skipped = state.filterSkip,
            onToggle = onToggleSkip,
            onDismiss = { showApps = false },
        )
    }
}

/** What the device owner rules say the VPN slot holds, in one short line. */
fun netRulesSummary(state: GuardState): String = when {
    state.vpnChoice == "" -> "No app is chosen for the always-on VPN"
    state.vpnChoice == "lock" -> "The slot is frozen as it is"
    else -> state.vpnApps.firstOrNull { it.first == state.vpnChoice }?.second ?: state.vpnChoice
}

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        SmallButton(stringResource(R.string.back), onBack)
    }
}

/** The DNS the shield sends allowed lookups to. Empty means the network's own. */
@Composable
private fun DnsServerDialog(
    current: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember(current) { mutableStateOf(current) }
    var error by remember { mutableStateOf<String?>(null) }
    // Read here: the button's lambda is not a composable scope.
    val bad = stringResource(R.string.shield_dns_bad)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shield_dns_title)) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
            ) {
                Text(
                    stringResource(R.string.shield_dns_explain),
                    color = TextDim,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        error = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.shield_dns_field)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(
                        error ?: "",
                        color = Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                for ((name, address) in DNS_CHOICES) {
                    ListRow(
                        title = name,
                        subtitle = address,
                        titleColor = if (input == address) Accent else Color.White,
                        onClick = {
                            input = address
                            error = null
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val text = input.trim()
                if (text.isNotEmpty() && !Upstream.valid(text)) {
                    error = bad
                } else {
                    onSave(text)
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = {
                onSave("")
            }) { Text(stringResource(R.string.shield_dns_auto_action)) }
        },
    )
}

private val DNS_CHOICES = listOf(
    "Cloudflare" to "1.1.1.1",
    "Google" to "8.8.8.8",
    "Quad9" to "9.9.9.9",
    "AdGuard" to "94.140.14.14",
)

/**
 * One list, both directions: every app is here, and each row says plainly whether it goes
 * through the shield or straight to the network. Android allows one list, so the stored
 * shape is the shorter one (who skips), and the row wording carries the meaning.
 */
@Composable
private fun ShieldAppsDialog(
    apps: List<Pair<String, String>>,
    skipped: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shield_apps_title)) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                Text(
                    stringResource(R.string.shield_apps_explain),
                    color = TextDim,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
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
                        val direct = pkg in skipped
                        ListRow(
                            title = name,
                            subtitle = pkg,
                            onClick = { onToggle(pkg) },
                            trailing = {
                                Text(
                                    stringResource(
                                        if (direct) R.string.shield_apps_direct
                                        else R.string.shield_apps_through
                                    ),
                                    color = if (direct) TextDim else Accent,
                                    fontSize = 12.sp,
                                )
                            },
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

/**
 * The device owner network rules, on their own screen: which app holds the always-on VPN,
 * Lockdown, the full tunnel, and Private DNS. Nothing here is part of the shield.
 */
@Composable
fun NetworkRulesScreen(
    state: GuardState,
    editable: Boolean,
    onToggle: (String, Boolean) -> Unit,
    onSetVpnPackage: (String) -> String?,
    onVpnLockOnly: () -> Unit,
    onVpnOff: () -> Unit,
    onSetDnsHost: (String) -> Unit,
    onSetDnsMode: (String) -> Unit,
    onDnsLockOnly: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var showVpn by remember { mutableStateOf(false) }
    var showDns by remember { mutableStateOf(false) }
    var vpnError by remember { mutableStateOf<String?>(null) }
    var lockdownError by remember { mutableStateOf(false) }
    // With the shield locked, the slot is not his to change from here.
    val locked = state.values[Store.VPN_LOCK] == true
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenHeader(stringResource(R.string.net_rules_title), onBack)
        LazyColumn(Modifier.fillMaxWidth()) {
            item {
                ActionRow(
                    label = stringResource(R.string.vpn_app_title),
                    sub = vpnChoiceLabel(state),
                    info = stringResource(R.string.vpn_app_hint),
                    action = stringResource(R.string.change),
                    enabled = editable && !locked,
                    onClick = {
                        vpnError = null
                        showVpn = true
                    },
                )
            }
            if (locked) {
                item {
                    Text(
                        stringResource(R.string.net_rules_locked),
                        color = TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
            }
            item {
                SwitchCard(
                    row = SWITCHES.first { it.key == Store.VPN_LOCKDOWN },
                    state = state,
                    editable = editable,
                    onToggle = { key, value ->
                        if (value && state.vpnPackage.isBlank()) {
                            lockdownError = true
                        } else {
                            lockdownError = false
                            onToggle(key, value)
                        }
                    },
                )
            }
            if (lockdownError) {
                item {
                    Text(
                        stringResource(R.string.lockdown_needs_app),
                        color = Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
            }
            item {
                SwitchCard(
                    row = SWITCHES.first { it.key == Store.FULL_TUNNEL },
                    state = state,
                    editable = editable,
                    onToggle = onToggle,
                )
            }
            if (state.values[Store.FULL_TUNNEL] == true) {
                item {
                    Text(
                        stringResource(R.string.full_tunnel_note),
                        color = Good,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
            }
            item {
                val line = when {
                    state.filterRunning -> stringResource(R.string.vpn_filter_running)
                    state.vpnCurrent == null -> stringResource(R.string.vpn_filter_no_slot)
                    state.vpnCurrent != ctx.packageName ->
                        stringResource(R.string.vpn_filter_other_app, state.vpnHolderLabel())
                    else -> stringResource(R.string.vpn_filter_down)
                }
                Text(
                    line,
                    color = if (state.filterRunning) Good else Danger,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
            state.tunnelNotice?.let { note ->
                item {
                    Text(
                        note,
                        color = Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
            }
            item {
                ActionRow(
                    label = stringResource(R.string.dns_title),
                    sub = dnsChoiceLabel(state),
                    info = stringResource(R.string.dns_hint),
                    action = stringResource(R.string.change),
                    enabled = editable,
                    onClick = { showDns = true },
                )
            }
            state.dnsNotice?.let { note ->
                item {
                    Text(
                        note,
                        color = Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
            }
            item {
                Text(
                    stringResource(R.string.net_rules_footnote),
                    color = TextDim,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            item { Spacer(Modifier.heightIn(min = 28.dp)) }
        }
    }

    if (showVpn) {
        VpnPickerDialog(
            apps = state.vpnApps,
            choice = state.vpnChoice,
            error = vpnError,
            onPick = { pkg ->
                val problem = onSetVpnPackage(pkg)
                vpnError = problem
                if (problem == null) showVpn = false
            },
            onLockOnly = {
                vpnError = null
                onVpnLockOnly()
                showVpn = false
            },
            onOff = {
                vpnError = null
                onVpnOff()
                showVpn = false
            },
            onDismiss = {
                showVpn = false
                vpnError = null
            },
        )
    }
    if (showDns) {
        DnsDialog(
            current = if (state.dnsModeChoice == Store.DNS_MODE_OFF ||
                state.dnsModeChoice == Store.DNS_MODE_AUTO
            ) {
                ""
            } else {
                state.dnsLiveHost.ifBlank { state.dnsHost }
            },
            mode = state.dnsMode,
            liveHost = state.dnsLiveHost,
            policyLocked = state.dnsLocked,
            policyLockOurs = state.dnsLockOnly,
            appliedLockOnly = state.dnsLockOnly,
            appliedMode = state.dnsModeChoice,
            editable = editable,
            onSet = {
                onSetDnsHost(it)
                showDns = false
            },
            onSetMode = {
                onSetDnsMode(it)
                showDns = false
            },
            onLockOnly = {
                onDnsLockOnly()
                showDns = false
            },
            onOff = {
                onToggle(Store.DNS_LOCK, false)
                showDns = false
            },
            onDismiss = { showDns = false },
        )
    }
}
