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
 * blocking out of its way. If the internet then returns, blocking is put back soon, because most often the cause was
 * something else: a sign-in page, a weak signal, a blocking service that could not be reached for a moment. Soon is
 * seconds after the internet is back, but not within [SETTLE_MS] of its going: for that long Android does not look at
 * the blocking service again, and a try would fail on any network. A network is taken to refuse blocking only on two signs
 * together: the internet goes within seconds of blocking returning, and is back right after it steps aside again. Such
 * a network is tried again less and less often.
 *
 * What was learned is kept for each network. A phone moves between its Wi-Fi and its mobile data while both stay
 * connected, and blocking that started from nothing at every move could go on and off without end. Android reports only
 * the network in use, so for the one the phone has just left, leaving it is the sign: Android moves on when a network
 * loses its internet. Unless it moved to a network it likes better, as from mobile data to a Wi-Fi, which says nothing.
 * And a network that has internet although blocking was on all the while works with it.
 *
 * With the screen off there is nobody to block, and a phone without internet misses its messages. So then nothing is
 * waited for: blocking steps aside at the first word of no internet, and is not tried until the screen is on.
 *
 * All times are milliseconds on a clock that stands still while the phone sleeps, like the monitor's own timer.
 */
class FilterFallback {
    /** What is known about one network. */
    private class Net {
        var relaxed = false
        var at: Long? = null
        var works = false

        /** This connection has had internet at some time. Until then it may simply be too new to have shown it. */
        var met = false

        /** How many times in a row it has refused blocking. */
        var refused = 0

        /** How many times in a row the internet went within [HELD_MS] of blocking returning, whatever the cause. */
        var early = 0

        /**
         * When blocking last came back on here with the internet working: on this network's own try, or because the
         * phone moved here from a network where blocking was aside.
         */
        var backAt: Long? = null

        /** The internet was reported gone while blocking was on. If it comes back then, this network accepts blocking. */
        var lost = false

        /** When blocking stepped aside under suspicion. The internet coming back fast then proves the refusal. */
        var suspectAt: Long? = null

        /** When the internet was last found gone here with blocking on. See [SETTLE_MS]. */
        var goneAt: Long? = null
    }

    private var id: Any? = null
    private var rank = 0
    private var net = Net()

    /** Networks the phone has moved away from while blocking was aside on them, until their next try is due. */
    private val aside = HashMap<Any, Net>()

    /**
     * Networks the phone left while their internet was gone with blocking on, and when it went. Kept for
     * [SETTLE_MS]: coming back sooner, blocking would cost such a network its internet whatever it is like.
     */
    private val wentAt = HashMap<Any, Long>()

    /** When blocking last came back on, on whichever network. For a moment after that Android's word can be out of date. */
    private var onAt = 0L

    /** Blocking has stepped aside on this network. */
    val relaxed: Boolean get() = net.relaxed

    /** When [due] wants to be called, or null while there is nothing to wait for. */
    val at: Long? get() = net.at

    /**
     * Android's word on the network the phone uses: which one, and whether it has internet. With a null [id] the phone
     * uses none. [id] only has to tell networks apart. [rank] is higher for a kind of network that Android takes
     * whenever it has internet, whatever the state of the one it leaves: a Wi-Fi over mobile data.
     */
    fun network(id: Any?, works: Boolean, now: Long, rank: Int = 0) {
        if (id != this.id) move(id, works, now, rank)
        if (id != null) verdict(works, now)
    }

