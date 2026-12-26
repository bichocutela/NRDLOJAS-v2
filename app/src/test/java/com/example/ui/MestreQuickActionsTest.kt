package com.example.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class MestreQuickActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun storedLayoutCannotLoseOrDuplicateShortcuts() {
        val layout = MestreShortcutLayout.fromStored("NOTIFICATIONS,invalid,NOTIFICATIONS,ACCESS", "ACCESS,unknown")
        val order = layout.visibleOrder()
        assertEquals(MestreShortcut.entries.size, order.size)
        assertEquals(MestreShortcut.entries.toSet(), order.toSet())
        assertEquals(MestreShortcut.ACCESS, order.first())
    }

    @Test fun favoritesStayFirstAndCanMoveWithinTheirGroup() {
        val layout = MestreShortcutLayout().togglePin(MestreShortcut.CAMPAIGNS)
            .togglePin(MestreShortcut.CONTENT)
        assertEquals(listOf(MestreShortcut.CAMPAIGNS, MestreShortcut.CONTENT), layout.visibleOrder().take(2))
        assertFalse(layout.canMove(MestreShortcut.CONTENT, 1))
        val changed = layout.move(MestreShortcut.CONTENT, -1)
        assertEquals(listOf(MestreShortcut.CONTENT, MestreShortcut.CAMPAIGNS), changed.visibleOrder().take(2))
        assertTrue(changed.togglePin(MestreShortcut.CAMPAIGNS).visibleOrder().first() == MestreShortcut.CONTENT)
    }

    @Test fun favoritesPersistLocallyAndAreScopedToOwner() {
        val context = RuntimeEnvironment.getApplication()
        val owner = UUID.randomUUID().toString()
        val other = UUID.randomUUID().toString()
        val layout = MestreShortcutLayout().togglePin(MestreShortcut.NOTIFICATIONS)
        MestreShortcutPreferences(context).save(owner, layout)
        val reopened = MestreShortcutPreferences(context)
        assertEquals(MestreShortcut.NOTIFICATIONS, reopened.read(owner).visibleOrder().first())
        assertEquals(MestreShortcut.entries, reopened.read(other).visibleOrder())
        assertEquals(MestreShortcut.entries, reopened.read(null).visibleOrder())
    }

    @Test fun chooserPreservesCampaignActionAndDoesNotEnableDeniedEncartes() {
        var opened = false
        val uid = UUID.randomUUID().toString()
        compose.setContent {
            MaterialTheme {
                MestreQuickActions(
                    ownerUid = uid,
                    destinations = mapOf(
                        MestreShortcut.CAMPAIGNS to listOf(
                            MestreShortcutDestination("Campanhas") { opened = true },
                            MestreShortcutDestination("Consultar encartes", null)
                        )
                    )
                )
            }
        }
        compose.onNodeWithText("Campanhas e encartes").performClick()
        compose.onNodeWithText("Consultar encartes").assertIsNotEnabled()
        compose.onNodeWithText("Campanhas").performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test fun organizeSavesPinnedFavoriteOnlyOnConfirmation() {
        val uid = UUID.randomUUID().toString()
        val context = RuntimeEnvironment.getApplication()
        val prefs = MestreShortcutPreferences(context)
        compose.setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize()) {
                    MestreQuickActions(ownerUid = uid, destinations = emptyMap())
                }
            }
        }
        compose.onNodeWithText("Organizar").performClick()
        compose.onNodeWithText("Organizar acesso rápido").assertExists()
        compose.onNodeWithTag("mestre-pin-NOTIFICATIONS")
            .assertExists().assertContentDescriptionEquals("Fixar Notificações").performScrollTo().performClick()
        compose.onNodeWithTag("mestre-pin-NOTIFICATIONS").assertContentDescriptionEquals("Desafixar Notificações")
        compose.runOnIdle { assertEquals(MestreShortcut.APPEARANCE, prefs.read(uid).visibleOrder().first()) }
        compose.onNodeWithText("Salvar").performClick()
        compose.runOnIdle { assertEquals(MestreShortcut.NOTIFICATIONS, prefs.read(uid).visibleOrder().first()) }
    }
}
