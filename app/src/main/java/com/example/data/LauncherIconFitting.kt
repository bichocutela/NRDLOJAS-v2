package com.example.data

enum class LauncherIconFit(val wire: String, val zoomPercent: Int) {
    STANDARD("standard", 0),
    PLUS_5("plus_5", 5),
    PLUS_10("plus_10", 10)
}

object LauncherIconFitting {
    val themes: Set<String> = setOf(
        "multicolor_glass", "christmas", "new_year", "summer", "carnival",
        "fathers_day", "mothers_day", "easter", "sao_joao"
    )

    fun supports(theme: String): Boolean = theme in themes

    fun alias(theme: String, baseAlias: String, fit: LauncherIconFit?): String =
        if (supports(theme) && fit != null && fit != LauncherIconFit.STANDARD)
            "${baseAlias}Fit${fit.zoomPercent}" else baseAlias

    /** Unknown values never affect launcher selection or other published themes. */
    fun read(raw: Any?): Map<String, LauncherIconFit> {
        val entries = raw as? Map<*, *> ?: return emptyMap()
        return themes.mapNotNull { theme ->
            LauncherIconFit.entries.firstOrNull { it.wire == entries[theme] }?.let { theme to it }
        }.toMap()
    }

    /** Relative size of the bitmap in the 72dp viewport of the 108dp layers. */
    fun previewFraction(theme: String, zoomPercent: Float): Float {
        val layerFraction = if (theme == "christmas") 0.49f else 0.47f
        return (108f / 72f) * layerFraction * (1f + zoomPercent.coerceIn(0f, 22f) / 100f)
    }
}
