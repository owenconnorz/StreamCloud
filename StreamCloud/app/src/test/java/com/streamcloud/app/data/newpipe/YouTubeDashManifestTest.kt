package com.streamcloud.app.data.newpipe

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeDashManifestTest {
    @Test
    fun acceptsManifestWithSeparateAudioAndVideoTracks() {
        val manifest = """
            <MPD>
              <Period>
                <AdaptationSet mimeType="video/mp4" />
                <AdaptationSet mimeType="audio/mp4" />
              </Period>
            </MPD>
        """.trimIndent()

        assertTrue(hasAudioAndVideoDashTracks(manifest))
    }

    @Test
    fun rejectsVideoOnlyOrNonDashResponses() {
        assertFalse(
            hasAudioAndVideoDashTracks(
                """<MPD><AdaptationSet mimeType="video/mp4" /></MPD>""",
            ),
        )
        assertFalse(
            hasAudioAndVideoDashTracks(
                """{"error":"manifest unavailable"}""",
            ),
        )
    }
}
