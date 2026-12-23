package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MulticolorThemeTest {
    @Test
    fun `all five saturated category and avatar fills have readable text in both modes`() {
        assertEquals(5, MulticolorHues.size)
        for (dark in listOf(false, true)) {
            for (index in MulticolorHues.indices) {
                val tone = multicolorTone(index, dark)
                assertContrast(tone.fill, tone.onFill)
                assertContrast(tone.accent, tone.onAccent)
                assertContrast(tone.container, tone.onContainer)
                assertContrast(tone.container, tone.accent)
                if (!dark) assertEquals(MulticolorHues[index].fill, tone.fill)
            }
        }
    }

    @Test
    fun `every session hue assignment meets text and functional icon contrast`() {
        for (dark in listOf(false, true)) {
            for (primary in MulticolorHues.indices) {
                for (secondary in MulticolorHues.indices.filter { it != primary }) {
                    for (tertiary in MulticolorHues.indices.filter { it != primary && it != secondary }) {
                        val scheme = multicolorColorScheme(dark, listOf(primary, secondary, tertiary))
                        val surfaces = listOf(
                            scheme.background, scheme.surface, scheme.surfaceVariant, scheme.surfaceDim, scheme.surfaceBright,
                            scheme.surfaceContainerLowest, scheme.surfaceContainerLow, scheme.surfaceContainer,
                            scheme.surfaceContainerHigh, scheme.surfaceContainerHighest
                        )
                        for (surface in surfaces) {
                            assertContrast(surface, scheme.onSurface)
                            assertContrast(surface, scheme.onSurfaceVariant)
                            assertContrast(surface, scheme.primary)
                            assertContrast(surface, scheme.secondary)
                            assertContrast(surface, scheme.tertiary)
                            assertContrast(surface, scheme.outline, 3f)
                        }
                        for ((bg, text, accent) in listOf(
                            Triple(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary),
                            Triple(scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.secondary),
                            Triple(scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.tertiary)
                        )) {
                            assertContrast(bg, text)
                            assertContrast(bg, accent)
                        }
                        assertContrast(scheme.primary, scheme.onPrimary)
                        assertContrast(scheme.secondary, scheme.onSecondary)
                        assertContrast(scheme.tertiary, scheme.onTertiary)
                        assertContrast(scheme.inverseSurface, scheme.inverseOnSurface)
                        assertContrast(scheme.inverseSurface, scheme.inversePrimary)
                        assertContrast(scheme.error, scheme.onError)
                        assertContrast(scheme.errorContainer, scheme.onErrorContainer)
                    }
                }
            }
        }
    }

    private fun assertContrast(background: Color, foreground: Color, minimum: Float = 4.5f) {
        val a = background.luminance()
        val b = foreground.luminance()
        val ratio = (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
        assertTrue("Contrast $ratio < $minimum for $foreground on $background", ratio >= minimum)
    }
}
