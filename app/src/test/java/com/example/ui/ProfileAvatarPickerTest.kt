package com.example.ui

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class ProfileAvatarPickerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tapCircleOpensPickerAndSaveAppliesChoice() {
        var saved = DEFAULT_AVATAR
        compose.setContent {
            MaterialTheme {
                var visible by remember { mutableStateOf(false) }
                ProfileAvatarCircle(saved, 48.dp, onClick = { visible = true })
                if (visible) ProfileAvatarPicker(
                    currentAvatar = saved, hasOfficialPhoto = false,
                    onViewOfficialPhoto = {}, onDismiss = { visible = false },
                    onSelect = { saved = it; visible = false }
                )
            }
        }
        compose.onNodeWithContentDescription("Escolher avatar").performClick()
        compose.onNodeWithText("Escolher avatar").assertExists()
        compose.onNodeWithText("Avatar 3").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(DEFAULT_AVATAR, saved) }
        compose.onNodeWithText("Salvar").performClick()
        compose.runOnIdle { assertEquals(3, saved) }
        compose.onNodeWithText("Escolher avatar").assertDoesNotExist()
    }

    @Test fun defaultCanBeRestoredAndOfficialPhotoHasSeparateAction() {
        var saved = 7
        var viewedOfficialPhoto = false
        compose.setContent {
            MaterialTheme {
                ProfileAvatarPicker(
                    currentAvatar = 7, hasOfficialPhoto = true,
                    onViewOfficialPhoto = { viewedOfficialPhoto = true },
                    onDismiss = {}, onSelect = { saved = it }
                )
            }
        }
        compose.onNodeWithText("Avatar padrão").performScrollTo().performClick()
        compose.onNodeWithText("Salvar").performClick()
        compose.runOnIdle { assertEquals(DEFAULT_AVATAR, saved) }
        compose.onNodeWithText("Ver foto oficial do perfil").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(viewedOfficialPhoto) }
    }
}
