package com.example.ui

import org.junit.Assert.*
import org.junit.Test

class ModernHomeLayoutTest {
    @Test fun categoriesFitPhonesAndLargeFonts() {
        assertEquals(3, modernHomeCategoryColumns(361, 1f))
        assertEquals(2, modernHomeCategoryColumns(288, 1f))
        assertEquals(2, modernHomeCategoryColumns(361, 1.4f))
        assertEquals(1, modernHomeCategoryColumns(288, 2f))
        assertEquals(6, modernHomeCategoryColumns(900, 1f))
    }

    @Test fun cardWidthsAllowThreeWithoutClippingAndTwoWhenTextIsLarge() {
        val normal = modernHomeCardWidth(393, 1f, false)
        assertTrue(3 * normal + 16 <= 393 - 32)
        assertTrue(modernHomeCardWidth(393, 1.4f, false) > normal)
        assertTrue(modernHomeCardWidth(393, 1f, true) > normal)
        assertTrue(modernHomeCardWidth(320, 1f, false) >= 144)
        assertTrue(modernHomeCardWidth(100, 2f, true) <= 68)
    }

    @Test fun splitPaneRequiresBothWidthAndHeight() {
        assertTrue(useAdaptiveCatalogPanes(840, 240))
        assertTrue(useAdaptiveCatalogPanes(960, 470))
        assertFalse(useAdaptiveCatalogPanes(839, 470))
        assertFalse(useAdaptiveCatalogPanes(960, 239))
        assertFalse(useAdaptiveCatalogPanes(393, 800))
    }
}
