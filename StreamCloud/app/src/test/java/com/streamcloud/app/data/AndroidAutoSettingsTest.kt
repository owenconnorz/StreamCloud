package com.streamcloud.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidAutoSettingsTest {
    @Test
    fun pinnedPlaylistsAreUniqueAndLimitedToSix() {
        val playlists = (1..8).map {
            AndroidAutoPinnedPlaylist(
                source = AndroidAutoPlaylistSource.LOCAL,
                id = it.toString(),
                title = "Playlist $it",
            )
        } + listOf(
            AndroidAutoPinnedPlaylist(AndroidAutoPlaylistSource.LOCAL, "1", "Duplicate"),
            AndroidAutoPinnedPlaylist(AndroidAutoPlaylistSource.YOUTUBE, "", "Invalid"),
        )

        val normalized = normalizeAndroidAutoPinnedPlaylists(playlists)

        assertEquals(MAX_ANDROID_AUTO_PINNED_PLAYLISTS, normalized.size)
        assertEquals((1..6).map { it.toString() }, normalized.map(AndroidAutoPinnedPlaylist::id))
    }

    @Test
    fun pinnedPlaylistsRoundTripWithSourceAndArtwork() {
        val playlists = listOf(
            AndroidAutoPinnedPlaylist(
                source = AndroidAutoPlaylistSource.YOUTUBE,
                id = "PL123",
                title = "Driving mix",
                artworkUrl = "https://yt3.ggpht.com/cover",
            ),
        )

        assertEquals(
            playlists,
            decodeAndroidAutoPinnedPlaylists(encodeAndroidAutoPinnedPlaylists(playlists)),
        )
    }

    @Test
    fun malformedStoredSettingsUseSafeDefaults() {
        assertTrue(decodeAndroidAutoPinnedPlaylists("not json").isEmpty())
        assertEquals(
            AndroidAutoSongPlaybackMode.QUEUE,
            parseAndroidAutoMode("UNKNOWN", AndroidAutoSongPlaybackMode.QUEUE),
        )
        assertEquals(
            AndroidAutoVoiceSearchConflict.PREFER_SONG,
            parseAndroidAutoMode(null, AndroidAutoVoiceSearchConflict.PREFER_SONG),
        )
    }

    @Test
    fun searchPlaybackModesChooseQueueSingleTrackOrRadio() {
        val queue = listOf("selected", "next", "wrapped")
        val radio = listOf("related", "another related")

        assertEquals(
            queue,
            androidAutoSongPlaybackQueue(AndroidAutoSongPlaybackMode.QUEUE, queue, radio),
        )
        assertEquals(
            listOf("selected"),
            androidAutoSongPlaybackQueue(AndroidAutoSongPlaybackMode.SINGLE_SONG, queue, radio),
        )
        assertEquals(
            listOf("selected", "related", "another related"),
            androidAutoSongPlaybackQueue(AndroidAutoSongPlaybackMode.RADIO, queue, radio),
        )
        assertTrue(
            androidAutoSongPlaybackQueue<String>(
                AndroidAutoSongPlaybackMode.RADIO,
                emptyList(),
            ).isEmpty(),
        )
    }
}

