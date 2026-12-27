package com.goalguard.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import com.goalguard.app.Limits
import com.goalguard.app.SetupStep

/** Scrolling page that keeps text clear of system bars, cutouts and the keyboard, and readable on wide screens. */
@Composable
fun Page(modifier: Modifier = Modifier, footer: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), Alignment.TopCenter) {
        Column(Modifier.fillMaxHeight().widthIn(max = Space.maxContent).fillMaxWidth()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.l, vertical = Space.m),
                verticalArrangement = Arrangement.spacedBy(Space.l),
                content = content,
            )
            if (footer != null) Box(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m)) { footer() }
        }
    }
}

@Composable
fun PageTitle(text: String) = Text(
    text, Modifier.padding(top = Space.s).semantics { heading() }, style = MaterialTheme.typography.headlineLarge,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(title, Modifier.semantics { heading() }) },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        )
        Page(Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)), content = content)
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface,
)

@Composable
fun Supporting(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    Button(onClick, modifier.heightIn(min = 52.dp), enabled, shape = MaterialTheme.shapes.large) {
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    FilledTonalButton(onClick, modifier.heightIn(min = 52.dp), shape = MaterialTheme.shapes.large) {
        Text(text, textAlign = TextAlign.Center)
    }

/**
 * One session as bars that empty from the right, one per minute for sessions up to 10 minutes.
 * [remainingMs] null means loading.
 */
@Composable
fun MinuteBars(remainingMs: Long?, modifier: Modifier = Modifier, sessionMs: Long = Limits().sessionMs, height: Dp = 24.dp, refilling: Boolean = false) {
    val total = (sessionMs / 60_000).toInt().takeIf { it in 1..10 } ?: 5
    val target = (remainingMs ?: 0L) * total / sessionMs.toFloat()
    val minutes by animateFloatAsState(target, Motion.spatial(), label = "minutes")
    val low = !refilling && remainingMs != null && remainingMs in 1 until 60_000
    val fill by animateColorAsState(
        when { refilling -> MaterialTheme.colorScheme.outline; low -> statusColors.warning; else -> MaterialTheme.colorScheme.primary },
        Motion.effects(), label = "fill",
    )
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.fillMaxWidth().height(height).clearAndSetSemantics {}) {
        val gap = 6.dp.toPx()
        val w = (size.width - gap * (total - 1)) / total
        val radius = CornerRadius(6.dp.toPx())
        for (i in 0 until total) {
            val x = i * (w + gap)
            drawRoundRect(empty, Offset(x, 0f), Size(w, size.height), radius)
            val part = (minutes - i).coerceIn(0f, 1f)
            if (part > 0f) drawRoundRect(fill, Offset(x, 0f), Size((w * part).coerceAtLeast(gap), size.height), radius)
        }
    }
}

enum class Tone { GOOD, WORKING, ATTENTION }

/** A dot and words, never the dot alone. The dot breathes only while something is actively running. */
@Composable
fun StatusLine(text: String, tone: Tone, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val color by animateColorAsState(
        when (tone) {
            Tone.GOOD -> statusColors.success
            Tone.WORKING -> MaterialTheme.colorScheme.onSurfaceVariant
            Tone.ATTENTION -> statusColors.warning
        },
        Motion.effects(), label = "status",
    )
    Row(
        modifier
            .then(if (onClick != null) Modifier.clip(MaterialTheme.shapes.small).clickable(onClickLabel = "Open protection", role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = Space.touch)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(Space.sm), Alignment.CenterVertically,
    ) {
        if (tone == Tone.ATTENTION) Icon(Icons.Rounded.Warning, null, Modifier.size(20.dp), color)
        else Box(Modifier.size(20.dp), Alignment.Center) {
            if (tone == Tone.GOOD) {
                val breath by rememberInfiniteTransition(label = "breath").animateFloat(
                    0f, 1f, infiniteRepeatable(tween(2_400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath",
                )
                Box(
                    Modifier.size(20.dp).graphicsLayer { scaleX = 0.5f + breath * 0.5f; scaleY = scaleX; alpha = 0.32f * (1f - breath * 0.6f) }
                        .background(color, CircleShape),
                )
            }
            Box(Modifier.size(10.dp).background(color, CircleShape))
        }
        Text(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall)
    }
}

/** The one filled container on a page: something needs the owner's attention, with its fix. */
@Composable
fun Notice(title: String, body: String, modifier: Modifier = Modifier, action: String? = null, error: Boolean = false, onAction: () -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth(), MaterialTheme.shapes.large,
        color = if (error) scheme.errorContainer else statusColors.warningContainer,
        contentColor = if (error) scheme.onErrorContainer else statusColors.onWarningContainer,
    ) {
        Column(Modifier.padding(Space.m), Arrangement.spacedBy(Space.s)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Warning, null, Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Text(body, style = MaterialTheme.typography.bodyMedium)
            if (action != null) Button(
                onAction, Modifier.padding(top = Space.xs).heightIn(min = Space.touch), shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(LocalContentColor.current, if (error) scheme.errorContainer else statusColors.warningContainer),
            ) { Text(action) }
        }
    }
}

@Composable
fun SettingRow(title: String, value: String?, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 64.dp).padding(vertical = Space.sm).semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (value != null) Supporting(value)
        }
    }
}

