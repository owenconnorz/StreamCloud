package com.streamcloud.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AndroidAutoVoiceSearchIntentTest {

    @Test
    fun acceptsOnlyMediaPlayFromSearchIntents() {
        assertNull(
            androidAutoVoiceSearchQuery(
                AndroidAutoVoiceSearchRequest(
                    action = "android.intent.action.VIEW",
                    query = "Blue Monday",
                    title = null,
                    artist = null,
                    album = null,
                    playlist = null,
                    genre = null,
                ),
            ),
        )
    }

    @Test
    fun prefersTheAssistantSearchQueryAndNormalizesWhitespace() {
        assertEquals(
            "Blue Monday New Order",
            androidAutoVoiceSearchQuery(
                AndroidAutoVoiceSearchRequest(
                    action = MEDIA_PLAY_FROM_SEARCH_ACTION,
                    query = "  Blue   Monday\nNew Order ",
                    title = "Ignored fallback",
                    artist = null,
                    album = null,
                    playlist = null,
                    genre = null,
                ),
            ),
        )
    }

    @Test
    fun buildsSearchFromMediaMetadataWhenQueryIsMissing() {
        assertEquals(
            "Enjoy the Silence Depeche Mode Violator",
            androidAutoVoiceSearchQuery(
                AndroidAutoVoiceSearchRequest(
                    action = MEDIA_PLAY_FROM_SEARCH_ACTION,
                    query = null,
                    title = "Enjoy the Silence",
                    artist = "Depeche Mode",
                    album = "Violator",
                    playlist = null,
                    genre = null,
                ),
            ),
        )
    }

    @Test
    fun returnsNullForEmptySearchMetadata() {
        assertNull(
            androidAutoVoiceSearchQuery(
                AndroidAutoVoiceSearchRequest(
                    action = MEDIA_PLAY_FROM_SEARCH_ACTION,
                    query = " ",
                    title = null,
                    artist = null,
                    album = null,
                    playlist = null,
                    genre = null,
                ),
            ),
        )
    }
}
