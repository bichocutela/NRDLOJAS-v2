package com.example.data.avaria

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvariaAccessTest {
    @Test fun masterAndAdminGetDirectAccessWithAnAuthenticatedUid() {
        assertEquals("master", avariaOwnerForSession(true, "mestre@nrdlojas.com", "master", null))
        assertNull(avariaOwnerForSession(false, "mestre@nrdlojas.com", "master", null))
        assertEquals("admin", avariaOwnerForSession(true, "admin@nrdlojas.com", "admin", null))
        assertEquals("admin", avariaOwnerForSession(true, "admin@nrdlojas.com", "admin", "other"))
        assertNull(avariaOwnerForSession(false, "admin@nrdlojas.com", "admin", null))
        assertNull(avariaOwnerForSession(true, "admin@nrdlojas.com", " ", null))
        assertNull(avariaOwnerForSession(true, "outsider@example.invalid", "outsider", "outsider"))
        assertNull(avariaOwnerForSession(true, "admin@usuarios.nrdlojas.com", "regular", null))
        assertNull(avariaOwnerForSession(true, null, "guest", "guest"))
        assertNull(avariaOwnerForSession(true, "mestre@nrdlojas.com", null, null))
    }

    @Test fun onlyCurrentRegisteredUidCanOpenAndRevocationFailsClosed() {
        val email = "teste@usuarios.nrdlojas.com"
        assertEquals("registered1", avariaOwnerForSession(true, email, "registered1", "registered1"))
        assertNull(avariaOwnerForSession(true, email, "registered2", "registered1"))
        assertNull(avariaOwnerForSession(true, email, "registered1", null))
        assertNull(avariaOwnerForSession(false, email, "registered1", "registered1"))
    }
}
