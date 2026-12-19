package com.ahmed.guard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmed.guard.Action
import com.ahmed.guard.R
import com.ahmed.guard.Rule

/**
 * The rules hub. In global mode it is the "all apps" list. In per-app mode it is
 * a list of apps: tapping one opens that app's own screen, where its entries
 * live. Nothing is added from this screen in per-app mode.
 */
@Composable
fun RulesScreen(
    global: Boolean,
    allRules: List<Rule>,
    apps: List<Pair<String, String>>,
    editable: Boolean,
    dnsMode: String,
    dnsLiveHost: String,
    dnsLocked: Boolean,
    dnsLockOnly: Boolean,
    onLockDns: () -> Unit,
    attribution: String,
    attributionOk: Boolean,
    importResult: String?,
    onBack: () -> Unit,
    onOpenApp: (String) -> Unit,
    onAdd: (Action, String?, String) -> Boolean,
    onDelete: (Rule) -> Unit,
    onImport: (Action) -> Unit,
    onSwitchDnsOff: () -> Unit,
    rulesActive: Boolean = true,
    /** Whether the VPN is actually up. A rule list with no VPN enforces nothing. */
    filterLive: Boolean = true,
    onToggleRulesActive: (Boolean) -> Unit = {},
    excluded: Set<String> = emptySet(),
    onToggleExcluded: (String) -> Unit = {},
) {
    var showAdd by remember { mutableStateOf(false) }
    var pickingExcluded by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var importAsk by remember { mutableStateOf(false) }

    val perApp = allRules.filter { it.scope != null }.groupBy { it.scope!! }
    val rules = allRules.filter { it.scope == null }

    Surface(color = Bg, modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(if (global) R.string.rules_global_title else R.string.rules_app_title),
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.width(8.dp))
                        InfoDot { showInfo = true }
                    }
                    SmallButton(stringResource(R.string.back), onBack)
                }
                FlatDivider()
            }

            if (global) {
                // The rule layer's own switch, at the top of its section.
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.rules_active),
                                color = Color.White,
                                fontSize = 18.sp,
                            )
                            Text(
                                stringResource(
                                    when {
                                        !rulesActive -> R.string.rules_active_off
                                        filterLive -> R.string.rules_active_on
                                        else -> R.string.rules_active_not_running
                                    }
                                ),
                                color = if (rulesActive && filterLive) Good else Danger,
                                fontSize = 12.sp,
                            )
                        }
                        PillSwitch(checked = rulesActive, enabled = editable, onChange = onToggleRulesActive)
                    }
                    FlatDivider()
                }
                // The one thing he will ask about, said once and in his order.
                item {
                    Text(
                        stringResource(R.string.rules_precedence),
                        color = TextDim,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }

            if (allRules.isNotEmpty() && !dnsLocked) {
                // The rules exist and Private DNS can still be changed, so they can be
                // bypassed from Settings. One line and one button, nothing more.
                item { Banner(stringResource(R.string.dns_bypass_warning)) }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        SmallButton(stringResource(R.string.dns_lock_it), onLockDns, editable)
                    }
                }
            } else if (dnsLocked && dnsMode == "hostname" && dnsLiveHost.isNotBlank()) {
                // Said once, here, and nowhere else. The way out is Off with the lock
                // still on, never unlocking.
                item { Banner(stringResource(R.string.dns_warn_host_locked, dnsLiveHost)) }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        SmallButton(stringResource(R.string.dns_switch_off), onSwitchDnsOff, editable)
                    }
                }
            }

            if (global) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SmallButton(stringResource(R.string.add_rule), { showAdd = true }, editable)
                        SmallButton(stringResource(R.string.import_file), { importAsk = true }, editable)
                    }
                }
            } else {
                // The app comes first: this only picks the app, it adds nothing.
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SmallButton(stringResource(R.string.choose_app), { picking = true }, editable)
                    }
                }
            }

            importResult?.let {
                item {
                    Text(
                        it,
                        color = Good,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
            }
            if (invalid) {
                item {
                    Text(
                        stringResource(R.string.rule_invalid),
                        color = Danger,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
            }

            item { SectionLabel(stringResource(if (global) R.string.rules_all_apps else R.string.rules_per_app)) }

            val empty = if (global) rules.isEmpty() else perApp.isEmpty()
            if (empty) {
                item {
                    Text(
                        stringResource(if (global) R.string.rules_global_empty else R.string.rules_app_empty),
                        color = TextDim,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }
            }

            if (global) {
                items(rules) { rule -> RuleRow(rule, editable, onDelete) }

                item { SectionLabel(stringResource(R.string.rules_excluded)) }
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                        Text(
                            stringResource(R.string.rules_excluded_note),
                            color = TextDim,
                            fontSize = 12.sp,
                        )
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SmallButton(
                            stringResource(R.string.choose_app),
                            { pickingExcluded = true },
                            editable,
                        )
                    }
                }
                if (excluded.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.rules_excluded_none),
                            color = TextDim,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                }
                items(excluded.toList().sorted()) { pkg ->
                    ListRow(
                        title = apps.firstOrNull { it.first == pkg }?.second ?: pkg,
                        subtitle = pkg,
                        onClick = null,
                        trailing = {
                            SmallButton(
                                stringResource(R.string.delete),
                                { onToggleExcluded(pkg) },
                                editable,
                            )
                        },
                    )
                }

                // Per app: the same list, narrowed to one app. A rule here beats the one
                // above whenever both match.
                item { SectionLabel(stringResource(R.string.rules_per_app)) }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SmallButton(stringResource(R.string.choose_app), { picking = true }, editable)
                    }
                }
                if (perApp.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.rules_app_empty),
                            color = TextDim,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                }
                items(perApp.keys.toList()) { pkg ->
                    val list = perApp[pkg].orEmpty()
                    ListRow(
                        title = apps.firstOrNull { it.first == pkg }?.second ?: pkg,
                        subtitle = pkg,
                        onClick = { onOpenApp(pkg) },
                        trailing = {
                            Text(
                                pluralStringResource(R.plurals.rule_entries, list.size, list.size),
                                color = TextDim,
                                fontSize = 13.sp,
                            )
                        },
                    )
                }
            } else {
                items(perApp.keys.toList()) { pkg ->
                    val list = perApp[pkg].orEmpty()
                    ListRow(
                        title = apps.firstOrNull { it.first == pkg }?.second ?: pkg,
                        subtitle = pkg,
                        onClick = { onOpenApp(pkg) },
                        trailing = {
                            Text(
                                pluralStringResource(R.plurals.rule_entries, list.size, list.size),
                                color = TextDim,
                                fontSize = 13.sp,
                            )
                        },
                    )
                }
                item { WebViewNote(onPick = { picking = true }, editable = editable) }
            }

            item { Spacer(Modifier.height(28.dp)) }
        }
    }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(stringResource(if (global) R.string.rules_global_title else R.string.rules_app_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.rules_hint), color = TextMain, fontSize = 14.sp)
                    Text(
                        stringResource(if (global) R.string.rules_global_hint else R.string.rules_app_hint),
                        color = TextDim,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (!global) {
                        // The WebView explanation lives here instead of under its row.
                        Text(
                            stringResource(R.string.webview_row_note),
                            color = TextDim,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    KeyValueRow(stringResource(R.string.attribution), attribution, if (attributionOk) Good else Danger)
                    if (!attributionOk) {
                        Text(
                            stringResource(R.string.attribution_unavailable),
                            color = Danger,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }

    if (showAdd) {
        AddRuleDialog(
            onDismiss = { showAdd = false },
            onAdd = { action, pattern ->
                val ok = onAdd(action, null, pattern)
                if (ok) showAdd = false else invalid = true
            },
        )
    }

    if (importAsk) {
        ImportModeDialog(
            onDismiss = { importAsk = false },
            onPick = { action ->
                importAsk = false
                onImport(action)
            },
        )
    }

    if (picking) {
        AppPicker(
            apps = apps,
            onPick = { pkg ->
                picking = false
                onOpenApp(pkg)
            },
            onDismiss = { picking = false },
        )
    }

    if (pickingExcluded) {
        AppPicker(
            apps = apps.filter { it.first !in excluded },
            onPick = { pkg ->
                pickingExcluded = false
                onToggleExcluded(pkg)
            },
            onDismiss = { pickingExcluded = false },
        )
    }
}

/**
 * One app's own rule screen: its entries first, then the field that adds one,
 * then the import. Import fills this app's list only.
 */
@Composable
fun PerAppRulesScreen(
    appLabel: String,
    appPackage: String,
    rules: List<Rule>,
    editable: Boolean,
    importResult: String?,
    onBack: () -> Unit,
    onAdd: (Action, String) -> Boolean,
    onDelete: (Rule) -> Unit,
    onImport: (Action) -> Unit,
) {
    var pattern by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(Action.BLOCK) }
    var invalid by remember { mutableStateOf(false) }
    var importAsk by remember { mutableStateOf(false) }

    Surface(color = Bg, modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            appLabel,
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        Text(
                            appPackage,
                            color = TextDim,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                    SmallButton(stringResource(R.string.back), onBack)
                }
                FlatDivider()
            }

            if (rules.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.rules_app_entries_empty),
                        color = TextDim,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }
            }
            items(rules) { rule -> RuleRow(rule, editable, onDelete) }

            importResult?.let {
                item {
                    Text(
                        it,
                        color = Good,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
            }

            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp)) {
                    OutlinedTextField(
                        value = pattern,
                        onValueChange = { pattern = it; invalid = false },
                        label = { Text(stringResource(R.string.pattern_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceChip(stringResource(R.string.block), action == Action.BLOCK) { action = Action.BLOCK }
                            ChoiceChip(stringResource(R.string.allow), action == Action.ALLOW) { action = Action.ALLOW }
                        }
                        SmallButton(
                            stringResource(R.string.add),
                            {
                                val ok = onAdd(action, pattern)
                                if (ok) {
                                    pattern = ""
                                    invalid = false
                                } else {
                                    invalid = true
                                }
                            },
                            editable && pattern.isNotBlank(),
                        )
                    }
                    if (invalid) {
                        Text(
                            stringResource(R.string.rule_invalid),
                            color = Danger,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        SmallButton(stringResource(R.string.import_file), { importAsk = true }, editable)
                    }
                }
                FlatDivider()
            }

            item { Spacer(Modifier.height(28.dp)) }
        }
    }

    if (importAsk) {
        ImportModeDialog(
            onDismiss = { importAsk = false },
            onPick = { chosen ->
                importAsk = false
                onImport(chosen)
            },
        )
    }
}

