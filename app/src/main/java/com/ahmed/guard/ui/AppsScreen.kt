package com.ahmed.guard.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmed.guard.AppRule
import com.ahmed.guard.BlockMode
import com.ahmed.guard.R
import java.util.Calendar

/** Every installed app, searchable, each with one rule. */
@Composable
fun AppsScreen(
    apps: List<Pair<String, String>>,
    rules: Map<String, AppRule>,
    manual: Set<String>,
    /** Apps New apps held, with what was done to them, so they show here and can be let go. */
    held: Map<String, String> = emptyMap(),
    onReleaseHeld: (String) -> Unit = {},
    editable: Boolean,
    usageAllowed: Boolean,
    onSave: (String, BlockMode, AppRule) -> Unit,
    onOpenUsageSettings: () -> Unit,
    onBack: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                label = { Text(stringResource(R.string.search_apps)) },
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            SmallButton(stringResource(R.string.back), onBack)
        }
        if (!usageAllowed) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.usage_needed),
                    color = Danger,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                SmallButton(stringResource(R.string.grant), onOpenUsageSettings)
            }
        }
        val filtered = if (query.isBlank()) apps else apps.filter { it.second.contains(query, true) }
        LazyColumn(Modifier.fillMaxWidth()) {
            items(filtered) { (pkg, name) ->
                val heldText = held[pkg]
                if (heldText != null) {
                    Column(Modifier.fillMaxWidth()) {
                        ListRow(
                            title = name,
                            subtitle = stringResource(R.string.held_sub, heldText),
                            onClick = null,
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(end = 20.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = { onReleaseHeld(pkg) }, enabled = editable) {
                                Text(stringResource(R.string.release_one), fontSize = 12.sp)
                            }
                        }
                    }
                    return@items
                }
                val rule = rules[pkg]
                val state = when {
                    manual.contains(pkg) || rule?.mode == BlockMode.ALWAYS -> stringResource(R.string.mode_always)
                    rule?.mode == BlockMode.SCHEDULE ->
                        stringResource(R.string.mode_schedule_value, clock(rule.start), clock(rule.end))
                    rule?.mode == BlockMode.BUDGET -> stringResource(R.string.mode_budget_value, rule.minutes)
                    else -> stringResource(R.string.mode_off)
                }
                ListRow(
                    title = name,
                    subtitle = state,
                    onClick = if (editable) ({ editing = pkg }) else null,
                )
            }
        }
    }

    val pkg = editing
    if (pkg != null) {
        val name = apps.firstOrNull { it.first == pkg }?.second ?: pkg
        val current = rules[pkg] ?: AppRule()
        val isManual = manual.contains(pkg)
        AppRuleDialog(
            name = name,
            current = current,
            hasRule = rules.containsKey(pkg),
            manual = isManual,
            usageAllowed = usageAllowed,
            onSave = { mode, rule ->
                onSave(pkg, mode, rule)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

private fun clock(minutes: Int): String =
    "%02d:%02d".format((minutes / 60) % 24, minutes % 60)

private fun parseClock(text: String): Int? {
    val parts = text.trim().split(':')
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return h * 60 + m
}

@Composable
private fun AppRuleDialog(
    name: String,
    current: AppRule,
    hasRule: Boolean,
    manual: Boolean,
    usageAllowed: Boolean,
    onSave: (BlockMode, AppRule) -> Unit,
    onDismiss: () -> Unit,
) {
    // Nothing is preselected unless the app already has a rule: the choice is his.
    var mode by remember { mutableStateOf<BlockMode?>(if (manual) BlockMode.ALWAYS else if (hasRule) current.mode else null) }
    var start by remember { mutableStateOf(clock(current.start)) }
    var end by remember { mutableStateOf(clock(current.end)) }
    var days by remember { mutableStateOf(current.days) }
    var minutes by remember { mutableStateOf(current.minutes.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(name) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                ModeRow(stringResource(R.string.mode_off), mode == BlockMode.OFF) { mode = BlockMode.OFF }
                ModeRow(stringResource(R.string.mode_always), mode == BlockMode.ALWAYS) { mode = BlockMode.ALWAYS }
                ModeRow(stringResource(R.string.mode_schedule), mode == BlockMode.SCHEDULE) { mode = BlockMode.SCHEDULE }
                ModeRow(stringResource(R.string.mode_budget), mode == BlockMode.BUDGET) { mode = BlockMode.BUDGET }

                if (mode == BlockMode.SCHEDULE) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        OutlinedTextField(
                            value = start,
                            onValueChange = { start = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.from)) },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedTextField(
                            value = end,
                            onValueChange = { end = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.to)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        stringResource(R.string.days_hint),
                        color = TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (d in 1..7) {
                            val label = dayLabel(d)
                            val on = days.contains(d)
                            Box(Modifier.padding(top = 4.dp)) {
                                SmallButton(
                                    text = label,
                                    onClick = {
                                        days = if (on) days - d else days + d
                                    },
                                    enabled = true,
                                )
                            }
                        }
                    }
                    Text(
                        if (days.isEmpty()) stringResource(R.string.every_day) else "",
                        color = TextDim,
                        fontSize = 12.sp,
                    )
                }

                if (mode == BlockMode.BUDGET) {
                    Text(
                        stringResource(R.string.minutes_per_day),
                        color = TextDim,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    OutlinedTextField(
                        value = minutes,
                        onValueChange = { minutes = it.filter { c -> c.isDigit() }.take(4) },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 18.sp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .heightIn(min = 60.dp),
                    )
                    if (!usageAllowed) {
                        Text(
                            stringResource(R.string.usage_needed),
                            color = Danger,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier.heightIn(min = 48.dp),
                enabled = mode != null,
                onClick = {
                val chosen = mode ?: return@TextButton
                val rule = AppRule(
                    mode = chosen,
                    start = parseClock(start) ?: current.start,
                    end = parseClock(end) ?: current.end,
                    days = days,
                    minutes = minutes.toIntOrNull() ?: current.minutes,
                )
                onSave(chosen, rule)
            }) { Text(stringResource(R.string.save), fontSize = 16.sp) }
        },
        dismissButton = {
            TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = onDismiss) {
                Text(stringResource(R.string.close), fontSize = 16.sp)
            }
        },
    )
}

@Composable
private fun ModeRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (selected) "\u25CF" else "\u25CB",
            color = if (selected) Accent else TextDim,
            fontSize = 18.sp,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            color = if (selected) Accent else Color.White,
            fontSize = 17.sp,
            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.Medium else androidx.compose.ui.text.font.FontWeight.Normal,
        )
    }
}

