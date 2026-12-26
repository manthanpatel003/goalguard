package com.goalguard.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate

internal val Ink = Color(0xFF050505)
internal val Blood = Color(0xFFC4121A)
internal val BloodDark = Color(0xFF5E060B)
internal val BloodText = Color(0xFFFF3B3B)
internal val Bone = Color(0xFFF3EADB)
internal val BoneDim = Color(0xFFB9B0A3)

/** Poster scenes in three flat colours. Each has one line that hits, drawn on a 100 x 100 board. */
enum class Scene(val line: String, val description: String) {
    SKULL("This is eating you alive.", "A skull staring out of a cracked phone"),
    GRAVE("You're burying your future.", "A gravestone for your future, with a phone lying in front of it"),
    TIME("You never get this back.", "An hourglass filling up with skulls"),
    MONEY("Nobody pays you to scroll.", "A banknote burning up"),
    MOTHER("She is still waiting.", "A mother alone at a table under one lamp"),
}

@Composable
fun SceneArt(scene: Scene, modifier: Modifier = Modifier) = Canvas(modifier) {
    val unit = size.minDimension / 100f
    translate((size.width - 100 * unit) / 2, (size.height - 100 * unit) / 2) {
        scale(unit, unit, Offset.Zero) {
            when (scene) {
                Scene.SKULL -> skullPhone()
                Scene.GRAVE -> grave()
                Scene.TIME -> hourglass()
                Scene.MONEY -> burningMoney()
                Scene.MOTHER -> mother()
            }
        }
    }
}

private fun path(vararg p: Float, close: Boolean = true) = Path().apply {
    moveTo(p[0], p[1])
    for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
    if (close) close()
}

/** [r] is half the skull's width. */
private fun DrawScope.skull(cx: Float, cy: Float, r: Float, bone: Color, hole: Color) {
    drawOval(bone, Offset(cx - r, cy - r * 1.15f), Size(r * 2, r * 1.9f))
    drawPath(path(cx - r * .82f, cy + r * .2f, cx + r * .82f, cy + r * .2f, cx + r * .56f, cy + r * .86f, cx - r * .56f, cy + r * .86f), bone)
    drawRoundRect(bone, Offset(cx - r * .54f, cy + r * .6f), Size(r * 1.08f, r * .72f), CornerRadius(r * .14f))
    // Slanted sockets make it glare.
    drawPath(path(cx - r * .74f, cy - r * .2f, cx - r * .16f, cy + r * .1f, cx - r * .26f, cy + r * .42f, cx - r * .62f, cy + r * .4f), hole)
    drawPath(path(cx + r * .74f, cy - r * .2f, cx + r * .16f, cy + r * .1f, cx + r * .26f, cy + r * .42f, cx + r * .62f, cy + r * .4f), hole)
    drawPath(path(cx, cy + r * .38f, cx + r * .14f, cy + r * .66f, cx - r * .14f, cy + r * .66f), hole)
    drawLine(hole, Offset(cx - r * .5f, cy + r * .98f), Offset(cx + r * .5f, cy + r * .98f), r * .06f)
    for (i in -2..2) drawLine(hole, Offset(cx + i * r * .19f, cy + r * .8f), Offset(cx + i * r * .19f, cy + r * 1.2f), r * .06f)
}

