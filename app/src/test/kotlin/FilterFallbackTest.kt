package com.goalguard.app

import com.goalguard.app.FilterFallback.Companion.HELD_MS
import com.goalguard.app.FilterFallback.Companion.MAX_RETRY_MS
import com.goalguard.app.FilterFallback.Companion.PATIENCE_MS
import com.goalguard.app.FilterFallback.Companion.RETRY_MS
import com.goalguard.app.FilterFallback.Companion.SHORT_PATIENCE_MS
import com.goalguard.app.FilterFallback.Companion.SOON_MS
import org.junit.Assert.*
import org.junit.Test

/** Walks website blocking through the networks a phone meets. The clock is moved by hand. */
class FilterFallbackTest {
    private val f = FilterFallback()
    private var now = 1_000_000L

    private fun later(ms: Long) { now += ms }
    private fun verdict(works: Boolean) = f.verdict(works, now)

    /** Lets the waiting time pass and answers it, as the phone's timer would. */
    private fun waitOut(wanted: Boolean = true): Long {
        val wait = f.at!! - now
        now = f.at!!
        f.due(now, wanted)
        return wait
    }

    /** A network that refuses private DNS: no internet with blocking, internet without. */
    private fun connectToRefusingNetwork() {
        f.reset()
        verdict(false)
        assertEquals(PATIENCE_MS, waitOut())
        assertTrue(f.relaxed)
        verdict(true)
    }

    /** Blocking returns, the internet goes within seconds, and blocking steps aside again. Returns the wait for the next try. */
    private fun tryAndFail(): Long {
        waitOut()
        assertFalse("blocking is being tried", f.relaxed)
        later(4_000)
        verdict(false)
        assertEquals("known cause, short wait", SHORT_PATIENCE_MS, waitOut())
        assertTrue(f.relaxed)
        val next = f.at!! - now
        verdict(true)
        return next
    }

    @Test fun `a network with internet keeps blocking on and waits for nothing`() {
        f.reset()
        verdict(true)
        assertFalse(f.relaxed)
        assertNull(f.at)
    }

    @Test fun `a short loss of internet changes nothing`() {
        f.reset()
        verdict(true)
        verdict(false)
        assertEquals(now + PATIENCE_MS, f.at)
        later(PATIENCE_MS - 1)
        verdict(true)
        assertNull(f.at)
        assertFalse(f.relaxed)
    }

    @Test fun `after a sign-in page blocking is back within seconds`() {
        f.reset()
        verdict(false)
        waitOut()
        assertTrue("stepped aside while the owner signs in", f.relaxed)
        later(40_000)
        verdict(true)
        assertEquals("not ten minutes later", SOON_MS, waitOut())
        assertFalse(f.relaxed)
        assertNull("and nothing more to wait for", f.at)
    }

    @Test fun `a weak signal brings blocking back every time`() {
        f.reset()
        verdict(true)
        repeat(4) {
            later(HELD_MS + 1)
            verdict(false)
            assertEquals(PATIENCE_MS, waitOut())
            assertTrue(f.relaxed)
            later(90_000)
            verdict(true)
            assertEquals(SOON_MS, waitOut())
            assertFalse(f.relaxed)
        }
    }

    @Test fun `a network that refuses blocking is tried less and less often`() {
        connectToRefusingNetwork()
        assertEquals("the first try comes at once", now + SOON_MS, f.at)
        assertEquals(RETRY_MS, tryAndFail())
        assertEquals("the internet is back, and blocking stays aside until its time", now + RETRY_MS, f.at)
        assertEquals(2 * RETRY_MS, tryAndFail())
        assertEquals(4 * RETRY_MS, tryAndFail())
        assertEquals(MAX_RETRY_MS, tryAndFail())
        assertEquals("never rarer than this", MAX_RETRY_MS, tryAndFail())
    }

    @Test fun `on a refusing network the internet is gone for seconds, not for a patience every ten minutes`() {
        connectToRefusingNetwork()
        tryAndFail()
        val before = now
        waitOut()
        later(4_000)
        verdict(false)
        waitOut()
        assertTrue(f.relaxed)
        assertTrue("one try costs ${now - before - RETRY_MS} ms", now - before - RETRY_MS < PATIENCE_MS)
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
        assertEquals(SOON_MS, waitOut())
        assertFalse(f.relaxed)
    }

    @Test fun `a network with no internet at all is tried every ten minutes`() {
        f.reset()
        verdict(false)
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
        assertEquals(SOON_MS, waitOut())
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
        f.reset()
        assertFalse(f.relaxed)
        assertNull(f.at)
        verdict(false)
        waitOut()
        verdict(true)
        assertEquals("the old network's refusals are forgotten", SOON_MS, waitOut())
    }

    @Test fun `nothing steps aside while blocking is turned off`() {
        f.reset()
        verdict(false)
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
        f.reset()
        verdict(true)
        f.turnedOn(now)
        assertNull(f.at)
        assertFalse(f.relaxed)
    }

    @Test fun `blocking turned off while aside is no longer aside`() {
        connectToRefusingNetwork()
        waitOut(wanted = false)
        assertFalse(f.relaxed)
        assertNull(f.at)
    }
}
