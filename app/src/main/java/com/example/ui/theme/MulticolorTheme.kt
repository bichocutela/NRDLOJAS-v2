package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** The same five brand hues, with separate colors for text, fills and tonal containers. */
internal data class MulticolorHue(
    val fill: Color,
    val lightAccent: Color,
    val lightContainer: Color,
    val darkAccent: Color,
    val darkContainer: Color
)

internal val MulticolorHues = listOf(
    MulticolorHue(Color(0xFFE62325), Color(0xFFB91C20), Color(0xFFFFDFDF), Color(0xFFFF7078), Color(0xFF431B23)),
    MulticolorHue(Color(0xFF388E3C), Color(0xFF246B2B), Color(0xFFDFF3E0), Color(0xFF63CF80), Color(0xFF173B23)),
    MulticolorHue(Color(0xFF1976D2), Color(0xFF125DB3), Color(0xFFDDEBFF), Color(0xFF6DB6FF), Color(0xFF173451)),
    MulticolorHue(Color(0xFFF57C00), Color(0xFFA84400), Color(0xFFFFE5D2), Color(0xFFFF9854), Color(0xFF472719)),
    MulticolorHue(Color(0xFFB8860B), Color(0xFF805B00), Color(0xFFFFEBC5), Color(0xFFFFCD59), Color(0xFF403416))
)

internal data class MulticolorTone(
    val accent: Color,
    val onAccent: Color,
    val fill: Color,
    val onFill: Color,
    val container: Color,
    val onContainer: Color
)

internal fun multicolorTone(index: Int, dark: Boolean): MulticolorTone {
    val hue = MulticolorHues[index]
    val accent = if (dark) hue.darkAccent else hue.lightAccent
    val fill = if (dark) hue.darkAccent else hue.fill
    val container = if (dark) hue.darkContainer else hue.lightContainer
    return MulticolorTone(
        accent = accent,
        onAccent = if (dark) Color(0xFF101010) else Color.White,
        fill = fill,
        onFill = readableMulticolorFillText(fill),
        container = container,
        onContainer = if (dark) Color(0xFFF5F7FA) else Color(0xFF212121)
    )
}

private fun readableMulticolorFillText(fill: Color): Color {
    val luminance = fill.luminance()
    val dark = Color(0xFF101010)
    val whiteContrast = 1.05f / (luminance + .05f)
    val darkContrast = (luminance + .05f) / (dark.luminance() + .05f)
    return if (whiteContrast >= 4.5f && whiteContrast >= darkContrast) Color.White else dark
}
