package app.gedachtgemacht.riegel.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gedachtgemacht.riegel.Presets
import app.gedachtgemacht.riegel.Store

/** App-Auswahl aus den installierten Apps. */
@Composable
fun AppPickerDialog(
    apps: List<InstalledApp>,
    loading: Boolean,
    already: Set<String>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val picked = remember { mutableStateMapOf<String, Boolean>() }
    var query by remember { mutableStateOf("") }
    val shown = apps.filter {
        it.pkg !in already &&
            (query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onConfirm(picked.filterValues { it }.keys.toList()) }) {
                Text("Hinzufügen", color = Accent, fontFamily = Mono)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen", color = TextDim, fontFamily = Mono) } },
        title = { Text("App sperren", color = TextMain, fontFamily = Mono) },
        containerColor = Surface1,
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Suchen") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (loading) {
                    Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator(color = Accent)
                    }
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp).padding(top = 8.dp)) {
                        items(shown, key = { it.pkg }) { app ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { picked[app.pkg] = !(picked[app.pkg] ?: false) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = picked[app.pkg] ?: false,
                                    onCheckedChange = { picked[app.pkg] = it },
                                    colors = CheckboxDefaults.colors(checkedColor = Accent),
                                )
                                Column(Modifier.padding(start = 4.dp)) {
                                    Text(app.label, color = TextMain, fontFamily = Sans, fontSize = 15.sp)
                                    Text(app.pkg, color = TextDim, fontFamily = Mono, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}

/** Website per Hand hinzufügen. */
@Composable
fun AddDomainDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val norm = Store.normalizeDomain(text)
                if (norm == null) error = "Keine gültige Adresse." else onConfirm(norm)
            }) { Text("Sperren", color = Accent, fontFamily = Mono) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen", color = TextDim, fontFamily = Mono) } },
        title = { Text("Website sperren", color = TextMain, fontFamily = Mono) },
        containerColor = Surface1,
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = null },
                    label = { Text("z.B. tiktok.com") },
                    singleLine = true,
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = Danger, fontFamily = Sans, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
                Text(
                    "Subdomains sind automatisch mit gesperrt.",
                    color = TextDim, fontFamily = Sans, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
    )
}

/** Fertige Pakete (TikTok, Instagram …): sperrt App und zugehörige Domains auf einmal. */
@Composable
fun PresetDialog(
    onConfirm: (apps: List<String>, domains: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val picked = remember { mutableStateMapOf<String, Boolean>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val chosen = Presets.all.filter { picked[it.name] == true }
                onConfirm(chosen.flatMap { it.packages }, chosen.flatMap { it.domains })
            }) { Text("Sperren", color = Accent, fontFamily = Mono) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen", color = TextDim, fontFamily = Mono) } },
        title = { Text("Schnell sperren", color = TextMain, fontFamily = Mono) },
        containerColor = Surface1,
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                items(Presets.all, key = { it.name }) { preset ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { picked[preset.name] = !(picked[preset.name] ?: false) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = picked[preset.name] ?: false,
                            onCheckedChange = { picked[preset.name] = it },
                            colors = CheckboxDefaults.colors(checkedColor = Accent),
                        )
                        Column(Modifier.padding(start = 4.dp)) {
                            Text(preset.name, color = TextMain, fontFamily = Sans, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "${preset.packages.size} App(s), ${preset.domains.size} Domain(s)",
                                color = TextDim, fontFamily = Mono, fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel, color = Danger, fontFamily = Mono) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen", color = TextDim, fontFamily = Mono) } },
        title = { Text(title, color = TextMain, fontFamily = Mono) },
        text = { Text(body, color = TextDim, fontFamily = Sans, fontSize = 14.sp) },
        containerColor = Surface1,
    )
}