    private fun move(id: Any?, works: Boolean, now: Long, rank: Int) {
        val wasAside = net.relaxed
        this.id?.let { old ->
            val backAt = net.backAt
            if (!net.relaxed && backAt != null && now - backAt < HELD_MS) {
                when {
                    // Blocking has been on here for a while and the internet never went: this network works with it.
                    net.works && now - backAt >= STALE_MS -> accepted()
                    // Android likes the new network better, so the move says nothing about this one. Blocking was on
                    // here too short a time to know, and gets its try when the phone is back.
                    id != null && works && rank > this.rank -> relax(now, suspect = false)
                    // Left right after blocking came back on here. That counts like being told that the internet is gone.
                    else -> {
                        if (!net.lost) net.goneAt = now
                        stepAside(now)
                    }
                }
            }
            val goneAt = net.goneAt
            if (net.relaxed) aside[old] = net else if (net.lost && goneAt != null) wentAt[old] = goneAt
        }
        // A network whose next try has come due starts clean.
        aside.values.removeAll { (it.at ?: 0L) <= now }
        wentAt.values.removeAll { now - it >= SETTLE_MS }
        this.id = id
        this.rank = rank
        val known = id?.let(aside::remove)
        val went = id?.let(wentAt::remove)
        net = known ?: Net()
        when {
            // The internet went here less than a minute ago with blocking on, and the phone left before blocking had
            // stepped aside. Android does not look at the blocking service again before that minute is over, so
            // blocking stays aside here until then.
            known == null && wasAside && went != null -> {
                net.relaxed = true
                net.goneAt = went
                net.at = went + SETTLE_MS
            }
            // Nothing is held against this network. If blocking was aside where the phone came from, it comes back on by
            // the move itself, and if the internet works here now, losing it soon will be a sign.
            known == null -> if (wasAside) {
                onAt = now
                if (id != null && works) net.backAt = now
            }
            // Blocking was aside and stays aside. If the internet works here, verdict() looks at how soon that came.
            wasAside -> Unit
            // Blocking was on where the phone came from, and this network has internet all the same: it works with
            // blocking. Unless blocking has only just come on, when that word can date from before.
            works -> if (now - onAt >= STALE_MS) net = Net()
            // No internet here, and it is only now that blocking steps aside for this network.
            net.suspectAt != null -> net.suspectAt = now
        }
    }

    private fun verdict(works: Boolean, now: Long) {
        net.works = works
        if (works) net.met = true
        when {
            net.relaxed -> if (works) {
                val suspectAt = net.suspectAt
                net.suspectAt = null
                if (suspectAt != null && now - suspectAt <= CONFIRM_MS) {
                    // Gone right after blocking returned, back right after it stepped aside: this network refuses it.
                    net.refused++
                    net.early = 0
                    net.at = suspectAt + retryMs(net.refused)
                } else if (net.refused == 0) {
                    // Nothing is proven against this network, so blocking returns soon. Not before Android looks at
                    // the blocking service again, or the try would fail whatever the network is like.
                    val settled = net.goneAt?.let { it + SETTLE_MS } ?: now
                    net.at = minOf(net.at ?: Long.MAX_VALUE, maxOf(now + SOON_MS, settled))
                }
            }
            works -> {
                net.at = null
                // The internet came back with blocking on, so this network accepts it.
                if (net.lost) accepted()
            }
            // Told once more that there is no internet: the wait that is running is not started again.
            net.lost && net.at != null -> Unit
            else -> {
                net.lost = true
                net.goneAt = now
                // Internet lost within seconds of blocking coming back is almost certainly its doing, so the wait is short.
                net.at = now + if (justBack(now, PROMPT_MS)) SHORT_PATIENCE_MS else PATIENCE_MS
            }
        }
    }

    /** The time in [at] has come. With [wanted] false the owner has blocking turned off, and nothing steps aside. */
    fun due(now: Long, wanted: Boolean) {
        if (!wanted) return forget()
        if ((net.at ?: return) > now) return
        when {
            net.relaxed -> {
                // Blocking gets another try. If the internet is there now, losing it soon after will be its doing.
                net.relaxed = false
                net.suspectAt = null
                net.lost = !net.works
                if (!net.works) net.goneAt = now
                net.backAt = if (net.works) now else null
                net.at = if (net.works) null else now + PATIENCE_MS
                onAt = now
            }
            net.works -> net.at = null
            else -> stepAside(now)
        }
    }

    /** The owner turned blocking on, or a setting changed. A network that is already without internet starts its wait. */
    fun turnedOn(now: Long) {
        if (id == null || net.relaxed || net.works || net.at != null) return
        net.lost = true
        net.goneAt = now
        net.at = now + PATIENCE_MS
    }

    /** Blocking was turned off, or another service was chosen for it. What was learned no longer applies. */
    fun forget() {
        val old = net
        net = Net().also {
            it.works = old.works
            it.met = old.met
        }
        aside.clear()
        wentAt.clear()
    }

