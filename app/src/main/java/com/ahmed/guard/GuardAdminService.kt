package com.ahmed.guard

import android.app.admin.DeviceAdminService

/**
 * The device-owner service Android keeps bound.
 *
 * A device owner can declare a DeviceAdminService; the system finds it through the
 * DEVICE_ADMIN_SERVICE intent filter and holds a connection to it for as long as the
 * phone is running, which is what keeps this app out of the idle bucket and lets a
 * device owner receive broadcasts an ordinary background app no longer gets. It is
 * the difference between an app that is merely installed and one the system is
 * keeping alive on purpose.
 *
 * Everything the rules need is started from here, so the engine is up the moment
 * Android binds us rather than at the next alarm.
 */
class GuardAdminService : DeviceAdminService() {

    override fun onCreate() {
        super.onCreate()
        bound = true
        runCatching { Policy.apply(this) }
        runCatching { WatchService.sync(this) }
        runCatching { GuardApp.startFilter(this) }
    }

    override fun onDestroy() {
        bound = false
        super.onDestroy()
    }

    companion object {
        /** What the status screen shows: Android is holding the connection. */
        @Volatile
        var bound: Boolean = false
            private set

    }
}
