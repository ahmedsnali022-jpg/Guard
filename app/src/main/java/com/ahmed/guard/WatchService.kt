package com.ahmed.guard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Keeps the app rules honest in the background. While any app has a daily budget
 * or an hours schedule, this runs a foreground service with a silent, low
 * importance notification and re-evaluates the rules every 45 seconds, so a
 * block lands on time instead of waiting for the app to be opened.
 */
class WatchService : Service() {

    companion object {
        private const val CHANNEL = "guard.watch"
        private const val ID = 41
        const val TICK_MS = 45_000L

        @Volatile
        var running = false
            private set

        fun needsWatch(ctx: Context): Boolean {
            val rules = AppRules.all(ctx).values
            return rules.any { it.mode == BlockMode.BUDGET || it.mode == BlockMode.SCHEDULE }
        }

        /** Starts or stops the watchdog to match what the rules need. */
        fun sync(ctx: Context) {
            val want = needsWatch(ctx) && Store.bool(ctx, Store.ENABLED, true)
            val intent = Intent(ctx, WatchService::class.java)
            if (want) {
                runCatching { ctx.startForegroundService(intent) }
                    .onFailure { Policy.watchError = "service start refused: ${it.javaClass.simpleName}" }
            } else {
                runCatching { ctx.stopService(intent) }
            }
        }
    }

    private var ticker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification: Notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("Guard is protecting")
            .setContentText("App rules are being checked")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true)
            .build()
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
            } else {
                startForeground(ID, notification)
            }
        }
        if (started.isFailure) {
            // The type was refused. Say so and let the alarm chain do the work.
            Policy.watchError = "foreground type refused: ${started.exceptionOrNull()?.javaClass?.simpleName}"
            stopSelf()
            return
        }
        running = true
        Policy.watchError = null
        startTicker()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) != null) return
        val channel = NotificationChannel(
            CHANNEL,
            "Guard protection",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps app rules checked in the background"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)
    }

    private fun startTicker() {
        if (ticker != null) return
        val t = Thread {
            while (running) {
                runCatching { BlockEngine.reconcile(this) }
                try {
                    Thread.sleep(TICK_MS)
                } catch (e: InterruptedException) {
                    return@Thread
                }
            }
        }
        t.isDaemon = true
        t.start()
        ticker = t
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!needsWatch(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        startTicker()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        ticker?.interrupt()
        ticker = null
        super.onDestroy()
    }
}
