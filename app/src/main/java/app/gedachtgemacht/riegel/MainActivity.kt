package app.gedachtgemacht.riegel

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import app.gedachtgemacht.riegel.ui.MainScreen
import app.gedachtgemacht.riegel.ui.RiegelTheme
import app.gedachtgemacht.riegel.ui.RiegelViewModel

class MainActivity : ComponentActivity() {

    private val vm: RiegelViewModel by viewModels()

    private val vpnConsent =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) startSoftFilter()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            RiegelTheme {
                MainScreen(
                    vm = vm,
                    onStartSoftFilter = { requestSoftFilter() },
                    onStopSoftFilter = { stopSoftFilter() },
                )
            }
        }
    }

    /** Wer die App verlässt, muss beim nächsten Öffnen wieder die PIN eingeben. */
    override fun onStop() {
        if (!isChangingConfigurations) vm.lockNow()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        Policy.apply(this)
    }

    /** Nur ohne Geräteverwaltung: Filter per normaler VPN-Zustimmung starten. */
    private fun requestSoftFilter() {
        val consent = VpnService.prepare(this)
        if (consent != null) vpnConsent.launch(consent) else startSoftFilter()
    }

    private fun startSoftFilter() {
        Store.setFilterWanted(this, true)
        startService(Intent(this, DnsVpnService::class.java))
    }

    private fun stopSoftFilter() {
        Store.setFilterWanted(this, false)
        startService(Intent(this, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_STOP))
    }
}
