package com.goalguard.app

import com.goalguard.app.ui.AppState
import org.junit.Assert.*
import org.junit.Test

class AppStateTest {
    @Test fun `time left is the session, capped by the day and zero while blocked`() {
        val min = 60_000L
        assertEquals(4 * min, AppState(usedMs = 20 * min, sessionUsedMs = min).remainingMs)
        assertEquals(2 * min, AppState(usedMs = 58 * min).remainingMs)
        assertEquals(0, AppState(usedMs = 61 * min).remainingMs)
        assertEquals(0, AppState(block = Block.BREAK).remainingMs)
        assertEquals(0, AppState(block = Block.DAY).remainingMs)
    }

    @Test fun `filter is on only when its step is done`() {
        assertTrue(AppState().filterOn)
        assertFalse(AppState(missing = listOf(SetupStep.WEBSITES)).filterOn)
    }

    @Test fun `what is left of the day and of a break`() {
        val min = 60_000L
        assertEquals(40 * min, AppState(usedMs = 20 * min).dayLeftMs)
        assertEquals(0, AppState(usedMs = 70 * min).dayLeftMs)
        assertEquals("a day lock leaves nothing, whatever the count says", 0L, AppState(usedMs = 20 * min, block = Block.DAY).dayLeftMs)
        val resting = AppState(block = Block.BREAK, limits = Limits(60, 5, 10), now = 1_000_000, breakUntil = 1_000_000 + 4 * min)
        assertEquals(4 * min, resting.breakLeftMs)
        assertEquals(0.6f, resting.breakProgress, 0.001f)
        assertEquals(0, resting.copy(now = resting.breakUntil + 5).breakLeftMs)
        assertEquals(1f, resting.copy(now = resting.breakUntil + 5).breakProgress, 0f)
        assertEquals("no break, no progress", 0f, AppState(breakUntil = 5 * min).breakProgress, 0f)
        assertEquals(0, AppState(breakUntil = 5 * min).breakLeftMs)
    }

    @Test fun `lock strength has three levels`() {
        val none = listOf(SetupStep.ADMIN, SetupStep.WEBSITES)
        assertEquals(1, AppState(missing = none).lockLevel)
        assertEquals(2, AppState(missing = listOf(SetupStep.WEBSITES)).lockLevel)
        assertEquals(2, AppState(missing = none, guard = true).lockLevel)
        assertEquals(3, AppState(missing = none, fullLock = true).lockLevel)
    }

    @Test fun `every permission explains itself`() {
        for (s in SetupStep.entries) for (t in listOf(s.label, s.why, s.without, s.action)) assertTrue("$s", t.isNotBlank())
    }
}
