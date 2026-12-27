package com.goalguard.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Base64

class LaptopLinkTest {
    private val now = 1_767_979_200_000L

    @Test fun `the laptop is there only while it keeps asking`() {
        assertFalse(LaptopLink().talking(now))
        assertTrue(LaptopLink(seenAt = now - 5_000).talking(now))
        assertTrue(LaptopLink(seenAt = now - LaptopLink.TALKING_MS).talking(now))
        assertFalse(LaptopLink(seenAt = now - LaptopLink.TALKING_MS - 1).talking(now))
        assertFalse("a clock set back must not look connected", LaptopLink(seenAt = now + 60_000).talking(now))
    }

    @Test fun `steps are done in order`() {
        assertEquals(LinkStep.DEVELOPER, LaptopLink().next(now))
        assertEquals(LinkStep.DEBUGGING, LaptopLink(developer = true).next(now))
        assertEquals(LinkStep.CABLE, LaptopLink(developer = true, debugging = true).next(now))
        assertEquals(LinkStep.CONTROL, LaptopLink(developer = true, debugging = true, cable = true).next(now))
        assertNull(LaptopLink(developer = true, debugging = true, cable = true, seenAt = now).next(now))
    }

    @Test fun `later proof covers earlier steps`() {
        assertTrue("debugging can only be on with developer options", LaptopLink(debugging = true).done(LinkStep.DEVELOPER, now))
        assertFalse("a charger is not a laptop", LaptopLink(cable = true).done(LinkStep.CABLE, now))
        val answering = LaptopLink(seenAt = now - 1_000)
        for (step in LinkStep.entries) assertTrue("$step", answering.done(step, now))
    }

    @Test fun `every step says what to do`() {
        for (step in LinkStep.entries) {
            assertTrue("$step", step.label.isNotBlank() && step.how.endsWith("."))
            assertNotEquals("$step", "", step.action)
        }
    }

    private val sample = PhoneStatus(
        version = "0.5.3", now = now, limits = Limits(60, 5, 30), usedMs = 1_020_000, sessionUsedMs = 132_000, inUse = true,
        block = Block.BREAK, breakUntil = 1_767_980_000_000, resetAt = 1_768_014_000_000, counting = true, watching = true,
        mode = "filter", filter = "family.cloudflare-dns.com", paused = false, admin = true, missing = listOf("BATTERY"),
        message = "He said \"stop\".\nNow, caf\u00e9.", week = listOf(null, 38, 47, 63, 41, 52, 17), error = null,
    )

    /** The same file is read by the laptop's tests, so the two sides cannot drift apart unnoticed. */
    @Test fun `the answer to the laptop is the agreed one`() {
        val agreed = File("../laptop/control/tests/phone_status.json").readText().trim()
        assertEquals(agreed, sample.toJson())
    }

    @Test fun `the answer is one line of plain characters`() {
        val json = sample.copy(message = "line one\r\n\ttab \u0aae\u0abe \\ \"q\" \u0001", error = "bad \"thing\"", filter = null, week = null).toJson()
        assertTrue(json.all { it in ' '..'~' })
        assertTrue(json, json.contains("\"message\":\"line one\\r\\n\\ttab \\u0aae\\u0abe \\\\ \\\"q\\\" \\u0001\""))
        assertTrue(json.contains("\"filter\":null,") && json.contains("\"week\":null,") && json.endsWith("\"error\":\"bad \\\"thing\\\"\"}"))
        assertTrue(sample.copy(missing = emptyList()).toJson().contains("\"missing\":[],"))
        assertTrue(sample.copy(paused = true).toJson().contains("\"paused\":true,"))
    }

    private fun encode(text: String) = Base64.getUrlEncoder().encodeToString(text.toByteArray())

    @Test fun `a reminder from the laptop arrives as it was written`() {
        val text = "Mom's \"words\"; \$(rm -rf) & more\n\u0aae\u0abe"
        assertEquals(text, decodeMessage(encode("  $text \n")))
        assertEquals("x".repeat(MESSAGE_MAX), decodeMessage(encode("x".repeat(MESSAGE_MAX))))
    }

    @Test fun `a broken reminder is refused`() {
        for (bad in listOf(null, "", "   ", "not base64!", encode("   "), encode("x".repeat(MESSAGE_MAX + 1)), encode("a\u0000b"))) {
            assertNull("$bad", decodeMessage(bad))
        }
    }

    @Test fun `the strongest protection names the mode`() {
        assertEquals("owner", protectionMode(owner = true, filter = true, guard = true))
        assertEquals("filter", protectionMode(owner = false, filter = true, guard = true))
        assertEquals("guard", protectionMode(owner = false, filter = false, guard = true))
        assertEquals("basic", protectionMode(owner = false, filter = false, guard = false))
    }
}
