package com.ahmed.guard.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.ahmed.guard.R
import com.ahmed.guard.Store
import com.ahmed.guard.Upstream

/**
 * DNS Shield, inside the app: the DNS address he types, the apps that pass through it with a
 * switch each, and the lock question at the very end. Nothing else on this screen.
 */
/**
 * The row for a key, or null. Never a bare first{} on SWITCHES: 1.9.14 removed a row and
 * left a lookup behind, and the screen died with NoSuchElementException when it opened.
 */
private fun rowFor(key: String): SwitchRow? = SWITCHES.firstOrNull { it.key == key }

@Composable
fun ShieldScreen(
    state: GuardState,
    editable: Boolean,
    onToggle: (String, Boolean) -> Unit,
    onSetUpstream: (String) -> Unit,
    onToggleSkip: (String) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var showDns by remember { mutableStateOf(false) }
    val running = state.filterRunning
    val apps = remember(state.installedApps) {
        state.installedApps.sortedWith(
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
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenHeader(stringResource(R.string.shield_screen_title), onBack)
        LazyColumn(Modifier.fillMaxWidth()) {
            item {
                // The layer row. Looked up safely: 1.9.14 renamed this row to SHIELD_ON
                // and left a bare first{} behind, which killed the app on this screen.
                rowFor(Store.SHIELD_ON)?.let { row ->
                    SwitchCard(
                        row = row,
                        state = state,
                        editable = editable,
                        onToggle = onToggle,
                    )
                }
            }
            // One line of feedback: is it running, and if not, what is in the way.
            item {
                val line = when {
                    running -> stringResource(R.string.shield_running_line)
                    state.vpnCurrent == null -> stringResource(R.string.vpn_filter_no_slot)
                    state.vpnCurrent != ctx.packageName ->
                        stringResource(R.string.vpn_filter_other_app, state.vpnHolderLabel())
                    else -> stringResource(R.string.vpn_filter_down)
                }
                Text(
                    line,
                    color = if (running) Good else Danger,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            // Private DNS off is a hole on its own: with the shield down, nothing on the
            // phone resolves through a filter. Said in one line, never changed silently.
            if (state.dnsMode == "off" && !running) {
                item {
                    Text(
                        stringResource(R.string.private_dns_off_warn),
                        color = Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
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
            Policy.upstreamNotice?.let { note ->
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
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text(
                        stringResource(R.string.shield_apps_row),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(R.string.shield_apps_note),
                        color = TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            items(apps, key = { it.first }) { app ->
                val pkg = app.first
                val through = pkg !in state.filterSkip
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(app.second, color = Color.White, fontSize = 16.sp)
                        Text(pkg, color = TextDim, fontSize = 11.sp)
                    }
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    PillSwitch(
                        checked = through,
                        enabled = editable,
                        onChange = { onToggleSkip(pkg) },
                    )
                }
                FlatDivider()
            }
            item {
                rowFor(Store.VPN_LOCK)?.let { row ->
                    SwitchCard(
                        row = row,
                        state = state,
                        editable = editable,
                        onToggle = onToggle,
                    )
                }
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
                nextDnsId(input)?.let { id ->
                    Text(
                        stringResource(R.string.shield_dns_nextdns, id),
                        color = TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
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

/** The NextDNS profile in a DoT name, so the DoH form can be shown next to it. */
private fun nextDnsId(text: String): String? {
    val t = text.trim().lowercase()
    if (!t.endsWith(".dns.nextdns.io")) return null
    val id = t.removeSuffix(".dns.nextdns.io")
    return id.takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() } }
}

private val DNS_CHOICES = listOf(
    "Cloudflare" to "1.1.1.1",
    "Google" to "8.8.8.8",
    "Quad9" to "9.9.9.9",
    "AdGuard" to "94.140.14.14",
)

/**
 * The Network section: two locks, and nothing else. Neither holds a value of its own; both
 * freeze what the phone already has, which he sets in the phone's own settings.
 */
@Composable
fun NetworkScreen(
    state: GuardState,
    editable: Boolean,
    onToggle: (String, Boolean) -> Unit,
    onLockDnsOnly: () -> Unit,
    onLockVpnOnly: () -> Unit,
    onSetLocks: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenHeader(stringResource(R.string.net_title), onBack)
        LazyColumn(Modifier.fillMaxWidth()) {
            item {
                val both = state.values[Store.DNS_LOCK] == true && state.values[Store.VPN_LOCK] == true
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.net_locks), color = Color.White, fontSize = 18.sp)
                        Text(
                            stringResource(if (both) R.string.net_locks_both else R.string.net_locks_some),
                            color = TextDim,
                            fontSize = 12.sp,
                        )
                    }
                    PillSwitch(checked = both, enabled = editable, onChange = onSetLocks)
                }
                FlatDivider()
            }
            item {
                // What is filtering this phone right now, read from the phone and not from
                // the switches, in the section where the two layers are chosen.
                val running = state.filterRunning
                val shieldOn = state.values[Store.SHIELD_ON] ?: true
                val rulesOn = state.values[Store.RULES_ACTIVE] == true
                val general = state.rules.count { it.scope == null }
                val perApp = state.rules.count { it.scope != null }
                val big = when {
                    running && rulesOn -> stringResource(R.string.band_rules)
                    running && shieldOn -> stringResource(R.string.band_shield)
                    else -> stringResource(R.string.band_nothing)
                }
                val small = when {
                    running && rulesOn -> stringResource(R.string.band_rules_line, general, perApp)
                    running && shieldOn -> stringResource(
                        R.string.band_shield_line,
                        if (state.upstream.isEmpty()) stringResource(R.string.shield_dns_auto)
                        else state.upstream,
                    )
                    else -> stringResource(R.string.band_nothing_line)
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Text(
                        big,
                        color = if (running) Good else Danger,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        small,
                        color = TextDim,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                FlatDivider()
            }
            item {
                SwitchCard(
                    row = SwitchRow(
                        Store.DNS_LOCK,
                        R.string.net_lock_dns,
                        R.string.net_lock_dns_desc,
                        defaultOn = false,
                    ),
                    state = state,
                    editable = editable,
                    onToggle = { key, value ->
                        // Freeze the DNS as it is; no host is written from here.
                        if (value) onLockDnsOnly()
                        onToggle(key, value)
                    },
                )
            }
            item {
                SwitchCard(
                    row = SwitchRow(
                        Store.VPN_LOCK,
                        R.string.net_lock_vpn,
                        R.string.net_lock_vpn_desc,
                        defaultOn = false,
                    ),
                    state = state,
                    editable = editable,
                    onToggle = { key, value ->
                        // Freeze whichever app is in the slot; no app is named from here.
                        if (value) onLockVpnOnly()
                        onToggle(key, value)
                    },
                )
            }
            item { Spacer(Modifier.heightIn(min = 28.dp)) }
        }
    }
}

/**
 * The device owner side, kept for the things that have no phone setting of their own: the
 * always-on app, Lockdown, the full tunnel, and Private DNS.
 */
@Composable
fun AdvancedScreen(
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
    // With the VPN locked, the slot is not his to change from here.
    val locked = state.values[Store.VPN_LOCK] == true
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenHeader(stringResource(R.string.advanced_title), onBack)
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
                rowFor(Store.VPN_LOCKDOWN)?.let { row ->
                  SwitchCard(
                    row = row,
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
                rowFor(Store.FULL_TUNNEL)?.let { row ->
                    SwitchCard(
                        row = row,
                        state = state,
                        editable = editable,
                        onToggle = onToggle,
                    )
                }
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
                    stringResource(R.string.advanced_footnote),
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
