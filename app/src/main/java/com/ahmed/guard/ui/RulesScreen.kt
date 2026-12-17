package com.ahmed.guard.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmed.guard.Action
import com.ahmed.guard.R
import com.ahmed.guard.Rule

@Composable
fun RulesScreen(
    global: Boolean,
    rules: List<Rule>,
    apps: List<Pair<String, String>>,
    editable: Boolean,
    dnsLockOn: Boolean,
    attribution: String,
    attributionOk: Boolean,
    importResult: String?,
    onBack: () -> Unit,
    onAdd: (Action, String?, String) -> Boolean,
    onDelete: (Rule) -> Unit,
    onImport: () -> Unit,
    onTurnOffDnsLock: () -> Unit,
) {
    var showAdd by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }

    val perApp = rules.filter { it.scope != null }.groupBy { it.scope!! }

    Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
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
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        )
                        Spacer(Modifier.width(8.dp))
                        InfoDot { showInfo = true }
                    }
                    SmallButton(stringResource(R.string.back), onBack)
                }
                FlatDivider()
            }

            if (dnsLockOn) {
                item { Banner(stringResource(R.string.dns_lock_banner)) }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        SmallButton(stringResource(R.string.turn_off_dns_lock), onTurnOffDnsLock, editable)
                    }
                }
            }

            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SmallButton(stringResource(R.string.add_rule), { showAdd = true }, editable)
                    SmallButton(stringResource(R.string.import_file), onImport, editable)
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

            if (rules.isEmpty()) {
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
            } else {
                for ((pkg, list) in perApp) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                            Text(
                                apps.firstOrNull { it.first == pkg }?.second ?: pkg,
                                color = Color.White,
                                fontSize = 16.sp,
                            )
                            Text(pkg, color = TextDim, fontSize = 11.sp, maxLines = 1)
                        }
                        FlatDivider()
                    }
                    items(list) { rule -> RuleRow(rule, editable, onDelete) }
                }
                item { WebViewNote(onAdd = { showAdd = true }, editable = editable) }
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
            global = global,
            apps = apps,
            onDismiss = { showAdd = false },
            onAdd = { action, scope, pattern ->
                val ok = onAdd(action, scope, pattern)
                if (ok) showAdd = false else invalid = true
            },
        )
    }
}

/** WebView is listed honestly: its traffic belongs to the app that hosts it. */
@Composable
private fun WebViewNote(onAdd: () -> Unit, editable: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        FlatDivider()
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text(
                stringResource(R.string.webview_title),
                color = TextDim,
                fontSize = 16.sp,
            )
            Text(
                stringResource(R.string.webview_row_note),
                color = TextDim,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                SmallButton(stringResource(R.string.webview_pick_host), onAdd, editable)
            }
        }
        FlatDivider()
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

@Composable
private fun AddRuleDialog(
    global: Boolean,
    apps: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onAdd: (Action, String?, String) -> Unit,
) {
    var pattern by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(Action.BLOCK) }
    var scope by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }

    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(stringResource(R.string.choose_app)) },
            text = {
                LazyColumn(Modifier.fillMaxWidth().height(400.dp)) {
                    items(apps) { (pkg, label) ->
                        val webview = pkg == "com.google.android.webview" || pkg == "com.android.webview"
                        Column(
                            Modifier.fillMaxWidth()
                                .clickable { scope = pkg; picking = false }
                                .padding(vertical = 12.dp)
                        ) {
                            Text(label, color = Color.White, fontSize = 15.sp, maxLines = 1)
                            Text(
                                if (webview) stringResource(R.string.webview_row_note) else pkg,
                                color = TextDim,
                                fontSize = 11.sp,
                                maxLines = 2,
                            )
                        }
                        FlatDivider()
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { picking = false }) { Text(stringResource(R.string.close)) }
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_rule)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it; invalid = false },
                    label = { Text(stringResource(R.string.pattern_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallButton(stringResource(R.string.block), { action = Action.BLOCK }, true)
                    SmallButton(stringResource(R.string.allow), { action = Action.ALLOW }, true)
                }
                Text(
                    stringResource(if (action == Action.BLOCK) R.string.blocked_verdict else R.string.allowed_verdict),
                    color = if (action == Action.BLOCK) Danger else Good,
                    fontSize = 13.sp,
                )
                if (!global) {
                    HorizontalDivider(color = Line)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            apps.firstOrNull { it.first == scope }?.second ?: stringResource(R.string.choose_app),
                            color = Color.White,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                        )
                        SmallButton(stringResource(R.string.change), { picking = true })
                    }
                }
                if (invalid) {
                    Text(stringResource(R.string.rule_invalid), color = Danger, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(action, if (global) null else scope, pattern) },
                enabled = pattern.isNotBlank() && (global || scope != null),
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
    Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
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
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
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
