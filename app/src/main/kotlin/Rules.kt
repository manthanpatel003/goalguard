package com.goalguard.app

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

const val INSTAGRAM = "com.instagram.android"
const val MINUTE_MS = 60_000L

/** A new day of Instagram starts at this hour, so staying up past midnight does not give a fresh hour. */
const val RESET_HOUR = 3

/** The day that [now] counts towards. Before [RESET_HOUR] that is still yesterday. */
fun goalDay(now: LocalDateTime = LocalDateTime.now()): LocalDate = now.minusHours(RESET_HOUR.toLong()).toLocalDate()

fun startOfDay(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long = day.atTime(RESET_HOUR, 0).atZone(zone).toInstant().toEpochMilli()

/** The owner's rules for Instagram. Only the laptop can change them. */
data class Limits(val dailyMin: Int = 60, val sessionMin: Int = 5, val breakMin: Int = 10) {
    val dailyMs: Long get() = dailyMin * MINUTE_MS
    val sessionMs: Long get() = sessionMin * MINUTE_MS
    val breakMs: Long get() = breakMin * MINUTE_MS

    /** How many whole sessions fit in a day, when that is a number small enough to draw. */
    val sessionsPerDay: Int? get() = if (sessionMin <= 0) null else (dailyMin / sessionMin).takeIf { dailyMin % sessionMin == 0 && it in 2..24 }

    /** Null when these limits make sense, otherwise what is wrong. */
    val problem: String? get() = when {
        dailyMin !in 1..1440 -> "Daily limit must be 1 to 1440 minutes"
        sessionMin !in 1..dailyMin -> "One session must be 1 minute up to the daily limit"
        breakMin !in 1..720 -> "The break must be 1 to 720 minutes"
        else -> null
    }
}

object DomainRules {
    /** Always blocked. Instagram's website is here because time spent in a browser is not counted. */
    val blocked = listOf("pornhub.com", "instagram.com")

    /** Harmless address that never exists, for checking that the lock and reminder work. */
    const val TEST_HOST = "test.goalguard.invalid"

    fun isBlocked(host: String): Boolean = matches(host, blocked + TEST_HOST)

    /** [address] is the text of a browser's address bar, which can also hold search words. */
    fun isBlockedAddress(address: String?): Boolean = address?.let(::hostOf)?.let(::isBlocked) == true

    /** A name a phone can use as its Private DNS provider: lower-case labels with dots between, as long as DNS allows. */
    fun isDnsHost(host: String): Boolean =
        host.length <= 253 && Regex("[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+").matches(host)

    fun hostOf(address: String): String? {
        val text = address.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        // Only a scheme at the very start is one, with or without a word like "view-source:" in front of it. A "://"
        // further on belongs to the page's own address.
        val authority = text.replaceFirst(SCHEME, "").takeWhile { it !in "/?#" }
        return authority.substringAfterLast('@').substringBefore(':').takeIf { '.' in it }
    }

    private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]*:)?[A-Za-z][A-Za-z0-9+.-]*://")

    private fun matches(host: String, domains: List<String>): Boolean {
        val h = host.trim().trimEnd('.').lowercase()
        return domains.any { h == it || h.endsWith(".$it") }
    }
}

/** Keeps whole sentences, or whole words when the first sentence is already too long. */
fun shorten(text: String, max: Int): String {
    if (text.length <= max) return text
    val end = text.take(max).indexOfLast { it in ".!?" }
    return if (end > 0) text.take(end + 1) else text.take(max - 1).substringBeforeLast(' ') + "…"
}

fun formatTime(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)

/** Rounded up to the next minute, so it is never too early. */
fun formatClock(ms: Long): String = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    .format(Instant.ofEpochMilli(ms + MINUTE_MS - 1).atZone(ZoneId.systemDefault()))

/** A past moment with its date, such as "27 Dec 2026, 9:14 PM". */
fun formatMoment(ms: Long): String = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

/** "0 min", "42 min", "1 h 5 min". Rounds down, like the timer. */
fun formatDuration(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        ms in 1 until 60_000 -> "Under 1 min"
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0L -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}

/** "in 5 h 12 min", "in 40 min", "in under a minute". Rounds up, so it is never too early. */
fun formatWait(ms: Long): String {
    val minutes = (ms + MINUTE_MS - 1) / MINUTE_MS
    return when {
        ms <= 0 -> "now"
        minutes <= 1 -> "in under a minute"
        minutes < 60 -> "in $minutes min"
        minutes % 60 == 0L -> "in ${minutes / 60} h"
        else -> "in ${minutes / 60} h ${minutes % 60} min"
    }
}

/** The hour of the daily reset as people say it: "3 AM". */
fun resetClock(): String = if (RESET_HOUR == 0) "midnight" else if (RESET_HOUR < 12) "$RESET_HOUR AM" else if (RESET_HOUR == 12) "noon" else "${RESET_HOUR - 12} PM"

