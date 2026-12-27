package com.goalguard.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.goalguard.app.paragraphs

private val Poster = FontFamily(Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Black))

/** What the warning shows: a drawn scene, or one of the owner's own photos. */
sealed interface Shock {
    data class Drawn(val scene: Scene) : Shock
    data class Photo(val image: ImageBitmap) : Shock
}

/** Black, red, one picture and one order. It is meant to hurt a little and end in a second. */
@Composable
fun InterventionScreen(title: String, message: String, action: String, shock: Shock, detail: String? = null, onClose: () -> Unit) {
    // One slam, never a flicker. With animations off in Android it is simply there.
    val slam = remember { Animatable(1.18f) }
    LaunchedEffect(Unit) { slam.animateTo(1f, tween(170, easing = FastOutLinearInEasing)) }
    val line = when (shock) {
        is Shock.Drawn -> shock.scene.line
        is Shock.Photo -> "Look them in the eye."
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink)) {
        val wide = maxWidth > maxHeight
        // A long reminder gets more of the screen, so its last line needs less scrolling. On a short screen or with
        // large text the picture gives way further: the owner's own words are what must be seen without scrolling.
        val tight = maxHeight < 620.dp || LocalDensity.current.fontScale >= 1.3f
        val artHeight = maxHeight * when { tight -> 0.26f; message.length > 220 -> 0.34f; else -> 0.44f }
        val art: @Composable (Modifier) -> Unit = { m ->
            Picture(shock, m.graphicsLayer { scaleX = slam.value; scaleY = slam.value })
        }
        if (wide) Row(Modifier.fillMaxSize()) {
            art(Modifier.weight(0.8f).fillMaxHeight())
            Words(title, detail, line, message, action, onClose, Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing))
        } else Column(Modifier.fillMaxSize()) {
            art(Modifier.fillMaxWidth().height(artHeight))
            Words(title, detail, line, message, action, onClose, Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)))
        }
    }
}

@Composable
private fun Picture(shock: Shock, modifier: Modifier) = when (shock) {
    is Shock.Drawn -> SceneArt(
        shock.scene,
        modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Start))
            .padding(Space.m).semantics { contentDescription = shock.scene.description; role = Role.Image },
    )
    is Shock.Photo -> Box(modifier) {
        Image(shock.image, "Your photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Ink)))
    }
}

@Composable
private fun Words(title: String, detail: String?, line: String, message: String, action: String, onClose: () -> Unit, modifier: Modifier) =
    Column(modifier.padding(horizontal = Space.l).padding(bottom = Space.l)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = Space.m).semantics { liveRegion = LiveRegionMode.Assertive },
            Arrangement.spacedBy(Space.m),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Bone)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = BoneDim)
            }
            // The poster line is already huge, so very large text settings stop growing it at 1.3 times.
            val poster = with(LocalDensity.current) { (46.dp * minOf(fontScale, 1.3f)).toSp() }
            Text(
                line.uppercase(), Modifier.semantics { heading(); contentDescription = line }, color = BloodText,
                style = TextStyle(fontFamily = Poster, fontWeight = FontWeight.Black, fontSize = poster, lineHeight = poster),
            )
            // The owner's own words. A short reminder is set large; in a long one the first line leads.
            val parts = paragraphs(message)
            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                parts.forEachIndexed { i, part ->
                    val large = if (parts.size == 1) message.length <= 120 else i == 0 && part.length <= 90
                    Text(part, style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge, color = Bone)
                }
            }
        }
        Button(
            onClose, Modifier.fillMaxWidth().heightIn(min = 64.dp), shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Blood, contentColor = Color.White),
        ) { Text(action, style = MaterialTheme.typography.titleLarge) }
    }
