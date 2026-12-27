package com.goalguard.app.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.goalguard.app.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Places first, then switches, then facts. A row with an icon opens a page. */
@Composable
fun SettingsScreen(
    state: AppState?, prefs: Prefs, version: String,
    onOpen: (String) -> Unit, onWidget: (week: Boolean) -> Unit,
    onTheme: (ThemeMode) -> Unit, onWallpaper: (Boolean) -> Unit,
) = Page {
    var choosingTheme by rememberSaveable { mutableStateOf(false) }
    PageTitle("Settings")
    Group("Focus") {
        GroupRow("Reminder and voice", if (prefs.voiceOn) "Your message, read aloud" else "Your message, voice off", GoalIcons.Message) { onOpen(Routes.REMINDER) }
        GroupRow(
            "Instagram limits",
            (state?.limits ?: Limits()).let { "${formatDuration(it.dailyMs)} a day, ${formatDuration(it.sessionMs)} at a time" },
            GoalIcons.Timer,
        ) { onOpen(Routes.LIMITS) }
    }
    Group("Keeping it on") {
        val missing = state?.missing?.size ?: 0
        GroupRow(
            "Protection",
            when {
                state == null -> "Checking"
                state.monitoring == Monitoring.STOPPED -> "Monitoring has stopped"
                missing == 0 -> "Everything is on"
                missing == 1 -> "1 thing needs attention"
                else -> "$missing things need attention"
            },
            GoalIcons.Shield,
        ) { onOpen(Routes.PROTECTION) }
        GroupRow(
            "Laptop control", if (state?.link?.talking(state.now) == true) "Your laptop is connected" else "Where your limits are changed",
            GoalIcons.Laptop,
        ) { onOpen(Routes.LAPTOP) }
    }
    Group("Home screen") {
        GroupRow("Add today widget", "How long you used Instagram today", onClick = { onWidget(false) })
        GroupRow("Add weekly widget", "The last 7 days on your home screen", onClick = { onWidget(true) })
    }
    Group("Appearance") {
        GroupRow("Theme", prefs.themeMode.label, onClick = { choosingTheme = true })
        if (Build.VERSION.SDK_INT >= 31) GroupSwitchRow("Wallpaper colours", "Match GoalGuard to your phone's colours", prefs.wallpaperColors, onChange = onWallpaper)
    }
    Group("About") {
        GroupRow("Private by design", "No account, no server, and no internet access for GoalGuard. Your Instagram times stay on this phone. Only your own laptop can read them, through the cable.")
        GroupRow("Open source", "Anyone can read how GoalGuard works and build it themselves.")
        GroupRow("Version", version)
    }
    if (choosingTheme) AlertDialog(
        onDismissRequest = { choosingTheme = false },
        title = { Text("Theme") },
        text = {
            Column(Modifier.selectableGroup()) {
                for (mode in ThemeMode.entries) Row(
                    Modifier.fillMaxWidth().heightIn(min = Space.touch).selectable(mode == prefs.themeMode, role = Role.RadioButton) {
                        onTheme(mode)
                        choosingTheme = false
                    },
                    Arrangement.spacedBy(Space.m), Alignment.CenterVertically,
                ) {
                    RadioButton(mode == prefs.themeMode, null)
                    Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = { TextButton({ choosingTheme = false }) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReminderScreen(
    prefs: Prefs, voice: VoiceState, onBack: () -> Unit, onSave: (String) -> Unit, onVoice: (Boolean) -> Unit,
    onSpeed: (VoiceSpeed) -> Unit, onPlay: (String) -> Unit, onStop: () -> Unit,
    photos: List<File>, onAddPhotos: () -> Unit, onRemovePhoto: (File) -> Unit, onPreview: () -> Unit,
) {
    var draft by rememberSaveable(prefs.message) { mutableStateOf(prefs.message) }
    val changed = draft.trim() != prefs.message && draft.isNotBlank()
    // Words that were typed but not saved are never thrown away without asking.
    var leaving by rememberSaveable { mutableStateOf(false) }
    BackHandler(changed) { leaving = true }
    // Leaving the page ends the voice, and with it a note such as "your phone is on silent".
    DisposableEffect(Unit) { onDispose { onStop() } }
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text("Save your reminder?") },
        text = { Text("You changed the words but didn't save them.") },
        confirmButton = { TextButton({ leaving = false; onSave(draft); onBack() }) { Text("Save") } },
        dismissButton = { TextButton({ leaving = false; onBack() }) { Text("Discard") } },
    )
    DetailPage("Reminder and voice", { if (changed) leaving = true else onBack() }) {
        Supporting("This is what you'll see when your time is up or you try a blocked website. Write it as the person you want to be.")
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            MessageField(draft) { draft = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                PrimaryButton("Save reminder", { onSave(draft) }, enabled = changed)
                SecondaryButton("Preview", onPreview, Modifier.heightIn(min = Space.touch).align(Alignment.CenterVertically))
                if (draft != DEFAULT_MESSAGE) TextButton({ draft = DEFAULT_MESSAGE }, Modifier.align(Alignment.CenterVertically)) { Text("Use original") }
            }
            AnimatedVisibility(changed) { Supporting("Preview shows the saved reminder. Save to use your changes.") }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            SectionHeader("Faces that stop you")
            Supporting("Add your mom, your family, or whoever you're doing this for. Their photo fills every second reminder. Photos stay on this phone.")
            if (photos.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                photos.forEachIndexed { i, file -> PhotoTile(file, i + 1) { onRemovePhoto(file) } }
            }
            if (photos.size < Photos.MAX) SecondaryButton(if (photos.isEmpty()) "Add photos" else "Add more", onAddPhotos)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            SectionHeader("Voice")
            SwitchRow("Read my reminder aloud", "Stays quiet in calls and when your phone is on silent or vibrate", prefs.voiceOn, onVoice)
            AnimatedVisibility(prefs.voiceOn) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    Text("Speed", style = MaterialTheme.typography.bodyLarge)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        VoiceSpeed.entries.forEachIndexed { i, speed ->
                            SegmentedButton(speed == prefs.voiceSpeed, { onSpeed(speed) }, SegmentedButtonDefaults.itemShape(i, VoiceSpeed.entries.size)) { Text(speed.label) }
                        }
                    }
                    val playing = voice == VoiceState.SPEAKING
                    SecondaryButton(if (playing) "Stop" else "Play it now", { if (playing) onStop() else onPlay(draft.ifBlank { DEFAULT_MESSAGE }) })
                    val problem = when (voice) {
                        VoiceState.PHONE_SILENT -> "Your phone is on silent or vibrate, so the reminder stays quiet. Turn sound on to hear it."
                        VoiceState.IN_CALL -> "You're in a call, so the reminder stays quiet."
                        VoiceState.UNAVAILABLE -> "Your phone's text-to-speech isn't working. The reminder will still show on screen."
                        else -> null
                    }
                    if (problem != null) Text(problem, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = statusColors.warning, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun MessageField(text: String, onChange: (String) -> Unit) = OutlinedTextField(
    text, onChange, Modifier.fillMaxWidth(), label = { Text("Your reminder") }, minLines = 4, shape = MaterialTheme.shapes.medium,
    isError = text.isBlank(), supportingText = if (text.isBlank()) { { Text("Write something, even one word.") } } else null,
)

@Composable
private fun Group(title: String, rows: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
    SectionHeader(title)
    RowGroup(content = rows)
}

/** How strong the lock is, what it does right now, and the switches it stands on. */
@Composable
fun ProtectionScreen(state: AppState?, tried: Set<SetupStep>, onBack: () -> Unit, onBegin: (SetupStep) -> Unit, onRestart: () -> Unit) =
    DetailPage("Protection", onBack) {
        when (state?.monitoring) {
            null, Monitoring.STARTING -> StatusLine("Starting", Tone.WORKING)
            Monitoring.ACTIVE -> StatusLine("Monitoring is active", Tone.GOOD)
            Monitoring.NEEDS_ACCESS -> StatusLine("Monitoring is waiting for access", Tone.ATTENTION)
            Monitoring.STOPPED -> Notice(
                "Monitoring has stopped", "Instagram time isn't being counted right now. If this keeps happening, turn on Keep running below.",
                action = "Start again", error = true, onAction = onRestart,
            )
        }
        if (state == null) return@DetailPage
        state.error?.let { Notice("Something didn't work", "$it. GoalGuard keeps trying.", error = true) }
        val level = state.lockLevel
        val (name, meaning) = when (level) {
            3 -> "Full lock" to "Instagram can't be opened at all during a break or after your daily limit."
            2 -> "Instant lock" to "Your screen locks the moment your time is up. A full lock, where Instagram can't open at all, needs a one-time setup from your laptop, usually after a factory reset."
            else -> "Reminder only" to "Your reminder covers Instagram, but nothing stops you from closing it. Turn on the steps below for a real lock."
        }
        Column(
            Modifier.semantics(mergeDescendants = true) { stateDescription = "Level $level of 3" },
            Arrangement.spacedBy(Space.sm),
        ) {
            SectionHeader("Lock strength")
            Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                LevelBars(level, 3)
                Text(name, style = MaterialTheme.typography.titleLarge)
            }
            Supporting(meaning)
        }
        Group("Right now") {
            GroupRow(
                "When your time is up",
                when {
                    level == 3 -> "Instagram can't be opened"
                    level == 2 -> "Your screen locks, then your reminder shows"
                    SetupStep.OVERLAY in state.missing -> "A notification, nothing more"
                    else -> "Your reminder covers Instagram"
                },
            )
            GroupRow(
                "Blocked websites",
                when {
                    state.fullLock -> "Chrome and Brave refuse them"
                    state.filterPaused -> "Paused on this network. It turns itself back on"
                    state.filtered -> "Refused by your phone, in nearly every app"
                    state.guard -> "The tab closes and your screen locks"
                    else -> "Not blocked"
                },
            )
            GroupRow(
                "Stopping GoalGuard",
                if (state.fullLock || state.admin) "Stop, Force stop and Uninstall are switched off" else "One tap on Stop ends your limit",
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            SectionHeader("What GoalGuard needs")
            SetupSteps(state.missing, tried, onBegin)
        }
    }

@Composable
private fun PhotoTile(file: File, number: Int, onRemove: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    var image by remember(file) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file) { image = withContext(Dispatchers.IO) { Photos.load(file, 4)?.asImageBitmap() } }
    Box(Modifier.size(96.dp).clip(MaterialTheme.shapes.medium)) {
        image?.let { Image(it, "Photo $number", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
    TextButton(onRemove, Modifier.semantics { contentDescription = "Remove photo $number" }) { Text("Remove") }
}