    /**
     * The screen is off: it went off just now, or Android reported on the network while it was off. A wait for the
     * internet ends at once, or after [GRACE_MS] on a connection so new that it has not had internet yet: most of
     * those have it a second later, and blocking then simply stays on. A try too young to have shown anything is put
     * off: until the next try on a network that
     * has refused blocking before, until the screen is on again on any other. And a try that has held is settled, so
     * that nothing that happens while the phone sleeps is held against a network. On this clock the internet going
     * an hour into the phone's sleep could not be told from the internet going seconds after blocking returned.
     */
    fun screenOff(now: Long) {
        if (id == null) return
        val backAt = net.backAt
        when {
            net.relaxed -> Unit
            net.at != null -> {
                val graceEnds = net.goneAt?.takeUnless { net.met }?.let { it + GRACE_MS }
                if (graceEnds == null || graceEnds <= now) stepAside(now) else net.at = minOf(net.at ?: graceEnds, graceEnds)
            }
            backAt == null -> Unit
            now - backAt < STALE_MS -> {
                net.relaxed = true
                net.backAt = null
                net.lost = false
                net.at = now + if (net.refused > 0) retryMs(net.refused) else 0
            }
            // Blocking has been on here for a while and the internet never went: this network works with it.
            net.works -> accepted()
        }
        // How soon the internet comes back cannot be told either while the phone sleeps, so that sign is given up.
        net.suspectAt = null
        aside.values.forEach { it.suspectAt = null }
    }

    /**
     * The screen is on. A wait that [screenOff] cut to [GRACE_MS] gets its full time back: somebody is using the
     * phone now, and a connection that is slow to show its internet should not cost them blocking.
     */
    fun screenOn() {
        val goneAt = net.goneAt ?: return
        // A connection that has not had internet yet has had no try either, so its wait was the long one.
        if (id != null && !net.relaxed && !net.met && net.at != null) net.at = goneAt + PATIENCE_MS
    }

    private fun stepAside(now: Long) {
        // Internet lost just inside a time still counts as inside it when the wait that followed is over.
        val prompt = justBack(now, PROMPT_MS + SHORT_PATIENCE_MS)
        val early = justBack(now, HELD_MS + PATIENCE_MS)
        // After a long stretch of working, this network has shown that it accepts blocking.
        if (net.backAt != null && !early) accepted()
        net.early = if (early) net.early + 1 else 0
        // The same early end several times over is proof enough, without waiting for the second sign.
        val proven = net.early >= MAX_EARLY
        if (proven) {
            net.refused++
            net.early = 0
        }
        // Only a loss within seconds points at blocking so clearly that the internet returning fast settles it. A
        // later one is as likely a weak signal, and three of those in a row are needed.
        relax(now, suspect = prompt && !proven)
    }

    private fun relax(now: Long, suspect: Boolean) {
        net.suspectAt = if (suspect) now else null
        net.relaxed = true
        net.backAt = null
        net.lost = false
        net.at = now + retryMs(net.refused)
    }

    private fun accepted() {
        net.refused = 0
        net.early = 0
        net.backAt = null
        net.lost = false
    }

    private fun justBack(now: Long, within: Long) = net.backAt?.let { now - it < within } == true

    private fun retryMs(refused: Int) = (RETRY_MS shl (refused - 1).coerceIn(0, 3)).coerceAtMost(MAX_RETRY_MS)

    companion object {
        const val PATIENCE_MS = 20_000L
        const val SHORT_PATIENCE_MS = 8_000L
        const val SOON_MS = 5_000L

        /**
         * For a minute after it could not reach the blocking service, Android does not look at it again. Measured on
         * Android 16: blocking set again 26 seconds after one failed look cost the internet again, on a network with
         * nothing wrong with it. Set 66 seconds after, it held.
         */
        const val SETTLE_MS = 65_000L
        const val RETRY_MS = 10 * MINUTE_MS
        const val MAX_RETRY_MS = 60 * MINUTE_MS

        /** With the screen off, how long a new connection gets to show that it has internet. Measured: 1 to 2 seconds. */
        const val GRACE_MS = 4_000L

        /** The internet going this soon after blocking came back is taken to be its doing. Measured: 4 to 5 seconds. */
        const val PROMPT_MS = 30_000L

        /** Blocking that has run this long on a network without the internet failing is accepted there. */
        const val HELD_MS = 2 * MINUTE_MS

        /** The internet returning this soon after blocking stepped aside was held back by the blocking. */
        const val CONFIRM_MS = 30_000L

        /** This many tries in a row that ended early count as a refusal, even without the second sign. */
        const val MAX_EARLY = 3

        /** Android needs some seconds to notice that blocking has cost a network its internet. Until then its word is old. */
        const val STALE_MS = 10_000L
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