enum class Block { NONE, BREAK, DAY }

/** The warning's small heading and, under it, when the wait ends. */
fun warningWords(website: Boolean, block: Block, breakUntil: Long): Pair<String, String?> = when {
    website -> "This website is blocked" to null
    block == Block.BREAK -> "Time for a break" to "Instagram opens again at ${formatClock(breakUntil)}."
    else -> "Instagram is finished for today" to "It opens again at ${resetClock()}."
}

/**
 * Whether the monitor counts as watching. With the screen off it rests for minutes on purpose, so there it only has to
 * be alive; with the screen on it must have looked recently.
 */
fun isWatching(running: Boolean, screenOn: Boolean, lookedAgoMs: Long): Boolean = running && (!screenOn || lookedAgoMs in 0..WATCHING_MS)

const val WATCHING_MS = 150_000L

/** Today's time in whole minutes, the way it is shown. Used and left are rounded together, so they always add up to the limit. */
fun shownUsedMs(usedMs: Long): Long = usedMs.coerceAtLeast(0) / MINUTE_MS * MINUTE_MS

fun shownLeftMs(usedMs: Long, limits: Limits): Long = (limits.dailyMs - shownUsedMs(usedMs)).coerceAtLeast(0)

/** A reminder as the paragraphs its writer typed. */
fun paragraphs(text: String): List<String> = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

/** [usedMs] is the current session so far. [breakUntil] is 0 unless a break is running. */
data class Session(val usedMs: Long, val breakUntil: Long)

object LimitPolicy {
    /**
     * Whether today gets its day lock now. Once set, the lock lasts until the next reset, even if the usage history later
     * becomes unreadable. Time that was read just before the reset belongs to [usageDay], which is then yesterday, and
     * must not lock the new day.
     */
    fun locksToday(usedMs: Long, usageDay: LocalDate, today: LocalDate, limits: Limits): Boolean =
        usageDay == today && usedMs >= limits.dailyMs

    /**
     * Splits today's use into sessions. Closing Instagram for less than a break continues the same session. A full session
     * starts a fixed break, and trying again during it does not make it longer.
     */
    fun session(spans: List<LongRange>, now: Long, limits: Limits): Session {
        var used = 0L
        var breakUntil = 0L
        var lastEnd = 0L
        for (span in spans) {
            var t = maxOf(span.first, breakUntil)
            if (t - lastEnd >= limits.breakMs) used = 0
            while (t < span.last) {
                val room = limits.sessionMs - used
                if (span.last - t < room) {
                    used += span.last - t
                    t = span.last
                } else {
                    breakUntil = t + room + limits.breakMs
                    used = 0
                    t = breakUntil
                }
            }
            lastEnd = maxOf(lastEnd, span.last)
        }
        return when {
            now < breakUntil -> Session(limits.sessionMs, breakUntil)
            now - lastEnd >= limits.breakMs -> Session(0, 0)
            else -> Session(used, 0)
        }
    }

    /**
     * How long the monitor may rest. With the screen off there is nothing to watch: the monitor looks again the moment it
     * comes on, and the long rest here is only a safety net. With [woken] true Android reports when Instagram opens, so
     * nothing has to be polled while it is closed. With [suspends] true a blocked Instagram can't open. An open one may be
     * noticed a little late, because its time is counted from the real start. In use, the next check falls on the moment
     * the time runs out.
     */
    fun restMs(inUse: Boolean, blocked: Boolean, leftMs: Long, screenOn: Boolean, woken: Boolean, suspends: Boolean = false): Long = when {
        !screenOn -> 60 * MINUTE_MS
        inUse && blocked -> 1_000
        inUse -> (leftMs + 50).coerceIn(200, 10_000)
        woken || suspends && blocked -> MINUTE_MS
        blocked -> 3_000
        // Never faster than while blocked: a session left with a second to spare would otherwise be polled every second.
        else -> leftMs.coerceIn(3_000, 15_000)
    }

    /** A saved break only counts while it could really be running, so a changed clock can't lock Instagram for long. */
    fun isOnBreak(breakUntil: Long, now: Long, limits: Limits): Boolean = breakUntil - now in 1..limits.breakMs
}

/**
 * When website blocking steps aside on a network, and when it comes back.
 *
 * Some networks refuse private DNS, and there the phone has no internet for as long as blocking is on. GoalGuard has no
 * internet access to find out with, so it goes by what Android reports. A network without internet for [PATIENCE_MS] gets
 * blocking out of its way. If the internet then returns, blocking is put back within seconds, because most often the
 * cause was something else: a sign-in page, a weak signal. Only a network that works without blocking and stops working
 * right after it returns is taken to refuse it, and is tried again less and less often.
 *
 * All times are milliseconds on a clock that stands still while the phone sleeps, like the monitor's own timer.
 */
