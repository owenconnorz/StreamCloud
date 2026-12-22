package com.streamcloud.app.player

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoviePlayerSessionMergeOrderTest {
    @After
    fun clearSession() {
        MoviePlayerSession.clear()
    }

    @Test
    fun mergingRefreshResultsDoesNotReorderProviderPriorityFallbacks() {
        val preferredProvider = PlayerSource(
            id = "preferred",
            url = "https://example.com/preferred",
            label = "Preferred",
            addonName = "Preferred provider",
            qualityTag = "480p",
        )
        val lowerProvider = PlayerSource(
            id = "lower",
            url = "https://example.com/lower",
            label = "Lower",
            addonName = "Lower provider",
            qualityTag = "4K",
        )
        val refreshed = PlayerSource(
            id = "refreshed",
            url = "https://example.com/refreshed",
            label = "Refreshed",
            addonName = "Refreshed provider",
            qualityTag = "1080p",
        )

        try {
            MoviePlayerSession.set(listOf(preferredProvider, lowerProvider))
            MoviePlayerSession.mergeSources(listOf(refreshed))

            assertEquals(
                listOf("preferred", "lower", "refreshed"),
                MoviePlayerSession.sources.map { it.id },
            )
        } finally {
            MoviePlayerSession.clear()
        }
    }

    @Test
    fun freshProviderLinkReplacesCachedLinkWithTheSameSourceId() {
        val cached = PlayerSource(
            id = "provider:movie",
            url = "https://example.com/expired",
            label = "1080p",
            addonName = "Provider",
            isCachedPlaybackLink = true,
        )
        val refreshed = cached.copy(
            url = "https://example.com/fresh",
            isCachedPlaybackLink = false,
        )
        val anotherSource = PlayerSource(
            id = "another-provider",
            url = "https://example.com/another",
            label = "720p",
            addonName = "Another provider",
        )

        MoviePlayerSession.set(listOf(cached))
        MoviePlayerSession.mergeSources(listOf(refreshed, anotherSource))

        assertEquals(
            listOf("provider:movie", "another-provider"),
            MoviePlayerSession.sources.map { it.id },
        )
        assertEquals("https://example.com/fresh", MoviePlayerSession.sources.first().url)
        assertFalse(MoviePlayerSession.sources.first().isCachedPlaybackLink)
    }

    @Test
    fun episodeIdentityDefaultsToTheProgressKey() {
        val key = WatchProgressKey(
            tmdbId = 42L,
            title = "Example S2E3",
            posterUrl = null,
            mediaType = "tv",
            seasonNumber = 2,
            episodeNumber = 3,
            episodeTitle = "The Example",
        )

        MoviePlayerSession.set(
            newSources = emptyList(),
            progressKey = key,
            tmdbId = key.tmdbId,
            mediaType = key.mediaType,
        )

        assertEquals(2, MoviePlayerSession.seasonNumber)
        assertEquals(3, MoviePlayerSession.episodeNumber)
        assertEquals("The Example", MoviePlayerSession.episodeTitle)
    }

    @Test
    fun automaticSourceDiscoveryIsConsumedOnlyOnce() {
        MoviePlayerSession.set(
            newSources = emptyList(),
            autoDiscoverSourcesOnStart = true,
        )

        assertTrue(MoviePlayerSession.consumeAutoDiscoverSourcesOnStart())
        assertFalse(MoviePlayerSession.consumeAutoDiscoverSourcesOnStart())
    }
}
