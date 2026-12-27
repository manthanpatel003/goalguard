package com.goalguard.app

import com.goalguard.app.FilterFallback.Companion.CONFIRM_MS
import com.goalguard.app.FilterFallback.Companion.GRACE_MS
import com.goalguard.app.FilterFallback.Companion.HELD_MS
import com.goalguard.app.FilterFallback.Companion.MAX_EARLY
import com.goalguard.app.FilterFallback.Companion.MAX_RETRY_MS
import com.goalguard.app.FilterFallback.Companion.PATIENCE_MS
import com.goalguard.app.FilterFallback.Companion.PROMPT_MS
import com.goalguard.app.FilterFallback.Companion.RETRY_MS
import com.goalguard.app.FilterFallback.Companion.SETTLE_MS
import com.goalguard.app.FilterFallback.Companion.SHORT_PATIENCE_MS
import com.goalguard.app.FilterFallback.Companion.SOON_MS
import com.goalguard.app.FilterFallback.Companion.STALE_MS
import org.junit.Assert.*
import org.junit.Test

/** Walks website blocking through the networks a phone meets. The clock is moved by hand. */
class FilterFallbackTest {
    private val f = FilterFallback()
    private var now = 1_000_000L

    private fun later(ms: Long) { now += ms }
    private var on: String? = null

    /** When Android last said that the internet is gone, after saying that it was there or saying nothing yet. */
    private var gone = 0L
    private var told: Boolean? = null

    /** The phone moves to [network], which has internet or not. Android takes any Wi-Fi with internet over mobile data. */
    private fun connect(network: String? = "wifi", works: Boolean) {
        on = network
        told = null
        tell(works)
        f.network(network, works, now, rank = if (network == "mobile") 0 else 1)
    }

    /** Android changes its mind about the network the phone is on. */
    private fun verdict(works: Boolean) {
        tell(works)
        f.network(on, works, now)
    }

    private fun tell(works: Boolean) {
        if (!works && told != false) gone = now
        told = works
    }

    /**
     * How long after the internet is back blocking gets its try: some seconds, but not within the minute after the
     * internet went, in which Android does not look at the blocking service again.
     */
    private fun soon() = maxOf(SOON_MS, gone + SETTLE_MS - now)

    /** The same while the screen is off, when every word from Android is followed by a look at the screen. */
    private fun verdictAsleep(works: Boolean) {
        verdict(works)
        f.screenOff(now)
    }

    /** Lets the waiting time pass and answers it, as the phone's timer would. */
    private fun waitOut(wanted: Boolean = true): Long {
        val wait = f.at!! - now
        now = f.at!!
        f.due(now, wanted)
        return wait
    }

    /** A network that refuses private DNS: no internet with blocking, internet without. */
    private fun connectToRefusingNetwork() {
        connect(works = false)
        assertEquals(PATIENCE_MS, waitOut())
        assertTrue(f.relaxed)
        verdict(true)
    }

    /**
     * Blocking returns, the internet goes within seconds, blocking steps aside again and the internet is back at once.
     * Returns the wait for the next try, counted from the moment blocking stepped aside.
     */
    private fun tryAndFail(): Long {
        waitOut()
        assertFalse("blocking is being tried", f.relaxed)
        later(4_000)
        verdict(false)
        assertEquals("known cause, short wait", SHORT_PATIENCE_MS, waitOut())
        assertTrue(f.relaxed)
        val aside = now
        later(2_000)
        verdict(true)
        return f.at!! - aside
    }

    /**
     * Blocking returns, and [after] that the internet goes for long enough to make blocking step aside. Then it takes
     * [backAfter] to return. A minute after blocking returned is too late to be its doing.
     */
    private fun tryAndLoseTheInternet(backAfter: Long, after: Long = 60_000) {
        waitOut()
        assertFalse(f.relaxed)
        later(after)
        verdict(false)
        assertEquals(if (after < PROMPT_MS) SHORT_PATIENCE_MS else PATIENCE_MS, waitOut())
        assertTrue(f.relaxed)
        later(backAfter)
        verdict(true)
    }

