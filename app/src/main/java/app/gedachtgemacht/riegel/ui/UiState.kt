package app.gedachtgemacht.riegel.ui

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.gedachtgemacht.riegel.AppGuard
import app.gedachtgemacht.riegel.DnsVpnService
import app.gedachtgemacht.riegel.Pin
import app.gedachtgemacht.riegel.Policy
import app.gedachtgemacht.riegel.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class InstalledApp(val pkg: String, val label: String)

class RiegelViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx: Context get() = getApplication()

    // Immer gesperrt starten: ohne PIN zeigt der LockScreen "PIN festlegen".
    var unlocked by mutableStateOf(false)
        private set
    var pinIsSet by mutableStateOf(Pin.isSet(ctx))
        private set

    var deviceOwner by mutableStateOf(Policy.isDeviceOwner(ctx))
        private set
    var locked by mutableStateOf(Store.isLocked(ctx))
        private set
    var lockdown by mutableStateOf(Store.lockdown(ctx))
        private set

    var storesBlocked by mutableStateOf(Store.storesBlocked(ctx))
        private set

    var blockedApps by mutableStateOf(Store.apps(ctx).toList().sorted())
        private set
    var blockedDomains by mutableStateOf(Store.domains(ctx).toList().sorted())
        private set

    var installed by mutableStateOf<List<InstalledApp>>(emptyList())
        private set
    var loadingApps by mutableStateOf(false)
        private set

    fun refresh() {
        deviceOwner = Policy.isDeviceOwner(ctx)
        locked = Store.isLocked(ctx)
        lockdown = Store.lockdown(ctx)
        storesBlocked = Store.storesBlocked(ctx)
        pinIsSet = Pin.isSet(ctx)
        blockedApps = Store.apps(ctx).toList().sorted()
        blockedDomains = Store.domains(ctx).toList().sorted()
    }

    fun softFilterRunning(): Boolean = DnsVpnService.running

    // PIN

    fun tryUnlock(pin: String): Pin.Result {
        val r = Pin.check(ctx, pin)
        if (r is Pin.Result.Ok || r is Pin.Result.NotSet) unlocked = true
        return r
    }

    fun setPin(pin: String) {
        Pin.set(ctx, pin)
        pinIsSet = true
        unlocked = true
    }

    fun lockNow() {
        unlocked = false
    }

    // Riegel

    fun changeLocked(on: Boolean) {
        Store.setLocked(ctx, on)
        locked = on
        Policy.apply(ctx)
    }

    fun changeLockdown(on: Boolean) {
        Store.setLockdown(ctx, on)
        lockdown = on
        Policy.apply(ctx)
    }

    fun changeStoresBlocked(on: Boolean) {
        Store.setStoresBlocked(ctx, on)
        storesBlocked = on
        Policy.apply(ctx)
    }

    // Listen

    fun addApps(packages: Collection<String>) {
        Store.addApps(ctx, packages)
        blockedApps = Store.apps(ctx).toList().sorted()
        Policy.apply(ctx)
    }

    fun removeApp(pkg: String) {
        Store.removeApp(ctx, pkg)
        blockedApps = Store.apps(ctx).toList().sorted()
        AppGuard.release(ctx, pkg)
        Policy.apply(ctx)
    }

    fun addDomains(domains: Collection<String>) {
        Store.addDomains(ctx, domains)
        blockedDomains = Store.domains(ctx).toList().sorted()
        Policy.apply(ctx)
    }

    fun removeDomain(domain: String) {
        Store.removeDomain(ctx, domain)
        blockedDomains = Store.domains(ctx).toList().sorted()
        Policy.apply(ctx)
    }

    fun labelFor(pkg: String): String =
        installed.firstOrNull { it.pkg == pkg }?.label ?: pkg

    fun loadInstalled() {
        if (loadingApps || installed.isNotEmpty()) return
        loadingApps = true
        viewModelScope.launch {
            val apps = withContext(Dispatchers.Default) {
                val pm = ctx.packageManager
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    .asSequence()
                    .filter { it.packageName != ctx.packageName }
                    .filter { !AppGuard.isProtected(ctx, it.packageName) }
                    .filter { isLaunchable(pm, it) }
                    .map { InstalledApp(it.packageName, pm.getApplicationLabel(it).toString()) }
                    .distinctBy { it.pkg }
                    .sortedBy { it.label.lowercase() }
                    .toList()
            }
            installed = apps
            loadingApps = false
        }
    }

    private fun isLaunchable(pm: PackageManager, info: ApplicationInfo): Boolean {
        val user = (info.flags and ApplicationInfo.FLAG_SYSTEM) == 0
        return user || pm.getLaunchIntentForPackage(info.packageName) != null
    }

    /** Notausgang: Geräteverwaltung abgeben, danach ist die App normal deinstallierbar. */
    fun emergencyRelease() {
        Policy.relinquish(ctx)
        refresh()
    }
}
