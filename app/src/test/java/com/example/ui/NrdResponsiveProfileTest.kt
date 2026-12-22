package com.example.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NrdResponsiveProfileTest {
    @Test fun compactWindowsKeepPhoneLayout() {
        for (width in listOf(280, 320, 359, 360, 393, 411, 419)) {
            val profile = nrdScreenProfile(width)
            assertTrue(profile.compact)
            assertFalse(profile.tablet)
            assertEquals(Dp.Unspecified, profile.contentMaxWidth)
            assertEquals(width < 360, profile.veryCompact)
        }
    }

    @Test fun resizingAcrossWindowBreakpointsChangesLayoutWithoutBrandRules() {
        val widths = listOf(420, 599, 600, 839, 840, 1280, 600, 411)
        val profiles = widths.map(::nrdScreenProfile)
        assertEquals(listOf(false, false, true, true, true, true, true, false), profiles.map { it.tablet })
        assertEquals(listOf(false, false, false, false, true, true, false, false), profiles.map { it.expanded })
        assertEquals(listOf(Dp.Unspecified, Dp.Unspecified, 720.dp, 720.dp, 960.dp, 960.dp, 720.dp, Dp.Unspecified), profiles.map { it.contentMaxWidth })
        assertEquals(listOf(16.dp, 16.dp, 24.dp, 24.dp, 32.dp, 32.dp, 24.dp, 16.dp), profiles.map { it.horizontalPadding })
    }
}
