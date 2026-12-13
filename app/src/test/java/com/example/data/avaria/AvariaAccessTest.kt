package com.example.data.avaria

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvariaAccessTest {
    @Test fun masterKeepsAccessButAdminAndGuestDoNotInheritIt() {
        assertEquals("master", avariaOwnerForSession(true, "mestre@nrdlojas.com", "master", null))
        assertNull(avariaOwnerForSession(false, "mestre@nrdlojas.com", "master", null))
        assertNull(avariaOwnerForSession(true, "admin@nrdlojas.com", "admin", "admin"))
        assertNull(avariaOwnerForSession(true, "outsider@example.invalid", "outsider", "outsider"))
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
