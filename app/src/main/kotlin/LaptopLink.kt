package com.goalguard.app

import java.util.Base64

/** How the phone and the owner's laptop stand to each other. All of it is read on the phone; nothing is sent anywhere. */
data class LaptopLink(
    val developer: Boolean = false,
    val debugging: Boolean = false,
    val cable: Boolean = false,
    /** When GoalGuard Control last asked this phone something. 0 if never. */
    val seenAt: Long = 0,
    val change: String? = null,
    val changedAt: Long = 0,
) {
    /** The laptop asks every few seconds while its page is open, so a recent question means it is there now. */
    fun talking(now: Long): Boolean = seenAt > 0 && now - seenAt in 0..TALKING_MS

    /** Steps of the connection, in the order the owner does them. The laptop answering proves the ones before it. */
    fun done(step: LinkStep, now: Long): Boolean = talking(now) || when (step) {
        LinkStep.DEVELOPER -> developer || debugging
        LinkStep.DEBUGGING -> debugging
        LinkStep.CABLE -> debugging && cable
        LinkStep.CONTROL -> false
    }

    fun next(now: Long): LinkStep? = LinkStep.entries.firstOrNull { !done(it, now) }

    companion object {
        const val TALKING_MS = 20_000L
    }
}

enum class LinkStep(val label: String, val how: String, val action: String?) {
    DEVELOPER(
        "Developer options",
        "Open About phone, then Software information, and tap Build number seven times. Android then shows a new menu called Developer options.",
        "Open About phone",
    ),
    DEBUGGING(
        "USB debugging",
        "In Developer options, switch on USB debugging. This lets a computer you approve talk to this phone through the cable.",
        "Open Developer options",
    ),
    CABLE(
        "Cable and permission",
        "Plug this phone into your laptop and unlock it. When Android asks whether to allow USB debugging, tap Allow.",
        null,
    ),
    CONTROL(
        "GoalGuard Control",
        "On the laptop, open GoalGuard Control. It finds this phone by itself and shows your limits.",
        null,
    ),
}

/** What the laptop is told when it asks. Free of Android classes, so it can be tested on its own. */
data class PhoneStatus(
    val version: String,
    val now: Long,
    val limits: Limits,
    val usedMs: Long,
    val sessionUsedMs: Long,
    /** Instagram is on screen right now, so the laptop's clock may count down by itself between questions. */
    val inUse: Boolean,
    val block: Block,
    val breakUntil: Long,
    val resetAt: Long,
    /** Usage access is on, so Instagram time can be counted. */
    val counting: Boolean,
    /** The monitor has looked recently. */
    val watching: Boolean,
    /** owner, filter, guard or basic. */
    val mode: String,
    val filter: String?,
    /** Website blocking is switched on but has stepped aside on the network the phone is on, to keep its internet working. */
    val paused: Boolean,
    val admin: Boolean,
    val missing: List<String>,
    val message: String,
    /** Minutes of each of the last seven days, oldest first, null where Android has no record. Only when asked for. */
    val week: List<Long?>?,
    val error: String?,
) {
    /** One line of plain ASCII, because it travels through a command window. */
    fun toJson(): String = listOf(
        "app" to jsonText(version), "now" to "$now",
        "daily" to "${limits.dailyMin}", "session" to "${limits.sessionMin}", "break" to "${limits.breakMin}",
        "resetHour" to "$RESET_HOUR", "usedMs" to "$usedMs", "sessionUsedMs" to "$sessionUsedMs", "inUse" to "$inUse",
        "block" to jsonText(block.name), "breakUntil" to "$breakUntil", "resetAt" to "$resetAt",
        "counting" to "$counting", "watching" to "$watching", "mode" to jsonText(mode),
        "filter" to (filter?.let(::jsonText) ?: "null"), "paused" to "$paused", "admin" to "$admin",
        "missing" to missing.joinToString(",", "[", "]", transform = ::jsonText),
        "message" to jsonText(message),
        "week" to (week?.joinToString(",", "[", "]") { it?.toString() ?: "null" } ?: "null"),
        "error" to (error?.let(::jsonText) ?: "null"),
    ).joinToString(",", "{", "}") { (key, value) -> "\"$key\":$value" }
}

internal fun jsonText(text: String): String = buildString(text.length + 2) {
    append('"')
    for (c in text) when {
        c == '"' -> append("\\\"")
        c == '\\' -> append("\\\\")
        c == '\n' -> append("\\n")
        c == '\r' -> append("\\r")
        c == '\t' -> append("\\t")
        c < ' ' || c.code > 126 -> append("\\u%04x".format(c.code))
        else -> append(c)
    }
    append('"')
}

const val MESSAGE_MAX = 2_000

/**
 * The laptop sends the reminder as URL-safe base64, so quotes, new lines and other alphabets survive the command line.
 * Null when it is not valid text.
 */
fun decodeMessage(text64: String?): String? = try {
    text64?.let { String(Base64.getUrlDecoder().decode(it.trim()), Charsets.UTF_8).trim() }
        ?.takeIf { it.isNotEmpty() && it.length <= MESSAGE_MAX && '\u0000' !in it }
} catch (_: IllegalArgumentException) {
    null
}

/** What the screens and the laptop both call the protection that is running. */
fun protectionMode(owner: Boolean, filter: Boolean, guard: Boolean): String = when {
    owner -> "owner"
    filter -> "filter"
    guard -> "guard"
    else -> "basic"
}
