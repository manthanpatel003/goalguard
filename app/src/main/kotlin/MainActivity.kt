package com.goalguard.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.goalguard.app.ui.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Hosts the screens and everything that needs an activity: permission prompts, settings links and coming back. */
class MainActivity : ComponentActivity() {
    private val vm by viewModels<MainViewModel>()
    private var waiting: Job? = null
    private var tried by mutableStateOf(emptySet<SetupStep>())

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Android stops showing its prompt after a refusal, so go to the switch instead.
        val canAskAgain = Build.VERSION.SDK_INT >= 33 && shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        if (!granted && !canAskAgain) SetupStep.NOTIFICATIONS.open(this)
    }

    // Android's own picker hands over only the chosen photos, so no storage permission is needed.
    private val pickPhotos = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(Photos.MAX)) { vm.addPhotos(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val nightNow = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        clearBars(when (vm.prefs.value.themeMode) { ThemeMode.SYSTEM -> nightNow; ThemeMode.LIGHT -> false; ThemeMode.DARK -> true })
        setContent {
            val prefs by vm.prefs.collectAsStateWithLifecycle()
            val state by vm.state.collectAsStateWithLifecycle()
            val dark = when (prefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            LaunchedEffect(dark) { clearBars(dark) }
            val snackbar = remember { SnackbarHostState() }
            // Only the main screens have a place to show a notice. Collected earlier, they would all wait and replay there.
            LaunchedEffect(prefs.onboarded) { if (prefs.onboarded) vm.notices.collect { snackbar.showSnackbar(it) } }
            GoalGuardTheme(prefs.themeMode, prefs.wallpaperColors) {
                Surface { if (prefs.onboarded) AppRoot(screens(state, prefs), snackbar) else Onboarding(state, prefs) }
            }
        }
    }

    /**
     * Draws the app behind the status and navigation bars, with their icons dark or light to suit the app's theme.
     * Not SystemBarStyle.auto: with three-button navigation that makes Android paint its own pale band under the
     * app's bottom bar.
     */
    private fun clearBars(dark: Boolean) {
        val clear = android.graphics.Color.TRANSPARENT
        val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
        enableEdgeToEdge(style, style)
    }

    @Composable
    private fun Onboarding(state: AppState?, prefs: Prefs) =
        OnboardingScreen(state, prefs.message, tried, vm::saveMessage, ::begin, vm::finishOnboarding)

    private fun screens(state: AppState?, prefs: Prefs) = Screens(
        home = { open -> HomeScreen(state, ::begin, open) { MonitorService.start(this) } },
        limits = { open -> LimitsScreen(state, open) },
        websites = { open ->
            WebsitesScreen(
                state, SetupStep.WEBSITES in tried, { begin(SetupStep.WEBSITES) }, ::testGuard,
                { openFirst(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }, open,
            )
        },
        settings = { open ->
            SettingsScreen(
                state, prefs, packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(),
                open, ::addWidget, vm::setTheme, vm::setWallpaperColors,
            )
        },
        reminder = { back ->
            val voice by vm.voiceState.collectAsStateWithLifecycle()
            DisposableEffect(Unit) { onDispose(vm::stopVoice) }
            val photos by vm.photos.collectAsStateWithLifecycle()
            val addPhotos = { pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            ReminderScreen(prefs, voice, back, vm::saveMessage, vm::setVoice, vm::setSpeed, vm::playVoice, vm::stopVoice, photos, addPhotos, vm::removePhoto) {
                vm.stopVoice()
                startActivity(Intent(this, InterventionActivity::class.java).putExtra(InterventionActivity.EXTRA_PREVIEW, true))
            }
        },
        protection = { back -> ProtectionScreen(state, tried, back, ::begin) { MonitorService.start(this) } },
        laptop = { back -> LaptopScreen(state, back, ::openLinkStep) },
    )

    /** The nearest screen Android lets an app open for each step of connecting the laptop. */
    private fun openLinkStep(step: LinkStep) {
        val opened = when (step) {
            LinkStep.DEVELOPER -> openFirst(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), Intent(Settings.ACTION_SETTINGS))
            LinkStep.DEBUGGING -> openFirst(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), Intent(Settings.ACTION_SETTINGS))
            else -> true
        }
        if (!opened) vm.notify("Open your phone's Settings to continue")
    }

    override fun onResume() {
        super.onResume()
        MonitorService.start(this)
    }

    private fun begin(step: SetupStep) {
        waitFor(step)
        when {
            step == SetupStep.NOTIFICATIONS && Build.VERSION.SDK_INT >= 33 -> askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> step.open(this)
        }
    }

    /** Brings the owner back once the switch is on. Gives up after two minutes so it never interrupts later. */
    private fun waitFor(step: SetupStep) {
        waiting?.cancel()
        waiting = lifecycleScope.launch {
            val until = SystemClock.elapsedRealtime() + 120_000
            delay(1_000)
            tried = tried + step
            while (SystemClock.elapsedRealtime() < until) {
                if (step.isDone(this@MainActivity)) {
                    vm.notify(step.on)
                    startActivity(
                        Intent(this@MainActivity, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    )
                    return@launch
                }
                delay(500)
            }
        }
    }

    private fun testGuard() {
        if (!openFirst(Intent(Intent.ACTION_VIEW, Uri.parse("http://${DomainRules.TEST_HOST}")))) vm.notify("No browser found to test with")
    }

    private fun addWidget(week: Boolean) {
        if (!Widgets.requestPin(this, week)) vm.notify("Long-press your home screen, then choose Widgets and GoalGuard")
    }

    private fun openFirst(vararg intents: Intent): Boolean {
        for (intent in intents) try {
            startActivity(intent)
            return true
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
        return false
    }
}
