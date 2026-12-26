package com.example.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class MestreGroupedSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun organizationCoversEveryExistingOptionExactlyOnce() {
        val grouped = MestreSettingsGroup.entries.flatMap { it.entries }
        assertEquals(MestreSettingsEntry.entries.size, grouped.size)
        assertEquals(MestreSettingsEntry.entries.toSet(), grouped.toSet())
        assertEquals(MestreSettingsEntry.APPEARANCE, grouped.first())
        assertTrue(MestreSettingsEntry.PHOTOS in MestreSettingsGroup.OPERATIONS.entries)
        assertTrue(MestreSettingsEntry.TRAINING in MestreSettingsGroup.OPERATIONS.entries)
    }

    @Test fun groupsExpandAndInvokeOriginalDestinations() {
        val clicked = mutableListOf<MestreSettingsEntry>()
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    MestreGroupedSettingsContent(onOpen = { clicked += it }, photoSettings = { visible ->
                        if (visible) Text("Fotos dos produtos")
                    })
                }
            }
        }
        // Appearance is open first; other settings remain available but collapsed.
        compose.onNodeWithText(MestreSettingsEntry.APPEARANCE.label).assertExists()
        compose.onNodeWithText(MestreSettingsEntry.SCHEDULE.label).assertDoesNotExist()
        MestreSettingsGroup.entries.forEach { group ->
            if (group != MestreSettingsGroup.APPEARANCE) {
                compose.onNodeWithText(group.label).performScrollTo().performClick()
            }
            for (entry in group.entries) {
                if (entry == MestreSettingsEntry.PHOTOS) {
                    compose.onNodeWithText(entry.label).assertExists()
                } else {
                    compose.onNodeWithText(entry.label).performScrollTo().performClick()
                }
            }
        }
        compose.runOnIdle {
            assertEquals(MestreSettingsGroup.entries.flatMap { it.entries }.filterNot { it == MestreSettingsEntry.PHOTOS }, clicked)
        }
        compose.onNodeWithText(MestreSettingsEntry.APPEARANCE.label).assertDoesNotExist()
    }
}
