package com.goalguard.app

import android.app.Presentation
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.goalguard.app.ui.*
import kotlinx.coroutines.*
import java.io.File

@Composable
private fun WidgetSheet() = Column(Modifier.fillMaxSize().background(Color(0xFF7D8FA8)).padding(20.dp), Arrangement.spacedBy(14.dp)) {
    val day = Samples.active.week.last().date
    val state = WidgetState(true, 17, Block.NONE, Limits(), 1_767_980_400_000, day)
    val font = LocalDensity.current.fontScale
    @Composable fun Widget(width: Int, height: Int, views: (Context) -> RemoteViews) = AndroidView({ base ->
        val context = base.createConfigurationContext(Configuration(base.resources.configuration).apply { fontScale = font })
        FrameLayout(context).apply { addView(views(context).apply(context, this)) }
    }, Modifier.size(width.dp, height.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Widget(160, 84) { Widgets.todayViews(it, state) }
        Widget(160, 84) { Widgets.todayViews(it, state.copy(minutes = 143, block = Block.DAY)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Widget(160, 170) { Widgets.todayViews(it, state.copy(minutes = 25, block = Block.BREAK)) }
        Widget(160, 84) { Widgets.todayViews(it, state.copy(access = false, minutes = 0)) }
    }
    val heavy = Samples.active.week.mapIndexed { i, d -> if (i == 4) d.copy(usedMs = 143 * 60_000L) else d }
    Widget(334, 180) { Widgets.weekViews(it, state, heavy, 334, 180) }
    Widget(250, 120) { Widgets.weekViews(it, state, Samples.active.week, 250, 120) }
}

private class Shot(
    val name: String, val mode: ThemeMode = ThemeMode.LIGHT, val font: Float = 1f,
    val width: Int = 1080, val height: Int = 2340, val density: Int = 450, val content: @Composable () -> Unit,
)

/**
 * Draws sample screens on a hidden display and saves them as PNGs, without touching the phone's screen.
 * adb shell am broadcast -n com.goalguard.app/.ScreenRenderer
 */
class ScreenRenderer : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val only = intent.getStringExtra("only")
        val dir = File(app.filesDir, "shots").apply { deleteRecursively(); mkdirs() }
        // The monitor service keeps the process alive while this runs.
        MainScope().launch {
            for (group in shots().filter { only == null || it.name.contains(only) }.chunked(4)) group.map { shot ->
                async {
                    try {
                        render(app, shot, File(dir, "${shot.name}.png"))
                    } catch (e: Exception) {
                        Log.e("GoalGuard", "Could not render ${shot.name}", e)
                    }
                }
            }.awaitAll()
            File(dir, "done").createNewFile()
        }
    }

    private suspend fun render(app: Context, shot: Shot, out: File) {
        val reader = ImageReader.newInstance(shot.width, shot.height, PixelFormat.RGBA_8888, 3)
        val display: VirtualDisplay = app.getSystemService(DisplayManager::class.java).createVirtualDisplay(
            "goalguard-render", shot.width, shot.height, shot.density, reader.surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        )
        val window = Hidden(app, display.display, shot)
        try {
            window.show()
            delay(1_100) // Lets entry animations settle.
            withContext(Dispatchers.IO) {
                reader.acquireLatestImage()?.use { image ->
                    val plane = image.planes[0]
                    val wide = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, shot.height, Bitmap.Config.ARGB_8888)
                    wide.copyPixelsFromBuffer(plane.buffer)
                    out.outputStream().use { Bitmap.createBitmap(wide, 0, 0, shot.width, shot.height).compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        } finally {
            window.dismiss()
            display.release()
            reader.close()
        }
    }

    private class Hidden(context: Context, display: Display, private val shot: Shot) :
        Presentation(context, display, R.style.Theme_GoalGuard),
        LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner, OnBackPressedDispatcherOwner {
        override val lifecycle = LifecycleRegistry(this)
        override val viewModelStore = ViewModelStore()
        private val saved = SavedStateRegistryController.create(this)
        override val savedStateRegistry get() = saved.savedStateRegistry
        override val onBackPressedDispatcher = OnBackPressedDispatcher()

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            saved.performRestore(null)
            window!!.decorView.let {
                it.setViewTreeLifecycleOwner(this)
                it.setViewTreeViewModelStoreOwner(this)
                it.setViewTreeSavedStateRegistryOwner(this)
                it.setViewTreeOnBackPressedDispatcherOwner(this)
            }
            setContentView(ComposeView(context).apply {
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(shot.density / 160f, shot.font)) {
                        GoalGuardTheme(shot.mode) { Surface { shot.content() } }
                    }
                }
            })
            lifecycle.currentState = Lifecycle.State.RESUMED
        }

        override fun onStop() {
            lifecycle.currentState = Lifecycle.State.DESTROYED
            viewModelStore.clear()
            super.onStop()
        }
    }

    /** The whole app with its navigation, opened at [start], so screenshots show the real frame. */
    private fun root(state: AppState?, start: String = Routes.HOME) = @Composable {
        val version = "0.5.0"
        AppRoot(
            Screens(
                home = { HomeScreen(state, {}, it, {}) },
                limits = { LimitsScreen(state, it) },
                websites = { WebsitesScreen(state, false, {}, {}, {}, it) },
                settings = { SettingsScreen(state, Prefs(), version, it, {}, {}, {}) },
                reminder = { ReminderScreen(Prefs(), VoiceState.IDLE, it, {}, {}, {}, {}, {}, emptyList(), {}, {}, {}) },
                protection = { ProtectionScreen(state, emptySet(), it, {}, {}) },
                laptop = { LaptopScreen(state, it, {}) },
            ),
            SnackbarHostState(), start,
        )
    }

    private fun shots(): List<Shot> {
        val dark = ThemeMode.DARK
        return listOf(
            Shot("widgets", ThemeMode.LIGHT) { WidgetSheet() },
            Shot("widgets_large", ThemeMode.DARK, font = 1.5f) { WidgetSheet() },
            Shot("home_active", content = root(Samples.active)),
            Shot("home_active_dark", dark, content = root(Samples.active)),
            Shot("home_locked_dark", dark, content = root(Samples.locked)),
            Shot("home_break", content = root(Samples.onBreak)),
            Shot("home_low", content = root(Samples.low)),
            Shot("home_setup", content = root(Samples.setup)),
            Shot("home_stopped_dark", dark, content = root(Samples.stopped)),
            Shot("home_loading", content = root(null)),
            Shot("home_large_text", font = 1.8f, content = root(Samples.active)),
            Shot("home_landscape", dark, width = 2340, height = 1080, content = root(Samples.active)),
            Shot("home_tablet", width = 1920, height = 1200, density = 240, content = root(Samples.filterOff)),
            Shot("home_wide", width = 1920, height = 1200, density = 240, content = root(Samples.active)),
            Shot("limits", content = root(Samples.active, Routes.LIMITS)),
            Shot("limits_dark", dark, content = root(Samples.connected, Routes.LIMITS)),
            Shot("limits_large", font = 1.8f, content = root(Samples.active, Routes.LIMITS)),
            Shot("limits_tablet", width = 1920, height = 1200, density = 240, content = root(Samples.active, Routes.LIMITS)),
            Shot("web_on", content = root(Samples.active, Routes.WEBSITES)),
            Shot("web_on_dark", dark, content = root(Samples.guarded, Routes.WEBSITES)),
            Shot("web_off") { WebsitesScreen(Samples.filterOff, true, {}, {}, {}) },
            Shot("settings", content = root(Samples.active, Routes.SETTINGS)),
            Shot("settings_dark", dark, content = root(Samples.stopped, Routes.SETTINGS)),
            Shot("settings_large", font = 1.8f, content = root(Samples.connected, Routes.SETTINGS)),
            Shot("laptop", content = root(Samples.active, Routes.LAPTOP)),
            Shot("laptop_new_dark", dark, content = root(Samples.unplugged, Routes.LAPTOP)),
            Shot("laptop_connected", content = root(Samples.connected, Routes.LAPTOP)),
            Shot("laptop_large", font = 1.8f, content = root(Samples.unplugged, Routes.LAPTOP)),
            Shot("reminder") { ReminderScreen(Prefs(), VoiceState.PHONE_SILENT, {}, {}, {}, {}, {}, {}, emptyList(), {}, {}, {}) },
            Shot("reminder_dark", dark) { ReminderScreen(Prefs(message = Samples.LONG), VoiceState.SPEAKING, {}, {}, {}, {}, {}, {}, emptyList(), {}, {}, {}) },
            Shot("protection") { ProtectionScreen(Samples.setup, setOf(SetupStep.USAGE), {}, {}, {}) },
            Shot("protection_on") { ProtectionScreen(Samples.active, emptySet(), {}, {}, {}) },
            Shot("protection_dark", dark) { ProtectionScreen(Samples.active, emptySet(), {}, {}, {}) },
            Shot("protection_large", font = 1.8f) { ProtectionScreen(Samples.stopped, emptySet(), {}, {}, {}) },
            Shot("onboard_0") { OnboardingScreen(Samples.setup, DEFAULT_MESSAGE, emptySet(), {}, {}, {}, 0) },
            Shot("onboard_1_dark", dark) { OnboardingScreen(Samples.setup, DEFAULT_MESSAGE, emptySet(), {}, {}, {}, 1) },
            Shot("onboard_2") { OnboardingScreen(Samples.setup, DEFAULT_MESSAGE, emptySet(), {}, {}, {}, 2) },
            *Scene.entries.map { scene ->
                Shot("stop_${scene.name.lowercase()}", dark) {
                    InterventionScreen("Instagram is finished for today", DEFAULT_MESSAGE, "Put the phone down", Shock.Drawn(scene), "It opens again at 3 AM.") {}
                }
            }.toTypedArray(),
            Shot("stop_break", dark) { InterventionScreen("Time for a break", "You promised yourself one hour of real work first.", "Put the phone down", Shock.Drawn(Scene.MOTHER), "Instagram opens again at 9:41 PM.") {} },
            Shot("stop_long", dark) { InterventionScreen("Instagram is finished for today", Samples.PARAGRAPHS, "Put the phone down", Shock.Drawn(Scene.TIME), "It opens again at 3 AM.") {} },
            Shot("stop_long_large", dark, font = 1.5f) { InterventionScreen("Instagram is finished for today", Samples.PARAGRAPHS, "Put the phone down", Shock.Drawn(Scene.GRAVE), "It opens again at 3 AM.") {} },
            Shot("stop_landscape", dark, width = 2340, height = 1080) { InterventionScreen("This website is blocked", "You promised Mom.", "Put the phone down", Shock.Drawn(Scene.SKULL)) {} },
            Shot("stop_large", dark, font = 1.8f) { InterventionScreen("This website is blocked", DEFAULT_MESSAGE, "Put the phone down", Shock.Drawn(Scene.TIME)) {} },
        )
    }
}
