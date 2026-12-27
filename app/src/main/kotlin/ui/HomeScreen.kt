package com.goalguard.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.goalguard.app.*
import java.time.format.TextStyle
import java.util.Locale

/**
 * Answers, in this order: is it watching, how long is left right now, how much of today is gone, and what are the rules.
 * Wide screens show the week beside it instead of stretching.
 */
@Composable
fun HomeScreen(state: AppState?, onBegin: (SetupStep) -> Unit, onOpen: (String) -> Unit, onRestart: () -> Unit) {
    val openProtection = { onOpen(Routes.PROTECTION) }
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
            val twoColumns = maxWidth >= 600.dp
            val tall = maxHeight >= 640.dp
            Column(
                Modifier.widthIn(max = if (twoColumns) 1000.dp else Space.maxContent).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = Space.l, vertical = Space.s),
            ) {
                if (!twoColumns) BrandRow()
                Status(state, openProtection)
                if (twoColumns) Row(Modifier.padding(top = Space.m), Arrangement.spacedBy(Space.xxl)) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(Space.l)) {
                        TimeLeft(state)
                        NextStep(state, onBegin, openProtection, onRestart, onOpen)
                        Rules(state, onOpen)
                    }
                    Column(Modifier.weight(1f), Arrangement.spacedBy(Space.xl)) {
                        Today(state)
                        Week(state)
                    }
                } else {
                    Spacer(Modifier.height(if (tall) Space.l else Space.s))
                    TimeLeft(state)
                    Spacer(Modifier.height(Space.xl))
                    NextStep(state, onBegin, openProtection, onRestart, onOpen)
                    Today(state, Modifier.padding(bottom = Space.xl))
                    Rules(state, onOpen)
                }
                Spacer(Modifier.height(Space.l))
            }
        }
    }
}

@Composable
private fun Status(state: AppState?, onOpen: () -> Unit) {
    val (text, tone) = when {
        state == null || state.monitoring == Monitoring.STARTING -> "Starting" to Tone.WORKING
        state.monitoring == Monitoring.NEEDS_ACCESS -> "Not watching Instagram yet" to Tone.ATTENTION
        state.monitoring == Monitoring.STOPPED -> "Protection has stopped" to Tone.ATTENTION
        state.filterPaused -> "Watching Instagram. Website blocking is paused" to Tone.GOOD
        state.filterOn -> "Watching Instagram, blocking websites" to Tone.GOOD
        else -> "Watching Instagram" to Tone.GOOD
    }
    StatusLine(text, tone, onClick = onOpen)
}

/** The answer the owner opens the app for. Every state keeps the same layout, so nothing jumps. */
@Composable
fun TimeLeft(state: AppState?) {
    val tracked = state != null && state.monitoring != Monitoring.NEEDS_ACCESS
    val limits = state?.limits ?: Limits()
    val left = state?.remainingMs ?: 0L
    val rule = "${formatDuration(limits.dailyMs)} a day, ${formatDuration(limits.sessionMs)} at a time"
    val onBreak = state?.block == Block.BREAK
    val dayOver = state?.block == Block.DAY
    val label = when {
        dayOver -> "Instagram is closed"
        onBreak -> "Break ends in"
        tracked || state == null -> "Left in this session"
        else -> "One session"
    }
    val after = when {
        state == null -> "Reading today's time"
        dayOver -> "It opens again at ${resetClock()}, ${formatWait(state.resetAt - state.now)}."
        onBreak -> "Instagram opens again at ${formatClock(state.breakUntil)}."
        !tracked -> rule
        else -> null
    }
    val spoken = when {
        state == null -> "Loading today's Instagram time"
        !tracked -> "Instagram time is not counted yet. Your limit is $rule."
        dayOver -> "Done for today. $after"
        onBreak -> "On a break. ${spokenTime(state.breakLeftMs)} until Instagram opens again."
        else -> "${spokenTime(left)} of Instagram left in this session."
    }
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (dayOver) Text("Done for today", Modifier.padding(top = Space.s), style = MaterialTheme.typography.displaySmall)
        else BoxWithConstraints {
            // Sized from the width so the digits always fit, whatever the font setting.
            val size = with(LocalDensity.current) { (maxWidth * 0.32f).coerceIn(72.dp, 120.dp).toSp() }
            Text(
                when {
                    state == null -> "–:––"
                    onBreak -> formatTime((state.breakLeftMs + 999) / 1000)
                    !tracked -> formatTime(limits.sessionMs / 1000)
                    else -> formatTime((left + 999) / 1000)
                },
                style = MaterialTheme.typography.displayLarge.copy(fontSize = size, lineHeight = size * 1.1f), maxLines = 1,
            )
        }
        Spacer(Modifier.height(Space.m))
        // On a break the bars fill back up, in a quieter colour, until Instagram opens.
        MinuteBars(
            when {
                state == null -> null
                onBreak -> (state.breakProgress * limits.sessionMs).toLong()
                tracked -> left
                else -> limits.sessionMs
            },
            sessionMs = limits.sessionMs, refilling = onBreak,
        )
        if (after != null) Supporting(after, Modifier.padding(top = Space.sm))
    }
}

