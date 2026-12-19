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
        /** How long to sleep before the next check. Near zero work when nothing is due. */
        private const val IDLE_MS = 15 * 60_000L
        private const val RUNNING_APP_MS = 5_000L

        /** How often to look while the screen is on and some app has a daily budget. */
        private const val BUDGET_WATCH_MS = 10_000L

        @Volatile
        private var wakeRequested = false

        private fun screenOn(ctx: Context): Boolean = runCatching {
            ctx.getSystemService(android.os.PowerManager::class.java)?.isInteractive == true
        }.getOrDefault(false)

        fun nextWait(ctx: Context): Long {
            val rules = AppRules.all(ctx)
            val budgeted = rules.filterValues { it.mode == BlockMode.BUDGET }.keys
            // A minute limit only matters while the screen is on, and an app coming to
            // the front has to be noticed within seconds, so the sleep is short then
            // and long while the screen is off. The event itself carries its own time,
            // so a pass that arrives a few seconds late still counts exactly.
            if (budgeted.isNotEmpty() && screenOn(ctx)) {
                return if (budgetedInForeground(ctx, budgeted)) RUNNING_APP_MS else BUDGET_WATCH_MS
            }
            val scheduled = rules.filterValues { it.mode == BlockMode.SCHEDULE }.values
            val untilBoundary = nextBoundaryMs(scheduled)
            val forRules = if (untilBoundary != null) {
                // Wake at the window edge, then re-check shortly after in case the
                // alarm landed a little early.
                untilBoundary.coerceIn(5_000L, IDLE_MS) + 2_000L
            } else {
                IDLE_MS
            }
            // Watching for new apps means looking at the package list this often.
            return if (NewApps.watching(ctx)) minOf(forRules, NewApps.POLL_MS) else forRules
        }

        /** Feeds the usage clock from the system's own events, then answers who is in front. */
        private fun trackUsage(ctx: Context, packages: Set<String>): Boolean {
            val usm = ctx.getSystemService(android.app.usage.UsageStatsManager::class.java) ?: return false
            val end = System.currentTimeMillis()
            // Ten minutes back, so a pass that arrives late still sees the real
            // foreground events. Each event carries its own time, so a wide window
            // cannot invent time that did not pass.
            val events = runCatching { usm.queryEvents(end - 600_000L, end) }.getOrNull() ?: return false
            val event = android.app.usage.UsageEvents.Event()
            var last: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                when (event.eventType) {
                    android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED -> {
                        last = event.packageName
                        if (packages.contains(event.packageName)) {
                            UsageClock.markForeground(ctx, event.packageName)
                        }
                    }
                    android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED,
                    android.app.usage.UsageEvents.Event.ACTIVITY_STOPPED -> {
                        if (packages.contains(event.packageName)) {
                            UsageClock.markBackground(ctx, event.packageName)
                        }
                    }
                    android.app.usage.UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                        for (pkg in packages) UsageClock.markBackground(ctx, pkg)
                        last = null
                    }
                }
            }
            return last != null && packages.contains(last)
        }

        private fun budgetedInForeground(ctx: Context, packages: Set<String>): Boolean {
            val usm = ctx.getSystemService(android.app.usage.UsageStatsManager::class.java) ?: return false
            val end = System.currentTimeMillis()
            val events = runCatching { usm.queryEvents(end - 90_000L, end) }.getOrNull() ?: return false
            val event = android.app.usage.UsageEvents.Event()
            var last: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED) {
                    last = event.packageName
                }
            }
            return last != null && packages.contains(last)
        }

        /** Milliseconds until the next window edge for any schedule, or null. */
        private fun nextBoundaryMs(rules: Collection<com.ahmed.guard.AppRule>): Long? {
            if (rules.isEmpty()) return null
            val cal = java.util.Calendar.getInstance()
            val nowMin = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
            var best: Long? = null
            for (rule in rules) {
                for (edge in intArrayOf(rule.start, rule.end)) {
                    var delta = edge - nowMin
                    if (delta <= 0) delta += 24 * 60
                    val ms = delta * 60_000L
                    if (best == null || ms < best) best = ms
                }
            }
            return best
        }

        @Volatile
        var running = false
            private set

        /** When this run of the watcher started, for the status screen. */
        @Volatile
        var startedAt: Long = 0L
            private set

        /**
         * The watcher is the rules engine, not a helper for app rules. It has to be up
         * whenever Guard owns the phone, whether or not the app has been opened and
         * whether or not any app rule exists; otherwise the protection only exists
         * while the screen is on, which is exactly what he saw.
         */
        fun needsWatch(ctx: Context): Boolean =
            Policy.isDeviceOwner(ctx) && Store.bool(ctx, Store.ENABLED, true)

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
            .setContentTitle("Device owner is protecting")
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
        startedAt = System.currentTimeMillis()
        Policy.watchError = null
        // Every restart is a fresh chance for a restriction to be missing, so the whole
        // device policy is put back and then read back from the phone, never assumed.
        runCatching { Policy.apply(this) }
        runCatching { Policy.refresh(this) }
        // The list of what was already here is taken when the watcher starts, never
        // when an app arrives, so an app that has already landed cannot be written
        // into it and mistaken for an old one.
        runCatching { NewApps.ensureSnapshot(this) }
        registerInstallWatcher()
        registerScreenWatcher()
        startTicker()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) != null) return
        val channel = NotificationChannel(
            CHANNEL,
            "Device owner protection",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps app rules checked in the background"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)
    }

    /** The runtime receiver, which is the only way PACKAGE_ADDED reaches Guard. */
    private var installReceiver: PackageReceiver? = null

    private fun registerInstallWatcher() {
        if (installReceiver != null) return
        val filter = android.content.IntentFilter(Intent.ACTION_PACKAGE_ADDED)
            .apply { addDataScheme("package") }
        val receiver = PackageReceiver()
        // Android 14 wants the flag named. A refusal here used to be swallowed, which
        // left only the 15 second poll; now it is said out loud and the poll carries on.
        val ok = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                val ignored = registerReceiver(receiver, filter)
                ignored
            }
            true
        }.getOrElse {
            Policy.watchError = "Install watcher: ${it.javaClass.simpleName} ${it.message.orEmpty()}".trim()
            false
        }
        if (ok) installReceiver = receiver
    }

    /** The screen coming on is when a limited app can come to the front, so look at once. */
    private var screenReceiver: android.content.BroadcastReceiver? = null

    private fun registerScreenWatcher() {
        if (screenReceiver != null) return
        val filter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                wakeRequested = true
            }
        }
        runCatching { registerReceiver(receiver, filter) }.onSuccess { screenReceiver = receiver }
    }

    /** Sleeps in short slices so a screen-on is acted on at once instead of after a long wait. */
    private fun sleepFor(ms: Long) {
        var left = ms
        while (running && left > 0L) {
            if (wakeRequested) break
            val slice = minOf(left, 5_000L)
            Thread.sleep(slice)
            left -= slice
        }
        wakeRequested = false
    }

    private fun startTicker() {
        if (ticker != null) return
        val t = Thread {
            while (running) {
                // First, before anything that can take time: the safety net for an app
                // that arrived while the service was down or asleep. The runtime
                // receiver is what catches an install while the service is up.
                runCatching { NewApps.poll(this) }
                val rules = AppRules.all(this)
                val budgeted = rules.filterValues { it.mode == BlockMode.BUDGET }.keys
                if (budgeted.isNotEmpty()) runCatching { trackUsage(this, budgeted) }
                runCatching { BlockEngine.reconcile(this) }
                val wait = nextWait(this)
                try {
                    sleepFor(wait)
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

    /**
     * Swiping the app away must not stop the rules: the watcher is the rules engine.
     * START_STICKY plus this explicit restart request is what keeps it up.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (needsWatch(this)) {
            runCatching {
                startForegroundService(Intent(this, WatchService::class.java))
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        running = false
        startedAt = 0L
        // Killed by the system, or by Android deciding the app is idle: the rules stop
        // being checked, so the alarm chain is asked to bring the watcher back. The
        // service is also START_STICKY, so Android usually restarts it by itself.
        if (needsWatch(this)) runCatching { TickReceiver.schedule(this) }
        ticker?.interrupt()
        ticker = null
        installReceiver?.let { runCatching { unregisterReceiver(it) } }
        installReceiver = null
        screenReceiver?.let { runCatching { unregisterReceiver(it) } }
        screenReceiver = null
        super.onDestroy()
    }
}
