package app.gedachtgemacht.riegel

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat

/**
 * Lauscht, solange der Prozess lebt, auf neu installierte Apps.
 * Als Device Owner hält der Always-on-Filter den Prozess am Leben,
 * damit greift die Sperre direkt nach jeder Installation.
 */
class RiegelApp : Application() {

    private val packageWatcher = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val pkg = intent.data?.schemeSpecificPart ?: return
            if (pkg in Store.apps(context)) AppGuard.enforce(context, pkg)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        // Paket-Broadcasts kommen nur vom System, "exported" ist hier unkritisch.
        ContextCompat.registerReceiver(this, packageWatcher, filter, ContextCompat.RECEIVER_EXPORTED)
        Policy.apply(this)
    }
}
