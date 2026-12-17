package com.ahmed.guard.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmed.guard.R

/**
 * The status area's type scale, in one place: a section header size, one row
 * label size, one row value size. Every row shares the label column width so
 * the values line up, and every row is the same height until a value wraps.
 */
private val LabelSize = 14.sp
private val ValueSize = 15.sp
private val LabelColumn = 158.dp
private val RowMinHeight = 56.dp
private val InfoGap = 6.dp

@Composable
private fun InfoDialog(title: String, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, color = TextMain, fontSize = 14.sp) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

/** The label side of every row: muted label, then its i. */
@Composable
private fun RowLabel(label: String, onInfo: () -> Unit) {
    Row(Modifier.width(LabelColumn), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            color = TextDim,
            fontSize = LabelSize,
            lineHeight = 19.sp,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(InfoGap))
        InfoDot(onInfo)
    }
}

/** A check: label on the left, its value on the right, both on the same lines. */
@Composable
fun StatusRow(
    label: String,
    value: String,
    info: String,
    mono: Boolean = false,
    valueColor: Color = TextMain,
    action: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null,
    /** For one long value: it gets its own line, still starting at the value column. */
    stackValue: Boolean = false,
) {
    var showInfo by remember { mutableStateOf(false) }
    Column {
        if (stackValue) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowLabel(label) { showInfo = true }
                Spacer(Modifier.weight(1f))
                if (action != null && onAction != null) {
                    SmallButton(action, onAction, actionEnabled)
                }
            }
            Text(
                value,
                color = valueColor,
                fontSize = 12.sp,
                fontFamily = if (mono) Mono else Sans,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp + LabelColumn, end = 20.dp, top = 6.dp, bottom = 14.dp),
            )
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = RowMinHeight)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowLabel(label) { showInfo = true }
                Text(
                    value,
                    color = valueColor,
                    fontSize = ValueSize,
                    fontFamily = if (mono) Mono else Sans,
                    modifier = Modifier.weight(1f),
                )
                if (action != null && onAction != null) {
                    Spacer(Modifier.width(12.dp))
                    SmallButton(action, onAction, actionEnabled)
                }
            }
        }
        FlatDivider()
    }
    if (showInfo) InfoDialog(label, info) { showInfo = false }
}

/**
 * An action rather than a check: one line on the left, its button on the right.
 * A note, when there is one, wraps under its own line, not under the label.
 */
@Composable
fun StatusActionRow(
    label: String,
    info: String,
    action: String,
    enabled: Boolean,
    onClick: () -> Unit,
    note: String? = null,
) {
    var showInfo by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = RowMinHeight)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = TextMain, fontSize = ValueSize, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(InfoGap))
                    InfoDot { showInfo = true }
                }
                if (note != null) {
                    Text(note, color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }
            SmallButton(action, onClick, enabled)
        }
        FlatDivider()
    }
    if (showInfo) InfoDialog(label, info) { showInfo = false }
}

/** A problem line: never behind an i, because it must not be missed. */
@Composable
fun StatusNote(text: String) {
    Column {
        Text(
            text,
            color = Danger,
            fontSize = 13.sp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        )
        FlatDivider()
    }
}
