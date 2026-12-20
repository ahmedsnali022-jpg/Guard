package com.ahmed.guard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.unit.sp
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ahmed.guard.ui.AppsScreen
import com.ahmed.guard.ui.ProtectScreen
import com.ahmed.guard.ui.GuardScreen
import com.ahmed.guard.ui.GuardState
import com.ahmed.guard.ui.GuardTheme
import com.ahmed.guard.ui.LogEntryView
import com.ahmed.guard.ui.LogScreen
import com.ahmed.guard.ui.PerAppRulesScreen
import com.ahmed.guard.ui.AdvancedScreen
import com.ahmed.guard.ui.NetworkScreen
import com.ahmed.guard.ui.RulesScreen
import com.ahmed.guard.ui.ShieldScreen
import com.ahmed.guard.ui.loadState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Whether the PIN has been entered for this session. */
object Session {
    var unlocked by mutableStateOf(false)
}

private enum class Screen { HOME, SHIELD, NETWORK, ADVANCED, APPS, PROTECT, RULES, RULES_APP, LOG }

class MainActivity : ComponentActivity() {

    private var state: GuardState by mutableStateOf(GuardState())

    /** Set while the password prompt is up, holding the action it is guarding. */
    /** False until the first read comes back, so the screen never draws a half state. */
    private var loaded by mutableStateOf(false)

    private var pendingOff: (() -> Unit)? = null
    private var askPassword by mutableStateOf(false)

    /** Last crash, read once at launch; shown over the home screen. */
    private var crashText by mutableStateOf<String?>(null)

    /** Which rules screen is open: true for the global one, false for per app. */
    private var rulesGlobal by mutableStateOf(true)

    /** The app whose own rule screen is open, when one is. */
    private var ruleApp by mutableStateOf<String?>(null)

    /** Where the next imported file's entries go: null means every app. */
    private var importScope: String? = null

    /** What the next imported file's entries become: he chooses before picking. */
    private var importAction: Action = Action.BLOCK

    private var showNewAppAction by mutableStateOf(false)
    /** The choice waiting for the password, and what he typed for it. */
    private var newAppChoice by mutableStateOf("")
    private var newAppPassword by mutableStateOf("")
    private var newAppError by mutableStateOf<String?>(null)
    private var screen by mutableStateOf(Screen.HOME)
    private var importMessage by mutableStateOf<String?>(null)
    private var tick by mutableStateOf(0)

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val text = runCatching {
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            importMessage = if (text == null) {
                "Could not read that file"
            } else {
                RuleImport.importText(this, text, importScope, importAction).summary()
            }
            reload()
        }

