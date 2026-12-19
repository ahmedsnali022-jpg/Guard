import pathlib

p = pathlib.Path('/downloads/work/riegel/app/src/main/java/com/ahmed/guard/MainActivity.kt')
s = p.read_text()


def rep(old, new):
    global s
    assert s.count(old) == 1, (s.count(old), old[:90])
    s = s.replace(old, new)


# one layer at a time: the switch he touched decides, the other moves by itself
rep('''    /** The policy writes run off the main thread, before the reload that follows them. */''',
    '''    /**
     * One VPN, two layers, never both at once. Turning one on turns the other off in the
     * same action, and the row of the one that moved says why. With neither on, the
     * filter stops, because there is nothing left for it to do.
     */
    private fun setLayer(shield: Boolean) {
        val rules = !shield
        Store.setBool(this, Store.SHIELD_ON, shield)
        Store.setBool(this, Store.RULES_ACTIVE, rules)
        // The service runs while either layer is on.
        Store.setBool(this, Store.DNS_FILTER, shield || rules)
        if (shield) claimSlot()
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

    /** The policy writes run off the main thread, before the reload that follows them. */''')

# the shield screen's switch
rep('''                        onToggle = { key, value ->
                            if (canEdit()) guarded(!value) {
                                if ((key == Store.DNS_FILTER || key == Store.VPN_LOCK) && value) {
                                    claimSlot()
                                }
                                Store.setBool(this, key, value)
                                Policy.apply(this)
                                if (key == Store.DNS_FILTER) {
                                    if (value) GuardApp.startFilter(this) else GuardApp.stopFilter(this)
                                }
                            }
                        },
                        onSetUpstream''',
    '''                        onToggle = { key, value ->
                            if (canEdit()) {
                                when (key) {
                                    Store.SHIELD_ON -> {
                                        // On: the shield is the layer. Off: the rules take
                                        // over if they are on, otherwise nothing filters.
                                        if (value) guarded(false) { setLayer(shield = true) }
                                        else guarded(true) {
                                            if (state.values[Store.RULES_ACTIVE] == true) {
                                                setLayer(shield = false)
                                            } else {
                                                Store.setBool(this, Store.SHIELD_ON, false)
                                                Store.setBool(this, Store.DNS_FILTER, false)
                                                GuardApp.stopFilter(this)
                                                reload()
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
                        onSetUpstream''')

# the rules screen's switch
rep('''                        onToggleRulesActive = { on ->
                            if (canEdit()) {
                                guarded(!on) {
                                    Store.setBool(this, Store.RULES_ACTIVE, on)
                                    Policy.apply(this)
                                    // The rule set is fixed when the tunnel is made.
                                    runCatching {
                                        startService(
                                            android.content.Intent(this, DnsVpnService::class.java)
                                                .setAction(DnsVpnService.ACTION_RESTART)
                                        )
                                    }
                                }
                            }
                        },''',
    '''                        onToggleRulesActive = { on ->
                            if (canEdit()) {
                                if (on) guarded(false) { setLayer(shield = false) }
                                else guarded(true) {
                                    if (state.values[Store.SHIELD_ON] == true) {
                                        setLayer(shield = true)
                                    } else {
                                        Store.setBool(this, Store.RULES_ACTIVE, false)
                                        Store.setBool(this, Store.DNS_FILTER, false)
                                        GuardApp.stopFilter(this)
                                        reload()
                                    }
                                }
                            }
                        },''')

p.write_text(s)
print("ok MainActivity")
