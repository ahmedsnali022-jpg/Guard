package com.ahmed.guard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Whether Android is allowed to freeze Guard in the background.
 *
 * His phone is an Infinix, and XOS freezes background apps harder than stock
 * Android. The watcher surviving the night depends on this, so the app asks for
 * the exemption with the system's own dialog and shows the answer plainly.
 */
object Power {

    /** The exemption is in force right now, as the phone reports it. */
    fun exempt(ctx: Context): Boolean = runCatching {
        ctx.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(ctx.packageName) == true
    }.getOrDefault(false)

    /** The system dialog for this one app. Falls back to the exemption list. */
    fun request(ctx: Context) {
        val asked = runCatching {
            ctx.startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${ctx.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        if (asked.isFailure) {
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
