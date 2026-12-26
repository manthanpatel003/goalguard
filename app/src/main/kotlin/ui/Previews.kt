package com.goalguard.app.ui

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.goalguard.app.*
import java.time.LocalDate

/** Shared example states for previews and screenshot tests. */
object Samples {
    private val day = LocalDate.of(2026, 1, 9)
    /** A fixed moment, so countdowns in screenshots never change. */
    const val NOW = 1_767_979_200_000L
    val week = listOf(null, null, 47, 63, 38, 52, 17).mapIndexed { i, m -> DayUsage(day.minusDays(6L - i), m?.let { it * 60_000L }) }
    val active = AppState(
        usedMs = 17 * 60_000L, sessionUsedMs = 132_000, week = week, filtered = true, now = NOW, resetAt = NOW + 580 * 60_000L,
        link = LaptopLink(developer = true, debugging = true),
    )
    val low = active.copy(sessionUsedMs = 262_000)
    val locked = active.copy(usedMs = 60 * 60_000L, block = Block.DAY, week = week.dropLast(1) + DayUsage(day, 60 * 60_000L))
    val onBreak = active.copy(block = Block.BREAK, breakUntil = NOW + 384_000)
    val setup = AppState(monitoring = Monitoring.NEEDS_ACCESS, missing = SetupStep.entries, now = NOW)
    val filterOff = active.copy(missing = listOf(SetupStep.WEBSITES), filtered = false)
    val guarded = active.copy(filtered = false, guard = true)
    val stopped = active.copy(monitoring = Monitoring.STOPPED, missing = listOf(SetupStep.BATTERY))
    val connected = active.copy(
        link = LaptopLink(true, true, true, NOW - 3_000, "Limits set to 1 h a day, 5 min at a time, 10 min break", NOW - 26 * 3_600_000L),
    )
    val unplugged = active.copy(link = LaptopLink())
    const val PARAGRAPHS = "You will remember none of these reels tomorrow.\n\nYou are not resting. You are hiding from the work that " +
        "changes things. The goal is still there. Only your time is gone.\n\nSomeone hungrier is doing the work right now.\n\nPut it down. Go and build."
    const val LONG = "Remember the promise you made to yourself. The people who count on you are still counting, the work is still waiting, and " +
        "tomorrow morning you will be glad you stopped here. Put the phone down, drink some water, and do the next small piece of real work."
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "Large text", fontScale = 1.8f)
annotation class ThemePreviews

@Composable private fun Sample(content: @Composable () -> Unit) = GoalGuardTheme { Surface { content() } }

@ThemePreviews @Composable private fun HomeActive() = Sample { HomeScreen(Samples.active, {}, {}, {}) }
@ThemePreviews @Composable private fun HomeLocked() = Sample { HomeScreen(Samples.locked, {}, {}, {}) }
@Preview @Composable private fun HomeBreak() = Sample { HomeScreen(Samples.onBreak, {}, {}, {}) }
@Preview @Composable private fun HomeLoading() = Sample { HomeScreen(null, {}, {}, {}) }
@Preview @Composable private fun HomeError() = Sample { HomeScreen(Samples.stopped, {}, {}, {}) }
@Preview(widthDp = 840, heightDp = 480) @Composable private fun HomeWide() = Sample { HomeScreen(Samples.active, {}, {}, {}) }
@ThemePreviews @Composable private fun LimitsPreview() = Sample { LimitsScreen(Samples.active) {} }
@ThemePreviews @Composable private fun WebsitesOn() = Sample { WebsitesScreen(Samples.active, false, {}, {}, {}) }
@Preview @Composable private fun WebsitesOff() = Sample { WebsitesScreen(Samples.filterOff, true, {}, {}, {}) }
@ThemePreviews @Composable private fun SettingsPreview() = Sample { SettingsScreen(Samples.active, Prefs(), "1.0", {}, {}, {}, {}) }
@ThemePreviews @Composable private fun Reminder() = Sample { ReminderScreen(Prefs(), VoiceState.PHONE_SILENT, {}, {}, {}, {}, {}, {}, emptyList(), {}, {}, {}) }
@ThemePreviews @Composable private fun Protection() = Sample { ProtectionScreen(Samples.setup, setOf(SetupStep.USAGE), {}, {}, {}) }
@ThemePreviews @Composable private fun LaptopPreview() = Sample { LaptopScreen(Samples.active, {}, {}) }
@Preview @Composable private fun LaptopConnected() = Sample { LaptopScreen(Samples.connected, {}, {}) }
@Preview @Composable private fun Intervention() = GoalGuardTheme(ThemeMode.DARK) { InterventionScreen("Instagram is finished for today", Samples.LONG, "Put the phone down", Shock.Drawn(Scene.SKULL)) {} }
