package com.goalguard.app.ui

import android.os.Build
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalguard.app.ThemeMode

internal val LightColors = lightColorScheme(
    primary = Color(0xFF1F6B59), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB2EEDB), onPrimaryContainer = Color(0xFF002019),
    inversePrimary = Color(0xFF8FD3BF),
    secondary = Color(0xFF4B635B), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCDE8DE), onSecondaryContainer = Color(0xFF07201A),
    tertiary = Color(0xFF3F6375), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC3E8FD), onTertiaryContainer = Color(0xFF001F2A),
    background = Color(0xFFF6FAF7), onBackground = Color(0xFF171D1B),
    surface = Color(0xFFF6FAF7), onSurface = Color(0xFF171D1B),
    surfaceVariant = Color(0xFFDBE5DF), onSurfaceVariant = Color(0xFF3F4945),
    surfaceTint = Color(0xFF1F6B59),
    surfaceBright = Color(0xFFF6FAF7), surfaceDim = Color(0xFFD6DBD8),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF0F5F1),
    surfaceContainer = Color(0xFFEAEFEB), surfaceContainerHigh = Color(0xFFE4E9E6),
    surfaceContainerHighest = Color(0xFFDEE4E0),
    inverseSurface = Color(0xFF2C3230), inverseOnSurface = Color(0xFFEDF2EE),
    outline = Color(0xFF6F7975), outlineVariant = Color(0xFFBFC9C4),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF8FD3BF), onPrimary = Color(0xFF00382C),
    primaryContainer = Color(0xFF1E4F43), onPrimaryContainer = Color(0xFFB2EEDB),
    inversePrimary = Color(0xFF1F6B59),
    secondary = Color(0xFFB3CCC3), onSecondary = Color(0xFF1F352E),
    secondaryContainer = Color(0xFF354B44), onSecondaryContainer = Color(0xFFCFE9DF),
    tertiary = Color(0xFFA7CCE0), onTertiary = Color(0xFF0B3445),
    tertiaryContainer = Color(0xFF264B5C), onTertiaryContainer = Color(0xFFC3E8FD),
    background = Color(0xFF0F1513), onBackground = Color(0xFFDEE4E0),
    surface = Color(0xFF0F1513), onSurface = Color(0xFFDEE4E0),
    surfaceVariant = Color(0xFF3F4945), onSurfaceVariant = Color(0xFFBFC9C4),
    surfaceTint = Color(0xFF8FD3BF),
    surfaceBright = Color(0xFF353B38), surfaceDim = Color(0xFF0F1513),
    surfaceContainerLowest = Color(0xFF0A0F0E), surfaceContainerLow = Color(0xFF171D1B),
    surfaceContainer = Color(0xFF1B211F), surfaceContainerHigh = Color(0xFF262B29),
    surfaceContainerHighest = Color(0xFF303634),
    inverseSurface = Color(0xFFDEE4E0), inverseOnSurface = Color(0xFF2C3230),
    outline = Color(0xFF89938E), outlineVariant = Color(0xFF3F4945),
)

/** Meanings that must stay the same even with wallpaper colours. */
@Immutable
data class StatusColors(val success: Color, val warning: Color, val warningContainer: Color, val onWarningContainer: Color)

internal val LightStatus = StatusColors(Color(0xFF1F6B59), Color(0xFF7C5800), Color(0xFFFFDEA6), Color(0xFF271900))
internal val DarkStatus = StatusColors(Color(0xFF8FD3BF), Color(0xFFF0BF6C), Color(0xFF4A3500), Color(0xFFFFDEA6))

private val LocalStatusColors = staticCompositionLocalOf { LightStatus }
val statusColors: StatusColors @Composable get() = LocalStatusColors.current

private const val TABULAR = "tnum"

private val AppTypography = Typography().run {
    copy(
        displayLarge = TextStyle(fontSize = 96.sp, lineHeight = 100.sp, fontWeight = FontWeight.Light, letterSpacing = (-3).sp, fontFeatureSettings = TABULAR),
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = (-0.5).sp, lineHeight = 40.sp),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = (-0.25).sp),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Medium),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Medium),
        labelMedium = labelMedium.copy(fontFeatureSettings = TABULAR),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
)

object Space {
    val xs = 4.dp
    val s = 8.dp
    val sm = 12.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp
    val xxl = 48.dp
    val touch = 48.dp
    val maxContent = 560.dp
}

/** Compose scales these to zero when Android's "Remove animations" setting is on. */
object Motion {
    fun <T> spatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
    fun <T> effects(): FiniteAnimationSpec<T> = tween(180)
}

@Composable
fun GoalGuardTheme(mode: ThemeMode = ThemeMode.SYSTEM, wallpaperColors: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val colors = when {
        wallpaperColors && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    CompositionLocalProvider(LocalStatusColors provides if (dark) DarkStatus else LightStatus) {
        MaterialTheme(colors, AppShapes, AppTypography, content)
    }
}
