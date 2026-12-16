package com.example.data.acp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CampaignAlertPolicyTest {
    @Test fun existingCurrentCampaignsSeedSilently() {
        assertEquals(
            CampaignAlertDecision(listOf("already-current"), emptyList()),
            campaignAlertDecision(null, listOf("already-current", "already-current"))
        )
    }

    @Test fun aNewArrivalAlertsOnceAndAlreadySeenIdsStayKnownAfterRemoval() {
        val next = campaignAlertDecision(listOf("prior", "current"), listOf("current", "future-now-current"))!!
        assertEquals(listOf("future-now-current"), next.newlyCurrent)
        assertEquals(emptyList<String>(), campaignAlertDecision(next.seen, listOf("prior", "future-now-current"))?.newlyCurrent)
    }

    @Test fun anAlreadyObservedEmptyListIsNotTheInitialUnobservedBaseline() {
        assertEquals(listOf("first-new"), campaignAlertDecision(emptyList(), listOf("first-new"))?.newlyCurrent)
    }

    @Test fun staleIncompleteOrOlderViewsMayNotOverwriteTheBaseline() {
        val before = "2026-12-17T07:00:02.001Z"
        assertFalse(isCampaignAlertSnapshotUsable("2026-12-17T07:00:02.000Z", false, before))
        assertFalse(isCampaignAlertSnapshotUsable("2026-12-18T07:00:00.000Z", true, before))
        assertFalse(isCampaignAlertSnapshotUsable(null, false, before))
        assertTrue(isCampaignAlertSnapshotUsable(before, false, before)) // Reclassify the same snapshot on a new day.
    }

    @Test fun strictlyBoundsKeysAndAlertPayloadId() {
        assertNull(campaignAlertDecision(emptyList(), (1..2049).map(Int::toString)))
        assertTrue(validCampaignAlertId("a54e8f8f-7156-4f46-ae3a-3925e8472e46"))
        assertFalse(validCampaignAlertId("  "))
        assertFalse(validCampaignAlertId("invalid\nnew"))
        assertFalse(validCampaignAlertId("a".repeat(301)))
    }
}
