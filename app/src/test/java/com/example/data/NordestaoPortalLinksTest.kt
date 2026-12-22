package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NordestaoPortalLinksTest {
    @Test fun loginOpensOfficialProtectedShowcase() {
        assertEquals("https://pravoce.nordestao.com.br/showcase", NordestaoPortalLinks.showcase)
    }

    @Test fun offerIdsMapOnlyToOfficialDetail() {
        assertEquals("https://pravoce.nordestao.com.br/promotion/detail/123/456", NordestaoPortalLinks.offer("123:456"))
        assertEquals("https://pravoce.nordestao.com.br/promotion/detail/9007199254740991/1", NordestaoPortalLinks.offer("9007199254740991:1"))
    }

    @Test fun untrustedOrMalformedIdsCannotChangeUrlOrAddParameters() {
        for (id in listOf("", "0:3", "1:0", "-1:2", "1:2/../../login", "1:2?token=bad", "1:2#fragment",
            "https://example.com", "1:2:3", "9007199254740992:1", "1:2\n", " 1:2", "1:2 ")) {
            assertNull(id, NordestaoPortalLinks.offer(id))
        }
    }
    @Test fun onlyExactOfficialHttpsHostIsAllowedForNavigation() {
        for (url in listOf(NordestaoPortalLinks.showcase, "https://pravoce.nordestao.com.br/login/customer", "https://pravoce.nordestao.com.br:443/home")) {
            org.junit.Assert.assertTrue(url, NordestaoPortalLinks.isTrusted(url))
        }
        for (url in listOf("http://pravoce.nordestao.com.br/showcase", "https://pravoce.nordestao.com.br.evil.test/", "https://pravoce.nordestao.com.br@evil.test/", "https://evil.test@pravoce.nordestao.com.br/", "https://pravoce.nordestao.com.br:444/", "javascript:alert(1)", "file:///secret", "https://evil.test/?next=https://pravoce.nordestao.com.br")) {
            org.junit.Assert.assertFalse(url, NordestaoPortalLinks.isTrusted(url))
        }
    }
}
