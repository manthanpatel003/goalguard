package com.goalguard.app

import android.content.Context
import android.content.SharedPreferences

const val DEFAULT_MESSAGE = "STOP. You are losing your goal. Think about your mom, your family, the money you want to earn, " +
    "and the future you are building. Don't trade that future for this moment. Close this and reset."

enum class ThemeMode(val label: String) { SYSTEM("Same as phone"), LIGHT("Light"), DARK("Dark") }
enum class VoiceSpeed(val label: String, val rate: Float) { SLOW("Slow", 0.8f), NORMAL("Normal", 1f), FAST("Fast", 1.2f) }

/** Small on-device settings store. It holds no browsing history, and of Instagram only the times of today. */
class Store(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("goalguard", Context.MODE_PRIVATE)

    var message: String
        get() = prefs.getString("message", null) ?: DEFAULT_MESSAGE
        set(v) = prefs.edit().putString("message", v.trim().ifEmpty { DEFAULT_MESSAGE }).apply()

    var voiceOn: Boolean
        get() = prefs.getBoolean("voiceOn", false)
        set(v) = prefs.edit().putBoolean("voiceOn", v).apply()

    var voiceSpeed: VoiceSpeed
        get() = VoiceSpeed.entries.firstOrNull { it.name == prefs.getString("voiceSpeed", null) } ?: VoiceSpeed.NORMAL
        set(v) = prefs.edit().putString("voiceSpeed", v.name).apply()

    var themeMode: ThemeMode
        get() = ThemeMode.entries.firstOrNull { it.name == prefs.getString("themeMode", null) } ?: ThemeMode.SYSTEM
        set(v) = prefs.edit().putString("themeMode", v.name).apply()

    var wallpaperColors: Boolean
        get() = prefs.getBoolean("wallpaperColors", false)
        set(v) = prefs.edit().putBoolean("wallpaperColors", v).apply()

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(v) = prefs.edit().putBoolean("onboarded", v).apply()

    /** New limits start clean: an old lock belongs to the old limits. */
    var limits: Limits
        get() = Limits().let { d ->
            Limits(prefs.getInt("dailyMin", d.dailyMin), prefs.getInt("sessionMin", d.sessionMin), prefs.getInt("breakMin", d.breakMin))
        }
        set(v) = prefs.edit().putInt("dailyMin", v.dailyMin).putInt("sessionMin", v.sessionMin).putInt("breakMin", v.breakMin)
            .remove("dayOver").remove("breakUntil").apply()

    var lockedDay: String?
        get() = prefs.getString("dayOver", null)
        set(v) = prefs.edit().putString("dayOver", v).apply()

    var breakUntil: Long
        get() = prefs.getLong("breakUntil", 0L)
        set(v) { if (v != breakUntil) prefs.edit().putLong("breakUntil", v).apply() }

    /** The DNS service that blocks websites, or null while the laptop has not turned that on. */
    var filterHost: String?
        get() = prefs.getString(FILTER_HOST, null)
        set(v) = prefs.edit().putString(FILTER_HOST, v).apply()

    /** Tells [listener] the name of every value that changes. Android keeps no reference to it, so the caller must. */
    fun watch(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unwatch(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(listener)

    /** The owner's own Private DNS setting, as "mode|host", to put back later. */
    var dnsBefore: String
        get() = prefs.getString("dnsBefore", null).orEmpty()
        set(v) = prefs.edit().putString("dnsBefore", v).apply()

    /** When Instagram was open today. Android forgets its own latest minutes when the phone is switched off suddenly. */
    var spans: List<LongRange>
        get() = prefs.getString("spans", "").orEmpty().split(',').mapNotNull { text ->
            val (from, to) = text.split('-').mapNotNull(String::toLongOrNull).takeIf { it.size == 2 } ?: return@mapNotNull null
            from..to
        }
        set(v) = prefs.edit().putString("spans", v.joinToString(",") { "${it.first}-${it.last}" }).apply()

    fun block(now: Long = System.currentTimeMillis()): Block = when {
        lockedDay == goalDay().toString() -> Block.DAY
        LimitPolicy.isOnBreak(breakUntil, now, limits) -> Block.BREAK
        else -> Block.NONE
    }

    /** True while the owner has Accessibility access switched on, so a silent failure can be noticed. */
    var guardWanted: Boolean
        get() = prefs.getBoolean("guardWanted", false)
        set(v) { if (v != guardWanted) prefs.edit().putBoolean("guardWanted", v).apply() }

    /** Counts warnings, so each one looks different from the last. */
    fun nextWarning(): Int {
        val turn = prefs.getInt("warning", 0)
        prefs.edit().putInt("warning", if (turn == Int.MAX_VALUE) 0 else turn + 1).apply()
        return turn
    }

    /** When GoalGuard Control last asked something. Written at most once a minute. */
    var laptopSeen: Long
        get() = prefs.getLong("laptopSeen", 0L)
        set(v) = prefs.edit().putLong("laptopSeen", v).apply()

    init {
        // Kept by versions before 0.5.1, which wrote it on every look.
        if (prefs.contains("heartbeat")) prefs.edit().remove("heartbeat").apply()
    }

    /** The last thing the laptop changed, in words for the Laptop screen. */
    val laptopChange: String? get() = prefs.getString("laptopChange", null)
    val laptopChangedAt: Long get() = prefs.getLong("laptopChangedAt", 0L)

    fun noteLaptopChange(what: String, now: Long = System.currentTimeMillis()) =
        prefs.edit().putString("laptopChange", what).putLong("laptopChangedAt", now).apply()

    /** Whether Instagram time could be counted at the last look, so the moment it stops can be told to the owner once. */
    var counting: Boolean
        get() = prefs.getBoolean("counting", false)
        set(v) { if (v != counting) prefs.edit().putBoolean("counting", v).apply() }

    var enforcementError: String?
        get() = prefs.getString("enforcementError", null)
        set(v) { if (v != enforcementError) prefs.edit().putString("enforcementError", v).apply() }

    companion object {
        /** The name [filterHost] is saved under, for those who [watch] it. */
        const val FILTER_HOST = "filterHost"
    }
}