private fun DrawScope.skullPhone() {
    drawCircle(Blood, 47f, Offset(50f, 50f))
    rotate(-7f, Offset(50f, 50f)) {
        drawRoundRect(Ink, Offset(23f, 3f), Size(54f, 94f), CornerRadius(8f))
        drawRoundRect(Bone, Offset(23f, 3f), Size(54f, 94f), CornerRadius(8f), style = Stroke(2.2f))
        drawRoundRect(Bone, Offset(43f, 7f), Size(14f, 1.8f), CornerRadius(1f))
        skull(50f, 47f, 21f, Bone, Ink)
        drawCircle(BloodText, 1.9f, Offset(41.5f, 50.5f))
        drawCircle(BloodText, 1.9f, Offset(58.5f, 50.5f))
        // One blow to the glass.
        val hit = Offset(65f, 25f)
        for (end in listOf(76f to 12f, 77f to 38f, 60f to 5f, 25f to 16f, 34f to 40f, 58f to 60f, 75f to 66f)) {
            val mid = Offset((hit.x + end.first) / 2 + 2.5f, (hit.y + end.second) / 2 - 1.5f)
            drawLine(Blood, hit, mid, 1.3f)
            drawLine(Blood, mid, Offset(end.first, end.second), .8f)
        }
        drawPath(path(62f, 22f, 67f, 21f, 69f, 26f, 65f, 29f, 61f, 27f), Blood)
    }
}

private fun DrawScope.grave() {
    drawCircle(Blood, 30f, Offset(50f, 36f))
    drawPath(Path().apply { moveTo(24f, 84f); lineTo(24f, 38f); cubicTo(24f, 3f, 76f, 3f, 76f, 38f); lineTo(76f, 84f); close() }, Bone)
    drawPath(Path().apply { moveTo(68f, 84f); lineTo(68f, 38f); cubicTo(68f, 22f, 60f, 13f, 50f, 12f); cubicTo(66f, 11f, 76f, 20f, 76f, 38f); lineTo(76f, 84f); close() }, Color(0xFFB4A998))
    // Carved lettering, so the stone reads without any font.
    val native = drawContext.canvas.nativeCanvas
    val carve = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = Ink.toArgb(); textAlign = android.graphics.Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
    }
    carve.textSize = 8f; native.drawText("HERE LIES", 47f, 36f, carve)
    carve.textSize = 11.5f; native.drawText("YOUR", 47f, 49f, carve); native.drawText("FUTURE", 47f, 60.5f, carve)
    drawPath(path(40f, 13.5f, 45f, 19f, 41f, 23f, 47f, 28f, close = false), Ink, style = Stroke(1f))
    drawPath(path(2f, 97f, 12f, 85f, 30f, 80f, 52f, 83f, 74f, 79f, 90f, 86f, 98f, 97f), BloodDark)
    rotate(-16f, Offset(50f, 88f)) {
        drawRoundRect(Ink, Offset(37f, 82f), Size(26f, 12f), CornerRadius(2.4f))
        drawRoundRect(BloodText, Offset(37f, 82f), Size(26f, 12f), CornerRadius(2.4f), style = Stroke(1.2f))
    }
}

private fun DrawScope.hourglass() {
    drawRect(Blood, Offset(20f, 4f), Size(60f, 6f))
    drawRect(Blood, Offset(20f, 90f), Size(60f, 6f))
    val glass = Path().apply {
        moveTo(26f, 10f); cubicTo(26f, 36f, 47f, 42f, 47f, 50f); cubicTo(47f, 58f, 26f, 64f, 26f, 90f)
        lineTo(74f, 90f); cubicTo(74f, 64f, 53f, 58f, 53f, 50f); cubicTo(53f, 42f, 74f, 36f, 74f, 10f); close()
    }
    drawPath(glass, Color(0xFF1A1212))
    drawPath(Path().apply { moveTo(41f, 38f); lineTo(59f, 38f); lineTo(51f, 49f); lineTo(49f, 49f); close() }, BloodText)
    drawLine(BloodText, Offset(50f, 48f), Offset(50f, 70f), 1.4f)
    drawPath(Path().apply { moveTo(27f, 90f); cubicTo(30f, 78f, 44f, 70f, 50f, 67f); cubicTo(56f, 70f, 70f, 78f, 73f, 90f); close() }, Blood)
    skull(50f, 77f, 7.5f, Bone, Ink)
    skull(37.5f, 83f, 5f, Bone, Ink)
    skull(62.5f, 83f, 5f, Bone, Ink)
    drawPath(glass, Bone, style = Stroke(1.8f))
}

