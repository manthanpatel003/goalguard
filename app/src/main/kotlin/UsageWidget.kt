package com.goalguard.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.concurrent.thread

/** How much Instagram was used today. */
class UsageWidget : GoalGuardWidget()

/** Instagram time of the last seven days as a bar chart. */
class WeekWidget : GoalGuardWidget()

abstract class GoalGuardWidget : AppWidgetProvider() {
    // Both widgets hold a picture drawn for their size, so a new size needs a new one.
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        onUpdate(context, manager, intArrayOf(id))

    /** Only for a newly placed or resized widget. After that the monitor calls [Widgets.refresh]. */
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val result = goAsync()
        thread {
            try {
                val access = hasUsageAccess(context)
                Widgets.draw(context, Widgets.stateOf(context, access, if (access) UsageReader(context).read().usedMs else 0L))
            } finally {
                result.finish()
            }
        }
    }
}

data class WidgetState(
    val access: Boolean, val minutes: Long, val block: Block, val limits: Limits, val breakUntil: Long, val day: LocalDate,
)

/** Draws both widgets. Android never wakes the phone for them; they change only when the numbers do. */
object Widgets {
    private var shown: WidgetState? = null

    fun refresh(context: Context, access: Boolean, usedMs: Long) {
        val state = stateOf(context, access, usedMs)
        if (state != shown) draw(context, state)
    }

    fun stateOf(context: Context, access: Boolean, usedMs: Long) =
        Store(context).let { WidgetState(access, usedMs / MINUTE_MS, it.block(), it.limits, it.breakUntil, goalDay()) }

    @Synchronized
    fun draw(context: Context, state: WidgetState) {
        shown = state
        val manager = AppWidgetManager.getInstance(context)
        val today = manager.getAppWidgetIds(ComponentName(context, UsageWidget::class.java))
        for (id in today) {
            val width = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 160
            manager.updateAppWidget(id, todayViews(context, state, width))
        }
        val week = manager.getAppWidgetIds(ComponentName(context, WeekWidget::class.java))
        if (week.isEmpty()) return
        val days = if (state.access) UsageReader(context).week() else null
        for (id in week) {
            // In portrait Android reports the width as the minimum and the height as the maximum.
            val options = manager.getAppWidgetOptions(id)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 300
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 160
            manager.updateAppWidget(id, weekViews(context, state, days, width, height))
        }
    }