/** Chooses Blocked or Allowed before the file is picked. Nothing is preselected. */
@Composable
private fun ImportModeDialog(onDismiss: () -> Unit, onPick: (Action) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_as)) },
        text = {
            Column {
                Text(stringResource(R.string.import_as_hint), color = TextDim, fontSize = 13.sp)
                Row(
                    Modifier.padding(top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(stringResource(R.string.blocked_verdict), false) { onPick(Action.BLOCK) }
                    ChoiceChip(stringResource(R.string.allowed_verdict), false) { onPick(Action.ALLOW) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

/** WebView is listed honestly: its traffic belongs to the app that hosts it. */
@Composable
private fun WebViewNote(onPick: () -> Unit, editable: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        FlatDivider()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.webview_title),
                color = TextDim,
                fontSize = 16.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            SmallButton(stringResource(R.string.webview_pick_host), onPick, editable)
        }
        FlatDivider()
    }
}

/** A small pill that shows whether it is the chosen one. */
@Composable
private fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (selected) Accent else Color.Transparent)
            .border(
                1.dp,
                if (selected) Accent else Accent.copy(alpha = 0.6f),
                RoundedCornerShape(99.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
    ) {
        Text(
            text,
            color = if (selected) Color(0xFF07131C) else Accent,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun RuleRow(rule: Rule, editable: Boolean, onDelete: (Rule) -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    rule.pattern,
                    color = Color.White,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(if (rule.action == Action.BLOCK) R.string.blocked_verdict else R.string.allowed_verdict),
                    color = if (rule.action == Action.BLOCK) Danger else Good,
                    fontSize = 13.sp,
                )
            }
            SmallButton(stringResource(R.string.delete), { onDelete(rule) }, editable)
        }
        FlatDivider()
    }
}

