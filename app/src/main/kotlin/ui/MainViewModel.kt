package com.goalguard.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.goalguard.app.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

enum class Monitoring { STARTING, ACTIVE, NEEDS_ACCESS, STOPPED }

/** Everything the screens show about protection. A null AppState means it is still loading. */
data class AppState(
    val usedMs: Long = 0,
    val limits: Limits = Limits(),
    val sessionUsedMs: Long = 0,
    val block: Block = Block.NONE,
    val breakUntil: Long = 0,
    val monitoring: Monitoring = Monitoring.ACTIVE,
    val missing: List<SetupStep> = emptyList(),
    val week: List<DayUsage> = emptyList(),
    val fullLock: Boolean = false,
    /** The laptop turned website blocking on, the kind the phone does itself in nearly every app. */
    val filtered: Boolean = false,
    /** That blocking has stepped aside on the network the phone is on, and comes back by itself. */
    val filterPaused: Boolean = false,
    val error: String? = null,
    /** The moment this was read, so screens can count down without their own clock. */
    val now: Long = 0,
    val resetAt: Long = 0,
    val guard: Boolean = false,
    val link: LaptopLink = LaptopLink(),
) {
    /** What is left right now: this session, or less when the day is nearly used up. */
    val remainingMs: Long get() = if (block != Block.NONE) 0 else
        minOf(limits.sessionMs - sessionUsedMs, limits.dailyMs - usedMs).coerceAtLeast(0)
    val filterOn: Boolean get() = SetupStep.WEBSITES !in missing
    val admin: Boolean get() = SetupStep.ADMIN !in missing

    /** What is left of today's allowance. */
    val dayLeftMs: Long get() = if (block == Block.DAY) 0 else (limits.dailyMs - usedMs).coerceAtLeast(0)

    /** The same in whole minutes, for words: used and left then add up to the limit. */
    val usedText: String get() = formatDuration(shownUsedMs(usedMs))
    val leftText: String get() = formatDuration(if (block == Block.DAY) 0 else shownLeftMs(usedMs, limits))
    val breakLeftMs: Long get() = if (block == Block.BREAK) (breakUntil - now).coerceAtLeast(0) else 0

    /** 0 at the start of a break, 1 when Instagram opens again. */
    val breakProgress: Float get() = if (block != Block.BREAK || limits.breakMs <= 0) 0f else
        (1f - breakLeftMs.toFloat() / limits.breakMs).coerceIn(0f, 1f)

    /** 1 reminder only, 2 the screen locks, 3 Instagram cannot open at all. */
    val lockLevel: Int get() = when {
        fullLock -> 3
        guard || admin -> 2
        else -> 1
    }
}

data class Prefs(
    val message: String = DEFAULT_MESSAGE,
    val voiceOn: Boolean = false,
    val voiceSpeed: VoiceSpeed = VoiceSpeed.NORMAL,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val wallpaperColors: Boolean = false,
    val onboarded: Boolean = false,
)

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private val voice = ReminderVoice(app) { _voiceState.value = it }

    val state: StateFlow<AppState?> = flow {
        val reader = UsageReader(app)
        val openedAt = System.currentTimeMillis()
        var week = emptyList<DayUsage>()
        var weekReadAt = 0L
        while (true) {
            val now = System.currentTimeMillis()
            if (hasUsageAccess(app) && now - weekReadAt !in 0..WEEK_REFRESH_MS) {
                // Today's time is on screen at once. The week takes a moment longer to read and follows.
                if (weekReadAt == 0L) emit(read(reader, week, openedAt))
                week = reader.week()
                weekReadAt = now
            }
            emit(read(reader, week, openedAt))
            delay(1_000)
        }
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), null)

    private val _prefs = MutableStateFlow(
        // People who set the app up before onboarding existed should not be sent through it.
        Prefs(
            store.message, store.voiceOn, store.voiceSpeed, store.themeMode, store.wallpaperColors,
            store.onboarded || hasUsageAccess(app),
        ),
    )
    val prefs: StateFlow<Prefs> = _prefs

    private val _photos = MutableStateFlow(Photos.list(app))
    val photos: StateFlow<List<File>> = _photos

    fun addPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val saved = Photos.add(app, uris)
            _photos.value = Photos.list(app)
            notify(if (saved == uris.size) "Added to your reminder" else "Added $saved of ${uris.size}. GoalGuard keeps up to ${Photos.MAX}.")
        }
    }

    fun removePhoto(file: File) {
        file.delete()
        _photos.value = Photos.list(app)
    }

    private val _voiceState = MutableStateFlow(VoiceState.IDLE)
    val voiceState: StateFlow<VoiceState> = _voiceState

    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val notices: SharedFlow<String> = _notices
    fun notify(text: String) { _notices.tryEmit(text) }

    private fun read(reader: UsageReader, week: List<DayUsage>, openedAt: Long): AppState {
        val now = System.currentTimeMillis()
        val access = hasUsageAccess(app)
        val usage = if (access) reader.read() else Usage()
        val used = usage.usedMs
        val limits = store.limits
        val today = goalDay()
        // The laptop can rewrite the reminder while the app is open.
        store.message.let { saved -> if (saved != _prefs.value.message) _prefs.update { it.copy(message = saved) } }
        return AppState(
            usedMs = used,
            limits = limits,
            sessionUsedMs = LimitPolicy.session(usage.spans, now, limits).usedMs,
            block = store.block(now),
            breakUntil = store.breakUntil,
            monitoring = when {
                !access -> Monitoring.NEEDS_ACCESS
                isWatching(Monitor.isRunning, screenOn = true, now - Monitor.lookedAt) -> Monitoring.ACTIVE
                now - openedAt in 0..START_GRACE_MS -> Monitoring.STARTING
                else -> Monitoring.STOPPED
            },
            missing = SetupStep.entries.filterNot { it.isDone(app) },
            week = week.map { if (it.date == today) it.copy(usedMs = used) else it },
            fullLock = Enforcer.isDeviceOwner(app),
            filtered = WebFilter.isWanted(app),
            filterPaused = WebFilter.isPaused(app),
            error = store.enforcementError,
            now = now,
            resetAt = startOfDay(today.plusDays(1)),
            guard = GuardService.running,
            link = LaptopReceiver.link(app),
        )
    }

    fun saveMessage(text: String) {
        store.message = text
        _prefs.update { it.copy(message = store.message) }
        notify("Reminder saved")
    }

    fun setVoice(on: Boolean) {
        store.voiceOn = on
        if (!on) voice.stop()
        _prefs.update { it.copy(voiceOn = on) }
    }

    fun setSpeed(speed: VoiceSpeed) {
        store.voiceSpeed = speed
        _prefs.update { it.copy(voiceSpeed = speed) }
    }

    fun setTheme(mode: ThemeMode) {
        store.themeMode = mode
        _prefs.update { it.copy(themeMode = mode) }
    }

    fun setWallpaperColors(on: Boolean) {
        store.wallpaperColors = on
        _prefs.update { it.copy(wallpaperColors = on) }
    }

    fun finishOnboarding() {
        store.onboarded = true
        _prefs.update { it.copy(onboarded = true) }
    }

    fun playVoice(text: String) = voice.speak(text, prefs.value.voiceSpeed)
    fun stopVoice() = voice.stop()

    override fun onCleared() = voice.stop()

    private companion object {
        const val WEEK_REFRESH_MS = 5 * 60_000L
        const val START_GRACE_MS = 5_000L
    }
}
