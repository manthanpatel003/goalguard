package com.goalguard.app

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.goalguard.app.ui.*
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {
    private fun ratio(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private fun check(name: String, c: ColorScheme, s: StatusColors) {
        val text = mapOf(
            "onSurface" to (c.onSurface to c.surface), "onSurfaceVariant" to (c.onSurfaceVariant to c.surface),
            "onSurfaceVariant/high" to (c.onSurfaceVariant to c.surfaceContainerHigh),
            "onPrimary" to (c.onPrimary to c.primary), "primary text" to (c.primary to c.surface),
            "onPrimaryContainer" to (c.onPrimaryContainer to c.primaryContainer),
            "onSecondaryContainer" to (c.onSecondaryContainer to c.secondaryContainer),
            "onErrorContainer" to (c.onErrorContainer to c.errorContainer), "error text" to (c.error to c.surface),
            "warning text" to (s.warning to c.surface), "onWarningContainer" to (s.onWarningContainer to s.warningContainer),
            "success text" to (s.success to c.surface), "snackbar" to (c.inverseOnSurface to c.inverseSurface),
        )
        for ((pair, v) in text) assertTrue("$name $pair ${ratio(v.first, v.second)}", ratio(v.first, v.second) >= 4.5f)
        assertTrue("$name filled bar against empty bar", ratio(c.primary, c.surfaceContainerHighest) >= 3f)
        assertTrue("$name outline", ratio(c.outline, c.surface) >= 3f)
    }

    @Test fun `light theme is readable`() = check("light", LightColors, LightStatus)
    @Test fun `dark theme is readable`() = check("dark", DarkColors, DarkStatus)
}
