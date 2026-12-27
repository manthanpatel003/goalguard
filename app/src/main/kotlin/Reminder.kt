package com.goalguard.app

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings

const val CHANNEL_ALERT = "alert"

fun reminderTitle(context: Context, website: Boolean): String {
    val store = Store(context)
    return when {
        website -> "This website is blocked"
        store.block() == Block.BREAK -> "Time for a break. Instagram opens again at ${formatClock(store.breakUntil)}"
        else -> "Instagram is finished for today"
    }
}

/** Opens the full-screen reminder, or a notification when Android won't allow that. */
fun showReminder(context: Context, website: Boolean) {
    val intent = Intent(context, InterventionActivity::class.java)
        .putExtra(InterventionActivity.EXTRA_WEBSITE, website)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    // Android lets the phone's manager open a screen from the background.
    if (Settings.canDrawOverlays(context) || Enforcer.isDeviceOwner(context)) {
        context.startActivity(intent)
    } else {
        val open = PendingIntent.getActivity(context, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        notifyAlert(context, 2, reminderTitle(context, website), Store(context).message, open)
    }
}

/** Takes that notification away again. It named a time, and is wrong once the time has passed. */
fun clearReminder(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(2)

fun notifyGuardOff(context: Context) = notifyAlert(
    context, 3, "Website blocking stopped", "Your phone switched off GoalGuard's Accessibility access. Tap to turn it back on. If its switch already looks on, switch it off and on again.",
    PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
)

fun clearGuardOff(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(3)

/** Usage access was switched off. With [shut] true GoalGuard manages the phone and keeps Instagram closed meanwhile. */
fun notifyNotCounting(context: Context, shut: Boolean) = notifyAlert(
    context, 4, "Instagram time isn't being counted",
    "Usage access for GoalGuard was switched off. " +
        (if (shut) "Instagram stays closed until it is back on." else "Your limit has stopped until it is back on.") + " Tap to turn it on.",
    PendingIntent.getActivity(context, 4, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
)

fun clearNotCounting(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(4)

/** The phone closed GoalGuard and Android won't let it start again by itself. */
fun notifyStopped(context: Context) = notifyAlert(
    context, 5, "GoalGuard has stopped", "Your phone closed GoalGuard, so your limit isn't running. Tap to start it again.",
    PendingIntent.getActivity(context, 5, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
)

fun clearStopped(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(5)

private fun notifyAlert(context: Context, id: Int, title: String, text: String, open: PendingIntent) =
    context.getSystemService(NotificationManager::class.java).notify(
        id,
        Notification.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build(),
    )
