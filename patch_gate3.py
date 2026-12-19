import pathlib

root = pathlib.Path('/downloads/work/riegel')
p = root / 'app/src/main/java/com/ahmed/guard/MainActivity.kt'
s = p.read_text()


def rep(old, new, n=1):
    global s
    assert s.count(old) == n, (s.count(old), old[:90])
    s = s.replace(old, new)


# ---------------------------------------------------------------- the one place
rep('''    /** Picks the APK for Install a build. Guard installs it itself, as the device owner. */
    private val picker = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val problem = com.ahmed.guard.Installer.install(this, uri)
        toast(problem ?: "Installing. The block comes back by itself.")
        reload()
    }

''', '')

rep('''    private fun reload() {''',
    '''    /**
     * The one place a weaker setting is committed. Turning protection on is free and
     * instant; turning it off costs the password, through the same lock the rest of the
     * app uses. Every switch and every removal goes through here, so nothing added later
     * can quietly skip it.
     */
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

    private fun reload() {''')

# the prompt, drawn once over every screen
rep('''                when (screen) {
                    Screen.HOME -> GuardScreen(''',
    '''                if (askPassword) {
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
                when (screen) {
                    Screen.HOME -> GuardScreen(''')

# ---------------------------------------------------------------- route every off through it
# home
rep('''                        onToggle = { key, value ->
                            if (canEdit()) {
                                // The shield runs as the VPN, and its lock belongs to it:
                                // both mean this app is the one in the always-on slot.
                                if ((key == Store.DNS_FILTER || key == Store.VPN_LOCK) && value) {
                                    claimSlot()
                                }
                                Store.setBool(this, key, value)
                                Policy.apply(this)
                                if (key == Store.DNS_FILTER) {
                                    if (value) GuardApp.startFilter(this) else GuardApp.stopFilter(this)
                                }
                                reload()
                            }
                        },''',
    '''                        onToggle = { key, value ->
                            if (canEdit()) {
                                guarded(!value) {
                                    // The shield runs as the VPN, and its lock belongs to it:
                                    // both mean this app is the one in the always-on slot.
                                    if ((key == Store.DNS_FILTER || key == Store.VPN_LOCK) && value) {
                                        claimSlot()
                                    }
                                    Store.setBool(this, key, value)
                                    Policy.apply(this)
                                    if (key == Store.DNS_FILTER) {
                                        if (value) GuardApp.startFilter(this) else GuardApp.stopFilter(this)
                                    }
                                }
                            }
                        },''')

# shield
rep('''                        onToggle = { key, value ->
                            if (canEdit()) {
                                if ((key == Store.DNS_FILTER || key == Store.VPN_LOCK) && value) {
                                    claimSlot()
                                }
                                Store.setBool(this, key, value)
                                Policy.apply(this)
                                if (key == Store.DNS_FILTER) {
                                    if (value) GuardApp.startFilter(this) else GuardApp.stopFilter(this)
                                }
                                reload()
                            }
                        },''',
    '''                        onToggle = { key, value ->
                            if (canEdit()) {
                                guarded(!value) {
                                    if ((key == Store.DNS_FILTER || key == Store.VPN_LOCK) && value) {
                                        claimSlot()
                                    }
                                    Store.setBool(this, key, value)
                                    Policy.apply(this)
                                    if (key == Store.DNS_FILTER) {
                                        if (value) GuardApp.startFilter(this) else GuardApp.stopFilter(this)
                                    }
                                }
                            }
                        },''')

# an app taken off the shield is one the filter no longer sees
rep('''                        onToggleSkip = { pkg ->
                            if (canEdit()) {
                                Store.toggleFilterSkip(this, pkg)''',
    '''                        onToggleSkip = { pkg ->
                            if (canEdit()) guarded(pkg !in state.filterSkip) {
                                Store.toggleFilterSkip(this, pkg)''')

# network
rep('''                    Screen.NETWORK -> NetworkScreen(
                        state = state,
                        editable = canEdit(),
                        onToggle = { key, value ->
                            if (canEdit()) {
                                Store.setBool(this, key, value)
                                Policy.apply(this)
                                reload()
                            }
                        },''',
    '''                    Screen.NETWORK -> NetworkScreen(
                        state = state,
                        editable = canEdit(),
                        onToggle = { key, value ->
                            if (canEdit()) {
                                guarded(!value) {
                                    Store.setBool(this, key, value)
                                    Policy.apply(this)
                                }
                            }
                        },''')

# advanced
rep('''                        onToggle = { key, value ->
                            if (canEdit()) {
                                Store.setBool(this, key, value)
                                Policy.apply(this)
                                reload()
                            }
                        },
                        onSetVpnPackage = { pkg ->''',
    '''                        onToggle = { key, value ->
                            if (canEdit()) {
                                guarded(!value) {
                                    Store.setBool(this, key, value)
                                    Policy.apply(this)
                                }
                            }
                        },
                        onSetVpnPackage = { pkg ->''')

# removals: unblocking an app, unprotecting one, deleting a blocking rule
rep('''                        onToggleBlocked = { pkg, on ->
                            if (canEdit()) {
                                if (on) Store.block(this, pkg) else Store.unblock(this, pkg)
                                Policy.apply(this)
                                reload()
                            }
                        },''',
    '''                        onToggleBlocked = { pkg, on ->
                            if (canEdit()) guarded(!on) {
                                if (on) Store.block(this, pkg) else Store.unblock(this, pkg)
                                Policy.apply(this)
                            }
                        },''')

rep('''                        onToggleProtected = { pkg, on ->
                            if (canEdit()) {
                                if (on) Store.protect(this, pkg) else Store.unprotect(this, pkg)
                                Policy.apply(this)
                                reload()
                            }
                        },''',
    '''                        onToggleProtected = { pkg, on ->
                            if (canEdit()) guarded(!on) {
                                if (on) Store.protect(this, pkg) else Store.unprotect(this, pkg)
                                Policy.apply(this)
                            }
                        },''')

rep('''                        onDelete = { rule ->
                            if (canEdit()) {
                                Rules.remove(this, rule)
                                reload()
                            }
                        },
                        onImport = { action ->
                            importScope = null''',
    '''                        onDelete = { rule ->
                            // Removing a block makes the phone less protected; adding one is free.
                            if (canEdit()) guarded(rule.action == Action.BLOCK) {
                                Rules.remove(this, rule)
                            }
                        },
                        onImport = { action ->
                            importScope = null''')

p.write_text(s)
print("ok MainActivity")
