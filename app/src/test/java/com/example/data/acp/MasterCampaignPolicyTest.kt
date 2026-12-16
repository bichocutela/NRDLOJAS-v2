package com.example.data.acp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterCampaignPolicyTest {
    @Test fun activeCampaignMayStillBeUpcoming() {
        assertEquals(
            MasterCampaignPeriod.UPCOMING,
            campaignPeriod("2026-12-18", "2026-12-20", "2026-12-16", active = true)
        )
    }

    @Test fun campaignIncludesLastDayInNatal() {
        assertEquals("2026-12-20", natalCampaignDate(1797821999000L))
        assertEquals("2026-12-21", natalCampaignDate(1797822000000L))
        assertEquals(
            MasterCampaignPeriod.CURRENT,
            campaignPeriod("2026-12-18", "2026-12-20", natalCampaignDate(1797821999000L))
        )
        assertEquals(
            MasterCampaignPeriod.CLOSED,
            campaignPeriod("2026-12-18", "2026-12-20", natalCampaignDate(1797822000000L))
        )
    }

    @Test fun compromisedDatesDoNotBecomeCurrent() {
        assertEquals(MasterCampaignPeriod.REVIEW, campaignPeriod("2026-02-31", "2026-12-20", "2026-12-16"))
        assertEquals(MasterCampaignPeriod.REVIEW, campaignPeriod("2026-12-18", null, "2026-12-16"))
        assertEquals(MasterCampaignPeriod.REVIEW, campaignPeriod("2026-12-20", "2026-12-18", "2026-12-16"))
        assertEquals(MasterCampaignPeriod.REVIEW, campaignPeriod("2026-12-12", "2026-12-18", "2026-12-16", active = false))
        assertNull(verifiedCampaignDate("2026-12-01T00:00:00Z"))
    }

    @Test fun archiveDoesNotBecomeCurrentDuringItsOldDates() {
        assertEquals(
            MasterCampaignPeriod.CLOSED,
            campaignPeriod("2026-12-14", "2026-12-25", "2026-12-16", archived = true)
        )
    }

    @Test fun warningDoesNotMistakeTitleForStructuredDates() {
        assertTrue(campaignTitleDateMismatch("Campanha 23/12 A 24/12", "2026-12-21", "2026-12-22"))
        assertFalse(campaignTitleDateMismatch("Campanha 23/12 A 24/12", "2026-12-23", "2026-12-24"))
        assertFalse(campaignTitleDateMismatch("Campanha Especial", "2026-12-21", "2026-12-22"))
    }

    @Test fun dateOrderIsChronologicalWithUnconfirmedDatesLast() {
        val dates = listOf(null, "2027-01-02", "2026-12-18", "2026-12-31")
        val chronological = listOf("2026-12-18", "2026-12-31", "2027-01-02", null)
        for (order in listOf(MasterCampaignSort.OLD, MasterCampaignSort.FUTURE)) {
            assertEquals(chronological, dates.sortedWith { a,b -> compareCampaignDates(a,b,order) })
        }
        assertEquals(listOf("2027-01-02", "2026-12-31", "2026-12-18", null),
            dates.sortedWith { a,b -> compareCampaignDates(a,b,MasterCampaignSort.RECENT) })
    }

    @Test fun productNamesSortAZInBrazilianPortugueseIncludingAccentsAndMixedCase() {
        val names = listOf("Zimbro", "feijão", "Éclair", "Água de coco", "abacaxi", "açúcar", "Bolo")
        assertEquals(
            listOf("abacaxi", "açúcar", "Água de coco", "Bolo", "Éclair", "feijão", "Zimbro"),
            sortCampaignProductsByName(names) { it }
        )
    }

    @Test fun equivalentNamesKeepTheirSourceOrder() {
        val input = listOf("ÁGUA" to "001", "Bolo" to "002", "agua" to "003")
        assertEquals(listOf("001", "003", "002"), sortCampaignProductsByName(input) { it.first }.map { it.second })
    }

    @Test fun onlyExactMestreCanEnterMasterPanelWrapper() {
        assertEquals("owner", exactMasterCampaignUid(" Mestre@nrdlojas.com ", "owner"))
        assertNull(exactMasterCampaignUid("mestre@usuarios.nrdlojas.com", "owner"))
        assertNull(exactMasterCampaignUid("admin@nrdlojas.com", "owner"))
        assertNull(exactMasterCampaignUid("mestre@nrdlojas.com", ""))
    }
}
