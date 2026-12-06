package com.example.entrypoints

import com.example.data.StoreEncarte
import org.junit.Assert.*
import org.junit.Test

class NrdLeafletWidgetPolicyTest {
    private val earlier = StoreEncarte(
        10, "Edição A", "2026-12-01T00:00:00", "2026-12-04T23:59:59",
        "", "https://datalakeidever.blob.core.windows.net/leaflets/a.jpg",
    )
    private val latest = earlier.copy(id = 11, startDate = "2026-12-02T00:00:00", endDate = "2026-12-05T23:59:59")
    private val now = earlier.expiresAt()!!

    @Test fun privateUnknownAndOfflinePermissionsNeverRevealAnEdition() {
        assertFalse(NrdLeafletWidgetPolicy.mayShowCover(false, mapOf("publicAccess" to true)))
        assertFalse(NrdLeafletWidgetPolicy.mayShowCover(true, null))
        assertFalse(NrdLeafletWidgetPolicy.mayShowCover(true, emptyMap()))
        assertFalse(NrdLeafletWidgetPolicy.mayShowCover(true, mapOf("flyers" to true, "enabled" to true)))
        assertFalse(NrdLeafletWidgetPolicy.mayShowCover(true, mapOf("tabAudience" to mapOf("flyers" to "vip"))))
    }

    @Test fun onlyExplicitPublicServerPermissionIsEnough() {
        assertTrue(NrdLeafletWidgetPolicy.mayShowCover(true, mapOf("publicAccess" to true)))
        assertTrue(NrdLeafletWidgetPolicy.mayShowCover(true, mapOf("publicAccess" to false, "tabAudience" to mapOf("flyers" to "all"))))
    }

    @Test fun latestActiveEditionAndCountRespectDeletionAndExpiry() {
        val result = NrdLeafletWidgetPolicy.select(listOf(earlier, latest, latest), now)!!
        assertEquals(latest, result.cover)
        assertEquals(1, result.additionalCount)
        assertEquals(0, NrdLeafletWidgetPolicy.select(listOf(latest), now)!!.additionalCount)
        assertEquals(0, NrdLeafletWidgetPolicy.select(listOf(earlier, latest), now + 1)!!.additionalCount)
        assertNull(NrdLeafletWidgetPolicy.select(listOf(earlier, latest), latest.expiresAt()!! + 1))
        assertNull(NrdLeafletWidgetPolicy.select(emptyList(), now))
    }

    @Test fun onlyTrustedHttpsCoverImagesAreFetched() {
        assertNotNull(NrdLeafletWidgetPolicy.coverUrl(latest.image + "?size=small"))
        assertNull(NrdLeafletWidgetPolicy.coverUrl("https://datalakeidever.blob.core.windows.net.example/leaflets/a.jpg"))
        assertNull(NrdLeafletWidgetPolicy.coverUrl("https://me@datalakeidever.blob.core.windows.net/leaflets/a.jpg"))
        assertNull(NrdLeafletWidgetPolicy.coverUrl("https://datalakeidever.blob.core.windows.net/leaflets/a.pdf"))
        assertNull(NrdLeafletWidgetPolicy.coverUrl("http://datalakeidever.blob.core.windows.net/leaflets/a.jpg"))
    }
}