private fun spokenTime(ms: Long): String {
    val s = ms / 1000
    val minutes = "${s / 60} ${if (s / 60 == 1L) "minute" else "minutes"}"
    return if (s % 60 == 0L) minutes else "$minutes ${s % 60} seconds"
}

/** At most one thing to do, most important first. */
@Composable
private fun NextStep(state: AppState?, onBegin: (SetupStep) -> Unit, onOpenProtection: () -> Unit, onRestart: () -> Unit, onOpen: (String) -> Unit) {
    if (state == null) return
    val next = state.missing.firstOrNull()
    AnimatedVisibility(state.error != null || state.monitoring == Monitoring.STOPPED || next != null) {
        Box(Modifier.padding(bottom = Space.xl)) {
            when {
                next == SetupStep.USAGE -> Notice("Start counting", next.why, action = next.action, onAction = { onBegin(next) })
                state.monitoring == Monitoring.STOPPED -> Notice(
                    "Your limit isn't running", "Instagram time isn't being counted. Your phone may have closed GoalGuard.",
                    action = "Start again", error = true, onAction = onRestart,
                )
                state.error != null -> Notice("Part of your protection failed", state.error, action = "Open Protection", error = true, onAction = onOpenProtection)
                // There are two ways to turn this one on, so it leads to the page that explains both.
                next == SetupStep.WEBSITES -> Notice(next.off, next.without, action = "See how to turn it on", onAction = { onOpen(Routes.WEBSITES) })
                next != null -> Notice(next.off, next.without, action = next.action, onAction = { onBegin(next) })
            }
        }
    }
}

/** The whole day at a glance: one block for each session you get. */
@Composable
fun Today(state: AppState?, modifier: Modifier = Modifier) {
    if (state == null || state.monitoring == Monitoring.NEEDS_ACCESS) return
    val used = state.usedText
    val left = state.leftText
    Column(
        modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Today. $used used, $left left. A fresh day starts at ${resetClock()}." },
        Arrangement.spacedBy(Space.sm),
    ) {
        SectionHeader("Today")
        DayStrip(state.dayLeftMs, state.limits)
        Stats("Used" to used, "Left" to left, "Fresh start" to resetClock())
    }
}

/** What is in force, each row leading to the place that explains it. */
@Composable
private fun Rules(state: AppState?, onOpen: (String) -> Unit) {
    val limits = state?.limits ?: Limits()
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        SectionHeader("Your rules")
        RowGroup {
            GroupRow(
                "Instagram", "${formatDuration(limits.sessionMs)} at a time, then a ${formatDuration(limits.breakMs)} break",
                GoalIcons.Timer,
            ) { onOpen(Routes.LIMITS) }
            GroupRow(
                "Websites",
                when {
                    state == null -> "Checking"
                    !state.filterOn -> "Blocking is off"
                    state.fullLock -> "Chrome and Brave refuse blocked websites"
                    state.filterPaused -> "Paused on this network. It turns itself back on"
                    state.filtered -> "Adult websites are blocked"
                    else -> "Blocked websites close and lock your screen"
                },
                GoalIcons.Globe,
            ) { onOpen(Routes.WEBSITES) }
            GroupRow(
                "Changes", if (state?.link?.talking(state.now) == true) "Your laptop is connected" else "Only from your laptop",
                GoalIcons.Laptop,
            ) { onOpen(Routes.LAPTOP) }
        }
    }
}

