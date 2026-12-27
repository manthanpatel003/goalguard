package com.goalguard.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private const val TAG = "GoalGuard"
private const val CHANNEL_STATUS = "status"

/**
 * Counts Instagram time and applies the limit. Runs inside [OwnerService] when GoalGuard manages the phone,
 * otherwise inside [GuardService], or in [MonitorService] while that is off.
 * With [woken] true the guard calls [wake] when Instagram opens, so it can rest the rest of the time and save battery.
 * With [suspends] true Android keeps a blocked Instagram shut, so only its opening has to be noticed.
 * It never holds the phone awake: its timer stands still while the phone sleeps.
 */
class Monitor(private val context: Context, private val woken: Boolean, private val suspends: Boolean = false) {
    private val thread = HandlerThread("monitor").apply { start() }
    private val handler = Handler(thread.looper)
    private val reader = UsageReader(context)
    private val filter = WebFilter(context, handler)
    private var lastIntervention = 0L
    private var wokenAt = -WAKE_GAP_MS
    private var wasBlocked = false

    /** True while Instagram is being timed, so further events need no work. */
    @Volatile private var timing = false
    @Volatile private var again = false

    private val look = Runnable { tick() }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) {
                handler.post(filter::screenOff)
            } else {
                check()
                handler.post(filter::screenOn)
            }
        }
    }

    fun start() {
        running.incrementAndGet()
        context.registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
        filter.start()
        check()
    }

    fun stop() {
        running.decrementAndGet()
        context.unregisterReceiver(screen)
        filter.stop()
        thread.quit()
    }

    /** Called from the main thread for events from Instagram. */
    fun wake() {
        val now = SystemClock.elapsedRealtime()
        if (timing || now - wokenAt < WAKE_GAP_MS) return
        wokenAt = now
        // Android's usage record can follow a moment after the event, so it looks twice.
        again = true
        check()
    }

    private fun check() {
        handler.removeCallbacks(look)
        handler.post(look)
    }

    private fun tick() {
        handler.removeCallbacks(look)
        var rest = 3_000L
        try {
            val awake = context.getSystemService(PowerManager::class.java).isInteractive
            val access = hasUsageAccess(context)
            val usage = if (access) reader.read() else Usage()
            val block = Enforcer.apply(context, usage)
            val store = Store(context)
            val now = System.currentTimeMillis()
            val limits = store.limits
            val left = minOf(limits.sessionMs - LimitPolicy.session(usage.spans, now, limits).usedMs, limits.dailyMs - usage.usedMs)
            if (!usage.inForeground) Widgets.refresh(context, access, usage.usedMs)
            // Where the reminder may not open over Instagram, a notification said when Instagram returns. That time has come.
            if (wasBlocked && block == Block.NONE) clearReminder(context)
            wasBlocked = block != Block.NONE
            // Without usage access nothing is counted, and outside the full lock that ends the limit. The owner is told once.
            if (access != store.counting) {
                if (access) clearNotCounting(context) else notifyNotCounting(context, shut = suspends)
                store.counting = access
            }
            lookedAt = now
            timing = awake && usage.inForeground
            rest = LimitPolicy.restMs(timing, block != Block.NONE, left, awake, woken, suspends)
            // Instagram returns on time after a break. Under the full lock also with the screen off: a shut Instagram
            // shows no notifications, and the break must not last until the phone is next picked up.
            if (block == Block.BREAK && (awake || suspends)) rest = minOf(rest, (store.breakUntil - now).coerceAtLeast(500))
            if (timing && block != Block.NONE) intervene()
        } catch (e: RuntimeException) {
            Log.e(TAG, "Monitor check failed", e) // The last look goes stale, which Home and the laptop report.
        }
        if (again && !timing) rest = 1_000
        again = false
        handler.postDelayed(look, rest)
    }

    private fun intervene() {
        val now = System.currentTimeMillis()
        if (now - lastIntervention in 0..2_500) return
        lastIntervention = now
        if (GuardService.stopInstagram()) return
        // Opened behind the lock screen, so the owner's words are the first thing seen after unlocking.
        val delay = if (Enforcer.lockScreen(context)) 700L else 0L
        Handler(Looper.getMainLooper()).postDelayed({ showReminder(context, website = false) }, delay)
    }

    companion object {
        private const val WAKE_GAP_MS = 2_000L
        private val running = AtomicInteger(0)

        /** True while a monitor is alive in this app. */
        val isRunning: Boolean get() = running.get() > 0

        /**
         * When a monitor last looked. Kept in memory and not in storage: it is written many times a minute, and a
         * closed app has, correctly, never looked.
         */
        @Volatile var lookedAt = 0L
            private set
    }
}

