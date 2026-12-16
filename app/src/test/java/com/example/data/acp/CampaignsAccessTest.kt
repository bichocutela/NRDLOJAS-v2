package com.example.data.acp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CampaignsAccessTest {
    @Test fun mestreIsDirectButAdminHasASeparateGrant() {
        assertEquals("master", campaignsOwnerForSession(true, "mestre@nrdlojas.com", "master", null))
        assertNull(campaignsOwnerForSession(true, "admin@nrdlojas.com", "admin", null))
        assertEquals("admin", campaignsOwnerForSession(true, "admin@nrdlojas.com", "admin", "admin"))
        assertNull(campaignsOwnerForSession(false, "mestre@nrdlojas.com", "master", "master"))
    }

    @Test fun registeredGrantIsBoundToCurrentUserAndFailsClosed() {
        val staff = "test@usuarios.nrdlojas.com"
        assertEquals("first", campaignsOwnerForSession(true, staff, "first", "first"))
        assertNull(campaignsOwnerForSession(true, staff, "second", "first"))
        assertNull(campaignsOwnerForSession(true, staff, "first", null))
        assertNull(campaignsOwnerForSession(true, "test@example.com", "first", "first"))
    }
}
