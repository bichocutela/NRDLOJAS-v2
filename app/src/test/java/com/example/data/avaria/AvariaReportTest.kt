package com.example.data.avaria

import org.junit.Assert.*
import org.junit.Test

class AvariaReportTest {
    @Test fun onlyTheAuthenticatedMestreCanUseThePilot() {
        assertTrue(canUseAvariaCft(true, "mestre", "owner"))
        assertFalse(canUseAvariaCft(true, "admin", "owner"))
        assertFalse(canUseAvariaCft(true, "user", "owner"))
        assertFalse(canUseAvariaCft(false, "mestre", "owner"))
        assertFalse(canUseAvariaCft(true, "mestre", null))
    }

    @Test fun documentedScaleProfileMatchesCafeteriaSamplesWithoutGuessingWeight() {
        assertEquals(AvariaScaleLabel("251054", "11/12/2026"), parseAvariaScaleLabel("22510540042181112260", true))
        assertEquals(AvariaScaleLabel("251053", null), parseAvariaScaleLabel("22510530079370000000", true))
        assertEquals(AvariaScaleLabel("257877", "12/12/2026"), parseAvariaScaleLabel("22578770073991212260", true))
        assertEquals(AvariaScaleLabel("257877", "12/12/2026"), parseAvariaScaleLabel("22578770075281212260", true))
    }

    @Test fun validatesFormatChecksumAndCalendarBeforeSuggesting() {
        assertNull(parseAvariaScaleLabel("22510540042181112260", false))
        assertNull(parseAvariaScaleLabel("2251054004218", true))
        assertNull(parseAvariaScaleLabel("22510540042171112260", true))
        assertNull(parseAvariaScaleLabel("22510540042183102260", true))
        assertNull(parseAvariaScaleLabel("22510540042181112261", true))
        assertFalse(validAvariaDate("29/02/2026"))
        assertTrue(validAvariaDate("29/02/2028"))
    }

    @Test fun decimalCommaAndPointUseExactGramsWithoutRoundingOrCountingPiecesAsWeight() {
        assertEquals(108L, parseAvariaAmount("0,108", "kg"))
        assertEquals(114L, parseAvariaAmount("0.114", "kg"))
        assertEquals(2L, parseAvariaAmount("2", "un"))
        assertNull(parseAvariaAmount("0,0001", "kg"))
        assertNull(parseAvariaAmount("1,5", "un"))
        assertNull(parseAvariaAmount("0", "kg"))
        assertNull(parseAvariaAmount("-1", "un"))
        assertEquals("0,226 kg", formatAvariaAmount(226, "kg"))
    }

    @Test fun sameProductAndValidityGroupButDifferentValiditiesAndUnitsStaySeparate() {
        val a = AvariaEntry("0257877", "Torta", "12/12/2026", "kg", 112, false)
        val report = AvariaReport("id", "11/12/2026", "Natal", "Cafeteria", entries = listOf(
            a, a.copy(amount = 114), a.copy(expiry = "13/12/2026"), a.copy(expiry = null),
            a.copy(unit = "un", amount = 2)
        ))
        assertEquals(listOf(226L, 112L, 112L, 2L), report.lines().map { it.total })
        assertEquals("0257877", report.lines().first().key.code)
        assertEquals(224L, report.copy(entries = listOf(a, a)).lines().single().total)
    }
    @Test fun correctionKeepsOriginalAndIdentifiesWhichControlItReplaces() {
        val original = AvariaReport("original-123456789012", "11/12/2026", "Natal", "Cafeteria",
            listOf(AvariaEntry("257877", "Torta", "12/12/2026", "kg", 226, false)), finalized = true)
        val draft = original.correctedDraft("second")
        assertFalse(draft.finalized)
        assertEquals(2, draft.revision)
        assertEquals(original.id, draft.replacesId)
        assertEquals(original.entries, draft.entries)
        assertEquals("Revisão 2 • Substitui o controle 123456789012", draft.replacementLabel)
        assertNull(original.replacementLabel)
        assertThrows(IllegalArgumentException::class.java) { draft.correctedDraft("third") }
    }

    @Test fun newestFinalizedRevisionWinsWhileTheNextIsOnlyDraft() {
        val original = AvariaReport("one", "11/12/2026", "Natal", "Cafeteria", finalized = true)
        val second = original.correctedDraft("two").copy(finalized = true)
        val third = second.correctedDraft("three").copy(finalized = true)
        val fourth = third.correctedDraft("four")
        val links = listOf(second, third, fourth).associateBy { requireNotNull(it.replacesId) }
        assertEquals(third, latestFinalizedAvariaCorrection(original.id, links))
        assertNull(latestFinalizedAvariaCorrection(third.id, links))
    }

}