private fun dayLabel(day: Int): String = when (day) {
    Calendar.MONDAY -> "Mo"
    Calendar.TUESDAY -> "Tu"
    Calendar.WEDNESDAY -> "We"
    Calendar.THURSDAY -> "Th"
    Calendar.FRIDAY -> "Fr"
    Calendar.SATURDAY -> "Sa"
    else -> "Su"
}

/** One per-app screen, two ticks per app: no uninstall, no clear or force-stop. */
@Composable
fun ProtectScreen(
    apps: List<Pair<String, String>>,
    uninstallBlocked: Set<String>,
    noClear: Set<String>,
    refused: Set<String>,
    noClearNeedsGlobal: Boolean,
    noClearUnsupported: Boolean,
    editable: Boolean,
    onToggleUninstall: (String, Boolean) -> Unit,
    onToggleNoClear: (String, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    // What the phone actually took: anything it refused is not counted or shown as on.
    val noClearOn = noClear - refused
    val protectedCount = apps.count {
        it.first in uninstallBlocked || it.first in noClearOn
    }
    val filtered = if (query.isBlank()) {
        apps
    } else {
        apps.filter { it.second.contains(query, true) || it.first.contains(query, true) }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.protect_screen_title),
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            SmallButton(stringResource(R.string.back), onBack)
        }
        if (noClearUnsupported) {
            Text(
                stringResource(R.string.protect_unsupported),
                color = Danger,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            )
        }
        Text(
            pluralStringResource(R.plurals.protect_count, protectedCount, protectedCount),
            color = if (protectedCount > 0) Good else TextDim,
            fontSize = 14.sp,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            label = { Text(stringResource(R.string.search_apps)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
        FlatDivider()
        LazyColumn(Modifier.fillMaxWidth()) {
            items(filtered) { (pkg, name) ->
                val noUninstall = pkg in uninstallBlocked
                val clearBlocked = pkg in noClearOn
                val clearRefused = pkg in refused && pkg in noClear
                val anyOn = noUninstall || clearBlocked
                Column {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (anyOn) Accent.copy(alpha = 0.10f) else Color.Transparent)
                            .heightIn(min = 88.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(pkg)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                name,
                                color = if (anyOn) Color.White else TextMain,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            Text(
                                pkg,
                                color = TextDim,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            StatePill(
                                text = stringResource(R.string.chip_no_uninstall),
                                on = noUninstall,
                                enabled = editable,
                                onClick = { onToggleUninstall(pkg, !noUninstall) },
                            )
                            if (!noClearUnsupported) {
                                Spacer(Modifier.height(8.dp))
                                StatePill(
                                    text = stringResource(R.string.chip_no_clear),
                                    on = clearBlocked,
                                    enabled = editable,
                                    onClick = { onToggleNoClear(pkg, !(clearBlocked || clearRefused)) },
                                )
                            }
                            if (clearRefused) {
                                Text(
                                    stringResource(
                                        if (noClearNeedsGlobal) R.string.protect_refused_global
                                        else R.string.protect_refused,
                                    ),
                                    color = Danger,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                    FlatDivider()
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/**
 * A control that shows its own state: filled with a tick when on, a plain
 * outline when off, so an off pill never looks like a button waiting to be
 * pressed and an on one cannot be mistaken for a label.
 */
@Composable
private fun StatePill(text: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val fg = when {
        !enabled -> TextDim
        on -> Color(0xFF07131C)
        else -> TextDim
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (on) Accent else Color.Transparent)
            .border(1.dp, if (on) Accent else Line, RoundedCornerShape(99.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (on) {
                Text("\u2713", color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text,
                color = fg,
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}
