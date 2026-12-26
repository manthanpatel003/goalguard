package com.goalguard.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * GoalGuard's own icons: one weight, round ends, drawn on a 24 grid. The same shapes are used on the laptop page, so the
 * two feel like one product.
 */
object GoalIcons {
    private fun icon(name: String, draw: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).path(
            stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            pathBuilder = draw,
        ).build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcToRelative(r, r, 0f, true, true, 2 * r, 0f)
        arcToRelative(r, r, 0f, true, true, -2 * r, 0f)
        close()
    }

    private fun PathBuilder.box(left: Float, top: Float, right: Float, bottom: Float) {
        moveTo(left, top); lineTo(right, top); lineTo(right, bottom); lineTo(left, bottom); close()
    }

    val Home by lazy {
        icon("Home") {
            moveTo(4f, 10.5f); lineTo(12f, 4f); lineTo(20f, 10.5f); lineTo(20f, 20f); lineTo(14.5f, 20f)
            lineTo(14.5f, 14.5f); lineTo(9.5f, 14.5f); lineTo(9.5f, 20f); lineTo(4f, 20f); close()
        }
    }

    /** A stopwatch: the limits. */
    val Timer by lazy {
        icon("Limits") {
            circle(12f, 13f, 7.5f)
            moveTo(9.5f, 2.5f); lineTo(14.5f, 2.5f)
            moveTo(12f, 13f); lineTo(12f, 8.5f)
        }
    }

    val Globe by lazy {
        icon("Websites") {
            circle(12f, 12f, 8.5f)
            moveTo(3.5f, 12f); lineTo(20.5f, 12f)
            moveTo(12f, 3.5f); curveTo(15.5f, 7f, 15.5f, 17f, 12f, 20.5f)
            moveTo(12f, 3.5f); curveTo(8.5f, 7f, 8.5f, 17f, 12f, 20.5f)
        }
    }

    val Gear by lazy {
        icon("Settings") {
            val teeth = 8
            fun point(radius: Float, degrees: Float, first: Boolean = false) {
                val a = Math.toRadians(degrees.toDouble())
                val x = 12f + radius * cos(a).toFloat()
                val y = 12f + radius * sin(a).toFloat()
                if (first) moveTo(x, y) else lineTo(x, y)
            }
            for (i in 0 until teeth) {
                val a = i * 360f / teeth
                point(6.6f, a - 15f, first = i == 0)
                point(9.4f, a - 9f)
                point(9.4f, a + 9f)
                point(6.6f, a + 15f)
            }
            close()
            circle(12f, 12f, 2.6f)
        }
    }

    val Laptop by lazy {
        icon("Laptop") {
            box(5f, 5f, 19f, 15f)
            moveTo(2.5f, 19f); lineTo(21.5f, 19f)
        }
    }

    val Shield by lazy {
        icon("Protection") {
            moveTo(12f, 3f); lineTo(19f, 6f); lineTo(19f, 11.5f)
            curveTo(19f, 15.6f, 16.2f, 19f, 12f, 21f)
            curveTo(7.8f, 19f, 5f, 15.6f, 5f, 11.5f)
            lineTo(5f, 6f); close()
        }
    }

    val Message by lazy {
        icon("Reminder") {
            moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 16f); lineTo(11f, 16f); lineTo(6.5f, 20f); lineTo(6.5f, 16f); lineTo(4f, 16f); close()
            moveTo(8f, 9f); lineTo(16f, 9f)
            moveTo(8f, 12.2f); lineTo(13f, 12.2f)
        }
    }

    val Widgets by lazy {
        icon("Widgets") {
            box(4f, 4f, 10.5f, 10.5f); box(13.5f, 4f, 20f, 10.5f); box(4f, 13.5f, 10.5f, 20f); box(13.5f, 13.5f, 20f, 20f)
        }
    }

    val Lock by lazy {
        icon("Locked") {
            box(5.5f, 11f, 18.5f, 20f)
            moveTo(8.5f, 11f); lineTo(8.5f, 8f); arcToRelative(3.5f, 3.5f, 0f, false, true, 7f, 0f); lineTo(15.5f, 11f)
        }
    }

    val Info by lazy {
        icon("Info") {
            circle(12f, 12f, 8.5f)
            moveTo(12f, 11.2f); lineTo(12f, 16f)
            moveTo(12f, 7.9f); lineTo(12f, 8f)
        }
    }

    val Palette by lazy {
        icon("Appearance") {
            circle(12f, 12f, 8.5f)
            moveTo(12f, 3.5f); lineTo(12f, 20.5f)
            moveTo(12f, 8f); lineTo(19.5f, 8f)
            moveTo(12f, 12f); lineTo(20.5f, 12f)
            moveTo(12f, 16f); lineTo(19.5f, 16f)
        }
    }
}
