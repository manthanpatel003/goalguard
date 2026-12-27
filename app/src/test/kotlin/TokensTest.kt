package com.goalguard.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.goalguard.app.ui.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The laptop page and the project page must use the phone app's colours, not lookalikes. */
class TokensTest {
    private val web = File("../laptop/control/web/tokens.css")

    private fun hex(color: Color) = "#%06X".format(color.toArgb() and 0xFFFFFF)

    @Test fun `web colours are the app's colours`() {
        val css = web.readText().substringBefore("@supports")
        val pairs = Regex("""--([a-z-]+): light-dark\((#[0-9A-F]{6}), (#[0-9A-F]{6})\);""").findAll(css)
            .associate { it.groupValues[1] to (it.groupValues[2] to it.groupValues[3]) }
        val fixed = Regex("""--([a-z-]+): (#[0-9A-F]{6});""").findAll(css).associate { it.groupValues[1] to it.groupValues[2] }
        val l = LightColors
        val d = DarkColors
        val expected = mapOf(
            "primary" to (l.primary to d.primary), "on-primary" to (l.onPrimary to d.onPrimary),
            "primary-container" to (l.primaryContainer to d.primaryContainer),
            "on-primary-container" to (l.onPrimaryContainer to d.onPrimaryContainer),
            "secondary-container" to (l.secondaryContainer to d.secondaryContainer),
            "on-secondary-container" to (l.onSecondaryContainer to d.onSecondaryContainer),
            "surface" to (l.surface to d.surface), "on-surface" to (l.onSurface to d.onSurface),
            "on-surface-variant" to (l.onSurfaceVariant to d.onSurfaceVariant),
            "surface-container-low" to (l.surfaceContainerLow to d.surfaceContainerLow),
            "surface-container" to (l.surfaceContainer to d.surfaceContainer),
            "surface-container-highest" to (l.surfaceContainerHighest to d.surfaceContainerHighest),
            "inverse-surface" to (l.inverseSurface to d.inverseSurface), "inverse-on-surface" to (l.inverseOnSurface to d.inverseOnSurface),
            "outline" to (l.outline to d.outline), "outline-variant" to (l.outlineVariant to d.outlineVariant),
            "error" to (l.error to d.error), "error-container" to (l.errorContainer to d.errorContainer),
            "on-error-container" to (l.onErrorContainer to d.onErrorContainer),
            "success" to (LightStatus.success to DarkStatus.success), "warning" to (LightStatus.warning to DarkStatus.warning),
            "warning-container" to (LightStatus.warningContainer to DarkStatus.warningContainer),
            "on-warning-container" to (LightStatus.onWarningContainer to DarkStatus.onWarningContainer),
        )
        assertEquals("every themed colour in the file is checked", expected.keys, pairs.keys)
        for ((name, colors) in expected) assertEquals(name, hex(colors.first) to hex(colors.second), pairs[name])
        val warning = mapOf("ink" to Ink, "blood" to Blood, "blood-text" to BloodText, "bone" to Bone, "bone-dim" to BoneDim)
        assertEquals(warning.mapValues { hex(it.value) }, fixed)
    }

    /** Browsers without light-dark() read a second copy of the colours at the end of the file. */
    @Test fun `older browsers get the same colours`() {
        val css = web.readText().replace("\r\n", "\n")
        val pairs = Regex("""--([a-z-]+): light-dark\((#[0-9A-F]{6}), (#[0-9A-F]{6})\);""").findAll(css)
            .associate { it.groupValues[1] to (it.groupValues[2] to it.groupValues[3]) }
        val blocks = Regex("""\{\n((?: +--[a-z-]+: #[0-9A-F]{6};\n)+)""").findAll(css.substringAfter("@supports")).map { block ->
            Regex("""--([a-z-]+): (#[0-9A-F]{6});""").findAll(block.value).associate { it.groupValues[1] to it.groupValues[2] }
        }.toList()
        assertEquals("light, dark by the computer's setting, dark by request", 3, blocks.size)
        assertEquals(pairs.mapValues { it.value.first }, blocks[0])
        assertEquals(pairs.mapValues { it.value.second }, blocks[1])
        assertEquals(pairs.mapValues { it.value.second }, blocks[2])
    }

    @Test fun `the project page uses the same file`() {
        val site = File("../docs/assets/tokens.css")
        assertTrue("docs/assets/tokens.css is missing", site.isFile)
        assertEquals(web.readText(), site.readText())
    }
}
