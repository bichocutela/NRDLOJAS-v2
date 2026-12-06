package com.example.entrypoints

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class NrdQuickAccessTest {
    @Test
    fun widgetAndTileIntentsTargetMainActivityNotSeasonalAliases() {
        val intents = NrdQuickAction.entries.map { action ->
            action.intent(ApplicationProvider.getApplicationContext()).also { intent ->
                assertEquals(MainActivity::class.java.name, intent.component?.className)
                assertEquals(action, NrdQuickAction.fromIntent(intent))
                assertTrue(intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
                assertTrue(intent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
            }
        }
        assertEquals(3, intents.map { it.action }.toSet().size)
    }

    @Test
    fun pinnedActionsRemainDistinctAndExistingActionsAreIgnored() {
        assertEquals(setOf("nrd_quick_search", "nrd_quick_scan", "nrd_quick_flyers"), NrdQuickAction.entries.map { it.shortcutId }.toSet())
        assertNotEquals(NrdQuickAction.SEARCH.pendingIntent(ApplicationProvider.getApplicationContext()),
            NrdQuickAction.SCAN.pendingIntent(ApplicationProvider.getApplicationContext()))
        assertNull(NrdQuickAction.fromIntent(Intent(Intent.ACTION_SEND)))
        assertNull(NrdQuickAction.fromIntent(Intent(Intent.ACTION_MAIN)))
        assertNull(NrdQuickAction.fromIntent(null))
    }
}