@Composable
fun SwitchRow(title: String, value: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 64.dp).padding(vertical = Space.sm),
        Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Supporting(value)
        }
        Switch(checked, null)
    }
}

/**
 * Permissions as one guided list. Only the first missing step is open, so there is always a single next action.
 * [tried] holds steps the owner already attempted, which explain what stays off until they are allowed.
 */
@Composable
fun SetupSteps(missing: List<SetupStep>, tried: Set<SetupStep>, onBegin: (SetupStep) -> Unit) {
    var chosen by rememberSaveable { mutableStateOf<SetupStep?>(null) }
    val open = chosen?.takeIf { it in missing } ?: missing.firstOrNull()
    Column {
        for (step in SetupStep.entries) {
            val done = step !in missing
            val expanded = step == open
            Column(Modifier.fillMaxWidth()) {
                // The heading is the one thing to tap and to read aloud: its name, on or off, and what a tap does.
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                        .then(if (!done && !expanded) Modifier.clickable(onClickLabel = "Show details", role = Role.Button) { chosen = step } else Modifier)
                        .heightIn(min = 56.dp).semantics(mergeDescendants = true) { stateDescription = if (done) "On" else "Off" },
                    Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
                ) {
                    if (done) Icon(Icons.Rounded.CheckCircle, null, tint = statusColors.success)
                    else Box(Modifier.size(24.dp), Alignment.Center) {
                        Surface(Modifier.size(20.dp), CircleShape, MaterialTheme.colorScheme.surface, border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.outline)) {}
                    }
                    Text(step.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(if (done) "On" else "Off", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AnimatedVisibility(expanded, enter = expandVertically(Motion.spatial()) + fadeIn(Motion.effects()), exit = shrinkVertically(Motion.spatial()) + fadeOut(Motion.effects())) {
                    Column(Modifier.padding(start = 40.dp, bottom = Space.m), Arrangement.spacedBy(Space.sm)) {
                        Supporting(step.why)
                        if (step in tried) Text("Still off. ${step.without}", style = MaterialTheme.typography.bodyMedium, color = statusColors.warning)
                        PrimaryButton(if (step in tried) "Try again" else step.action, { onBegin(step) })
                    }
                }
            }
        }
    }
}

/** The mark: five one-minute bars, two of them already spent. */
@Composable
fun BrandMark(modifier: Modifier = Modifier, height: Dp = 18.dp) {
    val left = MaterialTheme.colorScheme.primary
    val spent = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.size(height * 1.3f, height).clearAndSetSemantics {}) {
        // Five bars and four gaps of three quarters of a bar.
        val w = size.width / 8f
        for (i in 0 until 5) drawRoundRect(if (i < 3) left else spent, Offset(i * w * 1.75f, 0f), Size(w, size.height), CornerRadius(w / 2))
    }
}

