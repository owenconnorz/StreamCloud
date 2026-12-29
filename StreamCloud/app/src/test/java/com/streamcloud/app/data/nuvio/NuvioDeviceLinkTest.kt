package com.streamcloud.app.data.nuvio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NuvioDeviceLinkTest {
    @Test
    fun officialBackendUsesNuviosPublicDeviceLinkPage() {
        assertEquals(
            "https://nuvio.tv/link",
            nuvioDeviceLinkUrl("https://api.nuvio.tv/"),
        )
    }

    @Test
    fun customBackendUsesItsOwnDeviceLinkPage() {
        assertEquals(
            "https://nuvio.example/supabase/link",
            nuvioDeviceLinkUrl("https://nuvio.example/supabase/"),
        )
        assertEquals(
            "https://api.nuvio.tv:8443/link",
            nuvioDeviceLinkUrl("https://api.nuvio.tv:8443"),
        )
    }

    @Test
    fun verificationLinkMustMatchConfiguredHttpsHostAndPath() {
        assertTrue(
            isAllowedNuvioVerificationUri(
                "https://nuvio.tv/link?code=ABC",
                "https://nuvio.tv/link",
            ),
        )
        assertTrue(
            isAllowedNuvioVerificationUri(
                "https://nuvio.example/supabase/link?code=ABC",
                "https://nuvio.example/supabase/link",
            ),
        )
        assertFalse(
            isAllowedNuvioVerificationUri(
                "http://nuvio.tv/link?code=ABC",
                "https://nuvio.tv/link",
            ),
        )
        assertFalse(
            isAllowedNuvioVerificationUri(
                "https://other.example/link?code=ABC",
                "https://nuvio.tv/link",
            ),
        )
        assertFalse(
            isAllowedNuvioVerificationUri(
                "https://nuvio.tv/other?code=ABC",
                "https://nuvio.tv/link",
            ),
        )
    }
}
