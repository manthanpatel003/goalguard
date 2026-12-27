package com.goalguard.app

import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast

/** One permission the owner turns on, with the most direct screen Android lets an app open for it. */
enum class SetupStep(
    val label: String,
    val why: String,
    val without: String,
    val action: String,
    private val hint: String,
    /** Whole sentences for the moment it is switched on, and for the notice while it is off. */
    val on: String,
    val off: String,
) {
    USAGE(
        "Instagram time",
        "Lets GoalGuard see how long Instagram is open. It never sees what you do inside it.",
        "Your Instagram time can't be counted.",
        "Allow usage access", "Switch on usage access for GoalGuard",
        "Your Instagram time is being counted", "Your Instagram time isn't counted",
    ),
    OVERLAY(
        "Reminder over Instagram",
        "Lets your reminder open the moment your time is up.",
        "You only get a notification, which is easy to ignore.",
        "Allow on top", "Tap \"Appear on top\", then switch it on",
        "Your reminder can open over Instagram", "Your reminder can't open over Instagram",
    ),
    NOTIFICATIONS(
        "Notifications",
        "A backup for when the full reminder can't open, and a warning if protection stops.",
        "You won't hear about it if protection stops.",
        "Allow notifications", "Switch on notifications for GoalGuard",
        "Notifications are on", "Notifications are off",
    ),
    BATTERY(
        "Keep running",
        "Stops your phone from closing GoalGuard to save battery.",
        "Your phone may close GoalGuard, and the limit stops with it.",
        "Allow in background", "Tap Allow",
        "GoalGuard will keep running", "Your phone may close GoalGuard",
    ),
    WEBSITES(
        "Website blocking",
        "Easiest from your laptop: GoalGuard Control turns it on with one click and never looks at your screen. On this phone it needs Accessibility access, which some banking and payment apps won't work with.",
        "Blocked websites can still open.",
        "Use Accessibility access", "Tap Installed apps, then GoalGuard, then switch it on. If it already looks on, switch it off first",
        "Website blocking is on", "Website blocking is off",
    ),
    ADMIN(
        "Can't be stopped",
        "Turns off Android's Stop, Force stop and Uninstall buttons for GoalGuard. It can also turn the screen off, and gets no other control over your phone.",
        "One tap on Stop ends your limit and website blocking.",
        "Protect GoalGuard", "Scroll down and tap Activate",
        "GoalGuard can't be stopped now", "GoalGuard can be stopped with one tap",
    );

    fun isDone(context: Context): Boolean = when (this) {
        USAGE -> hasUsageAccess(context)
        OVERLAY -> Settings.canDrawOverlays(context) || Enforcer.isDeviceOwner(context)
        NOTIFICATIONS -> context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        BATTERY -> context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
        // Blocking that is paused on one network is still switched on: it comes back by itself.
        WEBSITES -> GuardService.running || Enforcer.isDeviceOwner(context) || WebFilter.isWanted(context)
        ADMIN -> Enforcer.isAdmin(context)
    }

    /** Must be called with an activity, so the settings screen opens in GoalGuard's own task. */
    fun open(context: Context) {
        for (intent in intents(context)) try {
            context.startActivity(intent)
            Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
            return
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
    }

    private fun intents(context: Context): List<Intent> {
        val app = Uri.parse("package:${context.packageName}")
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
        val direct = when (this) {
            USAGE -> listOf(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, app), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            // Since Android 11 the overlay link opens a list of every app, so App info is the shorter path.
            OVERLAY -> emptyList()
            NOTIFICATIONS -> listOf(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
            WEBSITES -> {
                val guard = ComponentName(context, GuardService::class.java).flattenToString()
                listOf(
                    // GoalGuard's own switch. Some phones keep this link to themselves; then the list opens instead.
                    Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").putExtra(Intent.EXTRA_COMPONENT_NAME, guard),
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                )
            }
            ADMIN -> listOf(
                Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(context, AdminReceiver::class.java))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, why),
            )
            BATTERY -> listOf(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app))
        }
        return direct + details + Intent(Settings.ACTION_SETTINGS)
    }
}
