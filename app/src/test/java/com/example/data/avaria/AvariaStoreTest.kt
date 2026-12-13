package com.example.data.avaria

import android.app.Application
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AvariaStoreTest {
    @Test fun confirmedEntriesSurviveReopenAndAreIsolatedByMestreUid() {
        val context = RuntimeEnvironment.getApplication()
        val owner = UUID.randomUUID().toString()
        var allowed = true
        val report = AvariaReport(
            "${System.currentTimeMillis()}-${UUID.randomUUID()}", "11/12/2026", "Natal", "Cafeteria",
            listOf(AvariaEntry("257877", "Torta de fabricação própria", null, "kg", 108, false))
        )
        val firstOpen = AvariaStore(context, owner) { allowed }
        firstOpen.save(report)
        val reopen = AvariaStore(context, owner) { allowed }
        assertEquals(listOf(report), reopen.list())
        val final = report.copy(finalized = true)
        reopen.save(final)
        assertEquals(listOf(final), firstOpen.list())
        assertTrue(AvariaStore(context, UUID.randomUUID().toString()) { true }.list().isEmpty())
        allowed = false
        assertThrows(IllegalStateException::class.java) { reopen.list() }
        assertThrows(IllegalStateException::class.java) { reopen.save(report) }
    }
}