/** Mark and name together, for the top of the first screen. */
@Composable
fun BrandRow(modifier: Modifier = Modifier) = Row(
    modifier.heightIn(min = 40.dp).semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(Space.sm), Alignment.CenterVertically,
) {
    BrandMark()
    Text("GoalGuard", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

/**
 * Today's allowance, one block per session, emptying from the right like [MinuteBars]. Filled always means "still left".
 * [leftMs] null means loading.
 */
@Composable
fun DayStrip(leftMs: Long?, limits: Limits, modifier: Modifier = Modifier, height: Dp = 12.dp) {
    val blocks = limits.sessionsPerDay ?: 1
    val left by animateFloatAsState((leftMs ?: 0L).toFloat() / limits.dailyMs * blocks, Motion.spatial(), label = "day")
    val fill = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.fillMaxWidth().height(height).clearAndSetSemantics {}) {
        val gap = if (blocks > 1) 3.dp.toPx() else 0f
        val w = (size.width - gap * (blocks - 1)) / blocks
        val round = minOf(3.dp.toPx(), w / 2)
        for (i in 0 until blocks) {
            val x = i * (w + gap)
            drawRoundRect(empty, Offset(x, 0f), Size(w, size.height), CornerRadius(round))
            val part = (left - i).coerceIn(0f, 1f)
            if (part > 0f) drawRoundRect(fill, Offset(x, 0f), Size(maxOf(w * part, minOf(w, round * 2)), size.height), CornerRadius(round))
        }
    }
}

/** A few numbers side by side. With large text they stack, so nothing is cut. */
@Composable
fun Stats(vararg stats: Pair<String, String>, modifier: Modifier = Modifier) {
    @Composable fun Stat(label: String, value: String, m: Modifier) = Column(m) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
    if (LocalDensity.current.fontScale >= 1.3f) Column(modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
        for ((label, value) in stats) Stat(label, value, Modifier)
    } else Row(modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m)) {
        for ((label, value) in stats) Stat(label, value, Modifier.weight(1f))
    }
}

/** Rows that belong together, on one quiet surface. For lists of choices, never for a single fact. */
@Composable
fun RowGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(vertical = Space.xs), content = content)
    }

@Composable
fun GroupRow(title: String, value: String? = null, icon: ImageVector? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 64.dp).padding(horizontal = Space.m, vertical = Space.sm).semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (value != null) Supporting(value)
        }
    }
}

@Composable
fun GroupSwitchRow(title: String, value: String, checked: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 64.dp).padding(horizontal = Space.m, vertical = Space.sm),
        Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Supporting(value)
        }
        Switch(checked, null)
    }
}

/** One plain fact with a quiet icon. */
@Composable
fun Fact(text: String, icon: ImageVector = GoalIcons.Info) = Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.Top) {
    Icon(icon, null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    Supporting(text)
}

/** Strength as bars that fill from the left, the same shape as the minute bars. */
@Composable
fun LevelBars(level: Int, of: Int, modifier: Modifier = Modifier) {
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.size(width = 64.dp, height = 20.dp).clearAndSetSemantics {}) {
        val gap = 4.dp.toPx()
        val w = (size.width - gap * (of - 1)) / of
        for (i in 0 until of) drawRoundRect(if (i < level) on else off, Offset(i * (w + gap), 0f), Size(w, size.height), CornerRadius(5.dp.toPx()))
    }
}

class GuideStep(val title: String, val body: String, val done: Boolean, val action: String? = null, val onAction: () -> Unit = {})

/** Numbered steps where only the next one is open. Finished steps show a tick and a word, never colour alone. */
@Composable
fun GuideSteps(steps: List<GuideStep>) {
    val next = steps.indexOfFirst { !it.done }
    Column {
        steps.forEachIndexed { i, step ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = Space.s).semantics(mergeDescendants = true) {
                    stateDescription = if (step.done) "Done" else if (i == next) "Next" else "Later"
                },
                Arrangement.spacedBy(Space.m), Alignment.Top,
            ) {
                Box(Modifier.size(28.dp), Alignment.Center) {
                    if (step.done) Icon(Icons.Rounded.CheckCircle, null, tint = statusColors.success)
                    else Surface(
                        Modifier.size(24.dp), CircleShape,
                        if (i == next) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        // The circle has a fixed size, so its number does too.
                        val size = with(LocalDensity.current) { 13.dp.toSp() }
                        Box(contentAlignment = Alignment.Center) {
                            Text("${i + 1}", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge.copy(fontSize = size, lineHeight = size))
                        }
                    }
                }
                Column(Modifier.weight(1f), Arrangement.spacedBy(Space.s)) {
                    Row(Modifier.heightIn(min = 28.dp), Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
                        Text(step.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (step.done) Text("Done", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AnimatedVisibility(i == next, enter = expandVertically(Motion.spatial()) + fadeIn(Motion.effects()), exit = shrinkVertically(Motion.spatial()) + fadeOut(Motion.effects())) {
                        Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                            Supporting(step.body)
                            if (step.action != null) SecondaryButton(step.action, step.onAction)
                        }
                    }
                }
            }
        }
    }
}