    @Test fun `a network with internet keeps blocking on and waits for nothing`() {
        connect(works = true)
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `blocking is not tried in the minute in which Android does not look at the blocking service again`() {
        connect(works = true)
        later(60_000)
        // One look at the blocking service fails, on a network with nothing wrong with it.
        verdict(false)
        val gone = now
        assertEquals(PATIENCE_MS, waitOut())
        assertTrue(f.relaxed)
        later(3_000)
        verdict(true)
        assertEquals("a try now would fail whatever the network is like", gone + SETTLE_MS, f.at)
        waitOut()
        assertFalse(f.relaxed)
        // This time Android looks again, and blocking holds.
        later(HELD_MS)
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `after an outage longer than that minute blocking is back within seconds`() {
        connect(works = true)
        verdict(false)
        waitOut()
        later(2 * MINUTE_MS)
        verdict(true)
        assertEquals(now + SOON_MS, f.at)
    }

    @Test fun `the minute is counted from the first word of no internet, not from a later one`() {
        connect(works = true)
        verdict(false)
        val gone = now
        later(10_000)
        verdict(false)
        waitOut()
        later(1_000)
        verdict(true)
        assertEquals(gone + SETTLE_MS, f.at)
    }

    @Test fun `a try that finds no internet starts the minute again`() {
        connect(works = false)
        assertEquals(PATIENCE_MS, waitOut())
        // The network stays without internet, so the next try comes after the long wait and finds none either.
        assertEquals(RETRY_MS, waitOut())
        assertFalse("blocking is being tried", f.relaxed)
        val tried = now
        assertEquals(PATIENCE_MS, waitOut())
        assertTrue(f.relaxed)
        later(1_000)
        verdict(true)
        assertEquals(tried + SETTLE_MS, f.at)
    }

    @Test fun `with the screen off the minute is kept as well`() {
        connect(works = true)
        later(60_000)
        f.screenOff(now)
        later(1_000)
        verdictAsleep(false)
        val gone = now
        assertTrue(f.relaxed)
        later(3_000)
        verdictAsleep(true)
        assertEquals(gone + SETTLE_MS, f.at)
    }

    @Test fun `a short loss of internet changes nothing`() {
        connect(works = true)
        verdict(false)
        assertEquals(now + PATIENCE_MS, f.at)
        later(PATIENCE_MS - 1)
        verdict(true)
        assertNull(f.at)
        assertFalse(f.relaxed)
    }

    @Test fun `after a sign-in page blocking is back within seconds`() {
        connect(works = false)
        waitOut()
        assertTrue("stepped aside while the owner signs in", f.relaxed)
        later(40_000)
        verdict(true)
        assertEquals("not ten minutes later", soon(), waitOut())
        assertFalse(f.relaxed)
        assertNull("and nothing more to wait for", f.at)
    }

    @Test fun `a sign-in that takes only seconds is not held against the network`() {
        connect(works = false)
        waitOut()
        // The internet is back right after blocking stepped aside, but blocking had not been tried and lost before.
        later(3_000)
        verdict(true)
        assertEquals(soon(), waitOut())
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `a weak signal brings blocking back every time`() {
        connect(works = true)
        repeat(4) {
            later(HELD_MS + 1)
            verdict(false)
            assertEquals(PATIENCE_MS, waitOut())
            assertTrue(f.relaxed)
            later(90_000)
            verdict(true)
            assertEquals(soon(), waitOut())
            assertFalse(f.relaxed)
        }
    }

    @Test fun `two outages close together on a good network do not turn blocking off for long`() {
        connect(works = false)
        waitOut()
        later(30_000)
        verdict(true)
        // Blocking is back, and a minute later the signal drops again. That is not the blocking's doing, however fast
        // the internet returns.
        tryAndLoseTheInternet(backAfter = 3_000)
        assertEquals("back soon, not in ten minutes", soon(), waitOut())
        assertFalse(f.relaxed)
        // Once blocking has held for a while, an outage is never held against it, however fast the internet returns.
        repeat(5) {
            later(HELD_MS)
            verdict(false)
            assertEquals(PATIENCE_MS, waitOut())
            later(3_000)
            verdict(true)
            assertEquals(soon(), waitOut())
            assertFalse(f.relaxed)
        }
    }

    @Test fun `only the internet returning right after blocking stepped aside proves a refusal`() {
        connect(works = false)
        waitOut()
        verdict(true)
        tryAndLoseTheInternet(backAfter = CONFIRM_MS + 1, after = 4_000)
        assertEquals("a moment too late to be the blocking's doing", now + soon(), f.at)

        tryAndLoseTheInternet(backAfter = CONFIRM_MS, after = 4_000)
        assertEquals("just in time: it was", now - CONFIRM_MS + RETRY_MS, f.at)
    }

    @Test fun `one dip a minute after blocking returned is not held against a good network, however fast it ends`() {
        moveToMobileFromRefusingWifi()
        later(60_000)
        verdict(false)
        assertEquals("a refusing network would have shown it within seconds: the usual patience", PATIENCE_MS, waitOut())
        assertTrue(f.relaxed)
        later(10_000)
        verdict(true)
        assertEquals("back soon, not in ten minutes", soon(), waitOut())
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `a network that takes a minute to fail each time is known after three tries`() {
        connect(works = false)
        waitOut()
        verdict(true)
        repeat(2) {
            tryAndLoseTheInternet(backAfter = 3_000)
            assertEquals("not proven yet", now + soon(), f.at)
        }
        tryAndLoseTheInternet(backAfter = 3_000)
        assertTrue(f.relaxed)
        assertEquals("the third time it stays aside until the next try", now - 3_000 + RETRY_MS, f.at)
    }

    @Test fun `three tries in a row that end early need no further proof`() {
        connect(works = false)
        waitOut()
        verdict(true)
        // A network that refuses blocking and is also slow to come back each time.
        repeat(2) {
            tryAndLoseTheInternet(backAfter = CONFIRM_MS + 1)
            assertEquals(now + soon(), f.at)
        }
        waitOut()
        later(4_000)
        verdict(false)
        waitOut()
        assertTrue(f.relaxed)
        val next = now + RETRY_MS
        assertEquals(next, f.at)
        later(CONFIRM_MS + 1)
        verdict(true)
        assertEquals("the third time it stays aside until the next try", next, f.at)
    }

    @Test fun `a network that refuses blocking is tried less and less often`() {
        connectToRefusingNetwork()
        assertEquals("the first try comes soon", now + soon(), f.at)
        assertEquals(RETRY_MS, tryAndFail())
        assertEquals(2 * RETRY_MS, tryAndFail())
        assertEquals(4 * RETRY_MS, tryAndFail())
        assertEquals(MAX_RETRY_MS, tryAndFail())
        assertEquals("never rarer than this", MAX_RETRY_MS, tryAndFail())
    }

    @Test fun `on a refusing network the internet is gone for seconds, not for a patience every ten minutes`() {
        connectToRefusingNetwork()
        tryAndFail()
        val next = f.at!!
        waitOut()
        later(4_000)
        verdict(false)
        waitOut()
        assertTrue(f.relaxed)
        assertTrue("one try costs ${now - next} ms", now - next < PATIENCE_MS)
    }

    @Test fun `a network that starts to accept blocking is believed`() {
        connectToRefusingNetwork()
        tryAndFail()
        tryAndFail()
        // This time blocking holds.
        waitOut()
        assertFalse(f.relaxed)
        assertNull(f.at)
        // Hours later the signal drops for a while. That is not the blocking's doing, so it comes straight back.
        later(3 * 60 * MINUTE_MS)
        verdict(false)
        assertEquals(PATIENCE_MS, waitOut())
        verdict(true)
        assertEquals(soon(), waitOut())
        assertFalse(f.relaxed)
    }

    @Test fun `the internet returning with blocking on clears a network's name`() {
        connectToRefusingNetwork()
        tryAndFail()
        tryAndFail()
        // The next try comes while there is no internet at all, and then the internet returns with blocking on.
        later(60_000)
        verdict(false)
        waitOut()
        assertFalse(f.relaxed)
        later(5_000)
        verdict(true)
        assertNull(f.at)
        // From here on it is a network like any other.
        later(60_000)
        verdict(false)
        assertEquals(PATIENCE_MS, waitOut())
        later(60_000)
        verdict(true)
        assertEquals(soon(), waitOut())
        assertFalse(f.relaxed)
    }

    @Test fun `internet lost just inside the proving time is judged the same way a few seconds later`() {
        connect(works = false)
        waitOut()
        verdict(true)
        waitOut()
        later(PROMPT_MS - 1)
        verdict(false)
        assertEquals("lost early, so the wait is short", SHORT_PATIENCE_MS, waitOut())
        later(1_000)
        verdict(true)
        assertEquals("and it still counts as early when blocking steps aside", now - 1_000 + RETRY_MS, f.at)
    }

    @Test fun `a network with no internet at all is tried every ten minutes`() {
        connect(works = false)
        waitOut()
        repeat(3) {
            assertTrue(f.relaxed)
            assertEquals(RETRY_MS, waitOut())
            assertFalse("blocking is tried", f.relaxed)
            assertEquals(PATIENCE_MS, waitOut())
        }
        // The internet arrives while blocking is aside: nothing was proven against it, so it returns at once.
        later(60_000)
        verdict(true)
        assertEquals(soon(), waitOut())
        assertFalse(f.relaxed)
    }

    @Test fun `losing the internet again while aside does not push the next try away`() {
        connectToRefusingNetwork()
        tryAndFail()
        val at = f.at
        later(60_000)
        verdict(false)
        later(60_000)
        verdict(true)
        assertEquals(at, f.at)
    }

    @Test fun `another network starts clean`() {
        connectToRefusingNetwork()
        tryAndFail()
        tryAndFail()
        connect("mobile", true)
        assertFalse(f.relaxed)
        assertNull(f.at)
        // It refuses blocking too: no internet within seconds of blocking coming on, internet as it steps aside.
        later(4_000)
        verdict(false)
        assertEquals("blocking came on with the move, so the cause is known and the wait short", SHORT_PATIENCE_MS, waitOut())
        val aside = now
        later(2_000)
        verdict(true)
        assertEquals("its first refusal, whatever the other network has done", aside + RETRY_MS, f.at)
    }

    @Test fun `a network that fails with nowhere else to go is judged like any other`() {
        moveToMobileFromRefusingWifi()
        // The Wi-Fi is gone for good. Mobile data loses its internet too, and gets it back a minute later.
        later(HELD_MS)
        verdict(false)
        assertEquals("long after blocking came on: the usual patience", PATIENCE_MS, waitOut())
        later(60_000)
        verdict(true)
        assertEquals(soon(), waitOut())
        assertFalse(f.relaxed)
    }

    @Test fun `what was learned about a network is still known when the phone comes back to it`() {
        connectToRefusingNetwork()
        tryAndFail()
        val next = f.at
        later(60_000)
        connect("mobile", true)
        assertFalse("blocking is on at once on the other network", f.relaxed)
        // Mobile data goes. The Wi-Fi has no internet, as blocking has been on all the while.
        later(60_000)
        connect("wifi", false)
        assertTrue("and aside again on the one that refuses it", f.relaxed)
        assertEquals(next, f.at)
        later(2_000)
        verdict(true)
        assertEquals("its internet coming back is nothing new", next, f.at)
    }

    @Test fun `a network that has internet although blocking was on all the while works with it`() {
        connectToRefusingNetwork()
        tryAndFail()
        later(60_000)
        connect("mobile", true)
        // Blocking has been on for a minute on mobile data, and the Wi-Fi reports internet. It has stopped refusing.
        later(60_000)
        connect("wifi", true)
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `a network whose next try came due while the phone was elsewhere starts from nothing`() {
        connectToRefusingNetwork()
        tryAndFail()
        tryAndFail()
        connect("mobile", true)
        later(2 * RETRY_MS)
        // Blocking was on all the while, so the Wi-Fi has no internet when the phone is back on it.
        connect("wifi", false)
        assertFalse(f.relaxed)
        assertEquals("the usual patience, as on a network not met before", now + PATIENCE_MS, f.at)
    }

    @Test fun `a new connection reached through a moment without any network starts with blocking on`() {
        connectToRefusingNetwork()
        tryAndFail()
        connect(null, false)
        assertFalse(f.relaxed)
        later(3_000)
        connect("wifi again", false)
        assertFalse(f.relaxed)
        assertEquals(now + PATIENCE_MS, f.at)
    }

    @Test fun `a network is tried afresh once its next try has come due`() {
        connectToRefusingNetwork()
        tryAndFail()
        later(60_000)
        connect("mobile", true)
        later(RETRY_MS)
        connect("wifi", true)
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `a network the phone is pushed off during its try is proven to refuse when its internet returns`() {
        connectToRefusingNetwork()
        waitOut()
        assertFalse("blocking is being tried on Wi-Fi", f.relaxed)
        // Android sees Wi-Fi fail and moves to mobile data before GoalGuard hears anything more about Wi-Fi.
        later(4_000)
        connect("mobile", true)
        assertFalse("mobile data works with blocking, so it stays on", f.relaxed)
        // Mobile data goes, and the phone is back on the Wi-Fi, which has no internet. Blocking steps aside for it.
        later(30_000)
        val back = now
        connect("wifi", false)
        assertTrue(f.relaxed)
        later(3_000)
        verdict(true)
        assertEquals("and the next try is ten minutes away, not five seconds", back + RETRY_MS, f.at)
    }

    @Test fun `a network the phone left for a while during its try is not held to refuse blocking`() {
        // A hotel Wi-Fi after its sign-in page: blocking is back on, and works.
        connect(works = false)
        waitOut()
        later(40_000)
        verdict(true)
        waitOut()
        assertFalse(f.relaxed)
        // A minute later the Wi-Fi stumbles and Android uses mobile data for a while. Blocking stays on there.
        later(60_000)
        connect("mobile", true)
        assertFalse(f.relaxed)
        later(60_000)
        connect("wifi", true)
        assertFalse("the Wi-Fi has internet with blocking on, so nothing is held against it", f.relaxed)
        assertNull(f.at)
    }

    @Test fun `a split-second hop to the other network does not undo what was just seen`() {
        connectToRefusingNetwork()
        waitOut()
        later(4_000)
        verdict(false)
        assertEquals(SHORT_PATIENCE_MS, waitOut())
        val aside = now
        // Mobile data has its internet back first. Android hops there and, as the Wi-Fi follows, straight back.
        later(7_000)
        connect("mobile", true)
        assertFalse("blocking came on with the hop", f.relaxed)
        later(40)
        connect("wifi", true)
        assertTrue(f.relaxed)
        assertEquals("the Wi-Fi's internet came back as blocking stepped aside: it refuses", aside + RETRY_MS, f.at)
    }

    @Test fun `a new network that refuses blocking, next to one known to, does not send blocking on and off`() {
        // Mobile data refuses blocking, and that is known.
        connect("mobile", false)
        waitOut()
        verdict(true)
        tryAndFail()
        val next = f.at
        // A Wi-Fi connects. It has internet because blocking is aside, so Android moves to it, and blocking comes on.
        later(60_000)
        connect("wifi", true)
        assertFalse(f.relaxed)
        // It refuses blocking as well. Four seconds later Android is back on mobile data, which it still believes in.
        later(4_000)
        val left = now
        connect("mobile", true)
        assertTrue("mobile data is still known to refuse blocking", f.relaxed)
        assertEquals(next, f.at)
        // With blocking aside the Wi-Fi has internet again and Android returns to it. This time blocking stays aside.
        later(2_000)
        connect("wifi", true)
        assertTrue(f.relaxed)
        assertEquals(left + RETRY_MS, f.at)
    }

    /** Wi-Fi refuses blocking, blocking has stepped aside there, and mobile data is the first to have internet again. */
    private fun moveToMobileFromRefusingWifi() {
        connect(works = false)
        waitOut()
        assertTrue(f.relaxed)
        later(2_000)
        connect("mobile", true)
        assertFalse("another network, so blocking is on", f.relaxed)
    }

    @Test fun `blocking that moved with the phone to a second refusing network is not tried there at every move`() {
        val start = now
        moveToMobileFromRefusingWifi()
        // Mobile data refuses blocking too. Five seconds later both are without internet, and Android is back on Wi-Fi.
        later(5_000)
        val left = now
        connect("wifi", false)
        assertTrue(f.relaxed)
        // Mobile data is first again.
        later(2_000)
        connect("mobile", true)
        assertTrue("this time blocking stays aside there", f.relaxed)
        assertEquals(left + RETRY_MS, f.at)
        // And when Wi-Fi follows, blocking gets its try there, as on any network where nothing is proven: a minute
        // after the Wi-Fi's internet first went, which was at the start.
        later(1_000)
        connect("wifi", true)
        assertEquals(start + SETTLE_MS, f.at)
        waitOut()
        assertFalse(f.relaxed)
    }

    @Test fun `a network left right after blocking came on there is not tried within the minute either`() {
        moveToMobileFromRefusingWifi()
        later(5_000)
        val left = now
        connect("wifi", false)
        // Mobile data is back too late for that to be a sign, so nothing is proven against it.
        later(CONFIRM_MS + 1)
        connect("mobile", true)
        assertTrue(f.relaxed)
        assertEquals(left + SETTLE_MS, f.at)
    }

    @Test fun `a network that had internet for a while with blocking on is not suspected when the phone leaves it`() {
        moveToMobileFromRefusingWifi()
        // The mobile signal goes, and the phone falls back on the Wi-Fi that has no internet.
        later(60_000)
        connect("wifi", false)
        assertTrue("the Wi-Fi is still known", f.relaxed)
        later(5_000)
        connect("mobile", true)
        assertFalse("blocking is on at once", f.relaxed)
        assertNull(f.at)
    }

    @Test fun `a network left within seconds for one without internet is suspected only for a moment`() {
        moveToMobileFromRefusingWifi()
        later(5_000)
        connect("wifi", false)
        // When mobile data returns, it is too late to have been the blocking's doing.
        later(CONFIRM_MS + 1)
        connect("mobile", true)
        assertEquals("blocking is back soon", soon(), waitOut())
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `leaving mobile data for a Wi-Fi with internet says nothing about mobile data`() {
        // The Wi-Fi at home refuses blocking, and that is known.
        connectToRefusingNetwork()
        tryAndFail()
        // At the edge of its range the phone is on mobile data for three seconds, with blocking on, and back.
        later(60_000)
        connect("mobile", true)
        assertFalse(f.relaxed)
        later(3_000)
        connect("wifi", true)
        assertTrue("the Wi-Fi is still known", f.relaxed)
        // Ten seconds later it is out of range for good. Mobile data works with blocking, and has it back in seconds.
        later(10_000)
        connect("mobile", true)
        assertEquals("not ten minutes: nothing was seen that speaks against mobile data", soon(), waitOut())
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `a try that ran for a while with internet is a success, wherever the phone goes next`() {
        connect(works = false)
        waitOut()
        verdict(true)
        waitOut()
        assertFalse("blocking is being tried", f.relaxed)
        // Fifteen seconds later the Wi-Fi goes out of range. A network that refuses blocking would have shown it by now.
        later(15_000)
        connect("mobile", true)
        later(5_000)
        connect("wifi", true)
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `walking on to a network with internet is not held against the one left behind`() {
        moveToMobileFromRefusingWifi()
        // A few seconds on mobile data with blocking on, then the next Wi-Fi, and back.
        later(8_000)
        connect("office", true)
        later(8_000)
        connect("mobile", true)
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `a network left long after the phone moved to it is not suspected`() {
        moveToMobileFromRefusingWifi()
        later(HELD_MS)
        connect("wifi", false)
        later(2_000)
        connect("mobile", true)
        assertFalse(f.relaxed)
    }

    @Test fun `a network that was still connecting when the phone moved to it is not suspected`() {
        connect(works = false)
        waitOut()
        connect("mobile", false)
        assertEquals("the usual patience", now + PATIENCE_MS, f.at)
        later(12_000)
        verdict(true)
        assertNull(f.at)
        later(5_000)
        connect("wifi", false)
        later(2_000)
        connect("mobile", true)
        assertFalse(f.relaxed)
    }

    @Test fun `being told twice that there is no internet does not start the wait again`() {
        connect(works = false)
        val at = f.at
        later(5_000)
        verdict(false)
        assertEquals(at, f.at)
    }

    @Test fun `with the screen off a network without internet is not waited for`() {
        connect(works = true)
        later(60_000)
        verdict(false)
        assertEquals(now + PATIENCE_MS, f.at)
        f.screenOff(now)
        assertTrue("aside at once", f.relaxed)
        // The internet returns while the phone sleeps. Blocking is due within seconds, and comes when the screen is on.
        later(3_000)
        verdict(true)
        assertEquals(soon(), waitOut())
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `a try the screen goes off on is put off to the next one on a network known to refuse`() {
        connectToRefusingNetwork()
        tryAndFail()
        waitOut()
        assertFalse("blocking is being tried", f.relaxed)
        later(3_000)
        f.screenOff(now)
        assertTrue(f.relaxed)
        assertEquals("the same wait once more, not a longer one", now + RETRY_MS, f.at)
        later(60_000)
        verdict(false)
        verdict(true)
        assertEquals("and nothing counted against the network", RETRY_MS - 60_000, waitOut())
        assertFalse(f.relaxed)
    }

    @Test fun `a first try the screen goes off on is made again when the screen is on`() {
        connect(works = false)
        waitOut()
        verdict(true)
        waitOut()
        assertFalse("blocking is being tried", f.relaxed)
        later(2_000)
        f.screenOff(now)
        assertTrue(f.relaxed)
        assertEquals("due at once, which the phone's timer keeps for the screen", now, f.at)
        waitOut()
        assertFalse(f.relaxed)
    }

    @Test fun `a new network met with the screen off waits for the screen`() {
        moveToMobileFromRefusingWifi()
        f.screenOff(now)
        assertTrue(f.relaxed)
        assertEquals(now, f.at)
    }

    @Test fun `blocking that has held for some seconds stays on when the screen goes off`() {
        connect(works = false)
        waitOut()
        verdict(true)
        waitOut()
        later(STALE_MS)
        f.screenOff(now)
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `the internet going while the phone sleeps is not held against the try before it`() {
        moveToMobileFromRefusingWifi()
        // Blocking came back on by the move, and held while the phone was in use. Then the screen goes off.
        later(15_000)
        f.screenOff(now)
        assertFalse(f.relaxed)
        assertNull(f.at)
        // An hour into the phone's sleep the signal dips. On this clock that is seconds after blocking returned.
        later(5_000)
        verdictAsleep(false)
        assertTrue("with the screen off nothing is waited for", f.relaxed)
        later(2_000)
        verdictAsleep(true)
        assertEquals("due soon, for the next time the screen is on: no refusal", soon(), waitOut())
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `dips in a sleeping phone's signal never add up to a refusal`() {
        connect(works = true)
        repeat(2 * MAX_EARLY) {
            // The phone is used for a while, with blocking back on, and put away.
            later(15_000)
            f.screenOff(now)
            later(3_000)
            verdictAsleep(false)
            assertTrue(f.relaxed)
            later(1_000)
            verdictAsleep(true)
            assertEquals("back when the screen is next on, not after ten minutes", soon(), waitOut())
            assertFalse(f.relaxed)
        }
    }

    @Test fun `a try that held until the screen went off clears a network of its refusals`() {
        connectToRefusingNetwork()
        tryAndFail()
        // The next try holds: whatever stood in the way of blocking is gone.
        waitOut()
        later(STALE_MS)
        f.screenOff(now)
        assertFalse(f.relaxed)
        later(5_000)
        verdictAsleep(false)
        later(1_000)
        verdictAsleep(true)
        assertEquals("tried again soon, not after ten minutes", soon(), waitOut())
    }

    @Test fun `a wait the screen goes off on proves nothing, and blocking is tried again when the screen is on`() {
        connect(works = false)
        waitOut()
        verdict(true)
        waitOut()
        assertFalse("blocking is being tried", f.relaxed)
        later(4_000)
        verdict(false)
        val gone = now
        later(2_000)
        f.screenOff(now)
        assertTrue(f.relaxed)
        // How soon the internet is back cannot be told while the phone sleeps. On this clock an hour is a second.
        later(1_000)
        verdictAsleep(true)
        assertEquals("no refusal: the next try is due as on any network", gone + SETTLE_MS, f.at)
    }

    @Test fun `the internet coming back while the phone sleeps is not a sign of a refusal`() {
        connect(works = false)
        waitOut()
        verdict(true)
        waitOut()
        later(4_000)
        verdict(false)
        val gone = now
        assertEquals(SHORT_PATIENCE_MS, waitOut())
        assertTrue("aside, and watching for how soon the internet is back", f.relaxed)
        later(3_000)
        f.screenOff(now)
        later(1_000)
        verdictAsleep(true)
        assertEquals(gone + SETTLE_MS, f.at)
    }

    @Test fun `nor is it for a network the phone had left before it fell asleep`() {
        connect(works = false)
        waitOut()
        verdict(true)
        waitOut()
        assertFalse("blocking is being tried on the Wi-Fi", f.relaxed)
        // Android moves to mobile data, which works with blocking. The Wi-Fi is under suspicion.
        later(4_000)
        val left = now
        connect("mobile", true)
        assertFalse(f.relaxed)
        f.screenOff(now)
        // Much later the phone is back on the Wi-Fi, which has internet.
        later(5_000)
        connect("wifi", true)
        assertTrue(f.relaxed)
        assertEquals("tried again soon, not left alone for ten minutes", left + SETTLE_MS, f.at)
    }

    @Test fun `a connection made while the phone sleeps gets a moment to show that it has internet`() {
        connect(works = true)
        later(60_000)
        f.screenOff(now)
        // The phone comes home in a pocket and joins the Wi-Fi there. Every connection starts without internet.
        later(1_000)
        connect("home", false)
        f.screenOff(now)
        assertFalse("not aside yet", f.relaxed)
        assertEquals(now + GRACE_MS, f.at)
        later(1_500)
        verdictAsleep(true)
        assertFalse("blocking simply stayed on", f.relaxed)
        assertNull(f.at)
    }

    @Test fun `and when it has none by then, blocking steps aside without the long wait`() {
        connect(works = true)
        f.screenOff(now)
        later(1_000)
        connect("cafe", false)
        val gone = now
        f.screenOff(now)
        assertEquals(GRACE_MS, waitOut())
        assertTrue(f.relaxed)
        later(2_000)
        verdictAsleep(true)
        assertEquals("tried when the screen is on, and not within the minute", gone + SETTLE_MS, f.at)
    }

    @Test fun `a connection that has had internet before is not given that moment`() {
        connect("cafe", false)
        later(1_000)
        verdict(true)
        later(60_000)
        f.screenOff(now)
        later(1_000)
        verdictAsleep(false)
        assertTrue("its internet is gone, and there is nothing to wait for", f.relaxed)
    }

    @Test fun `the screen going off while a new connection has been without internet for a while ends the wait`() {
        connect("cafe", false)
        later(GRACE_MS)
        f.screenOff(now)
        assertTrue(f.relaxed)
    }

    @Test fun `coming back within the minute to a network whose internet went does not cost it a refusal`() {
        // Mobile data with nothing wrong with it. The blocking service cannot be reached for a moment.
        connect("mobile", true)
        later(200_000)
        verdict(false)
        val went = now
        // A Wi-Fi without internet takes the phone before blocking has stepped aside, and blocking steps aside there.
        later(1_000)
        connect("wifi", false)
        assertEquals(PATIENCE_MS, waitOut())
        assertTrue(f.relaxed)
        // Back on mobile data, 22 seconds after its internet went. Blocking would cost it the internet again.
        later(1_000)
        connect("mobile", true)
        assertTrue("blocking waits for the minute to be over", f.relaxed)
        assertEquals(went + SETTLE_MS, f.at)
        waitOut()
        assertFalse(f.relaxed)
        // It holds, and nothing was held against mobile data: a later loss gets the long wait.
        later(HELD_MS + PATIENCE_MS)
        verdict(false)
        assertEquals(PATIENCE_MS, waitOut())
        verdict(true)
        assertEquals("no refusal was counted", now + soon(), f.at)
    }

    @Test fun `coming back after the minute turns blocking on with the move, as before`() {
        connect("mobile", true)
        later(200_000)
        verdict(false)
        later(1_000)
        connect("wifi", false)
        waitOut()
        later(SETTLE_MS)
        connect("mobile", true)
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `a network that got its internet back before the phone left is not made to wait`() {
        connect("mobile", true)
        later(200_000)
        verdict(false)
        later(3_000)
        verdict(true)
        later(1_000)
        connect("wifi", false)
        waitOut()
        assertTrue(f.relaxed)
        later(1_000)
        connect("mobile", true)
        assertFalse("its internet came back with blocking on, so blocking works there", f.relaxed)
    }

    @Test fun `turning blocking off and on forgets the networks whose internet went`() {
        connect("mobile", true)
        later(200_000)
        verdict(false)
        later(1_000)
        connect("wifi", false)
        waitOut()
        f.forget()
        f.turnedOn(now)
        waitOut()
        assertTrue(f.relaxed)
        later(1_000)
        connect("mobile", true)
        assertFalse(f.relaxed)
    }

    @Test fun `the screen coming on gives a new connection its full wait back`() {
        connect(works = true)
        f.screenOff(now)
        later(1_000)
        connect("home", false)
        val gone = now
        f.screenOff(now)
        assertEquals(gone + GRACE_MS, f.at)
        // The phone is picked up a second later. This network is slow to show its internet.
        later(1_000)
        f.screenOn()
        assertEquals(gone + PATIENCE_MS, f.at)
        later(5_000)
        f.due(now, wanted = true)
        assertFalse("four seconds are over, and blocking is still on", f.relaxed)
        later(1_000)
        verdict(true)
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `and it is short again when the screen goes off once more`() {
        connect(works = true)
        f.screenOff(now)
        later(1_000)
        connect("cafe", false)
        val gone = now
        f.screenOff(now)
        later(1_000)
        f.screenOn()
        later(1_000)
        f.screenOff(now)
        assertEquals(gone + GRACE_MS, f.at)
        assertEquals(GRACE_MS - 2_000, waitOut())
        assertTrue(f.relaxed)
    }

    @Test fun `with the screen on a new connection without internet waits its full time`() {
        connect(works = true)
        f.screenOff(now)
        later(1_000)
        connect("cafe", false)
        f.screenOff(now)
        later(1_000)
        f.screenOn()
        assertEquals(PATIENCE_MS - 1_000, waitOut())
        assertTrue(f.relaxed)
    }

    @Test fun `the screen coming on changes nothing else`() {
        // Blocking simply works.
        connect(works = true)
        f.screenOn()
        assertFalse(f.relaxed)
        assertNull(f.at)
        // A connection that has had internet loses it with the screen on: its wait stays as it is.
        later(60_000)
        verdict(false)
        val wait = f.at
        later(1_000)
        f.screenOn()
        assertEquals(wait, f.at)
        // Blocking is aside: the time of its next try stays as it is.
        waitOut()
        assertTrue(f.relaxed)
        val next = f.at
        f.screenOn()
        assertTrue(f.relaxed)
        assertEquals(next, f.at)
        // No network at all.
        connect(null, false)
        f.screenOn()
        assertNull(f.at)
    }

    @Test fun `a try that found no internet keeps its wait when the screen comes on`() {
        connectToRefusingNetwork()
        later(soon())
        f.due(now, wanted = true)
        assertFalse(f.relaxed)
        // Tried with the internet there, and it went.
        later(4_500)
        verdict(false)
        val wait = f.at
        f.screenOn()
        assertEquals(wait, f.at)
    }

    @Test fun `the screen going off changes nothing where blocking simply works, or where it is already aside`() {
        connect(works = true)
        f.screenOff(now)
        assertFalse(f.relaxed)
        assertNull(f.at)
        connect("cafe", false)
        waitOut()
        val at = f.at
        f.screenOff(now)
        assertTrue(f.relaxed)
        assertEquals(at, f.at)
        connect(null, false)
        f.screenOff(now)
        assertFalse("with no network there is nothing to step aside for", f.relaxed)
    }

    @Test fun `a timer that fires before its time changes nothing`() {
        connect(works = false)
        val at = f.at
        f.due(now + PATIENCE_MS - 1, wanted = true)
        assertFalse(f.relaxed)
        assertEquals(at, f.at)
    }

    @Test fun `turning blocking off forgets what was learned, with or without a timer running`() {
        connectToRefusingNetwork()
        tryAndFail()
        connect("mobile", true)
        f.forget()
        assertFalse(f.relaxed)
        assertNull(f.at)
        connect("wifi", false)
        assertFalse("turned on again, blocking is tried on the Wi-Fi like on a new network", f.relaxed)
        assertEquals(now + PATIENCE_MS, f.at)
    }

    @Test fun `with no network there is nothing to step aside for`() {
        connectToRefusingNetwork()
        connect(null, false)
        assertFalse(f.relaxed)
        // GoalGuard writes the setting back, which reports itself as a change of the setting.
        f.turnedOn(now)
        assertNull(f.at)
        assertFalse(f.relaxed)
    }

    @Test fun `nothing steps aside while blocking is turned off`() {
        connect(works = false)
        waitOut(wanted = false)
        assertFalse(f.relaxed)
        assertNull(f.at)
        // Turned on later, on a network that still has no internet: the wait starts then.
        f.turnedOn(now)
        assertEquals(now + PATIENCE_MS, f.at)
        f.turnedOn(now + 5_000)
        assertEquals("a second change of the setting does not restart it", now + PATIENCE_MS, f.at)
        waitOut()
        assertTrue(f.relaxed)
    }

    @Test fun `turning blocking on where the internet works waits for nothing`() {
        connect(works = true)
        f.turnedOn(now)
        assertNull(f.at)
        assertFalse(f.relaxed)
    }

    @Test fun `blocking turned off while aside is no longer aside, on any network`() {
        connectToRefusingNetwork()
        tryAndFail()
        connect("mobile", false)
        waitOut(wanted = false)
        assertFalse(f.relaxed)
        assertNull(f.at)
        connect("wifi", true)
        assertFalse(f.relaxed)
    }

    /** One of the phone's two connections. A refusing one reacts to blocking after [down], and to its absence after [up]. */
    private class Link(val kind: String, val down: Long, val up: Long) {
        var name = kind
        var ok = true
        var changeAt: Long? = null
    }

    /**
     * A phone with Wi-Fi and mobile data, as Android runs it. A network that refuses private DNS loses its internet a
     * few seconds after blocking is on and has it back a few seconds after blocking steps aside. The phone uses Wi-Fi
     * unless only mobile data has internet. Returns the seconds without working internet, and how often blocking
     * changed, over [hours]. With [mobileFirst], mobile data is always the first to have its internet back. With
     * [rejoin], the Wi-Fi reconnects every so often, which makes it a new network to Android.
     */
    private fun phone(refusing: Set<String>, hours: Int, mobileFirst: Boolean = false, rejoin: Boolean = false): Run {
        val links = listOf(Link("wifi", down = 4_000, up = if (mobileFirst) 6_000 else 2_000), Link("mobile", down = 7_000, up = 3_000))
        var using: String? = null
        var told: Boolean? = null
        var strict = true
        var offline = 0
        val changed = ArrayList<Long>()
        val start = now
        val end = now + hours * 60 * MINUTE_MS
        while (now < end) {
            if (rejoin && now > start && (now - start) % (17 * MINUTE_MS) == 0L) {
                // A new connection has yet to show that it has internet.
                links[0].name = "wifi ${now - start}"
                links[0].ok = false
                links[0].changeAt = null
            }
            for (link in links) {
                val shouldWork = link.kind !in refusing || !strict
                if (shouldWork == link.ok) link.changeAt = null
                else if (link.changeAt == null) link.changeAt = now + if (shouldWork) link.up else link.down
                if (link.changeAt?.let { it <= now } == true) {
                    link.ok = shouldWork
                    link.changeAt = null
                }
            }
            val best = if (links[0].ok || !links[1].ok) links[0] else links[1]
            if (best.name != using || told != best.ok) {
                using = best.name
                told = best.ok
                f.network(best.name, best.ok, now, rank = if (best.kind == "mobile") 0 else 1)
            }
            while (f.at?.let { it <= now } == true) f.due(now, wanted = true)
            if (strict == f.relaxed) changed += now
            strict = !f.relaxed
            // Names stop resolving on a refusing network the moment blocking is on, whatever Android still believes.
            if (!best.ok || strict && best.kind in refusing) offline++
            later(1_000)
        }
        val burst = changed.indices.maxOfOrNull { i -> changed.count { it in changed[i] until changed[i] + 5 * MINUTE_MS } } ?: 0
        return Run(offline, changed.size, burst)
    }

    /** Seconds without working internet, how often blocking changed, and the most changes within any five minutes. */
    private data class Run(val offline: Int, val changes: Int, val burst: Int)

    @Test fun `two networks that both refuse blocking do not send it on and off without end`() {
        val (offline, changes, burst) = phone(refusing = setOf("wifi", "mobile"), hours = 6)
        // At first about a minute, then some seconds for each try: after 10, 20 and 40 minutes, then once an hour.
        assertTrue("$offline s without internet in six hours", offline < 180)
        assertTrue("blocking changed $changes times in six hours", changes < 30)
        assertTrue("blocking changed $burst times within five minutes", burst <= 8)
    }

    @Test fun `two refusing networks settle also when mobile data is always the first to recover`() {
        val (offline, changes, burst) = phone(refusing = setOf("wifi", "mobile"), hours = 6, mobileFirst = true)
        // Each try now costs a second look at mobile data as well, and still only seconds.
        assertTrue("$offline s without internet in six hours", offline < 300)
        assertTrue("blocking changed $changes times in six hours", changes < 50)
        assertTrue("blocking changed $burst times within five minutes", burst <= 8)
    }

    @Test fun `two refusing networks settle also when the Wi-Fi keeps reconnecting`() {
        // Every new connection is a network the phone has not met: about a minute until it is known, and no more.
        val joins = 6 * 60 / 17 + 1
        for (mobileFirst in listOf(false, true)) {
            val (offline, changes, burst) = FilterFallbackTest().phone(refusing = setOf("wifi", "mobile"), hours = 6, mobileFirst = mobileFirst, rejoin = true)
            assertTrue("$offline s without internet over $joins connections", offline < joins * 60)
            assertTrue("blocking changed $changes times over $joins connections", changes < joins * 8)
            assertTrue("blocking changed $burst times within five minutes", burst <= 8)
        }
    }

    @Test fun `a Wi-Fi that keeps reconnecting and works with blocking is left alone`() {
        val (offline, changes) = phone(refusing = setOf("mobile"), hours = 6, rejoin = true)
        // Only the moment each new connection needs to show that it has internet.
        assertEquals(0, changes)
        assertTrue("$offline s without internet over ${6 * 60 / 17} connections", offline <= 6 * 60 / 17 * 3)
    }

    @Test fun `with one refusing network the phone moves to the other and blocking stays on`() {
        val (offline, changes) = phone(refusing = setOf("wifi"), hours = 6)
        assertEquals(0, changes)
        assertTrue("$offline s without internet", offline < 10)
    }

    @Test fun `networks that accept blocking are left alone`() {
        val (offline, changes) = phone(refusing = emptySet(), hours = 6)
        assertEquals(0, offline)
        assertEquals(0, changes)
    }
}
