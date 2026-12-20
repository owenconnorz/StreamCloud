package com.streamcloud.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderSourcePreferenceTest {
    @Test
    fun selectedLinkTriesItsProviderAlternativesBeforeOtherProviders() {
        val selected = source("nuvio:chosen", "Preferred host", "selected")
        val sameProviderFallback = source("nuvio:chosen", "Backup host", "same-provider")
        val otherProvider = source("stremio:other", "Other source", "other-provider")

        val ordered = prioritizeSelectedProviderSource(
            sources = listOf(otherProvider, selected, sameProviderFallback),
            selectedSource = selected,
        )

        assertEquals(
            listOf("selected", "same-provider", "other-provider"),
            ordered.map { it.url },
        )
    }

    @Test
    fun autoplaySelectsTheFirstReadyProviderWithoutLoadingThePreferenceStore() {
        val providerKey = "nuvio:provider"
        val fallback = source(providerKey, "Vidsrc", "vidsrc")
        val partialSources = mapOf(providerKey to listOf(fallback))

        assertEquals(
            fallback,
            firstReadyProviderSource(
                providerOrder = listOf(providerKey),
                sourcesByProvider = partialSources,
                loadingProviders = setOf(providerKey),
            ),
        )
        assertEquals(
            fallback,
            firstReadyProviderSource(
                providerOrder = listOf(providerKey),
                sourcesByProvider = partialSources,
                loadingProviders = emptySet(),
            ),
        )
        assertEquals(
            null,
            firstReadyProviderSource(
                providerOrder = listOf(providerKey),
                sourcesByProvider = emptyMap(),
                loadingProviders = setOf(providerKey),
            ),
        )
    }

    @Test
    fun fastResumeSkipsHigherPriorityProvidersThatHaveNotReturnedLinksYet() {
        val slowPreferredProvider = "cs:streamplay"
        val readyFallbackProvider = "nuvio:backup"
        val readySource = source(readyFallbackProvider, "VidLink", "ready")

        assertEquals(
            readySource,
            firstAvailableProviderSource(
                providerOrder = listOf(slowPreferredProvider, readyFallbackProvider),
                sourcesByProvider = mapOf(readyFallbackProvider to listOf(readySource)),
            ),
        )
    }

    @Test
    fun cacheKeySeparatesShowEpisodes() {
        val scope = com.streamcloud.app.data.nuvio.NuvioStorageScope(
            userId = "test-user",
            localProfileId = "profile-a",
        )
        val otherProfile = scope.copy(localProfileId = "profile-b")
        val firstEpisode = WatchProgressKey(
            tmdbId = 42L,
            title = "Series S1E1",
            posterUrl = null,
            mediaType = "tv",
            seasonNumber = 1,
            episodeNumber = 1,
        )
        val secondEpisode = firstEpisode.copy(
            title = "Series S1E2",
            episodeNumber = 2,
        )

        assertEquals(
            "source_${scope.storageKey}_tv_42_1_1",
            LastPlaybackSourceCache.cacheKey(firstEpisode, scope),
        )
        assertEquals(
            "source_${scope.storageKey}_tv_42_1_2",
            LastPlaybackSourceCache.cacheKey(secondEpisode, scope),
        )
        assertEquals(
            false,
            LastPlaybackSourceCache.cacheKey(firstEpisode, scope) ==
                LastPlaybackSourceCache.cacheKey(firstEpisode, otherProfile),
        )
    }

    @Test
    fun expiredOrFutureDatedSourcesAreNotReused() {
        assertEquals(true, LastPlaybackSourceCache.isFresh(1_000L, 2_000L, maxAgeMs = 1_000L))
        assertEquals(false, LastPlaybackSourceCache.isFresh(1_000L, 2_001L, maxAgeMs = 1_000L))
        assertEquals(false, LastPlaybackSourceCache.isFresh(2_001L, 2_000L, maxAgeMs = 1_000L))
    }

    @Test
    fun cacheSupportsHttpAndTorrentLinksButRejectsOtherSchemes() {
        assertEquals(true, LastPlaybackSourceCache.canCache(source("nuvio:test", "VidLink", "https://example.com/movie.m3u8")))
        assertEquals(
            true,
            LastPlaybackSourceCache.canCache(
                source("nuvio:test", "Torrent", "magnet:?xt=urn:btih:test").copy(isMagnet = true),
            ),
        )
        assertEquals(false, LastPlaybackSourceCache.canCache(source("nuvio:test", "Other", "file:///movie.mp4")))
    }

    @Test
    fun noCacheKeyIsCreatedForUnknownContentIdentity() {
        assertEquals(
            null,
            LastPlaybackSourceCache.cacheKey(
                WatchProgressKey(
                    tmdbId = 0L,
                    title = "Playback",
                    posterUrl = null,
                    mediaType = "movie",
                ),
            ),
        )
    }

    @Test
    fun fastResumeUsesFirstAvailableProviderSource() {
        val providerKey = "nuvio:provider"
        val first = source(providerKey, "Vidsrc", "first")
        val second = source(providerKey, "VidLink", "second")

        assertEquals(
            first,
            firstAvailableProviderSource(
                providerOrder = listOf(providerKey),
                sourcesByProvider = mapOf(providerKey to listOf(first, second)),
            ),
        )
    }

    @Test
    fun extractorPriorityMovesNamedLinksAheadAndPreservesOtherFallbackOrder() {
        val sources = listOf(
            source("cs:plugin", "Vidsrc", "vidsrc"),
            source("cs:plugin", "Filemoon", "filemoon"),
            source("cs:plugin", "VidLink", "vidlink"),
            source("cs:plugin", "Other", "other"),
        )

        assertEquals(
            listOf("vidlink", "vidsrc", "filemoon", "other"),
            prioritizeExtractorSources(sources, listOf("vidlink", "Vid Src")).map { it.url },
        )
    }

    @Test
    fun lateExtractorLinksMoveAheadOfSameProviderFallbacksWithoutReorderingProviders() {
        val sources = listOf(
            source("nuvio:first", "Host", "first-provider"),
            source("cs:plugin", "Vidsrc", "fallback"),
            source("nuvio:second", "Host", "second-provider"),
            source("cs:plugin", "VidLink", "preferred"),
        )

        assertEquals(
            listOf("first-provider", "preferred", "fallback", "second-provider"),
            prioritizeExtractorSourcesWithinProviders(sources, listOf("VidLink", "Vidsrc"))
                .map { it.url },
        )
    }

    @Test
    fun autoplayWaitsForHigherPriorityExtractorWhileCloudStreamProviderIsLoading() {
        val provider = "cs:plugin"
        val fallback = source(provider, "Vidsrc", "fallback")
        val priority = listOf("VidLink", "Vidsrc")

        assertEquals(
            null,
            firstAvailableProviderSource(
                providerOrder = listOf(provider),
                sourcesByProvider = mapOf(provider to listOf(fallback)),
                loadingProviders = setOf(provider),
                extractorPriorityOrder = priority,
            ),
        )
        assertEquals(
            fallback,
            firstAvailableProviderSource(
                providerOrder = listOf(provider),
                sourcesByProvider = mapOf(provider to listOf(fallback)),
                loadingProviders = emptySet(),
                extractorPriorityOrder = priority,
            ),
        )
    }

    @Test
    fun autoplayUsesTopRankedExtractorAsSoonAsItAppears() {
        val provider = "cs:plugin"
        val fallback = source(provider, "Vidsrc", "fallback")
        val preferred = source(provider, "VidLink", "preferred")

        assertEquals(
            preferred,
            firstReadyProviderSource(
                providerOrder = listOf(provider),
                sourcesByProvider = mapOf(provider to listOf(fallback, preferred)),
                loadingProviders = setOf(provider),
                extractorPriorityOrder = listOf("vidlink", "vidsrc"),
            ),
        )
    }

    @Test
    fun fastestFirstUsesArrivalOrderInsteadOfSavedProviderPriority() {
        val preferred = source("cs:streamplay", "StreamPlay", "slow-preferred")
        val firstReturned = source("nuvio:backup", "VidLink", "first-returned")
        val sources = mapOf(
            "cs:streamplay" to listOf(preferred),
            "nuvio:backup" to listOf(firstReturned),
        )

        assertEquals(
            firstReturned,
            firstArrivedProviderSource(
                arrivalOrder = listOf("nuvio:backup", "cs:streamplay"),
                sourcesByProvider = sources,
            ),
        )
    }

    @Test
    fun fastestFirstSkipsProvidersWithoutFilteredSources() {
        val usable = source("nuvio:backup", "VidLink", "usable")

        assertEquals(
            usable,
            firstArrivedProviderSource(
                arrivalOrder = listOf("cs:streamplay", "nuvio:backup"),
                sourcesByProvider = mapOf("nuvio:backup" to listOf(usable)),
            ),
        )
    }

    private fun source(providerKey: String, sourceName: String, url: String) = PlayerSource(
        id = "$providerKey::$url",
        url = url,
        label = sourceName,
        addonName = providerKey,
        providerKey = providerKey,
        sourceName = sourceName,
    )
}
