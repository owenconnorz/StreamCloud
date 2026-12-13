package com.streamcloud.app.ui.viewmodel

import com.streamcloud.app.data.library.WatchProgressEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContinueWatchingSelectionTest {
    @Test
    fun cloudStreamDetailsTargetUsesSavedPluginRouteInsteadOfSyntheticTmdbId() {
        val target = continueWatchingCloudStreamTarget(
            entry(
                title = "The saved video",
                mediaType = "movie",
                tmdbId = -123L,
                sourceRoute = "cs:sample.plugin|||https://provider.example/video/123|||Plugin title|||https://images.example/poster.jpg",
            ),
        )

        assertEquals("sample.plugin", target?.pluginInternalName)
        assertEquals("https://provider.example/video/123", target?.url)
        assertEquals("Plugin title", target?.name)
        assertEquals("https://images.example/poster.jpg", target?.poster)
    }

    @Test
    fun malformedCloudStreamRouteDoesNotProduceDetailsTarget() {
        val target = continueWatchingCloudStreamTarget(
            entry(
                title = "The saved video",
                mediaType = "movie",
                sourceRoute = "cs:sample.plugin",
            ),
        )

        assertNull(target)
    }

    @Test
    fun legacyEpisodeProgressGetsSeasonAndEpisodeFromTitle() {
        val target = continueWatchingResumeTarget(
            entry(
                title = "From S01E01 · Long Day's Journey Into Night",
                mediaType = "tv",
            ),
        )

        assertEquals("tv", target.mediaType)
        assertEquals(1, target.seasonNumber)
        assertEquals(1, target.episodeNumber)
    }

    @Test
    fun savedSourceRouteProvidesEpisodeIdentityWhenColumnsAreMissing() {
        val target = continueWatchingResumeTarget(
            entry(
                title = "From",
                mediaType = "tv",
                sourceRoute = "sources:tv|||2|||8",
            ),
        )

        assertEquals("tv", target.mediaType)
        assertEquals(2, target.seasonNumber)
        assertEquals(8, target.episodeNumber)
    }

    @Test
    fun explicitEpisodeColumnsTakePrecedenceOverLegacyRoute() {
        val target = continueWatchingResumeTarget(
            entry(
                title = "From S01E01",
                mediaType = "tv",
                sourceRoute = "sources:tv|||1|||1",
                seasonNumber = 3,
                episodeNumber = 4,
            ),
        )

        assertEquals(3, target.seasonNumber)
        assertEquals(4, target.episodeNumber)
    }

    @Test
    fun movieResumeHasNoEpisodeIdentity() {
        val target = continueWatchingResumeTarget(
            entry(title = "Meet the Parents", mediaType = "movie"),
        )

        assertEquals("movie", target.mediaType)
        assertNull(target.seasonNumber)
        assertNull(target.episodeNumber)
    }

    @Test
    fun legacySeriesAliasesResumeThroughTheTvStreamRoute() {
        val target = continueWatchingResumeTarget(
            entry(
                title = "From S02E05 · The Show",
                mediaType = "series",
            ),
        )

        assertEquals("tv", target.mediaType)
        assertEquals(2, target.seasonNumber)
        assertEquals(5, target.episodeNumber)
    }

    @Test
    fun searchMatchUsesBothTmdbIdAndNormalizedMediaType() {
        val movie = entry(
            title = "The Film",
            mediaType = "movie",
            tmdbId = 42L,
        )
        val series = entry(
            title = "The Series",
            mediaType = "series",
            tmdbId = 42L,
        )

        assertEquals(
            movie,
            continueWatchingEntryForSearchResult(listOf(series, movie), 42L, "movie"),
        )
        assertEquals(
            series,
            continueWatchingEntryForSearchResult(listOf(movie, series), 42L, "tv"),
        )
        assertNull(continueWatchingEntryForSearchResult(listOf(movie), -42L, "movie"))
    }

    @Test
    fun cloudStreamSearchMatchUsesPluginAndExactSavedUrl() {
        val saved = entry(
            title = "Saved plugin result",
            mediaType = "movie",
            tmdbId = -123L,
            sourceRoute = "cs:sample.plugin|||https://provider.example/video/123|||Saved title",
        )

        assertEquals(
            saved,
            continueWatchingEntryForCloudStreamSearch(
                listOf(saved),
                pluginInternalName = "SAMPLE.PLUGIN",
                url = "https://provider.example/video/123",
            ),
        )
        assertNull(
            continueWatchingEntryForCloudStreamSearch(
                listOf(saved),
                pluginInternalName = "sample.plugin",
                url = "https://provider.example/video/other",
            ),
        )
    }

    @Test
    fun continueWatchingHeroResolvesItsSavedResumeEntry() {
        val saved = entry(
            title = "Shrek the Halls",
            mediaType = "movie",
        )
        val hero = HeroBannerItem(
            imageUrl = "",
            title = saved.title,
            tmdbId = saved.tmdbId,
            mediaType = saved.mediaType,
            isContinueWatching = true,
        )

        assertEquals(saved, continueWatchingEntryForHeroItem(hero, listOf(saved)))
    }

    @Test
    fun nonContinueWatchingHeroDoesNotResolveResumeEntry() {
        val saved = entry(title = "Meet the Parents", mediaType = "movie")
        val hero = HeroBannerItem(
            imageUrl = "",
            title = saved.title,
            tmdbId = saved.tmdbId,
            mediaType = saved.mediaType,
        )

        assertNull(continueWatchingEntryForHeroItem(hero, listOf(saved)))
    }

    private fun entry(
        title: String,
        mediaType: String,
        tmdbId: Long = 42L,
        sourceRoute: String? = null,
        seasonNumber: Int = 0,
        episodeNumber: Int = 0,
    ) = WatchProgressEntity(
        tmdbId = tmdbId,
        title = title,
        posterUrl = null,
        mediaType = mediaType,
        positionMs = 30_000L,
        durationMs = 1_000_000L,
        updatedAt = 1L,
        sourceRoute = sourceRoute,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
    )
}