/**
 * Fallback while Accessibility access is off. Android requires a notification for this service and lists it under active apps,
 * so it ends as soon as [GuardService] can do the counting without either.
 */
class MonitorService : Service() {
    private var monitor: Monitor? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        createChannels(this)
        goForeground()
        monitor = Monitor(this, woken = false).also { it.start() }
        main.postDelayed(::warnIfGuardDied, 20_000)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scheduleReset(this)
        if (!takingOver && (GuardService.running || Enforcer.isDeviceOwner(this))) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Once more on every start. A notification posted before notifications were allowed never shows, and a start
        // that Android refused in the background succeeds as soon as GoalGuard is opened.
        goForeground()
        return START_STICKY
    }

    private fun goForeground() {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val status = Notification.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("GoalGuard is watching your limits")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, status, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(1, status)
            inForeground = true
            clearStopped(this)
        } catch (e: RuntimeException) {
            // Android can refuse this when it restarts the service by itself. The count goes on for as long as the
            // phone lets it, and the owner is told, because without the notification it may be closed at any time.
            Log.e(TAG, "Android refused to keep the monitor in front", e)
            if (!inForeground) notifyStopped(this)
        }
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        inForeground = false
        monitor?.stop()
        monitor = null
        super.onDestroy()
    }

    /** Android does not reconnect the guard after the app was stopped, and its switch still looks on. */
    private fun warnIfGuardDied() {
        if (!GuardService.running && Store(this).guardWanted) notifyGuardOff(this)
    }

    companion object {
        fun createChannels(context: Context) = context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_STATUS, "Protection status", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_ALERT, "Reminders", NotificationManager.IMPORTANCE_HIGH),
            ),
        )

        /**
         * With [takeOver] true the guard or the phone's manager is handing the counting over. The service then starts
         * while they still run, because once they are gone Android may refuse a start from the background.
         */
        fun start(context: Context, takeOver: Boolean = false) {
            if (takeOver) takingOver = true
            if (!takingOver && (GuardService.running || Enforcer.isDeviceOwner(context))) return // Android keeps those running itself.
            try {
                context.startForegroundService(Intent(context, MonitorService::class.java))
            } catch (e: RuntimeException) {
                // Not allowed from the background. If the monitor was closed, only opening GoalGuard brings it back.
                // A phone that was set up from the laptop never went through the app's own setup, and is told as well.
                Log.w(TAG, "Android refused a background start", e)
                if (!inForeground && (Store(context).onboarded || hasUsageAccess(context))) notifyStopped(context)
            }
        }

        /** Only stops a service that already showed its notification; one still starting leaves by itself in onStartCommand. */
        fun retire(context: Context) {
            takingOver = false
            if (inForeground) context.stopService(Intent(context, MonitorService::class.java))
        }

        @Volatile private var inForeground = false

        /** Set by a hand-over, so the service may run beside the guard or the manager until they are gone. */
        @Volatile private var takingOver = false

        fun scheduleReset(context: Context) {
            val pending = PendingIntent.getBroadcast(
                context, 0, Intent(context, ResetReceiver::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, startOfDay(goalDay().plusDays(1)) + 1_000, pending,
            )
        }
    }
}

/** Re-checks today's rules now. Runs without the service, so a reset never depends on it. */
private fun BroadcastReceiver.refresh(context: Context) {
    val access = hasUsageAccess(context)
    val usage = if (access) UsageReader(context).read() else Usage()
    Enforcer.apply(context, usage)
    MonitorService.scheduleReset(context)
    MonitorService.start(context)
    // The widgets show the new day now, and not only when the monitor next looks. A week of records takes a moment to read.
    val pending = goAsync()
    thread {
        try {
            Widgets.refresh(context.applicationContext, access, usage.usedMs)
        } catch (e: RuntimeException) {
            Log.w(TAG, "The widgets could not be redrawn", e)
        } finally {
            pending.finish()
        }
    }
}

class ResetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = refresh(context)
}

class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> refresh(context)
        }
    }
}
