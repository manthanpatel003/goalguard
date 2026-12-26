package com.goalguard.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RulesTest {
    private val min = 60_000L

    @Test fun `domain and subdomains match`() {
        for (h in listOf("pornhub.com", "www.pornhub.com", "a.b.PORNHUB.com", "pornhub.com.")) assertTrue(h, DomainRules.isBlocked(h))
    }

    @Test fun `lookalikes do not match`() {
        for (h in listOf("notpornhub.com", "pornhub.com.example.org", "pornhub.co", "")) assertFalse(h, DomainRules.isBlocked(h))
    }

    @Test fun `blocked pages are found in a browser address`() {
        for (a in listOf("pornhub.com", "https://www.pornhub.com/view?x=1", "m.pornhub.com/a b".replace(" ", "%20"), "pornhub.com:443/", "http://a@pornhub.com", DomainRules.TEST_HOST)) {
            assertTrue(a, DomainRules.isBlockedAddress(a))
        }
    }

    @Test fun `searches and other pages never lock the screen`() {
        for (a in listOf(null, "", "pornhub", "is pornhub.com blocked", "google.com/search?q=pornhub.com", "example.com/pornhub.com", "example.com/@pornhub.com", "Search or type URL", "about:blank")) {
            assertFalse("$a", DomainRules.isBlockedAddress(a))
        }
    }

    @Test fun `instagram website is always blocked`() {
        assertTrue(DomainRules.isBlockedAddress("https://www.instagram.com/reels/"))
    }

    private val limits = Limits()

    @Test fun `defaults are one hour a day and five minutes at a time`() {
        assertEquals(Limits(dailyMin = 60, sessionMin = 5, breakMin = 10), limits)
        assertNull(limits.problem)
        for (bad in listOf(Limits(0), Limits(60, 0), Limits(10, 11), Limits(60, 5, 0), Limits(1441))) assertNotNull("$bad", bad.problem)
    }

    @Test fun `day ends exactly at the daily limit and stays over that day only`() {
        assertFalse(LimitPolicy.isDayOver(60 * min - 1, null, "2026-01-02", limits))
        assertTrue(LimitPolicy.isDayOver(60 * min, null, "2026-01-02", limits))
        assertTrue(LimitPolicy.isDayOver(0, "2026-01-02", "2026-01-02", limits))
        assertFalse(LimitPolicy.isDayOver(0, "2026-01-01", "2026-01-02", limits))
    }

    private fun session(now: Long, vararg spans: LongRange) = LimitPolicy.session(spans.toList(), now, limits)

    @Test fun `a full session starts a break that ends on time`() {
        val s = 100 * min
        assertEquals(Session(5 * min - 1, 0), session(s + 5 * min - 1, s..s + 5 * min - 1))
        assertEquals(Session(5 * min, s + 15 * min), session(s + 5 * min, s..s + 5 * min))
        assertEquals(s + 15 * min, session(s + 15 * min - 1, s..s + 5 * min).breakUntil)
        assertEquals(Session(0, 0), session(s + 15 * min, s..s + 5 * min))
    }

    @Test fun `closing briefly continues the session and a real break resets it`() {
        val s = 100 * min
        assertEquals(s + 7 * min + 10 * min, session(s + 7 * min, s..s + 3 * min, s + 5 * min..s + 7 * min).breakUntil)
        assertEquals(Session(2 * min, 0), session(s + 15 * min, s..s + 3 * min, s + 13 * min..s + 15 * min))
        assertEquals(Session(3 * min, 0), session(s + 12 * min, s..s + 3 * min))
        assertEquals(Session(0, 0), session(s + 13 * min, s..s + 3 * min))
    }

    @Test fun `trying during a break does not extend it or use the next session`() {
        val s = 100 * min
        val tries = arrayOf(s..s + 5 * min, s + 8 * min..s + 8 * min + 500, s + 14 * min..s + 14 * min + 500)
        assertEquals(s + 15 * min, session(s + 14 * min + 500, *tries).breakUntil)
        assertEquals(Session(min, 0), session(s + 16 * min, *tries, s + 15 * min..s + 16 * min))
    }

    @Test fun `a changed clock cannot keep a break running`() {
        assertTrue(LimitPolicy.isOnBreak(10 * min, 5 * min, limits))
        assertFalse(LimitPolicy.isOnBreak(10 * min, 10 * min, limits))
        assertFalse(LimitPolicy.isOnBreak(500 * min, 5 * min, limits))
    }

    @Test fun `monitor rests unless Instagram is in use`() {
        fun rest(inUse: Boolean = false, blocked: Boolean = false, left: Long = 5 * min, screenOn: Boolean = true, woken: Boolean = true) =
            LimitPolicy.restMs(inUse, blocked, left, screenOn, woken)
        assertEquals(min, rest())
        assertEquals(5 * min, rest(screenOn = false))
        assertEquals(10_000, rest(inUse = true))
        assertEquals(1_250, rest(inUse = true, left = 1_200))
        assertEquals(200, rest(inUse = true, left = -5_000))
        assertEquals(1_000, rest(inUse = true, blocked = true))
        assertEquals(15_000, rest(woken = false))
        assertEquals(3_000, rest(woken = false, blocked = true))
    }

    @Test fun `as the phone's manager it rests longer but never past the limit`() {
        fun rest(inUse: Boolean = false, blocked: Boolean = false, left: Long = 5 * min) =
            LimitPolicy.restMs(inUse, blocked, left, screenOn = true, woken = false, suspends = true)
        assertEquals(15_000, rest())
        assertEquals(4_000, rest(left = 4_000))
        assertEquals(1_000, rest(left = 0))
        assertEquals(min, rest(blocked = true))
        assertEquals(1_250, rest(inUse = true, left = 1_200))
    }

    @Test fun `a long message is cut between sentences or words`() {
        assertEquals("Stop. Go home.", shorten("Stop. Go home.", 20))
        assertEquals("Stop. Go home.", shorten("Stop. Go home. Close this now.", 20))
        assertEquals("think about…", shorten("think about your family", 15))
        assertTrue(shorten(DEFAULT_MESSAGE, 200).let { it.length <= 200 && it.endsWith(".") })
    }

    @Test fun `time Android forgot is still counted, and never twice`() {
        assertEquals(listOf(5L..20L), mergeSpans(listOf(5L..20L), listOf(5L..15L), 0, 100))
        assertEquals(listOf(5L..20L, 30L..40L), mergeSpans(listOf(30L..40L), listOf(5L..20L), 0, 100))
        assertEquals(listOf(10L..20L), mergeSpans(emptyList(), listOf(0L..20L, 200L..300L), 10, 100))
        assertEquals(emptyList<LongRange>(), mergeSpans(emptyList(), listOf(0L..9L), 10, 100))
    }

    @Test fun `a new day starts at three in the morning`() {
        val friday = LocalDate.of(2026, 12, 25)
        assertEquals(friday, goalDay(LocalDateTime.of(2026, 12, 25, 3, 0)))
        assertEquals(friday, goalDay(LocalDateTime.of(2026, 12, 25, 23, 59)))
        assertEquals(friday, goalDay(LocalDateTime.of(2026, 12, 26, 2, 59, 59)))
        assertEquals(friday.plusDays(1), goalDay(LocalDateTime.of(2026, 12, 26, 3, 0)))
        val zone = ZoneId.of("Asia/Kolkata")
        assertEquals(LocalDateTime.of(2026, 12, 25, 3, 0).atZone(zone).toInstant().toEpochMilli(), startOfDay(friday, zone))
    }

    @Test fun `usage accumulates across launches`() {
        val t = ForegroundTracker(0)
        t.add(AppEvent(1 * min, EventKind.RESUMED, "Main"))
        t.add(AppEvent(3 * min, EventKind.PAUSED, "Main"))
        t.add(AppEvent(10 * min, EventKind.RESUMED, "Main"))
        assertEquals(4 * min, t.usedMs(12 * min))
        t.add(AppEvent(13 * min, EventKind.PAUSED, "Main"))
        assertEquals(5 * min, t.usedMs(60 * min))
        assertEquals(listOf(1 * min..3 * min, 10 * min..13 * min), t.spans(60 * min))
    }

    @Test fun `switching screens inside the app does not double count`() {
        val t = ForegroundTracker(0)
        t.add(AppEvent(0, EventKind.RESUMED, "Main"))
        t.add(AppEvent(min, EventKind.RESUMED, "Reel"))
        t.add(AppEvent(min, EventKind.PAUSED, "Main"))
        assertTrue(t.inForeground)
        assertEquals(2 * min, t.usedMs(2 * min))
    }

    @Test fun `time before midnight is excluded`() {
        val t = ForegroundTracker(100 * min)
        t.add(AppEvent(98 * min, EventKind.RESUMED, "Main"))
        assertEquals(0, t.usedMs(99 * min))
        assertEquals(2 * min, t.usedMs(102 * min))
    }

    @Test fun `screen off stops the count`() {
        val t = ForegroundTracker(0)
        t.add(AppEvent(0, EventKind.RESUMED, "Main"))
        t.add(AppEvent(min, EventKind.ALL_STOPPED))
        t.add(AppEvent(2 * min, EventKind.PAUSED, "Main"))
        assertEquals(min, t.usedMs(9 * min))
        assertFalse(t.inForeground)
    }

    @Test fun `each day only counts its own time`() {
        val monday = ForegroundTracker(0, 100 * min)
        val tuesday = ForegroundTracker(100 * min, 200 * min)
        for (t in listOf(monday, tuesday)) {
            t.add(AppEvent(97 * min, EventKind.RESUMED, "Main"))
            t.add(AppEvent(104 * min, EventKind.PAUSED, "Main"))
        }
        assertEquals(3 * min, monday.usedMs(500 * min))
        assertEquals(4 * min, tuesday.usedMs(500 * min))
    }

    @Test fun `durations read naturally`() {
        assertEquals("0 min", formatDuration(0))
        assertEquals("Under 1 min", formatDuration(30_000))
        assertEquals("42 min", formatDuration(42 * min + 59_000))
        assertEquals("1 h", formatDuration(60 * min))
        assertEquals("1 h 5 min", formatDuration(65 * min))
    }

    @Test fun `sessions in a day are drawn only when they divide evenly`() {
        assertEquals(12, Limits(60, 5, 10).sessionsPerDay)
        assertEquals(2, Limits(10, 5, 10).sessionsPerDay)
        assertEquals(24, Limits(120, 5, 10).sessionsPerDay)
        assertNull("uneven", Limits(60, 7, 10).sessionsPerDay)
        assertNull("one block says nothing", Limits(60, 60, 10).sessionsPerDay)
        assertNull("too many to draw", Limits(125, 5, 10).sessionsPerDay)
    }

    @Test fun `a wait is rounded up so it is never too early`() {
        assertEquals("now", formatWait(0))
        assertEquals("now", formatWait(-5))
        assertEquals("in under a minute", formatWait(1))
        assertEquals("in under a minute", formatWait(min))
        assertEquals("in 2 min", formatWait(min + 1))
        assertEquals("in 59 min", formatWait(59 * min))
        assertEquals("in 1 h", formatWait(59 * min + 1))
        assertEquals("in 5 h 12 min", formatWait(5 * 60 * min + 11 * min + 30_000))
    }

    @Test fun `the fresh start is said the way people say it`() {
        assertEquals("3 AM", resetClock())
    }

    @Test fun `the warning says what happened and when it ends`() {
        assertEquals("This website is blocked" to null, warningWords(website = true, Block.DAY, 0))
        val (title, detail) = warningWords(website = false, Block.BREAK, 1_767_979_200_000)
        assertEquals("Time for a break", title)
        assertTrue(detail, detail!!.startsWith("Instagram opens again at ") && detail.endsWith("."))
        assertEquals("Instagram is finished for today" to "It opens again at 3 AM.", warningWords(website = false, Block.DAY, 0))
        assertEquals("a preview reads like the day's end", "Instagram is finished for today", warningWords(website = false, Block.NONE, 0).first)
    }

    @Test fun `a reminder keeps its paragraphs and drops empty lines`() {
        assertEquals(listOf("One.", "Two.", "Three."), paragraphs("  One. \n\n\n Two.\r\n\nThree.\n"))
        assertEquals(emptyList<String>(), paragraphs(" \n "))
        assertEquals(listOf("Only one."), paragraphs("Only one."))
    }
}
