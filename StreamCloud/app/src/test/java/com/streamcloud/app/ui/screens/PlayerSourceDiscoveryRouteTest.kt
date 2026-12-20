package com.streamcloud.app.ui.screens

import com.streamcloud.app.player.PlayerSource
import org.junit.Assert.assertSame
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

    @Test
    fun refreshedCloudStreamLinkPrefersSameLabelAndQuality() {
        val failed = PlayerSource(
            id = "cs::StreamPlay::old::0",
            url = "https://example.test/old.m3u8",
            label = "StreamPlay",
            addonName = "StreamPlay",
            qualityTag = "400p",
        )
        val otherQuality = PlayerSource(
            id = "cs::StreamPlay::new1::1",
            url = "https://example.test/new-720.m3u8",
            label = "StreamPlay",
            addonName = "StreamPlay",
            qualityTag = "720p",
        )
        val matchingQuality = PlayerSource(
            id = "cs::StreamPlay::new2::2",
            url = "https://example.test/new-400.m3u8",
            label = "StreamPlay",
            addonName = "StreamPlay",
            qualityTag = "400p",
        )

        assertSame(
            matchingQuality,
            selectRefreshedCloudStreamSource(failed, listOf(otherQuality, matchingQuality)),
        )
    }

    @Test
    fun refreshedCloudStreamLinkUsesConfiguredExtractorBeforeQualityMatch() {
        val failed = PlayerSource(
            id = "cs::Plugin::old::0",
            url = "https://example.test/old.m3u8",
            label = "Vidsrc",
            addonName = "Vidsrc",
            qualityTag = "720p",
            sourceName = "Vidsrc",
        )
        val qualityMatch = failed.copy(
            id = "cs::Plugin::quality::1",
            url = "https://example.test/quality.m3u8",
        )
        val preferredExtractor = failed.copy(
            id = "cs::Plugin::vidlink::2",
            url = "https://example.test/vidlink.m3u8",
            label = "VidLink",
            addonName = "VidLink",
            qualityTag = "480p",
            sourceName = "VidLink",
        )

        assertSame(
            preferredExtractor,
            selectRefreshedCloudStreamSource(
                failed,
                listOf(qualityMatch, preferredExtractor),
                extractorPriorityOrder = listOf("VidLink", "Vidsrc"),
            ),
        )
    }

    @Test
    fun refreshedCloudStreamLinkDoesNotReuseFailedUrlOrOtherProvider() {
        val failed = PlayerSource(
            id = "cs::StreamPlay::old::0",
            url = "https://example.test/old.m3u8",
            label = "StreamPlay",
            addonName = "StreamPlay",
        )
        val sameUrl = failed.copy(id = "cs::StreamPlay::duplicate::1")
        val unrelated = PlayerSource(
            id = "stremio::addon::1",
            url = "https://example.test/other.m3u8",
            label = "Other",
            addonName = "Other",
        )

        assertNull(selectRefreshedCloudStreamSource(failed, listOf(sameUrl, unrelated)))
        assertNull(selectRefreshedCloudStreamSource(unrelated, listOf(failed)))
    }
}
