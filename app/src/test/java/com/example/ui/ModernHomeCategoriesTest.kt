package com.example.ui

import android.app.Application
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.data.ProductStandards
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w393dp-h900dp")
class ModernHomeCategoriesTest {
    @get:Rule val compose = createComposeRule()

    @Test fun matteShowsSixCategoriesAndPreservesSelection() {
        val selected = mutableListOf<String>()
        val categories = ProductStandards.officialCategories
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(393.dp)) {
                    ModernHomeCategories(categories, true, HomeTextPreferences()) { selected.add(it) }
                }
            }
        }
        categories.forEach { compose.onNodeWithText(it.uppercase()).assertIsDisplayed() }
        val bakery = categories.first { ProductStandards.categoryId(it) == "padaria" }
        compose.onNodeWithText(bakery.uppercase()).performClick()
        assertEquals(listOf(bakery), selected)
    }

    @Test fun expressiveKeepsCustomCategoriesAndClickCallback() {
        val selected = mutableListOf<String>()
        val categories = ProductStandards.officialCategories + "Higiene Especial"
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(393.dp)) {
                    ModernHomeCategories(categories, false, HomeTextPreferences()) { selected.add(it) }
                }
            }
        }
        compose.onNodeWithText("HIGIENE ESPECIAL").assertIsDisplayed().performClick()
        assertEquals(listOf("Higiene Especial"), selected)
    }
}
