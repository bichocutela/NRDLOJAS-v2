package com.example.data

import org.junit.Assert.*
import org.junit.Test

class NordestaoPortalSessionTest {
    private val first = "nrd_nordestao_11111111-1111-4111-8111-111111111111"
    private val second = "nrd_nordestao_22222222-2222-4222-8222-222222222222"
    @Test fun sameAuthenticatedAccountRetainsOnlyItsProfile() {
        val owner = portalOwnerKey("account-A")
        val binding = PortalProfileBinding(owner, first)
        assertEquals(binding, choosePortalBinding(owner, binding) { second })
        assertNotEquals("account-A", owner)
        assertEquals(64, owner.length)
    }
    @Test fun anotherAccountNeverReusesPreviousProfile() {
        val previous = PortalProfileBinding(portalOwnerKey("account-A"), first)
        assertEquals(PortalProfileBinding(portalOwnerKey("account-B"), second),
            choosePortalBinding(portalOwnerKey("account-B"), previous) { second })
    }
    @Test fun logoutAndMalformedProfileCannotRestoreSession() {
        assertNull(choosePortalBinding(null, PortalProfileBinding("a", first)) { second })
        assertEquals(PortalProfileBinding("a", second), choosePortalBinding("a", PortalProfileBinding("a", "Default")) { second })
        assertFalse(isNordestaoProfile("Default"))
    }
}
