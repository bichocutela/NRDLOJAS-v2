package com.example.data

import org.junit.Assert.*
import org.junit.Test

class EncartesSnapshotTest {
    private val first = StoreEncarte(1, "Natal A", "2026-10-21T00:00:00", "2026-10-22T23:59:59", "", "")
    private val second = first.copy(id = 2, name = "Natal B", endDate = "2026-10-23T23:59:59")
    private val lastInstant = first.expiresAt()!!

    @Test fun aFailedRefreshKeepsBothEditionsAndAnOpenReader() {
        val snapshot = EncartesSnapshot().onSuccess(listOf(first, second))
        val selectedId = second.id

        assertFalse(snapshot.isStale)
        assertTrue(snapshot.onFailure().isStale)
        assertEquals(listOf(first, second), snapshot.onFailure().activeAt(lastInstant))
        assertEquals(second, snapshot.onFailure().activeAt(lastInstant).firstOrNull { it.id == selectedId })
    }

    @Test fun aSuccessfulRefreshReplacesDeletedEditionsAndCanClearTheList() {
        val stale = EncartesSnapshot().onSuccess(listOf(first, second)).onFailure()
        val afterDeletion = stale.onSuccess(listOf(second))

        assertFalse(afterDeletion.isStale)
        assertEquals(listOf(second), afterDeletion.activeAt(lastInstant))
        assertTrue(afterDeletion.onSuccess(emptyList()).onFailure().activeAt(lastInstant).isEmpty())
    }

    @Test fun coldOfflineStartsFromCacheButNeverDisplaysExpiredEditions() {
        val cached = EncartesSnapshot().fromCache(listOf(first, second)).onFailure()

        assertTrue(cached.isStale)
        assertEquals(1L, cached.millisUntilNextExpiry(lastInstant))
        assertEquals(listOf(second), cached.activeAt(lastInstant + 1L))
        assertTrue(cached.activeAt(second.expiresAt()!! + 1L).isEmpty())
    }

    @Test fun expirationSupportsRetailerFractionalSecondsWithoutAcceptingTrailingGarbage() {
        val fractional = first.copy(endDate = "2026-10-22T23:59:59.6")
        assertTrue(fractional.isActive(lastInstant + 600))
        assertFalse(fractional.isActive(lastInstant + 601))
        assertFalse(fractional.copy(endDate = "2026-10-22T23:59:59bad").isActive(lastInstant))
    }
}
