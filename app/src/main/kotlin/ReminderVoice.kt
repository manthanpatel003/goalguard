package com.goalguard.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener

enum class VoiceState { IDLE, SPEAKING, PHONE_SILENT, IN_CALL, UNAVAILABLE }

/** Reads the reminder aloud with the phone's text-to-speech. Stays quiet in calls, on silent and on vibrate. */
class ReminderVoice(private val context: Context, private val onState: (VoiceState) -> Unit = {}) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { if (it < 0) stop() }.build()
    private var tts: TextToSpeech? = null

    fun speak(message: String, speed: VoiceSpeed) {
        stop()
        if (audio.mode != AudioManager.MODE_NORMAL) return onState(VoiceState.IN_CALL)
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return onState(VoiceState.PHONE_SILENT)
        onState(VoiceState.SPEAKING)
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            val ready = engine
            when {
                status != TextToSpeech.SUCCESS || ready == null -> onState(VoiceState.UNAVAILABLE)
                ready !== tts -> Unit // Stopped or replaced while starting.
                audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> onState(VoiceState.IDLE)
                else -> start(ready, message, speed)
            }
        }
        tts = engine
    }

    private fun start(engine: TextToSpeech, message: String, speed: VoiceSpeed) {
        engine.setAudioAttributes(attributes)
        engine.setSpeechRate(speed.rate)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) = finished(VoiceState.IDLE)
            @Deprecated("Required override")
            override fun onError(id: String?) = finished(VoiceState.UNAVAILABLE)
        })
        if (engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, "reminder") != TextToSpeech.SUCCESS) finished(VoiceState.UNAVAILABLE)
    }

    private fun finished(state: VoiceState) {
        audio.abandonAudioFocusRequest(focus)
        onState(state)
    }

    fun stop() {
        tts?.let { engine ->
            tts = null
            engine.setOnUtteranceProgressListener(null)
            engine.shutdown()
            audio.abandonAudioFocusRequest(focus)
        }
        // Also when nothing was speaking: "your phone is on silent" was about one try, and does not stay.
        onState(VoiceState.IDLE)
    }
}
