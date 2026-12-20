package com.ahmed.guard

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.VpnService

class GuardApp : Application() {

    override fun onCreate() {
        CrashLog.install(this)
        super.onCreate()
        CrashLog.stage(this, "app start")
        // Applying the policy is a dozen binder calls into the device policy. Doing that
        // on the main thread at every process start is how the app came to hang before it
        // ever drew a screen, so it runs off the main thread and the screen comes up first.
        Thread({
            runCatching { Policy.apply(this) }
            CrashLog.stage(this, "policy applied")
            // Any start of this process, including Android bringing the app back after it
            // was killed, puts the watcher up again. Opening the screen is not what makes
            // the protection true.
            runCatching { WatchService.sync(this) }
            // The fast path for an arriving app belongs to the process, so it is up the
            // moment Guard is up, not only while the watcher service is alive.
            runCatching { NewApps.registerArrivalWatcher(this) }
            // And one sweep now, for an app that landed while this process was dead.
            runCatching { NewApps.poll(this) }
            runCatching { if (Store.bool(this, Store.DNS_FILTER, true)) startFilter(this) }
            CrashLog.stage(this, "watcher up")
        }, "guard-start").start()
    }

    companion object {
        /**
         * Starts the DNS filter. As device owner no consent dialog is needed when
         * the VPN is pinned as always-on; without it the system may still ask once.
         */
        fun startFilter(ctx: Context) {
            if (!Store.bool(ctx, Store.DNS_FILTER, true)) return
            // Only one app can hold the always-on VPN slot.
            if (Store.vpnPackage(ctx) != ctx.packageName) return
            if (VpnService.prepare(ctx) != null && !Policy.isDeviceOwner(ctx)) return
            runCatching { ctx.startService(Intent(ctx, DnsVpnService::class.java)) }
        }

        fun stopFilter(ctx: Context) {
            runCatching {
                ctx.startService(
                    Intent(ctx, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_STOP)
                )
            }
        }
    }
}
