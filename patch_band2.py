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


GS = 'app/src/main/java/com/ahmed/guard/ui/GuardScreen.kt'

patch(GS, [
    (
        '    val upstream: String = "",',
        '    val upstream: String = "",\n'
        '    /** Apps the general rules do not apply to. */\n'
        '    val excludedApps: Set<String> = emptySet(),'
    ),
    (
        '        upstream = Store.upstream(ctx),',
        '        upstream = Store.upstream(ctx),\n        excludedApps = Store.excludedApps(ctx),'
    ),
    (
        '    SwitchRow(Store.DNS_FILTER, R.string.shield_switch, R.string.shield_switch_desc),',
        '    SwitchRow(Store.DNS_FILTER, R.string.shield_switch, R.string.shield_switch_desc),\n'
        '    SwitchRow(Store.RULES_ACTIVE, R.string.rules_active, R.string.rules_active_desc),'
    ),
    (
        '''    LazyColumn(modifier = modifier.fillMaxWidth()) {
        item {
            ActionRow(
                label = stringResource(R.string.import_settings_title),''',
        '''    LazyColumn(modifier = modifier.fillMaxWidth()) {
        item {
            // The one question he asked: what is filtering this phone right now. Read from
            // the phone, not from the stored switches, so it cannot claim what is not true.
            val running = state.filterRunning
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
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text(
                    big,
                    color = if (running) Good else Danger,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    small,
                    color = TextDim,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            FlatDivider()
        }
        item {
            ActionRow(
                label = stringResource(R.string.import_settings_title),'''
    ),
    (
        '''/** The one line the DNS Shield row on the home screen carries. */''',
        '''/** The DNS the filter is answering with, in the words he reads everywhere else. */
private fun dnsInUse(state: GuardState): String =
    if (state.upstream.isEmpty()) "the network's own DNS" else state.upstream

/** The one line the DNS Shield row on the home screen carries. */'''
    ),
])

patch('app/src/main/java/com/ahmed/guard/Policy.kt', [
    (
        '        Store.DNS_FILTER,\n        Store.VPN_LOCK,',
        '        Store.DNS_FILTER,\n        Store.RULES_ACTIVE,\n        Store.VPN_LOCK,'
    ),
])

patch('app/src/main/res/values/strings.xml', [
    (
        '    <string name="rules_precedence">',
        '    <string name="band_both">Active now: DNS Shield and Network rules</string>\n'
        '    <string name="band_shield">Active now: DNS Shield</string>\n'
        '    <string name="band_nothing">Nothing is filtering</string>\n'
        '    <string name="band_both_line">One tunnel. Per app rules decide first, then the general rules, then DNS %1$s. %2$d general, %3$d per app.</string>\n'
        '    <string name="band_shield_line">DNS %1$s. No network rules are set.</string>\n'
        '    <string name="band_nothing_line">Turn the shield on in DNS Shield to filter this phone.</string>\n'
        '    <string name="rules_active">Network rules</string>\n'
        '    <string name="rules_active_desc">With this on, the rules decide what this phone resolves. Off, the rules are kept but none of them applies, and the shield answers alone.</string>\n'
        '    <string name="rules_excluded">Excluded apps</string>\n'
        '    <string name="rules_excluded_note">An app here takes none of the general rules. Its own per app rules still apply.</string>\n'
        '    <string name="rules_excluded_none">No app is excluded.</string>\n'
        '    <string name="rules_precedence">'
    ),
    (
        "<string name=\"rules_precedence\">A per app rule decides first, then the rule for all apps, then the shield's DNS answer.</string>",
        "<string name=\"rules_precedence\">The app\\'s own rules decide first, then the general rules unless the app is excluded, then the shield\\'s DNS answer.</string>"
    ),
])
