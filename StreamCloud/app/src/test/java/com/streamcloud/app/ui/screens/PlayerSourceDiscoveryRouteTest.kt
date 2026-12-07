package com.streamcloud.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerSourceDiscoveryRouteTest {

    @Test
    fun parsesPickerRouteAndApiName() {
        val route = parseCloudStreamPlaybackRoute(
            "cs:streamplay|||https://example.test/title/42|||Example Movie|||api=Stream+Play",
        )

        assertEquals("streamplay", route?.pluginInternalName)
        assertEquals("https://example.test/title/42", route?.resultUrl)
        assertEquals("Example Movie", route?.resultName)
        assertEquals("Stream Play", route?.apiName)
    }

    @Test
    fun legacyRouteDoesNotTreatPosterAsApiName() {
        val route = parseCloudStreamPlaybackRoute(
            "cs:streamplay|||https://example.test/title/42|||Example Movie|||https://image.test/poster.jpg",
        )

        assertEquals("streamplay", route?.pluginInternalName)
        assertNull(route?.apiName)
    }

    @Test
    fun ignoresNonCloudStreamRoutes() {
        assertNull(parseCloudStreamPlaybackRoute("sources:tv|||2|||8"))
        assertNull(parseCloudStreamPlaybackRoute("cs:streamplay|||"))
    }
}
