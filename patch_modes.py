import pathlib

root = pathlib.Path('/downloads/work/riegel')


def patch(path, pairs):
    p = root / path
    s = p.read_text()
    for old, new in pairs:
        assert s.count(old) == 1, (path, s.count(old), old[:70])
        s = s.replace(old, new)
    p.write_text(s)
    print("ok", path)


patch('app/src/main/java/com/ahmed/guard/Store.kt', [
    (
        '''    /** The rule layer on or off, independent of the shield. */
    const val RULES_ACTIVE = "rules_active"''',
        '''    /** The rule layer on or off. One layer runs at a time, never both. */
    const val RULES_ACTIVE = "rules_active"

    /** The shield layer on or off. Turning it on turns the rules off, and the reverse. */
    const val SHIELD_ON = "shield_on"'''
    ),
])

patch('app/src/main/java/com/ahmed/guard/Policy.kt', [
    (
        '        Store.DNS_FILTER,\n        Store.RULES_ACTIVE,',
        '        Store.DNS_FILTER,\n        Store.SHIELD_ON,\n        Store.RULES_ACTIVE,'
    ),
    (
        '''        if (key == Store.BLOCK_STORE_INSTALLS || key == Store.AUTO_REMOVE_NEW) {
            return if (wanted && WatchService.running) Enforced.YES else Enforced.NO
        }''',
        '''        if (key == Store.BLOCK_STORE_INSTALLS || key == Store.AUTO_REMOVE_NEW) {
            return if (wanted && WatchService.running) Enforced.YES else Enforced.NO
        }
        // The two layers are what the running filter is doing, not a restriction.
        if (key == Store.SHIELD_ON || key == Store.RULES_ACTIVE) {
            return if (wanted && DnsVpnService.running) Enforced.YES else Enforced.NO
        }'''
    ),
])

GS = 'app/src/main/java/com/ahmed/guard/ui/GuardScreen.kt'

patch(GS, [
    (
        '    SwitchRow(Store.DNS_FILTER, R.string.shield_switch, R.string.shield_switch_desc),',
        '    SwitchRow(Store.SHIELD_ON, R.string.shield_switch, R.string.shield_switch_desc),'
    ),
    # the band: three honest states
    (
        '''            val running = state.filterRunning
            val rulesOn = state.values[Store.RULES_ACTIVE] ?: true
            val general = state.rules.count { it.scope == null }
            val perApp = state.rules.count { it.scope != null }
            val big = when {
                running && rulesOn && general + perApp > 0 -> stringResource(R.string.band_both)
                running -> stringResource(R.string.band_shield)
                else -> stringResource(R.string.band_nothing)
            }
            val small = when {
                running && rulesOn && general + perApp > 0 ->
                    stringResource(R.string.band_both_line, dnsInUse(state), general, perApp)
                running -> stringResource(R.string.band_shield_line, dnsInUse(state))
                else -> stringResource(R.string.band_nothing_line)
            }''',
        '''            val running = state.filterRunning
            val shieldOn = state.values[Store.SHIELD_ON] ?: true
            val rulesOn = state.values[Store.RULES_ACTIVE] == true
            val general = state.rules.count { it.scope == null }
            val perApp = state.rules.count { it.scope != null }
            val big = when {
                running && rulesOn -> stringResource(R.string.band_rules)
                running && shieldOn -> stringResource(R.string.band_shield)
                else -> stringResource(R.string.band_nothing)
            }
            val small = when {
                running && rulesOn ->
                    stringResource(R.string.band_rules_line, general, perApp)
                running && shieldOn -> stringResource(R.string.band_shield_line, dnsInUse(state))
                else -> stringResource(R.string.band_nothing_line)
            }'''
    ),
    # each layer's switch says why the other one is the one running
    (
        '''                } else if (row.key == Store.DNS_FILTER) {''',
        '''                } else if (row.key == Store.SHIELD_ON && !value && state.values[Store.RULES_ACTIVE] == true) {
                    stringResource(R.string.layer_rules_running) to TextDim
                } else if (row.key == Store.RULES_ACTIVE && !value && state.values[Store.SHIELD_ON] == true) {
                    stringResource(R.string.layer_shield_running) to TextDim
                } else if (row.key == Store.DNS_FILTER) {'''
    ),
])

patch('app/src/main/res/values/strings.xml', [
    (
        '    <string name="band_both">Active now: DNS Shield and Network rules</string>',
        '    <string name="band_rules">Active now: Network rules</string>\n'
        '    <string name="layer_rules_running">Network rules is the layer running</string>\n'
        '    <string name="layer_shield_running">DNS Shield is the layer running</string>'
    ),
    (
        '    <string name="band_both_line">One tunnel. Per app rules decide first, then the general rules, then DNS %1$s. %2$d general, %3$d per app.</string>',
        '    <string name="band_rules_line">%1$d general rules, %2$d per app. The app\\'s own rules decide first, then the general ones.</string>'
    ),
    (
        "<string name=\"rules_precedence\">The app\\'s own rules decide first, then the general rules unless the app is excluded, then the shield\\'s DNS answer.</string>",
        "<string name=\"rules_precedence\">The app\\'s own rules decide first, then the general rules unless the app is excluded.</string>"
    ),
])
