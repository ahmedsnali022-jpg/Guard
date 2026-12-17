package com.ahmed.guard

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ahmed.guard.ui.GuardScreen
import com.ahmed.guard.ui.GuardState
import com.ahmed.guard.ui.GuardTheme
import com.ahmed.guard.ui.loadState

/** Whether the PIN has been entered for this session. */
object Session {
    var unlocked by mutableStateOf(false)
}

class MainActivity : ComponentActivity() {

    private var state: GuardState by mutableStateOf(GuardState())

    /** Last crash, read once at launch; shown over the home screen. */
    private var crashText by mutableStateOf<String?>(null)

    private val vpnConsent =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) GuardApp.startFilter(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // loadState needs an attached context, so it cannot run in a field initializer.
        state = loadState(this)
        crashText = CrashLog.last(this)
        enableEdgeToEdge()
        Session.unlocked = !Pin.isSet(this)
        setContent {
            GuardTheme {
                GuardScreen(
                    state = state,
                    unlocked = Session.unlocked,
                    onUnlock = { pin ->
                        val result = Pin.check(this, pin)
                        if (result is Pin.Result.Ok) {
                            Session.unlocked = true
                            state = loadState(this)
                        }
                        result
                    },
                    onToggle = { key, value ->
                        if (canEdit()) {
                            Store.setBool(this, key, value)
                            Policy.apply(this)
                            if (key == Store.DNS_FILTER) {
                                if (value) GuardApp.startFilter(this) else GuardApp.stopFilter(this)
                            }
                            state = loadState(this)
                        }
                    },
                    onAddDomain = { input ->
                        val domain = Store.normalizeDomain(input)
                        if (domain == null || !canEdit()) {
                            false
                        } else {
                            Store.addDomains(this, listOf(domain))
                            state = loadState(this)
                            true
                        }
                    },
                    onRemoveDomain = { domain ->
                        if (canEdit()) {
                            Store.removeDomain(this, domain)
                            state = loadState(this)
                        }
                    },
                    onToggleProtected = { pkg, on ->
                        if (canEdit()) {
                            if (on) Store.protect(this, pkg) else Store.unprotect(this, pkg)
                            Policy.apply(this)
                            state = loadState(this)
                        }
                    },
                    onSetPin = { pin ->
                        if (pin.length >= 4) {
                            Pin.set(this, pin)
                            Session.unlocked = true
                            state = loadState(this)
                        }
                    },
                    onLockFor = { millis ->
                        if (canEdit()) {
                            Store.setLockUntil(this, System.currentTimeMillis() + millis)
                            state = loadState(this)
                        }
                    },
                    onCopyComponent = {
                        val clipboard = getSystemService(ClipboardManager::class.java)
                        clipboard.setPrimaryClip(ClipData.newPlainText("Guard admin", Policy.adminComponent(this)))
                        toast(getString(R.string.copied))
                    },
                    onRequestTransfer = {
                        if (canEdit()) {
                            Store.setTransferReadyAt(this, System.currentTimeMillis() + 60L * 60L * 1000L)
                            state = loadState(this)
                        }
                    },
                    onTransferTo = { component -> transferTo(component) },
                    onRelease = { release() },
                    crash = crashText,
                    onCopyCrash = {
                        val text = crashText ?: ""
                        getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("Guard crash", text))
                        toast(getString(R.string.copied))
                    },
                    onDismissCrash = {
                        CrashLog.clear(this)
                        crashText = null
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Policy.apply(this)
        GuardApp.startFilter(this)
        state = loadState(this)
    }

    /** Leaving the app locks it again: the PIN is asked on the next open. */
    override fun onStop() {
        if (!isChangingConfigurations && Pin.isSet(this)) Session.unlocked = false
        super.onStop()
    }

    private fun canEdit(): Boolean =
        Session.unlocked && Policy.isDeviceOwner(this) && !Store.isTimeLocked(this)

    private fun transferTo(component: String) {
        if (!Policy.isDeviceOwner(this)) return
        if (System.currentTimeMillis() < Store.transferReadyAt(this)) return
        val target = ComponentName.unflattenFromString(component) ?: return
        try {
            Policy.dpm(this).transferOwnership(Policy.admin(this), target, null)
            toast("Transfer requested")
        } catch (e: Exception) {
            toast("Transfer failed: ${e.javaClass.simpleName}")
        }
        state = loadState(this)
    }

    private fun release() {
        if (!Policy.isDeviceOwner(this)) return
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
        state = loadState(this)
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    /** Starts the filter after the one-time system consent dialog. */
    fun requestFilterConsent() {
        val consent = VpnService.prepare(this)
        if (consent != null) vpnConsent.launch(consent) else GuardApp.startFilter(this)
    }
}