private fun flame(cx: Float, base: Float, w: Float, h: Float) = Path().apply {
    moveTo(cx - w / 2, base)
    cubicTo(cx - w * .72f, base - h * .42f, cx - w * .1f, base - h * .5f, cx - w * .12f, base - h)
    cubicTo(cx + w * .2f, base - h * .74f, cx + w * .22f, base - h * .6f, cx + w * .26f, base - h * .5f)
    cubicTo(cx + w * .36f, base - h * .58f, cx + w * .38f, base - h * .66f, cx + w * .36f, base - h * .74f)
    cubicTo(cx + w * .7f, base - h * .44f, cx + w * .66f, base - h * .2f, cx + w / 2, base)
    close()
}

private fun DrawScope.burningMoney() {
    rotate(-9f, Offset(50f, 66f)) {
        for ((x, w, h) in listOf(Triple(30f, 34f, 42f), Triple(56f, 40f, 52f), Triple(78f, 28f, 37f))) drawPath(flame(x, 58f, w, h), Blood)
        for ((x, w, h) in listOf(Triple(33f, 18f, 24f), Triple(57f, 23f, 33f), Triple(77f, 14f, 20f))) drawPath(flame(x, 58f, w, h), BloodText)
        // The top edge is already eaten away.
        val note = path(6f, 60f, 14f, 55f, 20f, 60f, 28f, 53f, 35f, 59f, 44f, 54f, 52f, 61f, 61f, 53f, 69f, 60f, 78f, 55f, 86f, 60f, 94f, 57f, 94f, 92f, 6f, 92f)
        drawPath(note, Bone)
        drawPath(note, Ink, style = Stroke(2.4f))
        drawRect(Ink, Offset(11f, 66f), Size(78f, 21f), style = Stroke(1.1f))
        drawCircle(Ink, 9f, Offset(50f, 76.5f))
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Bone.toArgb(); textAlign = android.graphics.Paint.Align.CENTER; textSize = 13f; typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        drawContext.canvas.nativeCanvas.drawText("₹", 50f, 81.2f, paint)
        for (x in listOf(22f, 78f)) drawRect(Ink, Offset(x - 5f, 75f), Size(10f, 3f))
    }
}

private fun DrawScope.mother() {
    drawLine(Bone, Offset(50f, 0f), Offset(50f, 13f), 1f)
    drawPath(path(40f, 21f, 60f, 21f, 54f, 12f, 46f, 12f), Bone)
    drawPath(path(40f, 21f, 60f, 21f, 95f, 94f, 5f, 94f), Blood)
    // She sits bowed, with her hands on the table beside an untouched plate.
    translate(9f, 0f) {
        drawCircle(Ink, 4.4f, Offset(29f, 42f))
        rotate(18f, Offset(37f, 46f)) { drawOval(Ink, Offset(30f, 38f), Size(13f, 16f)) }
        drawPath(Path().apply {
            moveTo(30f, 49f); cubicTo(20f, 55f, 18f, 70f, 18f, 94f); lineTo(44f, 94f); lineTo(43f, 71f)
            lineTo(58f, 71f); lineTo(58f, 66.5f); lineTo(46f, 65f); cubicTo(45f, 57f, 42f, 53f, 38f, 50f); close()
        }, Ink)
    }
    drawRect(Ink, Offset(40f, 71f), Size(50f, 3.4f))
    drawRect(Ink, Offset(84f, 71f), Size(3.4f, 23f))
    drawOval(Bone, Offset(69f, 67.6f), Size(12f, 3.4f))
    // The empty chair opposite her.
    drawRect(Bone, Offset(92f, 52f), Size(2.4f, 42f))
    drawRect(Bone, Offset(80f, 78f), Size(14f, 2.4f))
    drawRect(Bone, Offset(80f, 78f), Size(2.4f, 16f))
    drawRect(Bone, Offset(5f, 94f), Size(90f, 1.4f))
}
