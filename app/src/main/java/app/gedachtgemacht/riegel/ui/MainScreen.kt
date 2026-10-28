package app.gedachtgemacht.riegel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun MainScreen(
    onStartSoftFilter: () -> Unit,
    onStopSoftFilter: () -> Unit,
    vm: RiegelViewModel = viewModel(),
) {
    if (!vm.unlocked) {
        LockScreen(pinIsSet = vm.pinIsSet, onUnlock = vm::tryUnlock, onSetPin = vm::setPin)
        return
    }

    var tab by remember { mutableIntStateOf(0) }
    var showPicker by remember { mutableStateOf(false) }
    var showDomain by remember { mutableStateOf(false) }
    var showPreset by remember { mutableStateOf(false) }
    var showRelease by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.refresh() }

    Scaffold(containerColor = Bg) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp)) {

            // Kopf
            Row(
                Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Wordmark("riegel", 30)
                if (vm.pinIsSet) {
                    TextButton(onClick = { vm.lockNow() }) {
                        Text("Sperren", color = TextDim, fontFamily = Mono, fontSize = 13.sp)
                    }
                }
            }

            Tabs(tab) { tab = it }
            Spacer(Modifier.height(12.dp))

            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> StatusTab(vm, onStartSoftFilter, onStopSoftFilter) { showRelease = true }
                    1 -> AppsTab(vm, onAdd = { vm.loadInstalled(); showPicker = true }, onPreset = { showPreset = true })
                    2 -> WebsitesTab(vm) { showDomain = true }
                }
            }
        }
    }

    if (showPicker) {
        AppPickerDialog(
            apps = vm.installed,
            loading = vm.loadingApps,
            already = vm.blockedApps.toSet(),
            onConfirm = { if (it.isNotEmpty()) vm.addApps(it); showPicker = false },
            onDismiss = { showPicker = false },
        )
    }
    if (showDomain) {
        AddDomainDialog(
            onConfirm = { vm.addDomains(listOf(it)); showDomain = false },
            onDismiss = { showDomain = false },
        )
    }
    if (showPreset) {
        PresetDialog(
            onConfirm = { apps, domains ->
                if (apps.isNotEmpty()) vm.addApps(apps)
                if (domains.isNotEmpty()) vm.addDomains(domains)
                showPreset = false
            },
            onDismiss = { showPreset = false },
        )
    }
    if (showRelease) {
        ConfirmDialog(
            title = "Riegel ganz aufheben",
            body = "Alle Sperren werden entfernt und riegel. gibt die Geräteverwaltung ab. " +
                "Danach lässt sich die App normal deinstallieren. Fortfahren?",
            confirmLabel = "Aufheben",
            onConfirm = { vm.emergencyRelease(); showRelease = false },
            onDismiss = { showRelease = false },
        )
    }
}

