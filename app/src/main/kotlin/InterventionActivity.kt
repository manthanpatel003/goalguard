package com.goalguard.app

import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.asImageBitmap
import com.goalguard.app.ui.GoalGuardTheme
import com.goalguard.app.ui.InterventionScreen
import com.goalguard.app.ui.Scene
import com.goalguard.app.ui.Shock

/** Opens over Instagram or a blocked website with the owner's own words. */
class InterventionActivity : ComponentActivity() {
    private var voice: ReminderVoice? = null
    private var turn = 0
    private var waiting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val store = Store(this)
        val website = intent.getBooleanExtra(EXTRA_WEBSITE, false)
        val preview = intent.getBooleanExtra(EXTRA_PREVIEW, false)
        waiting = !website && !preview
        val shown = savedInstanceState?.getInt(TURN) ?: store.nextWarning()
        turn = shown
        val shock = pickShock(shown)
        val (title, detail) = if (preview) "Preview of your reminder" to null else warningWords(website, store.block(), store.breakUntil)
        setContent {
            BackHandler { close(preview) }
            // Always the same dark screen, so it is recognised at once.
            GoalGuardTheme(ThemeMode.DARK) {
                InterventionScreen(title, store.message, if (preview) "Close preview" else "Put the phone down", shock, detail) { if (preview) finish() else putDown() }
            }
        }
        if (savedInstanceState == null) {
            getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
            if (store.voiceOn) voice = ReminderVoice(this).also { it.speak(store.message, store.voiceSpeed) }
        }
    }

    /** The owner's photos take every second turn, and the drawn scenes rotate in between. */
    private fun pickShock(turn: Int): Shock {
        val photos = Photos.list(this)
        if (photos.isNotEmpty() && turn % 2 == 0) {
            Photos.load(photos[turn / 2 % photos.size])?.let { return Shock.Photo(it.asImageBitmap()) }
        }
        val step = if (photos.isEmpty()) turn else turn / 2
        return Shock.Drawn(Scene.entries[step % Scene.entries.size])
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(TURN, turn)
    }

    /** Goes home and turns the screen off, so putting the phone down is one tap. */
    private fun putDown() {
        close(preview = false)
        if (!Enforcer.lockScreen(this)) GuardService.screenOff()
    }

    private fun close(preview: Boolean) {
        if (!preview) {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
    }

    override fun onStart() {
        super.onStart()
        // It waits behind the lock screen. Unlocked after the break is over, its words would no longer be true.
        if (waiting && Store(this).block() == Block.NONE) finish()
    }

    override fun onStop() {
        super.onStop()
        // After an instant lock it stays, ready for the unlock. Otherwise the next attempt gets a fresh reminder.
        if (!isChangingConfigurations && getSystemService(PowerManager::class.java).isInteractive) finish()
    }

    override fun onDestroy() {
        voice?.stop()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PREVIEW = "preview"
        const val EXTRA_WEBSITE = "website"
        private const val TURN = "turn"
    }
}
