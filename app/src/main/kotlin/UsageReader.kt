package com.goalguard.app

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import java.time.LocalDate

/** [usedMs] is null when Android no longer has records for that day. */
data class DayUsage(val date: LocalDate, val usedMs: Long?)

/**
 * [day] is the day this time belongs to, which matters for a reading taken right at the reset. [usedMs] counts that day
 * only. [spans] also hold the hours before it, because a session that began before the day did is still one session.
 */
data class Usage(
    val usedMs: Long = 0, val inForeground: Boolean = false, val spans: List<LongRange> = emptyList(), val day: LocalDate = goalDay(),
)

fun hasUsageAccess(context: Context): Boolean {
    val ops = context.getSystemService(AppOpsManager::class.java)
    val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    return mode == AppOpsManager.MODE_ALLOWED
}

/** Reads Instagram's foreground time from Android's own usage events, incrementally. Not thread-safe. */
class UsageReader(context: Context) {
    // The application's own context, so a reader may outlive the screen or receiver that made it.
    private val context: Context = context.applicationContext
    private val manager = this.context.getSystemService(UsageStatsManager::class.java)
    private val store = Store(this.context)
    private var tracker = ForegroundTracker(0)
    private var dayStart = -1L
    private var lastEvent = 0L
    private var rebuiltAt = 0L
    private var home: String? = null
    private var savedAt = 0L

    fun read(now: Long = System.currentTimeMillis()): Usage {
        val day = goalDay()
        val start = startOfDay(day)
        // Periodic full rebuild picks up any event that Android delivered late.
        if (start != dayStart || now < lastEvent || now - rebuiltAt !in 0..REBUILD_MS) {
            dayStart = start
            tracker = ForegroundTracker(start - LOOKBACK_MS)
            lastEvent = start - LOOKBACK_MS
            rebuiltAt = now
            home = findHome()
        }
        val events = manager.queryEvents(lastEvent + 1, now + 1)
        val e = UsageEvents.Event()
        while (events != null && events.hasNextEvent()) {
            events.getNextEvent(e)
            lastEvent = maxOf(lastEvent, e.timeStamp)
            toAppEvent(e)?.let(tracker::add)
        }
        val saved = store.spans
        val seen = tracker.spans(now)
        val spans = mergeSpans(seen, saved, start, now)
        // While Instagram is open the time grows with every look. Storage is written twice a minute at most, and at once
        // when Instagram closes, so a sudden switch-off loses half a minute and the battery is spared.
        if (spans != saved && (!tracker.inForeground || now - savedAt !in 0..SAVE_EVERY_MS)) {
            store.spans = spans
            savedAt = now
        }
        // Instagram opened at 2:56 and still open at 3:00 is four minutes into a session, not at its start.
        return Usage(spans.sumOf { it.last - it.first }, tracker.inForeground, mergeSpans(seen, saved, start - LOOKBACK_MS, now), day)
    }

    /**
     * The last seven days, oldest first, worked out from Android's own records. Nothing is saved. Today also counts what
     * GoalGuard saved itself, so its bar never shows less than today's total after a sudden switch-off.
     */
    fun week(now: Long = System.currentTimeMillis()): List<DayUsage> {
        val today = goalDay()
        val days = (6L downTo 0L).map(today::minusDays)
        val trackers = days.map { ForegroundTracker(startOfDay(it), startOfDay(it.plusDays(1))) }
        if (home == null) home = findHome()
        val events = manager.queryEvents(startOfDay(days.first()) - LOOKBACK_MS, now)
        var first = Long.MAX_VALUE
        val e = UsageEvents.Event()
        while (events != null && events.hasNextEvent()) {
            events.getNextEvent(e)
            first = minOf(first, e.timeStamp)
            toAppEvent(e)?.let { event -> trackers.forEach { it.add(event) } }
        }
        return days.mapIndexed { i, day ->
            DayUsage(day, when {
                day == today -> mergeSpans(trackers[i].spans(now), store.spans, startOfDay(day), now).sumOf { it.last - it.first }
                startOfDay(day) >= first -> trackers[i].usedMs(now)
                else -> null
            })
        }
    }

    private fun findHome(): String? = context.packageManager.resolveActivity(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY,
    )?.activityInfo?.packageName

    private fun toAppEvent(e: UsageEvents.Event): AppEvent? = when (e.eventType) {
        UsageEvents.Event.ACTIVITY_RESUMED -> when (e.packageName) {
            INSTAGRAM -> AppEvent(e.timeStamp, EventKind.RESUMED, e.className.orEmpty())
            home -> AppEvent(e.timeStamp, EventKind.ALL_STOPPED)
            else -> null
        }
        UsageEvents.Event.ACTIVITY_PAUSED ->
            if (e.packageName == INSTAGRAM) AppEvent(e.timeStamp, EventKind.PAUSED, e.className.orEmpty()) else null
        UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN, UsageEvents.Event.DEVICE_STARTUP ->
            AppEvent(e.timeStamp, EventKind.ALL_STOPPED)
        else -> null
    }

    private companion object {
        const val LOOKBACK_MS = 6 * 60 * 60 * 1000L
        const val REBUILD_MS = 5 * 60 * 1000L
        const val SAVE_EVERY_MS = 30_000L
    }
}