class FilterFallback {
    /** Blocking has stepped aside on this network. */
    var relaxed = false
        private set

    /** When [due] wants to be called, or null while there is nothing to wait for. */
    var at: Long? = null
        private set

    private var works = false
    private var refused = 0
    private var backAt: Long? = null

    /** Another network, or none. Nothing is known about it yet. */
    fun reset() {
        relaxed = false
        at = null
        works = false
        refused = 0
        backAt = null
    }

    /** Android changed its mind on whether this network has internet. */
    fun verdict(works: Boolean, now: Long) {
        this.works = works
        at = when {
            // Stepped aside and the internet is back. Unless this network is known to refuse blocking, it returns now.
            relaxed -> if (works && refused == 0) minOf(at ?: Long.MAX_VALUE, now + SOON_MS) else at
            works -> null
            // Internet lost right after blocking came back is almost certainly its doing, so the wait is short.
            else -> now + if (justBack(now)) SHORT_PATIENCE_MS else PATIENCE_MS
        }
    }

    /** The time in [at] has come. With [wanted] false the owner has blocking turned off, and nothing steps aside. */
    fun due(now: Long, wanted: Boolean) {
        when {
            !wanted -> {
                relaxed = false
                at = null
                backAt = null
            }
            relaxed -> {
                // Blocking gets another try. If the internet is there now, losing it soon after will be its doing.
                relaxed = false
                backAt = if (works) now else null
                at = if (works) null else now + PATIENCE_MS
            }
            works -> at = null
            else -> {
                // After a long stretch of working, this network has shown that it accepts blocking.
                if (backAt != null) refused = if (justBack(now)) refused + 1 else 0
                relaxed = true
                backAt = null
                at = now + (RETRY_MS shl (refused - 1).coerceIn(0, 3)).coerceAtMost(MAX_RETRY_MS)
            }
        }
    }

    /** The owner turned blocking on, or a setting changed. A network that is already without internet starts its wait. */
    fun turnedOn(now: Long) {
        if (!relaxed && !works && at == null) at = now + PATIENCE_MS
    }

    private fun justBack(now: Long) = backAt?.let { now - it < HELD_MS } == true

    companion object {
        const val PATIENCE_MS = 20_000L
        const val SHORT_PATIENCE_MS = 8_000L
        const val SOON_MS = 5_000L
        const val RETRY_MS = 10 * MINUTE_MS
        const val MAX_RETRY_MS = 60 * MINUTE_MS

        /** Blocking that has run this long on a network without the internet failing is accepted there. */
        const val HELD_MS = 5 * MINUTE_MS
    }
}

/** Joins two records of the same day, counting overlapping time once. Only what lies between [from] and [to] counts. */
fun mergeSpans(a: List<LongRange>, b: List<LongRange>, from: Long, to: Long): List<LongRange> {
    val out = mutableListOf<LongRange>()
    for (span in (a + b).map { maxOf(it.first, from)..minOf(it.last, to) }.filter { it.last > it.first }.sortedBy { it.first }) {
        val last = out.lastOrNull()
        if (last != null && span.first <= last.last) out[out.lastIndex] = last.first..maxOf(last.last, span.last) else out += span
    }
    return out
}

enum class EventKind { RESUMED, PAUSED, ALL_STOPPED }

data class AppEvent(val time: Long, val kind: EventKind, val activity: String = "")

/** Adds up foreground time of one app between [dayStart] and [dayEnd]. Feed events in time order. */
class ForegroundTracker(private val dayStart: Long, private val dayEnd: Long = Long.MAX_VALUE) {
    private val resumed = mutableSetOf<String>()
    private var since = 0L
    private var total = 0L
    private val closed = mutableListOf<LongRange>()

    val inForeground: Boolean get() = resumed.isNotEmpty()

    fun add(event: AppEvent) {
        val was = inForeground
        when (event.kind) {
            EventKind.RESUMED -> resumed += event.activity
            EventKind.PAUSED -> resumed -= event.activity
            EventKind.ALL_STOPPED -> resumed.clear()
        }
        if (!was && inForeground) since = event.time
        if (was && !inForeground) {
            total += span(event.time)
            stretch(event.time)?.let(closed::add)
        }
    }

    fun usedMs(now: Long): Long = total + if (inForeground) span(now) else 0L

    /** Every stretch of use so far, oldest first. */
    fun spans(now: Long): List<LongRange> = if (inForeground) closed + listOfNotNull(stretch(now)) else closed

    private fun stretch(end: Long): LongRange? =
        (maxOf(since, dayStart)..minOf(end, dayEnd)).takeIf { it.last > it.first }

    private fun span(end: Long) = (minOf(end, dayEnd) - maxOf(since, dayStart)).coerceAtLeast(0L)
}
