package com.example

import com.example.data.LauncherIconFit
import com.example.data.LauncherIconFitting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherIconFittingTest {
    @Test fun existingAndUnknownSettingsKeepDefault() {
        assertEquals(emptyMap<String, LauncherIconFit>(), LauncherIconFitting.read(null))
        assertEquals(emptyMap<String, LauncherIconFit>(), LauncherIconFitting.read("plus_10"))
        assertEquals("MainActivityChristmas", LauncherIconFitting.alias("christmas", "MainActivityChristmas", null))
        assertEquals("MainActivityChristmas", LauncherIconFitting.alias("christmas", "MainActivityChristmas", LauncherIconFit.STANDARD))
    }

    @Test fun mapIgnoresUnsupportedThemesAndUnknownZoom() {
        val fits = LauncherIconFitting.read(mapOf(
            "christmas" to "plus_10",
            "multicolor_glass" to "plus_5",
            "easter" to "1.4x",
            "red" to "plus_5",
            "summer" to 10,
            "carnival" to "standard"
        ))
        assertEquals(mapOf("christmas" to LauncherIconFit.PLUS_10, "multicolor_glass" to LauncherIconFit.PLUS_5,
            "carnival" to LauncherIconFit.STANDARD), fits)
        assertEquals("MainActivityChristmasFit10", LauncherIconFitting.alias("christmas", "MainActivityChristmas", fits["christmas"]))
        assertEquals("MainActivityMulticolorGlassFit5", LauncherIconFitting.alias("multicolor_glass", "MainActivityMulticolorGlass", fits["multicolor_glass"]))
        assertEquals("MainActivityRed", LauncherIconFitting.alias("red", "MainActivityRed", LauncherIconFit.PLUS_10))
    }

    @Test fun publishedVariantsRetainRoomAndPreviewTracksTheirScale() {
        assertFalse(LauncherIconFitting.supports("multicolor"))
        assertEquals(9, LauncherIconFitting.themes.size)
        for (theme in LauncherIconFitting.themes) {
            val standard = LauncherIconFitting.previewFraction(theme, 0f)
            assertEquals(standard * 1.05f, LauncherIconFitting.previewFraction(theme, 5f), 0.0001f)
            assertEquals(standard * 1.10f, LauncherIconFitting.previewFraction(theme, 10f), 0.0001f)
            assertTrue(LauncherIconFitting.previewFraction(theme, 10f) < 66f / 72f)
        }
    }
}
