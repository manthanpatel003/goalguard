package com.goalguard.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.goalguard.app.*

/**
 * The rules, said once and plainly. They are read here and changed on the laptop, so this page has no controls: the
 * numbers themselves are the design.
 */
@Composable
fun LimitsScreen(state: AppState?, onOpen: (String) -> Unit) = Page {
    val limits = state?.limits ?: Limits()
    PageTitle("Limits")
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Rule(formatDuration(limits.dailyMs), "a day", "All the Instagram you get from one ${resetClock()} to the next.")
        Rule(
            formatDuration(limits.sessionMs), "at a time",
            when (state?.lockLevel) {
                3 -> "Then Instagram can't be opened until the break is over."
                1 -> if (SetupStep.OVERLAY in state.missing) "Then a notification shows your reminder." else "Then your reminder covers Instagram."
                else -> "Then your screen locks and your reminder is waiting."
            },
        )
        Rule(formatDuration(limits.breakMs), "break", "After every session, before Instagram opens again.")
        Rule(resetClock(), "fresh start", "Staying up past midnight doesn't buy a new day.")
    }
    Rhythm(limits)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    if (state != null && state.monitoring != Monitoring.NEEDS_ACCESS) {
        Today(state)
        Week(state)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        SectionHeader("Changing your limits")
        Supporting("Limits can't be changed on this phone. That is on purpose: a weak moment can't buy you more time.")
        RowGroup {
            GroupRow(
                "Change them from your laptop",
                if (state?.link?.talking(state.now) == true) "Your laptop is connected" else "See how to connect",
                GoalIcons.Laptop,
            ) { onOpen(Routes.LAPTOP) }
        }
    }
}

/** A number big enough to be the heading, with its unit beside it. */
@Composable
private fun Rule(value: String, unit: String, meaning: String) = Column(Modifier.semantics(mergeDescendants = true) {}) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Text(value, Modifier.alignByBaseline(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(unit, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium)
    }
    Supporting(meaning)
}

/** The day's rhythm to scale: short sessions, long breaks. Seeing the gap is the point. */
@Composable
private fun Rhythm(limits: Limits) {
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.surfaceContainerHighest
    val words = "${formatDuration(limits.sessionMs)} on, ${formatDuration(limits.breakMs)} off, until your ${formatDuration(limits.dailyMs)} is used."
    Column(Modifier.clearAndSetSemantics { contentDescription = "The rhythm of a day: $words" }, Arrangement.spacedBy(Space.s)) {
        Canvas(Modifier.fillMaxWidth().height(20.dp)) {
            val gap = 4.dp.toPx()
            val radius = CornerRadius(6.dp.toPx())
            // Three sessions with two breaks between them. A session never gets too thin to see.
            val session = maxOf((size.width - 4 * gap) * limits.sessionMin / (3f * limits.sessionMin + 2f * limits.breakMin), 10.dp.toPx())
            val rest = (size.width - 4 * gap - 3 * session) / 2
            var x = 0f
            repeat(3) { i ->
                drawRoundRect(on, Offset(x, 0f), Size(session, size.height), radius)
                x += session + gap
                if (i < 2) {
                    drawRoundRect(off, Offset(x, size.height * 0.3f), Size(rest, size.height * 0.4f), radius)
                    x += rest + gap
                }
            }
        }
        Supporting(words)
    }
}