    private val settingsImportLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val text = runCatching {
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            importMessage = if (text == null) {
                "Could not read that file"
            } else {
                SettingsTransfer.restore(this, text)
            }
            applyPolicy()
            BlockEngine.reconcile(this)
            TickReceiver.schedule(this)
            WatchService.sync(this)
            reload()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // loadState needs an attached context, so it cannot run in a field initializer.
        // The first read is the same work as every other one, so it leaves the main thread
        // too; the screen stays blank for the moment it takes instead of freezing.
        crashText = CrashLog.last(this)
        reload()
        enableEdgeToEdge()
        // The bar at the top is pale, so the status bar icons have to be dark.
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            .isAppearanceLightStatusBars = true
        // The gate follows the chosen mechanism, not whether a password happens to be
        // stored: No lock never asks, Time asks only when the period is running.
        Session.unlocked = Store.lockMechanism(this) != Store.MECH_PASSWORD
        setContent {
            GuardTheme {
                LaunchedEffect(screen) {
                    while (screen == Screen.LOG) {
                        delay(2000)
                        tick++
                    }
                }
                BackHandler(enabled = screen != Screen.HOME) {
                    if (screen == Screen.RULES_APP) {
                        screen = Screen.RULES
                        importMessage = null
                    } else {
                        screen = Screen.HOME
                        importMessage = null
                    }
                }
                if (askPassword) {
                    com.ahmed.guard.ui.PasswordPromptDialog(
                        onDismiss = {
                            askPassword = false
                            pendingOff = null
                        },
                        onConfirm = { password ->
                            val problem = checkPassword(password)
                            if (problem == null) {
                                askPassword = false
                                val action = pendingOff
                                pendingOff = null
                                action?.invoke()
                                reload()
                            }
                            problem
                        },
                    )
                }
                if (!loaded) {
                    androidx.compose.material3.Surface(
                        color = com.ahmed.guard.ui.Bg,
                        modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                    ) {}
                }
                when (screen) {
                    Screen.HOME -> GuardScreen(
                        state = state,
                        unlocked = Session.unlocked,
                        onUnlock = { pin ->
                            val result = Pin.check(this, pin)
                            if (result is Pin.Result.Ok) {
                                Session.unlocked = true
                                reload()
                            }
                            result
                        },
                        onToggle = { key, value ->
                            if (canEdit()) guarded(!value) {
                                // The shield runs as the VPN, and its lock belongs to it:
                                // both mean this app is the one in the always-on slot.
                                if ((key == Store.DNS_FILTER || key == Store.VPN_LOCK) && value) {
                                    claimSlot()
                                }
                                Store.setBool(this, key, value)
                                // Turning the phone-wide apps-control restriction off is
                                // his decision, and it is remembered: nothing re-arms it.
                                if (key == Store.BLOCK_APPS_CONTROL) {
                                    Store.setAppsControlRefused(this, !value)
                                }
                                applyPolicy()
                                if (key == Store.DNS_FILTER) {
                                    if (value) GuardApp.startFilter(this) else GuardApp.stopFilter(this)
                                }
                                if (key == Store.FULL_TUNNEL) {
                                    // The mode is fixed when the tunnel is made, so it is
                                    // rebuilt at once; turning it off must never wait.
                                    if (value) {
                                        if (!Store.bool(this, Store.DNS_FILTER, true)) {
                                            Store.setBool(this, Store.DNS_FILTER, true)
                                        }
                                        GuardApp.startFilter(this)
                                    }
                                    runCatching {
                                        startService(
                                            android.content.Intent(this, DnsVpnService::class.java)
                                                .setAction(DnsVpnService.ACTION_RESTART)
                                        )
                                    }
                                }
                                reload()
                            }
                        },
                        onAddDomain = { input ->
                            val domain = Store.normalizeDomain(input)
                            if (domain == null || !canEdit()) {
                                false
                            } else {
                                Store.addDomains(this, listOf(domain))
                                Policy.ensureDnsLockForRules(this)
                                applyPolicy()
                                reload()
                                true
                            }
                        },
                        onRemoveDomain = { domain ->
                            if (canEdit()) {
                                Store.removeDomain(this, domain)
                                reload()
                            }
                        },
                        onToggleProtected = { pkg, on ->
                            if (canEdit()) guarded(!on) {
                                if (on) Store.protect(this, pkg) else Store.unprotect(this, pkg)
                                applyPolicy()
                                reload()
                            }
                        },
                        onChooseMechanism = { mech ->
                            if (canEdit()) {
                                Store.setLockMechanism(this, mech)
                                // Nothing to arm once the lock is gone.
                                if (mech == Store.MECH_NONE) Store.setTransferReadyAt(this, 0L)
                                applyPolicy()
                                reload()
                            }
                        },
                        onSetPassword = { old, fresh ->
                            when {
                                !canEdit() -> "Locked. Unlock Device owner to change this."
                                !Pin.acceptable(fresh) -> "Use 4 to 128 characters."
                                Pin.isSet(this) -> when (val r = Pin.change(this, old, fresh)) {
                                    is Pin.Result.Ok -> {
                                        Session.unlocked = true
                                        Store.setLockMechanism(this, Store.MECH_PASSWORD)
                                        logProtection("password changed")
                                        reload()
                                        null
                                    }
                                    is Pin.Result.Wrong -> "Wrong password. ${r.left} tries left."
                                    is Pin.Result.Wait -> "Wait ${r.minutes} minutes."
                                    is Pin.Result.Mismatch -> "The two passwords do not match."
                                    is Pin.Result.BadLength -> "Use 4 to 128 characters."
                                    is Pin.Result.NotSet -> "No password is set."
                                }
                                else -> if (Pin.set(this, fresh)) {
                                    Session.unlocked = true
                                    // Setting one turns the password mechanism on.
                                    Store.setLockMechanism(this, Store.MECH_PASSWORD)
                                    logProtection("password set, protection starts here")
                                    reload()
                                    null
                                } else {
                                    "Use 4 to 128 characters."
                                }
                            }
                        },
                        onLockFor = { millis ->
                            if (canEdit()) {
                                // An armed transfer must not outlive the lock that follows it.
                                Store.setTransferReadyAt(this, 0L)
                                Store.setLockDurationMs(this, millis)
                                Monotonic.set(this, Store.KEY_LOCK, millis)
                                reload()
                            }
                        },
                        onCopyComponent = { copyComponent() },
                        onRequestTransfer = {
                            if (canEdit()) {
                                armTransfer()
                                reload()
                            }
                        },
                        onTransferTo = { component -> transferTo(component) },
                        onRelease = { release() },
                        onOpenRules = { isGlobal ->
                            rulesGlobal = isGlobal
                            screen = Screen.RULES
                        },
                        onToggleFilterSkip = { pkg ->
                            if (canEdit()) {
                                Store.toggleFilterSkip(this, pkg)
                                // The per-app list is fixed when the tunnel is made, so the
                                // filter is rebuilt with the new list at once.
                                runCatching {
                                    startService(
                                        android.content.Intent(this, DnsVpnService::class.java)
                                            .setAction(DnsVpnService.ACTION_RESTART)
                                    )
                                }
                                reload()
                            }
                        },
                        onOpenLog = { screen = Screen.LOG },
                        onOpenShield = { screen = Screen.SHIELD },
                        onOpenNetwork = { screen = Screen.NETWORK },
                        onOpenAdvanced = { screen = Screen.ADVANCED },
                        onSetVpnPackage = { pkg ->
                            when {
                                !canEdit() -> "Locked. Unlock Device owner to change this."
                                pkg.isBlank() -> "No app was chosen."
                                else -> {
                                    Store.setVpnLockOnly(this, false)
                                    Store.setVpnPackage(this, pkg)
                                    val problem = Policy.setVpnTarget(this, pkg)
                                    if (problem == null) {
                                        if (pkg == packageName) GuardApp.startFilter(this)
                                        else GuardApp.stopFilter(this)
                                    }
                                    applyPolicy()
                                    reload()
                                    problem
                                }
                            }
                        },
                        onSetDnsMode = { mode ->
                            if (canEdit()) {
                                Store.setDnsLockOnly(this, false)
                                Store.setDnsMode(this, mode)
                                applyPolicy()
                                reload()
                            }
                        },
                        onSetDnsHost = { host ->
                            if (canEdit()) {
                                Store.setDnsLockOnly(this, false)
                                Store.setDnsMode(this, Store.DNS_MODE_HOST)
                                // Said once, at the moment he chooses it.
                                if (Rules.all(this).isNotEmpty() || Store.domains(this).isNotEmpty()) {
                                    toast("A DoT host answers before the tunnel, so your rules will stop working.")
                                }
                                val clean = Store.normalizeHost(host)
                                Store.setDnsHost(this, clean ?: host.trim().lowercase())
                                applyPolicy()
                                reload()
                            }
                        },
                        onToggleBlocked = { pkg, on ->
                            if (canEdit()) guarded(!on) {
                                if (on) Store.block(this, pkg) else Store.unblock(this, pkg)
                                applyPolicy()
                                reload()
                            }
                        },
                        onToggleHideBlocked = { on ->
                            if (canEdit()) {
                                Store.setBool(this, Store.HIDE_BLOCKED, on)
                                applyPolicy()
                                reload()
                            }
                        },
                        onToggleBlockAllUninstall = { on ->
                            if (canEdit()) {
                                Store.setBool(this, Store.BLOCK_ALL_UNINSTALL, on)
                                applyPolicy()
                                reload()
                            }
                        },
                        onRefresh = { reload() },
                        onOpenApps = { screen = Screen.APPS },
                        onOpenProtect = { screen = Screen.PROTECT },
                        onPickNewAppAction = { showNewAppAction = true },
                        onRemoveForeignAdmins = {
                            if (canEdit()) guarded(true) {
                                val removed = Policy.removeOtherAdmins(this)
                                // The restrictions those admins set are gone with them, so
                                // the policy is re-applied at once to put ours back.
                                applyPolicy()
                                reload()
                                RequestLog.note("old admins removed: $removed")
                            }
                        },
                        onDnsLockOnly = {
                            if (canEdit()) {
                                Store.setDnsLockOnly(this, true)
                                Store.setBool(this, Store.DNS_LOCK, true)
                                applyPolicy()
                                reload()
                            }
                        },
                        onCancelTransfer = {
                            if (canEdit()) {
                                Store.setTransferReadyAt(this, 0L)
                                reload()
                            }
                        },
                        onConfirmPassword = { password ->
                            when (val r = Pin.check(this, password)) {
                                is Pin.Result.Ok -> null
                                is Pin.Result.Wrong -> "Wrong password. ${r.left} tries left."
                                is Pin.Result.Wait -> "Wait ${r.minutes} minutes."
                                is Pin.Result.NotSet -> "No password is set."
                                else -> "That password was not accepted."
                            }
                        },
                        onVpnOff = {
                            if (canEdit()) {
                                Store.setVpnLockOnly(this, false)
                                Store.setBool(this, Store.VPN_LOCK, false)
                                applyPolicy()
                                reload()
                            }
                        },
                        onVpnLockOnly = {
                            if (canEdit()) {
                                Store.setVpnLockOnly(this, true)
                                Store.setBool(this, Store.VPN_LOCK, true)
                                applyPolicy()
                                reload()
                            }
                        },
                        onOpenBatterySettings = {
                            Store.setBool(this, "battery_hint_done", true)
                            runCatching {
                                startActivity(
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        android.net.Uri.parse("package:$packageName"),
                                    )
                                )
                            }
                            reload()
                        },
                        onClearInherited = {
                            if (canEdit()) {
                                Policy.clearInheritedBlocks(this)
                                applyPolicy()
                                reload()
                            }
                        },
                        onImportSettings = {
                            settingsImportLauncher.launch(
                                arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")
                            )
                        },
                        onOpenInstallWindow = {
                            if (canEdit()) {
                                InstallWindow.open(this)
                                reload()
                            }
                        },
                        onClearAutoBlocked = {
                            if (canEdit()) {
                                Store.clearAutoBlocked(this)
                                reload()
                            }
                        },
                        crash = crashText,
                        onCopyCrash = {
                            val text = crashText ?: ""
                            getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText("Device owner crash", text))
                            toast(getString(R.string.copied))
                        },
                        onDismissCrash = {
                            CrashLog.clear(this)
                            crashText = null
                        },
                    )

                    Screen.SHIELD -> ShieldScreen(
                        state = state,
                        editable = canEdit(),
                        onToggle = { key, value ->
                            if (canEdit()) {
                                when (key) {
                                    Store.SHIELD_ON -> {
                                        // On: the shield is the layer. Off: the rules take
                                        // over if they are on, otherwise nothing filters.
                                        if (value) {
                                            setLayer(shield = true)
                                        } else if (state.values[Store.RULES_ACTIVE] == true) {
                                            setLayer(shield = false)
                                        } else {
                                            guarded(true) {
                                                Store.setBool(this, Store.SHIELD_ON, false)
                                                Store.setBool(this, Store.DNS_FILTER, false)
                                                GuardApp.stopFilter(this)
                                            }
                                        }
                                    }
                                    Store.VPN_LOCK -> guarded(!value) {
                                        if (value) claimSlot()
                                        Store.setBool(this, key, value)
                                        Policy.apply(this)
                                    }
                                    else -> guarded(!value) {
                                        Store.setBool(this, key, value)
                                        Policy.apply(this)
                                    }
                                }
                            }
                        },
                        onSetUpstream = { value ->
                            if (canEdit()) {
                                Store.setUpstream(this, value)
                                Policy.upstreamNotice = null
                                reload()
                            }
                        },
                        onToggleSkip = { pkg ->
                            if (canEdit()) guarded(pkg !in state.filterSkip) {
                                Store.toggleFilterSkip(this, pkg)
                                // The per-app list is fixed when the tunnel is made, so the
                                // filter is rebuilt with the new list at once.
                                runCatching {
                                    startService(
                                        android.content.Intent(this, DnsVpnService::class.java)
                                            .setAction(DnsVpnService.ACTION_RESTART)
                                    )
                                }
                                reload()
                            }
                        },
                        onBack = { screen = Screen.HOME },
                    )

                    Screen.NETWORK -> NetworkScreen(
                        state = state,
                        editable = canEdit(),
                        onToggle = { key, value ->
                            if (canEdit()) guarded(!value) {
                                Store.setBool(this, key, value)
                                applyPolicy()
                                reload()
                            }
                        },
                        onLockDnsOnly = { Store.setDnsLockOnly(this, true) },
                        onLockVpnOnly = { Store.setVpnLockOnly(this, true) },
                        onSetLocks = { on ->
                            if (canEdit()) {
                                guarded(!on) {
                                    // Freeze both as they are, then set them together.
                                    Store.setDnsLockOnly(this, true)
                                    Store.setVpnLockOnly(this, true)
                                    Store.setBool(this, Store.DNS_LOCK, on)
                                    Store.setBool(this, Store.VPN_LOCK, on)
                                    Policy.apply(this)
                                }
                            }
                        },
                        onBack = { screen = Screen.HOME },
                    )

                    Screen.ADVANCED -> AdvancedScreen(
                        state = state,
                        editable = canEdit(),
                        onToggle = { key, value ->
                            if (canEdit()) guarded(!value) {
                                Store.setBool(this, key, value)
                                applyPolicy()
                                reload()
                            }
                        },
                        onSetVpnPackage = { pkg ->
                            when {
                                !canEdit() -> "Locked. Unlock Device owner to change this."
                                pkg.isBlank() -> "No app was chosen."
                                else -> {
                                    Store.setVpnLockOnly(this, false)
                                    Store.setVpnPackage(this, pkg)
                                    val problem = Policy.setVpnTarget(this, pkg)
                                    if (problem == null) {
                                        if (pkg == packageName) GuardApp.startFilter(this)
                                        else GuardApp.stopFilter(this)
                                    }
                                    applyPolicy()
                                    reload()
                                    problem
                                }
                            }
                        },
                        onVpnLockOnly = {
                            if (canEdit()) {
                                Store.setVpnLockOnly(this, true)
                                Store.setBool(this, Store.VPN_LOCK, true)
                                applyPolicy()
                                reload()
                            }
                        },
                        onVpnOff = {
                            if (canEdit()) {
                                Store.setBool(this, Store.VPN_LOCK, false)
                                Store.setVpnLockOnly(this, false)
                                applyPolicy()
                                reload()
                            }
                        },
                        onSetDnsHost = { host ->
                            if (canEdit()) {
                                Store.setDnsLockOnly(this, false)
                                Store.setDnsMode(this, Store.DNS_MODE_HOST)
                                if (Rules.all(this).isNotEmpty() || Store.domains(this).isNotEmpty()) {
                                    toast("A DoT host answers before the tunnel, so your rules will stop working.")
                                }
                                val clean = Store.normalizeHost(host)
                                Store.setDnsHost(this, clean ?: host.trim().lowercase())
                                applyPolicy()
                                reload()
                            }
                        },
                        onSetDnsMode = { mode ->
                            if (canEdit()) {
                                Store.setDnsLockOnly(this, false)
                                Store.setDnsMode(this, mode)
                                applyPolicy()
                                reload()
                            }
                        },
                        onDnsLockOnly = {
                            if (canEdit()) {
                                Store.setDnsLockOnly(this, true)
                                Store.setBool(this, Store.DNS_LOCK, true)
                                applyPolicy()
                                reload()
                            }
                        },
                        onBack = { screen = Screen.HOME },
                    )

                    Screen.APPS -> AppsScreen(
                        apps = state.installedApps,
                        rules = state.appRules,
                        manual = state.blockedApps,
                        editable = canEdit(),
                        usageAllowed = state.usageAllowed,
                        onSave = { pkg, mode, rule ->
                            if (canEdit()) {
                                if (mode == BlockMode.ALWAYS) {
                                    Store.block(this, pkg)
                                    AppRules.clear(this, pkg)
                                } else {
                                    Store.unblock(this, pkg)
                                    AppRules.set(this, pkg, rule)
                                }
                                BlockEngine.reconcile(this)
                                TickReceiver.schedule(this)
                                reload()
                            }
                        },
                        onOpenUsageSettings = {
                            runCatching {
                                startActivity(android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            }
                        },
                        onBack = { screen = Screen.HOME },
                    )

                    Screen.PROTECT -> ProtectScreen(
                        apps = state.installedApps,
                        uninstallBlocked = state.protectedApps,
                        noClear = state.userControlApps,
                        refused = state.userControlRefused,
                        noClearNeedsGlobal = state.userControlNeedsGlobal,
                        noClearUnsupported = state.userControlUnsupported,
                        editable = canEdit(),
                        onToggleUninstall = { pkg, on ->
                            if (canEdit()) {
                                if (on) Store.protect(this, pkg) else Store.unprotect(this, pkg)
                                applyPolicy()
                                reload()
                            }
                        },
                        onToggleNoClear = { pkg, on ->
                            if (canEdit()) {
                                val next = Store.userControlApps(this).toMutableSet()
                                if (on) next.add(pkg) else next.remove(pkg)
                                Store.setUserControlApps(this, next)
                                applyPolicy()
                                reload()
                            }
                        },
                        onBack = { screen = Screen.HOME },
                    )

                    Screen.RULES -> RulesScreen(
                        global = rulesGlobal,
                        allRules = state.rules,
                        apps = state.installedApps,
                        editable = canEdit(),
                        dnsMode = state.dnsMode,
                        dnsLiveHost = state.dnsLiveHost,
                        dnsLocked = state.dnsLocked,
                        dnsLockOnly = state.dnsLockOnly,
                        onLockDns = {
                            if (canEdit()) {
                                // The pair that works: no DoT host, and the setting frozen.
                                Store.setDnsLockOnly(this, false)
                                Store.setDnsMode(this, Store.DNS_MODE_OFF)
                                Store.setBool(this, Store.DNS_LOCK, true)
                                applyPolicy()
                                reload()
                            }
                        },
                        rulesActive = state.values[Store.RULES_ACTIVE] ?: true,
                        filterLive = state.filterRunning,
                        onToggleRulesActive = { on ->
                            if (canEdit()) {
                                if (on) {
                                    setLayer(shield = false)
                                } else if (state.values[Store.SHIELD_ON] == true) {
                                    setLayer(shield = true)
                                } else {
                                    guarded(true) {
                                        Store.setBool(this, Store.RULES_ACTIVE, false)
                                        Store.setBool(this, Store.DNS_FILTER, false)
                                        GuardApp.stopFilter(this)
                                    }
                                }
                            }
                        },
                        excluded = state.excludedApps,
                        onToggleExcluded = { pkg ->
                            // Excluding an app takes the general rules off it, which is less
                            // protection, so it costs the password.
                            if (canEdit()) guarded(true) {
                                Store.toggleExcluded(this, pkg)
                                runCatching {
                                    startService(
                                        android.content.Intent(this, DnsVpnService::class.java)
                                            .setAction(DnsVpnService.ACTION_RESTART)
                                    )
                                }
                            }
                        },
                        onSwitchDnsOff = {
                            if (canEdit()) {
                                Store.setDnsLockOnly(this, false)
                                Store.setDnsMode(this, Store.DNS_MODE_OFF)
                                applyPolicy()
                                reload()
                            }
                        },
                        attribution = state.attribution,
                        attributionOk = state.attributionOk,
                        importResult = importMessage,
                        onBack = {
                            screen = Screen.HOME
                            importMessage = null
                        },
                        onOpenApp = { pkg ->
                            ruleApp = pkg
                            importMessage = null
                            screen = Screen.RULES_APP
                        },
                        onAdd = { action, scope, pattern ->
                            val normalized = Rules.normalizePattern(pattern)
                            if (normalized == null || !canEdit()) {
                                false
                            } else {
                                Rules.add(this, Rule(action, scope, normalized))
                                Policy.ensureDnsLockForRules(this)
                                applyPolicy()
                                reload()
                                true
                            }
                        },
                        onDelete = { rule ->
                            // Removing a block makes the phone less protected; adding one is free.
                            if (canEdit()) guarded(rule.action == Action.BLOCK) {
                                Rules.remove(this, rule)
                                reload()
                            }
                        },
                        onImport = { action ->
                            importScope = null
                            importAction = action
                            importLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
                        },
                    )

                    Screen.RULES_APP -> {
                        val pkg = ruleApp.orEmpty()
                        PerAppRulesScreen(
                            appLabel = state.installedApps.firstOrNull { it.first == pkg }?.second ?: pkg,
                            appPackage = pkg,
                            rules = state.rules.filter { it.scope == pkg },
                            editable = canEdit(),
                            importResult = importMessage,
                            onBack = {
                                screen = Screen.RULES
                                importMessage = null
                            },
                            onAdd = { action, pattern ->
                                val normalized = Rules.normalizePattern(pattern)
                                if (normalized == null || !canEdit() || pkg.isEmpty()) {
                                    false
                                } else {
                                    Rules.add(this, Rule(action, pkg, normalized))
                                    Policy.ensureDnsLockForRules(this)
                                    applyPolicy()
                                    reload()
                                    true
                                }
                            },
                            onDelete = { rule ->
                                if (canEdit()) {
                                    Rules.remove(this, rule)
                                    reload()
                                }
                            },
                            onImport = { action ->
                                importScope = pkg
                                importAction = action
                                importLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
                            },
                        )
                    }

                    Screen.LOG -> {
                        tick
                        LogScreen(
                            entries = RequestLog.snapshot().map {
                                LogEntryView(
                                    host = it.host,
                                    app = it.app,
                                    layer = it.layer,
                                    pattern = it.pattern,
                                    time = timeFormat.format(Date(it.time)),
                                )
                            },
                            blocked = RequestLog.blockedTotal.get(),
                            allowed = RequestLog.allowedTotal.get(),
                            onBack = { screen = Screen.HOME },
                            onClear = {
                                RequestLog.clear()
                                reload()
                            },
                        )
                    }
                }

                if (showNewAppAction) {
                    // The password is part of this dialog, not a second one behind it. It is
                    // shown from the start, so there is no path where a choice is written
                    // and no password was ever asked for.
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { showNewAppAction = false },
                        title = { androidx.compose.material3.Text(getString(R.string.new_app_action_title)) },
                        text = {
                            androidx.compose.foundation.layout.Column {
                                for (choice in listOf(
                                    Store.NEW_APP_OFF to getString(R.string.new_app_off),
                                    Store.NEW_APP_LOCK to getString(R.string.new_app_lock),
                                    Store.NEW_APP_BLOCK_FULL to getString(R.string.new_app_block_full),
                                    Store.NEW_APP_BLOCK to getString(R.string.new_app_block),
                                    Store.NEW_APP_REMOVE to getString(R.string.new_app_remove),
                                )) {
                                    androidx.compose.material3.TextButton(
                                        onClick = {
                                            newAppChoice = choice.first
                                            newAppError = null
                                        },
                                    ) {
                                        androidx.compose.material3.Text(
                                            choice.second + if (choice.first == newAppChoice) "  \u2190" else "",
                                            fontSize = 16.sp,
                                        )
                                    }
                                }
                                if (Pin.isSet(this@MainActivity)) {
                                    androidx.compose.material3.OutlinedTextField(
                                        value = newAppPassword,
                                        onValueChange = {
                                            newAppPassword = it
                                            newAppError = null
                                        },
                                        label = { androidx.compose.material3.Text(getString(R.string.password)) },
                                        singleLine = true,
                                    )
                                } else {
                                    androidx.compose.material3.Text(
                                        getString(R.string.no_password_set),
                                        fontSize = 12.sp,
                                    )
                                }
                                if (newAppError != null) {
                                    androidx.compose.material3.Text(
                                        newAppError ?: "",
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    if (newAppChoice.isEmpty()) {
                                        showNewAppAction = false
                                    } else if (!canEdit()) {
                                        newAppError = getString(R.string.unlock_first)
                                    } else {
                                        val problem = applyNewAppChoice(newAppChoice, newAppPassword)
                                        if (problem == null) {
                                            showNewAppAction = false
                                        } else {
                                            newAppError = problem
                                        }
                                    }
                                },
                            ) {
                                androidx.compose.material3.Text(getString(R.string.apply))
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyPolicy()
        GuardApp.startFilter(this)
        reload()
    }

    /** Leaving the app locks it again: the PIN is asked on the next open. */
    override fun onStop() {
        if (!isChangingConfigurations && Store.lockMechanism(this) == Store.MECH_PASSWORD) {
            Session.unlocked = false
        }
        super.onStop()
    }

    /**
     * Puts this app in the always-on VPN slot, which is what "runs as the VPN" means. It is
     * the one owner of the slot: whatever else was there is replaced, deliberately, by the
     * shield's own switch or its lock.
     */
    private fun claimSlot() {
        if (!Policy.isDeviceOwner(this)) return
        Store.setVpnLockOnly(this, false)
        if (Store.vpnPackage(this) != packageName) {
            Store.setVpnPackage(this, packageName)
            Policy.setVpnTarget(this, packageName)
        }
    }

    /**
     * The one place a weaker setting is committed. Turning protection on is free and
     * instant; turning it off costs the password, through the same lock the rest of the
     * app uses. Every switch and every removal goes through here, so a control added
     * later cannot quietly skip it.
     */
    /**
     * Writes the New apps choice and puts it into force. The password is checked here, at the
     * write, so no screen and no future caller can write this setting without it.
     * @return null when it was applied, or the problem to show.
     */
    private fun applyNewAppChoice(choice: String, password: String?): String? {
        if (Pin.isSet(this)) {
            if (password.isNullOrEmpty()) return getString(R.string.password_required)
            val problem = checkPassword(password)
            if (problem != null) return problem
        }
        Store.setNewAppAction(this, choice)
        // "New" means "arrived after this choice", so the list of what is already here is
        // taken now for the choices that hold an app.
        if (choice == Store.NEW_APP_LOCK || choice == Store.NEW_APP_REMOVE ||
            choice == Store.NEW_APP_BLOCK_FULL
        ) {
            NewApps.takeSnapshot(this)
        }
        Policy.apply(this)
        WatchService.sync(this)
        showNewAppAction = false
        newAppChoice = ""
        newAppPassword = ""
        newAppError = null
        reload()
        return null
    }

    private fun guarded(weakens: Boolean, action: () -> Unit) {
        if (!weakens || !Pin.isSet(this)) {
            action()
            reload()
            return
        }
        pendingOff = action
        askPassword = true
    }

    /** What the password prompt answers: null when the password was right. */
    private fun checkPassword(text: String): String? = when (val r = Pin.check(this, text)) {
        is Pin.Result.Ok -> null
        is Pin.Result.Wait -> "Too many tries. Try again in ${r.minutes} minutes."
        is Pin.Result.Wrong -> if (r.left > 0) "Wrong password. ${r.left} tries left." else "Wrong password."
        Pin.Result.NotSet -> null
        else -> "Wrong password."
    }

    /**
     * Reading the phone is binder work: the device policy, the package manager, the
     * policy read-back. It used to run on the main thread on every change, which is what
     * hung the app. One background thread does it, and only the assignment comes back.
     */
    private val loader = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile private var reloadQueued = false

    /**
     * One VPN, two layers, never both at once. Turning one on turns the other off in the
     * same action, and the row of the one that moved says why. With neither on the filter
     * stops, because there is nothing left for it to do.
     */
    private fun setLayer(shield: Boolean) {
        val rules = !shield
        Store.setBool(this, Store.SHIELD_ON, shield)
        Store.setBool(this, Store.RULES_ACTIVE, rules)
        // The service runs while either layer is on.
        Store.setBool(this, Store.DNS_FILTER, shield || rules)
        // Either layer needs this app in the always-on slot, or the filter cannot run.
        claimSlot()
        applyPolicy()
        if (shield || rules) GuardApp.startFilter(this) else GuardApp.stopFilter(this)
        // The mode is fixed when the tunnel is made.
        runCatching {
            startService(
                android.content.Intent(this, DnsVpnService::class.java)
                    .setAction(DnsVpnService.ACTION_RESTART)
            )
        }
        reload()
    }

    /** The policy writes run off the main thread, before the reload that follows them. */
    private fun applyPolicy() {
        loader.execute { runCatching { Policy.apply(this) } }
    }

    private fun reload() {
        if (reloadQueued) return
        reloadQueued = true
        loader.execute {
            val fresh = runCatching { loadState(this) }.getOrNull()
            runOnUiThread {
                reloadQueued = false
                if (fresh != null) {
                    state = fresh
                    loaded = true
                    CrashLog.started(this)
                }
            }
        }
    }

    private fun canEdit(): Boolean =
        Session.unlocked && Policy.isDeviceOwner(this) && !Store.isTimeLocked(this)

    /** One line in the app's own log, so the moment protection became real is recorded. */
    private fun logProtection(what: String) {
        RequestLog.add(
            LogEntry(
                time = System.currentTimeMillis(),
                host = what,
                app = "",
                layer = "protection",
                pattern = null,
            )
        )
    }

    /**
     * The wait follows the lock mechanism, and nothing else: a password releases it at
     * once, the time lock waits exactly as long as he set it for, and no lock means no
     * wait. The password itself is only asked for when the password is the mechanism.
     */
    private fun armTransfer() {
        if (!canEdit()) return
        val mechanism = Store.lockMechanism(this)
        if (mechanism == Store.MECH_PASSWORD && !Pin.isSet(this)) return
        val wait = if (mechanism == Store.MECH_TIME) Store.lockDurationMs(this) else 0L
        Store.setTransferReadyAt(this, System.currentTimeMillis() + wait)
        reload()
    }

    private fun copyComponent() {
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("Device owner admin", Policy.adminComponent(this)))
        toast(getString(R.string.copied))
    }

    private fun transferTo(component: String) {
        if (!Policy.isDeviceOwner(this)) return
        // No password, no handover: a device owner that can be given away by whoever
        // holds the phone is worse than no protection at all.
        if (!Pin.isSet(this)) return
        // Handing the phone to another app is a loosening step, so it obeys the lock
        // as well as the armed window.
        if (!canEdit()) return
        if (System.currentTimeMillis() < Store.transferReadyAt(this)) return
        val target = ComponentName.unflattenFromString(component) ?: return
        try {
            Policy.dpm(this).transferOwnership(Policy.admin(this), target, null)
            toast("Transfer requested")
        } catch (e: Exception) {
            toast("Transfer failed: ${e.javaClass.simpleName}")
        }
        reload()
    }

    private fun release() {
        if (!Policy.isDeviceOwner(this)) return
        if (!Pin.isSet(this)) return
        if (!canEdit()) return
        if (System.currentTimeMillis() < Store.transferReadyAt(this)) return
        try {
            val dpm = Policy.dpm(this)
            val admin = Policy.admin(this)
            runCatching { dpm.setAlwaysOnVpnPackage(admin, null, false) }
            dpm.clearDeviceOwnerApp(packageName)
            toast("Device owner released")
        } catch (e: Exception) {
            toast("Release failed: ${e.javaClass.simpleName}")
        }
        reload()
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }
}
