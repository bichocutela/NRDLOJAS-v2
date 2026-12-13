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
    @Test fun previousFormatReopensAndHeaderCanBeEditedWithoutLosingLaunches() {
        val context = RuntimeEnvironment.getApplication()
        val owner = UUID.randomUUID().toString()
        val original = AvariaReport(newAvariaId(), "11/12/2026", "Natal", "Cafeteria",
            listOf(AvariaEntry("257877", "Torta de fabricação própria", "12/12/2026", "kg", 226, false)))
        val session = AvariaStore(context, owner) { true }
        session.save(original)
        val file = context.noBackupFilesDir.resolve("avaria-cft").walkTopDown()
            .single { it.name == "${original.id}.json" }
        val oldJson = org.json.JSONObject(file.readText()).apply {
            remove("revision")
            remove("replacesId")
        }
        file.writeText(oldJson.toString())
        val reopened = AvariaStore(context, owner) { true }
        assertEquals(original, reopened.list().single())
        val correctedHeader = original.copy(day = "12/12/2026", store = "Natal Norte", sector = "Padaria")
        reopened.save(correctedHeader)
        assertEquals(correctedHeader, session.list().single())
    }

    @Test fun correctionIsAnIsolatedDraftAndFinalizedSnapshotsCannotBeOverwritten() {
        val context = RuntimeEnvironment.getApplication()
        val owner = UUID.randomUUID().toString()
        val session = AvariaStore(context, owner) { true }
        val original = AvariaReport(newAvariaId(), "11/12/2026", "Natal", "Cafeteria",
            listOf(AvariaEntry("257877", "Torta", "12/12/2026", "kg", 226, false)))
        session.save(original)
        val finalized = original.copy(finalized = true)
        session.save(finalized)
        assertThrows(IllegalStateException::class.java) { session.save(original) }
        val draft = finalized.correctedDraft(newAvariaId()).copy(day = "12/12/2026")
        session.save(draft)
        assertThrows(IllegalStateException::class.java) { session.save(finalized.correctedDraft(newAvariaId())) }
        val revised = draft.copy(finalized = true)
        session.save(revised)
        val reopened = AvariaStore(context, owner) { true }.list().associateBy { it.id }
        assertEquals(finalized, reopened[finalized.id])
        assertEquals(revised, reopened[revised.id])
        assertEquals(finalized.id, reopened[revised.id]?.replacesId)
        assertEquals(226L, reopened[revised.id]?.lines()?.single()?.total)
    }

}
