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


# ---------------------------------------------------------------- no installer, no window
(root / 'app/src/main/java/com/ahmed/guard/Installer.kt').unlink()

patch('app/src/main/java/com/ahmed/guard/PackageReceiver.kt', [
    (
        '''        val installed = intent.getStringExtra(Installer.EXTRA_INSTALLED)
        if (installed != null) {
            Installer.onResult(
                context,
                intent.getIntExtra(
                    android.content.pm.PackageInstaller.EXTRA_STATUS,
                    android.content.pm.PackageInstaller.STATUS_FAILURE,
                ),
                intent.getStringExtra(android.content.pm.PackageInstaller.EXTRA_STATUS_MESSAGE),
                installed,
            )
            return
        }
''',
        ''
    ),
])

patch('app/src/main/java/com/ahmed/guard/ui/GuardScreen.kt', [
    (
        '''        if (state.values[Store.BLOCK_ALL_INSTALLS] == true) {
            // The way in while installs are refused: Guard installs its own build itself.
            item {
                ActionRow(
                    label = stringResource(R.string.install_build_title),
                    sub = stringResource(R.string.install_build_sub),
                    info = stringResource(R.string.install_build_hint),
                    action = stringResource(R.string.install_build_action),
                    enabled = editable,
                    onClick = onOpenInstaller,
                )
            }
        }
''',
        ''
    ),
    (
        '    onOpenInstaller: () -> Unit = {},\n',
        ''
    ),
    (
        '    onOpenInstaller: () -> Unit,\n',
        ''
    ),
    (
        '                onOpenInstaller = onOpenInstaller,\n',
        ''
    ),
    # the row says what turning it off costs
    (
        '''                Text(
                    statusText,
                    color = androidx.compose.animation.animateColorAsState(''',
        '''                if (value && Policy.gatedOff(row.key)) {
                    // Said on the row itself, so the prompt is never a surprise.
                    Text(
                        stringResource(R.string.off_needs_password),
                        color = TextDim,
                        fontSize = 12.sp,
                    )
                }
                Text(
                    statusText,
                    color = androidx.compose.animation.animateColorAsState('''
    ),
    (
        'internal fun PasswordPromptDialog(',
        'internal fun PasswordPromptDialog('
    ),
    (
        'private fun PasswordPromptDialog(',
        'internal fun PasswordPromptDialog('
    ),
])

patch('app/src/main/res/values/strings.xml', [
    (
        '    <string name="install_build_title">Install a build</string>',
        '    <string name="off_needs_password">Turning this off needs the password.</string>\n'
        '    <string name="install_build_title">Install a build</string>'
    ),
])

# ---------------------------------------------------------------- one list, in code
patch('app/src/main/java/com/ahmed/guard/Policy.kt', [
    (
        '''    fun stateOf(ctx: Context, key: String): Enforced {''',
        '''    /**
     * Every switch whose off direction leaves the phone less protected. It is the one list:
     * a switch added later either goes in here, or it is a switch whose off costs nothing.
     * Turning any of these ON is never gated.
     */
    private val GATED_OFF = setOf(
        Store.ENABLED,
        Store.DNS_FILTER,
        Store.VPN_LOCK,
        Store.DNS_LOCK,
        Store.VPN_LOCKDOWN,
        Store.FULL_TUNNEL,
        Store.BLOCK_ALL_INSTALLS,
        Store.BLOCK_SIDELOAD,
        Store.HIDE_STORES,
        Store.BLOCK_ALL_UNINSTALL,
        Store.BLOCK_APPS_CONTROL,
        Store.BLOCK_USERS,
        Store.BLOCK_SAFE_MODE,
        Store.BLOCK_FACTORY_RESET,
        Store.BLOCK_DEV_OPTIONS,
        Store.BLOCK_TETHERING,
        Store.BLOCK_CLOCK,
        Store.HIDE_BLOCKED,
    )

    /** Turning this switch off needs the password. */
    fun gatedOff(key: String): Boolean = key in GATED_OFF

    fun stateOf(ctx: Context, key: String): Enforced {'''
    ),
])
