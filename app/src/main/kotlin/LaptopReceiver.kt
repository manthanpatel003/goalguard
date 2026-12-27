package com.goalguard.app

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlin.concurrent.thread

/**
 * Commands from the owner's laptop over USB debugging. The manifest limits it to callers with the DUMP permission, which
 * the adb shell has and ordinary apps cannot get. The answer goes back as the broadcast's result.
 */
class LaptopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = Store(context)
        val now = System.currentTimeMillis()
        seenAt = now
        if (now - store.laptopSeen !in 0..SAVE_EVERY_MS) store.laptopSeen = now
        if (intent.action == "com.goalguard.app.STATUS") {
            // Reading a week of records can take a moment, so it stays off the main thread.
            val pending = goAsync()
            val week = intent.getBooleanExtra("week", false)
            thread {
                try {
                    pending.resultData = status(context.applicationContext, store, now, week).toJson()
                } catch (e: Exception) {
                    pending.resultData = "error: ${e.javaClass.simpleName}"
                } finally {
                    pending.finish()
                }
            }
            return
        }
        resultData = when (intent.action) {
            "com.goalguard.app.LIMITS" -> {
                val old = store.limits
                val new = Limits(
                    intent.getIntExtra("daily", old.dailyMin), intent.getIntExtra("session", old.sessionMin), intent.getIntExtra("break", old.breakMin),
                )
                val problem = new.problem
                if (problem == null && new != old) {
                    store.limits = new
                    store.noteLaptopChange("Limits set to ${formatDuration(new.dailyMs)} a day, ${formatDuration(new.sessionMs)} at a time, ${formatDuration(new.breakMs)} break", now)
                    Enforcer.apply(context, if (hasUsageAccess(context)) UsageReader(context).read() else Usage())
                }
                problem?.let { "error: $it" } ?: "daily=${new.dailyMin} session=${new.sessionMin} break=${new.breakMin}"
            }
            "com.goalguard.app.MESSAGE" -> decodeMessage(intent.getStringExtra("text64"))?.let {
                store.message = it
                store.noteLaptopChange("Reminder rewritten", now)
                "message=${it.length}"
            } ?: "error: The reminder must be 1 to $MESSAGE_MAX characters"
            // Website blocking by DNS. Turning it on gives the Accessibility access back.
            "com.goalguard.app.FILTER_ON" -> {
                val host = intent.getStringExtra("host") ?: WebFilter.DEFAULT_HOST
                WebFilter.turnOn(context, host)?.let { "error: $it" } ?: run {
                    // The ordinary service takes over the counting. It starts while the Accessibility access is still
                    // there, because once that is gone Android may refuse a start from the background.
                    MonitorService.start(context, takeOver = GuardService.running)
                    GuardService.retire(context)
                    store.noteLaptopChange("Website blocking turned on", now)
                    "filter=$host"
                }
            }
            "com.goalguard.app.FILTER_OFF" -> WebFilter.turnOff(context)?.let { "error: $it" } ?: run {
                store.noteLaptopChange("Website blocking turned off", now)
                "filter=off"
            }
            "com.goalguard.app.RELEASE" -> {
                val managed = Enforcer.isDeviceOwner(context)
                // Android stops the manager's own service with the role, so the ordinary one takes over the counting. It
                // starts while GoalGuard still manages the phone: afterwards Android may refuse a start from the background.
                if (managed) MonitorService.start(context, takeOver = true)
                Enforcer.release(context).also {
                    val released = managed && !Enforcer.isDeviceOwner(context)
                    if (released) store.noteLaptopChange("Full lock removed", now)
                    // Not released after all, so the manager's service goes on counting and the ordinary one leaves.
                    if (managed && !released) MonitorService.retire(context)
                }
            }
            else -> "error: unknown command"
        }
    }

    private fun status(context: Context, store: Store, now: Long, withWeek: Boolean): PhoneStatus = synchronized(lock) {
        val counting = hasUsageAccess(context)
        // The laptop asks every few seconds. One reader only looks at what happened since its last answer.
        val records = reader ?: UsageReader(context).also { reader = it }
        val usage = if (counting) records.read(now) else Usage()
        val limits = store.limits
        val owner = Enforcer.isDeviceOwner(context)
        PhoneStatus(
            version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
            now = now,
            limits = limits,
            usedMs = usage.usedMs,
            sessionUsedMs = LimitPolicy.session(usage.spans, now, limits).usedMs,
            inUse = usage.inForeground,
            block = store.block(now),
            breakUntil = store.breakUntil,
            resetAt = startOfDay(goalDay().plusDays(1)),
            counting = counting,
            watching = isWatching(Monitor.isRunning, context.getSystemService(PowerManager::class.java).isInteractive, now - Monitor.lookedAt),
            mode = protectionMode(owner, WebFilter.isWanted(context), GuardService.running),
            filter = store.filterHost,
            paused = WebFilter.isPaused(context),
            admin = Enforcer.isAdmin(context),
            missing = SetupStep.entries.filterNot { it.isDone(context) }.map { it.name },
            message = store.message,
            week = if (counting && withWeek) records.week(now).map { day -> day.usedMs?.let { it / MINUTE_MS } } else null,
            error = store.enforcementError,
        )
    }

    companion object {
        /** In memory, so a laptop that asks every few seconds does not wear the phone's storage. */
        @Volatile var seenAt = 0L
        private const val SAVE_EVERY_MS = 60_000L
        private val lock = Any()

        // A reader keeps only the application's context, which lives as long as the app does.
        @SuppressLint("StaticFieldLeak")
        private var reader: UsageReader? = null

        /** Read on the phone itself: are the switches on, is a cable in, and when did the laptop last ask. */
        fun link(context: Context): LaptopLink {
            val store = Store(context)
            fun on(name: String) = Settings.Global.getInt(context.contentResolver, name, 0) != 0
            val usb = try {
                ContextCompat.registerReceiver(context, null, IntentFilter("android.hardware.usb.action.USB_STATE"), ContextCompat.RECEIVER_NOT_EXPORTED)
            } catch (_: RuntimeException) {
                null
            }
            return LaptopLink(
                developer = on(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED),
                debugging = on(Settings.Global.ADB_ENABLED),
                cable = usb?.getBooleanExtra("connected", false) == true,
                seenAt = maxOf(seenAt, store.laptopSeen),
                change = store.laptopChange,
                changedAt = store.laptopChangedAt,
            )
        }
    }
}
