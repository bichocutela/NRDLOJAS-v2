package com.example.data

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class PersonalProfileSyncTest {
    @Test fun mergesDifferentDaysAndHonorsExplicitDeletion() {
        val a = mapOf("day_2026-12-01" to PersonalProfileField("4", 10, "a"),
            "day_2026-12-02" to PersonalProfileField("6", 10, "a"))
        val b = mapOf("day_2026-12-01" to PersonalProfileField("0", 20, "b"),
            "goal" to PersonalProfileField("100", 5, "b"))
        val merged = mergePersonalProfileFields(a, b)
        assertEquals("0", merged["day_2026-12-01"]?.value)
        assertEquals("6", merged["day_2026-12-02"]?.value)
        assertEquals("100", merged["goal"]?.value)
        assertEquals(merged, mergePersonalProfileFields(b, a))
    }
    @Test fun accountResearchDoesNotReadOrOverwriteOtherAccountsOrVisitor() {
        val context = RuntimeEnvironment.getApplication()
        val a = ResearchRepository(context, UUID.randomUUID().toString())
        val b = ResearchRepository(context, UUID.randomUUID().toString())
        val guest = ResearchRepository(context)
        guest.save(2026, 12, 3, 9)
        a.save(2026, 12, 3, 7); b.save(2026, 12, 3, 8)
        a.setGoal(100); b.setGoal(200)
        assertEquals(7, a.values(2026, 12)[3]); assertEquals(8, b.values(2026, 12)[3])
        assertEquals(9, guest.values(2026, 12)[3])
        assertEquals(100, a.goal()); assertEquals(200, b.goal())
        a.save(2026, 12, 3, 0)
        assertFalse(a.values(2026, 12).containsKey(3))
        assertEquals(8, b.values(2026, 12)[3])
    }
    @Test fun ownerTaggedLegacySeedCannotOverrideNewerAccountField() {
        val context = RuntimeEnvironment.getApplication()
        val storage = PersonalProfileSync(context, UUID.randomUUID().toString(), "avatar") { _, _ -> true }
        storage.seed("avatar", "4")
        storage.write("avatar", "0")
        storage.seed("avatar", "9")
        assertEquals("0", storage.value("avatar"))
    }
}