@Composable
private fun Tabs(selected: Int, onSelect: (Int) -> Unit) {
    val labels = listOf("Status", "Apps", "Websites")
    Row(
        Modifier.fillMaxWidth().background(Surface1, RoundedCornerShape(12.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f)
                    .background(if (on) Accent else Color.Transparent, RoundedCornerShape(9.dp))
                    .clickable { onSelect(i) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) Bg else TextDim, fontFamily = Mono, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun StatusTab(
    vm: RiegelViewModel,
    onStartSoftFilter: () -> Unit,
    onStopSoftFilter: () -> Unit,
    onRelease: () -> Unit,
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionLabel("Geräteverwaltung")
                    StatusChip(if (vm.deviceOwner) "aktiv" else "nicht aktiv", vm.deviceOwner)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    if (vm.deviceOwner)
                        "riegel. ist Device Owner. Gesperrte Apps fliegen nach der Installation sofort wieder runter, der Website-Filter läuft dauerhaft und lässt sich nicht einfach abschalten."
                    else
                        "Ohne Device Owner wirkt riegel. nur als normaler Filter und ist leicht umgehbar. Einrichtung per USB und adb, siehe README.",
                    color = TextDim, fontFamily = Sans, fontSize = 13.sp,
                )
            }
        }

        // Die Schalter zeigen wir immer; ohne Device Owner sind sie ausgegraut.
        run {
            item {
                Card {
                    if (!vm.deviceOwner) {
                        Text(
                            "Diese Schalter wirken erst, wenn riegel. Device Owner ist (tools/setup.sh, siehe README).",
                            color = Danger, fontFamily = Sans, fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Riegel zu", color = TextMain, fontFamily = Mono, fontSize = 16.sp)
                            Text(
                                "Deinstallation, abgesicherter Modus und Werksreset gesperrt.",
                                color = TextDim, fontFamily = Sans, fontSize = 12.sp,
                            )
                        }
                        Switch(
                            checked = vm.locked,
                            onCheckedChange = { vm.changeLocked(it) },
                            enabled = vm.deviceOwner,
                            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Bg),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Ohne Filter kein Netz", color = TextMain, fontFamily = Mono, fontSize = 16.sp)
                            Text(
                                "Lockdown: Fällt der Filter aus, gibt es gar kein Internet statt ungefiltertem.",
                                color = TextDim, fontFamily = Sans, fontSize = 12.sp,
                            )
                        }
                        Switch(
                            checked = vm.lockdown,
                            onCheckedChange = { vm.changeLockdown(it) },
                            enabled = vm.deviceOwner,
                            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Bg),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Stores sperren", color = TextMain, fontFamily = Mono, fontSize = 16.sp)
                            Text(
                                "Play Store und Galaxy Store stillgelegt, Installieren und Aktualisieren verboten.",
                                color = TextDim, fontFamily = Sans, fontSize = 12.sp,
                            )
                        }
                        Switch(
                            checked = vm.storesBlocked,
                            onCheckedChange = { vm.changeStoresBlocked(it) },
                            enabled = vm.deviceOwner,
                            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Bg),
                        )
                    }
                }
            }
        }
        if (!vm.deviceOwner) {
            item {
                Card {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Website-Filter", color = TextMain, fontFamily = Mono, fontSize = 16.sp)
                            Text(
                                if (vm.softFilterRunning()) "Läuft." else "Aus.",
                                color = if (vm.softFilterRunning()) Good else TextDim,
                                fontFamily = Sans, fontSize = 12.sp,
                            )
                        }
                        if (vm.softFilterRunning()) {
                            OutlinedButton(onClick = onStopSoftFilter) { Text("Stoppen", fontFamily = Mono) }
                        } else {
                            Button(
                                onClick = onStartSoftFilter,
                                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg),
                            ) { Text("Starten", fontFamily = Mono) }
                        }
                    }
                }
            }
        }

        item {
            Card {
                SectionLabel("Gesperrt")
                Spacer(Modifier.height(10.dp))
                KeyValueRow("Apps", vm.blockedApps.size.toString())
                KeyValueRow("Websites", vm.blockedDomains.size.toString())
            }
        }

        if (vm.deviceOwner) {
            item {
                OutlinedButton(
                    onClick = onRelease,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Danger),
                ) { Text("Riegel ganz aufheben", fontFamily = Mono) }
            }
        }
    }
}

@Composable
private fun AppsTab(vm: RiegelViewModel, onAdd: () -> Unit, onPreset: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onPreset,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Surface2, contentColor = TextMain),
            ) { Text("Schnell sperren", fontFamily = Mono, fontSize = 13.sp) }
            Button(
                onClick = onAdd,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg),
            ) {
                Text("+ App", fontFamily = Mono, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (vm.blockedApps.isEmpty()) {
            Empty("Keine App gesperrt.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vm.blockedApps, key = { it }) { pkg ->
                    RemovableRow(title = vm.labelFor(pkg), subtitle = pkg) { vm.removeApp(pkg) }
                }
            }
        }
    }
}

@Composable
private fun WebsitesTab(vm: RiegelViewModel, onAdd: () -> Unit) {
    Column {
        Button(
            onClick = onAdd,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg),
        ) {
            Text("+ Website", fontFamily = Mono, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        if (vm.blockedDomains.isEmpty()) {
            Empty("Keine Website gesperrt.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vm.blockedDomains, key = { it }) { domain ->
                    RemovableRow(title = domain, subtitle = "inkl. Subdomains") { vm.removeDomain(domain) }
                }
            }
        }
    }
}

@Composable
private fun RemovableRow(title: String, subtitle: String, onRemove: () -> Unit) {
    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = TextMain, fontFamily = Sans, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(subtitle, color = TextDim, fontFamily = Mono, fontSize = 11.sp)
            }
            IconButton(onClick = onRemove) { Text("✕", color = TextDim, fontFamily = Mono, fontSize = 18.sp) }
        }
    }
}

@Composable
private fun Empty(text: String) {
    Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
        Text(text, color = TextDim, fontFamily = Sans, fontSize = 14.sp)
    }
}
