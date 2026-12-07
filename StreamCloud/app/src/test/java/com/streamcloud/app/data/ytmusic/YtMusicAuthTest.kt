package com.streamcloud.app.data.ytmusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YtMusicAuthTest {
    @Test
    fun prefersSapisidForAuthenticatedWebRequests() {
        val cookie = "SAPISID=primary; __Secure-3PAPISID=third-party; __Secure-1PAPISID=first-party"

        assertEquals("primary", YtMusicAuth.sapisidValue(cookie))
    }

    @Test
    fun fallsBackToSecureSapisidCookies() {
        assertEquals(
            "third-party",
            YtMusicAuth.sapisidValue("__Secure-3PAPISID=third-party; __Secure-1PAPISID=first-party"),
        )
        assertEquals("first-party", YtMusicAuth.sapisidValue("__Secure-1PAPISID=first-party"))
        assertNull(YtMusicAuth.sapisidValue("SID=not-a-sapisid"))
    }
}