/** Picks an app and opens that app's screen. Shared by the list and the WebView row. */
@Composable
private fun AppPicker(
    apps: List<Pair<String, String>>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = if (query.isBlank()) {
        apps
    } else {
        apps.filter { it.first.contains(query, true) || it.second.contains(query, true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_app)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.search_apps)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.fillMaxWidth().height(360.dp).padding(top = 8.dp)) {
                    items(filtered) { (pkg, label) ->
                        ListRow(title = label, subtitle = pkg, icon = pkg, onClick = { onPick(pkg) })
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
private fun AddRuleDialog(
    onDismiss: () -> Unit,
    onAdd: (Action, String) -> Unit,
) {
    var pattern by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(Action.BLOCK) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_rule)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    label = { Text(stringResource(R.string.pattern_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(stringResource(R.string.block), action == Action.BLOCK) { action = Action.BLOCK }
                    ChoiceChip(stringResource(R.string.allow), action == Action.ALLOW) { action = Action.ALLOW }
                }
                Text(
                    stringResource(if (action == Action.BLOCK) R.string.blocked_verdict else R.string.allowed_verdict),
                    color = if (action == Action.BLOCK) Danger else Good,
                    fontSize = 13.sp,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(action, pattern) },
                enabled = pattern.isNotBlank(),
            ) { Text(stringResource(R.string.add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

@Composable
fun LogScreen(
    entries: List<LogEntryView>,
    blocked: Long,
    allowed: Long,
    onBack: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(color = Bg, modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.log_title),
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallButton(stringResource(R.string.clear), onClear)
                        SmallButton(stringResource(R.string.back), onBack)
                    }
                }
                FlatDivider()
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
                    KeyValueRow(stringResource(R.string.blocked_count), blocked.toString(), Danger)
                    KeyValueRow(stringResource(R.string.allowed_count), allowed.toString(), Good)
                }
                FlatDivider()
            }
            if (entries.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.log_empty),
                        color = TextDim,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    )
                }
            }
            items(entries) { entry ->
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                entry.host,
                                color = Color.White,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            Text(
                                "${entry.app}  ·  ${entry.layer}${entry.pattern?.let { " ($it)" } ?: ""}",
                                color = TextDim,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                        Text(entry.time, color = TextDim, fontSize = 12.sp)
                    }
                    FlatDivider()
                }
            }
            item { Spacer(Modifier.height(28.dp)) }
        }
    }
}

/** Log entry flattened for the UI. */
data class LogEntryView(val host: String, val app: String, val layer: String, val pattern: String?, val time: String)
