package com.ahmed.guard.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmed.guard.Action
import com.ahmed.guard.R
import com.ahmed.guard.Rule

@Composable
fun RulesScreen(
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

    val global = rules.filter { it.scope == null }
    val perApp = rules.filter { it.scope != null }.groupBy { it.scope!! }

    Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.rules_title), color = TextMain, fontSize = 20.sp)
                    SmallButton(stringResource(R.string.back), onBack)
                }
            }

            if (dnsLockOn) {
                item {
                    SectionCard {
                        Text(stringResource(R.string.dns_lock_banner), color = Danger, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            SmallButton(stringResource(R.string.turn_off_dns_lock), onTurnOffDnsLock, editable)
                        }
                    }
                }
            }

            item {
                SectionCard {
                    Text(stringResource(R.string.rules_hint), color = TextDim, fontSize = 12.sp)
                    KeyValueRow(stringResource(R.string.attribution), attribution, if (attributionOk) Good else Danger)
                    if (!attributionOk) {
                        Text(stringResource(R.string.attribution_unavailable), color = Danger, fontSize = 12.sp)
                    }
                    Text(stringResource(R.string.webview_note), color = TextDim, fontSize = 12.sp)
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SmallButton(stringResource(R.string.add_rule), { showAdd = true }, editable)
                    SmallButton(stringResource(R.string.import_file), onImport, editable)
                }
            }

            importResult?.let {
                item { Text(it, color = Good, fontSize = 12.sp, fontFamily = Mono) }
            }
            if (invalid) {
                item { Text(stringResource(R.string.rule_invalid), color = Danger, fontSize = 12.sp) }
            }

            item { SectionLabel(stringResource(R.string.rules_all_apps)) }
            if (global.isEmpty()) {
                item { Text(stringResource(R.string.no_rules), color = TextDim, fontSize = 12.sp) }
            }
            items(global) { rule -> RuleRow(rule, null, editable, onDelete) }

            if (perApp.isNotEmpty()) {
                item { SectionLabel(stringResource(R.string.rules_per_app)) }
                for ((pkg, list) in perApp) {
                    item {
                        Text(
                            apps.firstOrNull { it.first == pkg }?.second ?: pkg,
                            color = TextMain,
                            fontSize = 14.sp,
                            fontFamily = Mono,
                        )
                    }
                    items(list) { rule -> RuleRow(rule, pkg, editable, onDelete) }
                }
            }

            item { Text("", fontSize = 1.sp, modifier = Modifier.padding(bottom = 24.dp)) }
        }
    }

    if (showAdd) {
        AddRuleDialog(
            apps = apps,
            onDismiss = { showAdd = false },
            onAdd = { action, scope, pattern ->
                val ok = onAdd(action, scope, pattern)
                if (ok) showAdd = false else invalid = true
            },
        )
    }
}

@Composable
private fun RuleRow(rule: Rule, scope: String?, editable: Boolean, onDelete: (Rule) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            rule.pattern,
            color = TextMain,
            fontFamily = Mono,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        StatusChip(
            stringResource(if (rule.action == Action.BLOCK) R.string.block else R.string.allow),
            rule.action == Action.BLOCK,
        )
        SmallButton(stringResource(R.string.delete), { onDelete(rule) }, editable)
    }
}

@Composable
private fun AddRuleDialog(
    apps: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onAdd: (Action, String?, String) -> Unit,
) {
    var pattern by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(Action.BLOCK) }
    var scope by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }

    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(stringResource(R.string.choose_app)) },
            text = {
                LazyColumn(Modifier.fillMaxWidth().height(360.dp)) {
                    item {
                        TextButton(onClick = {
                            scope = null
                            picking = false
                        }) { Text(stringResource(R.string.all_apps)) }
                    }
                    items(apps) { (pkg, label) ->
                        TextButton(onClick = {
                            scope = pkg
                            picking = false
                        }) { Text("$label  ($pkg)", fontSize = 13.sp) }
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    label = { Text(stringResource(R.string.pattern_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SmallButton(stringResource(R.string.block), { action = Action.BLOCK }, true)
                    SmallButton(stringResource(R.string.allow), { action = Action.ALLOW }, true)
                }
                HorizontalDivider(color = Line)
                SmallButton(
                    stringResource(R.string.for_app, apps.firstOrNull { it.first == scope }?.second ?: stringResource(R.string.all_apps)),
                    { picking = true },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(action, scope, pattern) },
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
    Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.log_title), color = TextMain, fontSize = 20.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SmallButton(stringResource(R.string.clear), onClear)
                        SmallButton(stringResource(R.string.back), onBack)
                    }
                }
            }
            item {
                KeyValueRow(stringResource(R.string.blocked_count), blocked.toString(), Danger)
                KeyValueRow(stringResource(R.string.allowed_count), allowed.toString(), Good)
            }
            if (entries.isEmpty()) {
                item { Text(stringResource(R.string.log_empty), color = TextDim, fontSize = 12.sp) }
            }
            items(entries) { entry ->
                SectionCard {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(entry.host, color = TextMain, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text(entry.time, color = TextDim, fontFamily = Mono, fontSize = 11.sp)
                    }
                    Text(
                        "${entry.app}  ·  ${entry.layer}${entry.pattern?.let { " ($it)" } ?: ""}",
                        color = TextDim,
                        fontSize = 11.sp,
                    )
                }
            }
            item { Text("", fontSize = 1.sp, modifier = Modifier.padding(bottom = 24.dp)) }
        }
    }
}

/** Log entry flattened for the UI. */
data class LogEntryView(val host: String, val app: String, val layer: String, val pattern: String?, val time: String)
