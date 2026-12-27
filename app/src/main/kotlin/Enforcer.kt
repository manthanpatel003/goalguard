package com.goalguard.app

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.util.Log
import org.json.JSONArray

/** While this is active, Android greys out Force stop and uninstall for GoalGuard. A computer can still remove it. */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "You turned this on so you couldn't stop GoalGuard in a weak moment.\n\n${Store(context).message}"
}

/** Decides whether Instagram is locked today and, when Device Owner, applies it. */
object Enforcer {
    private const val SHORT_MESSAGE = 200 // Android cuts longer ones.
    private val BROWSERS = listOf("com.android.chrome", "com.brave.browser")

    fun isDeviceOwner(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(context.packageName)

    fun isAdmin(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java).isAdminActive(ComponentName(context, AdminReceiver::class.java))

    /** Turns the screen off as device admin. False when it is not one, or during a call, when the screen stays usable. */
    fun lockScreen(context: Context): Boolean {
        if (!isAdmin(context) || context.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) return false
        return try {
            context.getSystemService(DevicePolicyManager::class.java).lockNow()
            true
        } catch (e: SecurityException) {
            Log.e("GoalGuard", "Lock failed", e)
            false
        }
    }

    @Synchronized
    fun apply(context: Context, usage: Usage): Block {
        val store = Store(context)
        val limits = store.limits
        val now = System.currentTimeMillis()
        val today = goalDay()
        if (LimitPolicy.locksToday(usage.usedMs, usage.day, today, limits) && store.lockedDay != today.toString()) store.lockedDay = today.toString()
        val breakUntil = LimitPolicy.session(usage.spans, now, limits).breakUntil
        if (breakUntil != 0L) store.breakUntil = breakUntil
        val block = store.block(now)
        store.enforcementError = if (isDeviceOwner(context)) {
            // Without usage access nothing can be counted. Instagram stays shut then, or taking the access away would end the limit.
            enforce(context, block != Block.NONE || !hasUsageAccess(context))
        } else null
        return block
    }

    /** Undoes every Device Owner rule and gives the role up. Only the laptop can ask for this. */
    @Suppress("DEPRECATION")
    @Synchronized
    fun release(context: Context): String {
        if (!isDeviceOwner(context)) return "GoalGuard does not manage this phone"
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(context, AdminReceiver::class.java)
        val errors = mutableListOf<String>()
        fun undo(name: String, step: () -> Unit) = try { step() } catch (e: Exception) {
            Log.e("GoalGuard", "Release step failed: $name", e)
            errors += name
        }
        undo("Instagram") {
            val suspended = try { dpm.isPackageSuspended(admin, INSTAGRAM) } catch (_: PackageManager.NameNotFoundException) { false }
            if (suspended) check(dpm.setPackagesSuspended(admin, arrayOf(INSTAGRAM), false).isEmpty()) { "Android refused" }
        }
        for (browser in BROWSERS) undo(browser) {
            dpm.setApplicationRestrictions(admin, browser, Bundle(dpm.getApplicationRestrictions(admin, browser)).apply { remove("URLBlocklist") })
        }
        undo("block message") { dpm.setShortSupportMessage(admin, null) }
        undo("date setting") { dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_DATE_TIME) }
        undo("uninstall") { dpm.setUninstallBlocked(admin, context.packageName, false) }
        if (Build.VERSION.SDK_INT >= 30) undo("stop protection") { dpm.setUserControlDisabledPackages(admin, emptyList()) }
        // Only the Device Owner can lift these rules, so the role is kept until every one is gone.
        if (errors.isNotEmpty()) return "error: not released, could not undo ${errors.joinToString()}. Try again."
        undo("Device Owner") { dpm.clearDeviceOwnerApp(context.packageName) }
        return if (errors.isEmpty()) "Released" else "error: the rules are gone, but GoalGuard still manages this phone. Try again."
    }

    private fun enforce(context: Context, locked: Boolean): String? {
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(context, AdminReceiver::class.java)
        val errors = mutableListOf<String>()
        try {
            if (dpm.isPackageSuspended(admin, INSTAGRAM) != locked &&
                dpm.setPackagesSuspended(admin, arrayOf(INSTAGRAM), locked).isNotEmpty()
            ) errors += "Android refused to ${if (locked) "suspend" else "restore"} Instagram"
        } catch (_: PackageManager.NameNotFoundException) {
            // Instagram is not installed, so there is nothing to suspend.
        } catch (e: RuntimeException) {
            Log.e("GoalGuard", "Suspension failed", e)
            errors += "Instagram suspension failed"
        }
        try {
            if (Build.VERSION.SDK_INT >= 30 && dpm.getUserControlDisabledPackages(admin) != listOf(context.packageName)) {
                dpm.setUserControlDisabledPackages(admin, listOf(context.packageName))
            }
            if (!dpm.isUninstallBlocked(admin, context.packageName)) dpm.setUninstallBlocked(admin, context.packageName, true)
            // Android shows this when a blocked Instagram is tapped.
            val words = shorten(Store(context).message, SHORT_MESSAGE)
            if (dpm.getShortSupportMessage(admin)?.toString() != words) dpm.setShortSupportMessage(admin, words)
            // Otherwise a new date would give a fresh hour.
            if (!dpm.getUserRestrictions(admin).getBoolean(UserManager.DISALLOW_CONFIG_DATE_TIME)) {
                dpm.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_DATE_TIME)
            }
        } catch (e: RuntimeException) {
            Log.e("GoalGuard", "Stop protection failed", e)
            errors += "Stop protection failed"
        }
        val list = JSONArray(DomainRules.blocked + DomainRules.TEST_HOST).toString()
        for (browser in BROWSERS) try {
            val current = dpm.getApplicationRestrictions(admin, browser)
            if (current.getString("URLBlocklist") != list) {
                dpm.setApplicationRestrictions(admin, browser, Bundle(current).apply { putString("URLBlocklist", list) })
            }
        } catch (e: RuntimeException) {
            Log.e("GoalGuard", "Browser policy failed for $browser", e)
            errors += "Website policy failed for $browser"
        }
        return errors.joinToString("; ").ifEmpty { null }
    }
}