@Composable
fun Week(state: AppState?) {
    val week = state?.week.orEmpty()
    if (state == null || state.monitoring == Monitoring.NEEDS_ACCESS) return
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        SectionHeader("Last 7 days")
        if (week.isEmpty()) return@Column Supporting("Reading your phone's records")
        val yesterday = week.getOrNull(week.size - 2)?.usedMs
        Supporting(
            when {
                week.dropLast(1).all { it.usedMs == null } -> "Your phone has no earlier records yet. Days appear here as you go."
                yesterday == null -> "No record for yesterday."
                yesterday == 0L -> "No Instagram yesterday."
                yesterday <= state.limits.dailyMs -> "${formatDuration(yesterday)} yesterday, inside your limit."
                else -> "${formatDuration(yesterday)} yesterday, over your limit."
            },
        )
        WeekChart(week, state.limits)
    }
}

@Composable
private fun WeekChart(week: List<DayUsage>, limits: Limits) {
    val locale = Locale.getDefault()
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val dayStyle = if (largeText) TextStyle.NARROW else TextStyle.SHORT
    val top = maxOf(limits.dailyMs * 5 / 4, week.maxOf { it.usedMs ?: 0L })
    val scheme = MaterialTheme.colorScheme
    val spoken = week.joinToString(". ") {
        val over = if ((it.usedMs ?: 0L) > limits.dailyMs) ", over your limit" else ""
        "${it.date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)}, ${it.usedMs?.let(::formatDuration) ?: "no record"}$over"
    }
    Column(Modifier.fillMaxWidth().padding(top = Space.m).clearAndSetSemantics { contentDescription = "Instagram each day. $spoken" }) {
        Row(Modifier.fillMaxWidth()) {
            for (day in week) {
                // A day over the limit is marked by colour, weight and its bar crossing the dashed line.
                val over = (day.usedMs ?: 0L) > limits.dailyMs
                Text(
                    day.usedMs?.let { "${it / 60_000}" } ?: "–", Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium, fontWeight = if (over) FontWeight.Bold else null,
                    color = if (over) scheme.error else scheme.onSurfaceVariant, maxLines = 1,
                )
            }
        }
        Canvas(Modifier.fillMaxWidth().height(112.dp).padding(vertical = Space.xs)) {
            val slot = size.width / week.size
            val w = minOf(slot * 0.5f, 28.dp.toPx())
            week.forEachIndexed { i, day ->
                val used = day.usedMs ?: return@forEachIndexed
                val h = (size.height * used / top).coerceAtLeast(3.dp.toPx())
                val color = if (used > limits.dailyMs) scheme.error else if (i == week.lastIndex) scheme.primary else scheme.outline
                drawRoundRect(color, Offset(slot * i + (slot - w) / 2, size.height - h), Size(w, h), CornerRadius(6.dp.toPx()))
            }
            val y = size.height * (1f - limits.dailyMs.toFloat() / top)
            // Dashes of the same size on every screen.
            val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
            drawLine(scheme.onSurface, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(), pathEffect = dash)
        }
        Row(Modifier.fillMaxWidth()) {
            week.forEachIndexed { i, day ->
                Text(
                    if (i == week.lastIndex && !largeText) "Today" else day.date.dayOfWeek.getDisplayName(dayStyle, locale),
                    Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1,
                    style = MaterialTheme.typography.labelMedium, color = if (i == week.lastIndex) scheme.onSurface else scheme.onSurfaceVariant,
                )
            }
        }
        Supporting("Minutes a day. The dashed line is your limit of ${formatDuration(limits.dailyMs)}.", Modifier.padding(top = Space.sm))
    }
}
