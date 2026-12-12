package com.streamcloud.app.ui.screens

import com.streamcloud.app.data.stremio.InstalledStremioAddon
import com.streamcloud.app.data.stremio.StremioStream
import com.streamcloud.app.data.stremio.StremioStreamHints
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StremioPlayerSourceTest {
    @Test
    fun preservesAddonRequestHeadersForDirectStreams() {
        val stream = StremioStream(
            title = "Direct stream",
            url = "https://media.example/video.mp4",
            behaviorHints = StremioStreamHints(
                proxyHeaders = buildJsonObject {
                    put(
                        "request",
                        buildJsonObject {
                            put("Referer", "https://addon.example/")
                            put("Authorization", "Bearer test")
                        },
                    )
                },
            ),
        )

        val source = stream.pickerToPlayerSource(addon())

        assertNotNull(source)
        assertEquals(
            mapOf(
                "Referer" to "https://addon.example/",
                "Authorization" to "Bearer test",
            ),
            source?.headers,
        )
    }

    @Test
    fun supportsYoutubeOnlyStremioStreams() {
        val source = StremioStream(ytId = "abc123").pickerToPlayerSource(addon())

        assertEquals("https://www.youtube.com/watch?v=abc123", source?.url)
    }

    @Test
    fun keepsTorrentFileIndexForStremioEpisodeStreams() {
        val source = StremioStream(
            title = "Episode torrent",
            infoHash = "0123456789abcdef0123456789abcdef01234567",
            fileIdx = 4,
        ).pickerToPlayerSource(addon())

        assertTrue(source?.url.orEmpty().contains("&_sc_fidx=4"))
    }

    private fun addon() = InstalledStremioAddon(
        id = "test-addon",
        name = "Test Addon",
        manifestUrl = "https://addon.example/manifest.json",
        baseUrl = "https://addon.example",
        installedAt = 0L,
    )
}