    /** Shows Android's own "add widget" prompt. Returns false if the launcher doesn't support it. */
    fun requestPin(context: Context, week: Boolean): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        val widget = ComponentName(context, if (week) WeekWidget::class.java else UsageWidget::class.java)
        return manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(widget, null, null)
    }

    /** [width] is the widget's width in dp. */
    fun todayViews(context: Context, s: WidgetState, width: Int = 160) = RemoteViews(context.packageName, R.layout.usage_widget).apply {
        val left = (s.limits.dailyMin - s.minutes).coerceAtLeast(0) * MINUTE_MS
        setTextViewText(R.id.time, if (s.access) formatDuration(s.minutes * MINUTE_MS) else "Not counting")
        setTextColor(R.id.time, if (s.access && s.minutes > s.limits.dailyMin) OVER else WHITE)
        setTextViewText(R.id.status, when {
            !s.access -> "Tap to turn on"
            s.block == Block.DAY -> "Done until ${resetClock()}"
            s.block == Block.BREAK -> "Break until ${formatClock(s.breakUntil)}"
            else -> "${formatDuration(left)} left of ${formatDuration(s.limits.dailyMs)}"
        })
        setImageViewBitmap(R.id.strip, strip(context, s, (width - 28).coerceIn(80, 600)))
        openApp(context)
    }

    /** The day as one block per session, emptying from the right. The same picture as Today in the app. */
    private fun strip(context: Context, s: WidgetState, width: Int): Bitmap {
        val dp = context.resources.displayMetrics.density
        val bitmap = Bitmap.createBitmap((width * dp).toInt(), (8 * dp).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val blocks = s.limits.sessionsPerDay ?: 1
        val gap = if (blocks > 1) 3 * dp else 0f
        val w = (bitmap.width - gap * (blocks - 1)) / blocks
        val h = bitmap.height.toFloat()
        val round = minOf(3 * dp, w / 2)
        val left = if (!s.access || s.block == Block.DAY) 0f
        else (s.limits.dailyMin - s.minutes).coerceAtLeast(0).toFloat() / s.limits.dailyMin * blocks
        for (i in 0 until blocks) {
            val x = i * (w + gap)
            paint.color = TRACK
            canvas.drawRoundRect(x, 0f, x + w, h, round, round, paint)
            val part = (left - i).coerceIn(0f, 1f)
            if (part > 0f) {
                paint.color = MINT
                canvas.drawRoundRect(x, 0f, x + maxOf(w * part, minOf(w, round * 2)), h, round, round, paint)
            }
        }
        return bitmap
    }

    /** [width] and [height] are the widget's size in dp. [days] is null while usage access is off. */
    fun weekViews(context: Context, s: WidgetState, days: List<DayUsage>?, width: Int, height: Int) =
        RemoteViews(context.packageName, R.layout.week_widget).apply {
            setTextViewText(R.id.limit, if (days == null) "Not counting, tap to turn on" else "Limit ${formatDuration(s.limits.dailyMs)}")
            if (days != null) {
                setImageViewBitmap(R.id.chart, chart(context, s, days, (width - 28).coerceIn(120, 600), (height - 50).coerceIn(50, 400)))
                setContentDescription(R.id.chart, days.joinToString(prefix = "Instagram time. ") {
                    "${dayName(it.date, s.day, TextStyle.FULL)} ${it.usedMs?.let(::formatDuration) ?: "no record"}"
                })
            }
            openApp(context)
        }

    private fun RemoteViews.openApp(context: Context) = setOnClickPendingIntent(
        R.id.root, PendingIntent.getActivity(context, 3, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
    )

    private fun dayName(day: LocalDate, today: LocalDate, style: TextStyle) =
        if (day == today) "Today" else day.dayOfWeek.getDisplayName(style, Locale.getDefault())

    private fun chart(context: Context, s: WidgetState, days: List<DayUsage>, width: Int, height: Int): Bitmap {
        val metrics = context.resources.displayMetrics
        val dp = metrics.density
        val bitmap = Bitmap.createBitmap((width * dp).toInt(), (height * dp).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val column = bitmap.width / 7f
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        // Never more than a column can hold.
        val size = (13 * dp).coerceAtMost(column * 0.36f)
        fun write(value: String, x: Float, y: Float, tint: Int, bold: Boolean) {
            text.color = tint
            text.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            text.textSize = size
            val wide = text.measureText(value)
            if (wide > column - 2 * dp) text.textSize = size * (column - 2 * dp) / wide
            canvas.drawText(value, x, y, text)
        }
        val base = bitmap.height - size * 1.6f
        val room = base - size * 1.5f
        val top = maxOf(s.limits.dailyMs * 5 / 4, days.maxOf { it.usedMs ?: 0L }).toFloat()
        val bar = Paint(Paint.ANTI_ALIAS_FLAG)
        val gap = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        val half = minOf(column * 0.3f, 14 * dp)
        fun height(used: Long) = maxOf(room * used / top, 2 * dp)
        days.forEachIndexed { i, day ->
            val used = day.usedMs ?: return@forEachIndexed
            val x = column * (i + 0.5f)
            bar.color = when { used > s.limits.dailyMs -> OVER; day.date == s.day -> MINT; else -> QUIET }
            canvas.drawRoundRect(RectF(x - half, base - height(used), x + half, base), 5 * dp, 5 * dp, bar)
        }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = SOFT; strokeWidth = 1.2f * dp; style = Paint.Style.STROKE; pathEffect = DashPathEffect(floatArrayOf(4 * dp, 3 * dp), 0f)
        }
        val y = base - room * s.limits.dailyMs / top
        canvas.drawLine(0f, y, bitmap.width.toFloat(), y, line)
        days.forEachIndexed { i, day ->
            val x = column * (i + 0.5f)
            val isToday = day.date == s.day
            val used = day.usedMs
            if (used != null) {
                val bottom = base - height(used) - size * 0.4f
                // The limit line makes room for the number.
                canvas.drawRect(x - column * 0.42f, bottom - size, x + column * 0.42f, bottom + size * 0.25f, gap)
                write(short(used), x, bottom, WHITE, isToday)
            } else write("–", x, base - size * 0.4f, SOFT, false)
            write(dayName(day.date, s.day, TextStyle.SHORT), x, bitmap.height - size * 0.35f, if (isToday) WHITE else SOFT, isToday)
        }
        return bitmap
    }

    /** Short enough for a narrow column: "47m", "2h 5m". */
    private fun short(ms: Long): String {
        val minutes = ms / MINUTE_MS
        return if (minutes < 60) "${minutes}m" else if (minutes % 60 == 0L) "${minutes / 60}h" else "${minutes / 60}h ${minutes % 60}m"
    }

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val SOFT = 0xFFD5E3DE.toInt()
    private const val MINT = 0xFF8FD3BF.toInt()
    private const val QUIET = 0xFF6F8A82.toInt()
    private const val OVER = 0xFFFF8A80.toInt()
    private const val TRACK = 0x33FFFFFF
}
