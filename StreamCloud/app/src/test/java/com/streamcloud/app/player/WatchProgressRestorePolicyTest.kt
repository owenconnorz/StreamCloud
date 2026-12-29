package com.streamcloud.app.player

import com.streamcloud.app.data.library.WatchProgressEntity
import com.streamcloud.app.ui.viewmodel.continueWatchingResumeTarget
import com.streamcloud.app.ui.viewmodel.latestContinueWatchingByTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchProgressRestorePolicyTest {
    private val episodeKey = WatchProgressKey(
        tmdbId = 42L,
        title = "Example Show S2E3 · The Example",
        posterUrl = null,
        mediaType = "tv",
    )

    @Test
    fun restoreRequiresMatchingMediaIdentity() {
        assertEquals(40_000L, restorableWatchPosition(episodeKey, progress()))
        assertNull(restorableWatchPosition(episodeKey, progress(tmdbId = 43L)))
        assertNull(restorableWatchPosition(episodeKey, progress(title = "Example Show S2E4")))
        assertNull(restorableWatchPosition(episodeKey, progress(mediaType = "movie")))
        assertNull(restorableWatchPosition(episodeKey, null))
    }

    @Test
    fun explicitEpisodeIdentityAllowsDisplayTitleChanges() {
        val explicitKey = episodeKey.copy(seasonNumber = 2, episodeNumber = 3)
        assertEquals(
            40_000L,
            restorableWatchPosition(
                explicitKey,
                progress(title = "Example Show — new episode title", seasonNumber = 2, episodeNumber = 3),
            ),
        )
        assertNull(
            restorableWatchPosition(
                explicitKey,
                progress(title = "Example Show — new episode title", seasonNumber = 2, episodeNumber = 4),
            ),
        )
    }

    @Test
    fun restoreRejectsNearCompleteAndInvalidPositions() {
        assertNull(restorableWatchPosition(episodeKey, progress(positionMs = 95_000L)))
        assertNull(restorableWatchPosition(episodeKey, progress(positionMs = 100_000L)))
        assertNull(restorableWatchPosition(episodeKey, progress(positionMs = 5_000L)))
        assertEquals(40_000L, restorableWatchPosition(episodeKey, progress(durationMs = 0L, positionMs = 40_000L)))
        assertEquals(94_999L, restorableWatchPosition(
            episodeKey,
            progress(positionMs = 94_999L),
        ))
    }

    @Test
    fun unknownDurationStreamsStillPersistShowAndRestoreAValidPosition() {
        val key = episodeKey.copy(seasonNumber = 2, episodeNumber = 3)
        val saved = progress(durationMs = 0L, positionMs = 40_000L, seasonNumber = 2, episodeNumber = 3)

        assertTrue(shouldPersistWatchProgress(40_000L, 0L, playbackEnded = false, completionHandled = false))
        assertEquals(40_000L, restorableWatchPosition(key, saved))
        assertFalse(shouldPersistWatchProgress(5_000L, 0L, playbackEnded = false, completionHandled = false))
        assertFalse(shouldPersistWatchProgress(40_000L, 0L, playbackEnded = true, completionHandled = false))
        assertFalse(shouldPersistWatchProgress(95_000L, 100_000L, playbackEnded = false, completionHandled = false))
    }

    @Test
    fun castPositionOverridesThePausedLocalPlayerPosition() {
        val local = PlaybackProgressSample(positionMs = 0L, durationMs = 0L)
        val remote = PlaybackProgressSample(positionMs = 190_000L, durationMs = 8_040_000L)

        assertEquals(remote, preferredPlaybackProgressSample(local, remote))
        assertTrue(
            shouldPersistWatchProgress(
                preferredPlaybackProgressSample(local, remote).positionMs,
                remote.durationMs,
                playbackEnded = false,
                completionHandled = false,
            ),
        )
    }

    @Test
    fun localPlaybackPositionRemainsTheFallbackWithoutAReceiverSample() {
        val local = PlaybackProgressSample(positionMs = 90_000L, durationMs = 900_000L)

        assertEquals(local, preferredPlaybackProgressSample(local, null))
    }

    @Test
    fun currentDurationMustContainAValidResumePoint() {
        assertTrue(canRestoreWatchPosition(40_000L, 100_000L))
        assertFalse(canRestoreWatchPosition(40_000L, 30_000L))
        assertFalse(canRestoreWatchPosition(95_000L, 100_000L))
        assertFalse(canRestoreWatchPosition(40_000L, 0L))
    }

    @Test
    fun sourceFallbackKeepsTheLatestPositionAcrossRetries() {
        assertEquals(480_000L, nextSourceResumePosition(480_000L, null))
        assertEquals(480_000L, nextSourceResumePosition(420_000L, 480_000L))
        assertNull(nextSourceResumePosition(0L, null))
    }

    @Test
    fun sourceFallbackClampsPositionToTheReplacementStreamDuration() {
        assertEquals(499_999L, boundedSourceResumePosition(600_000L, 500_000L))
        assertEquals(300_000L, boundedSourceResumePosition(300_000L, 0L))
        assertEquals(0L, boundedSourceResumePosition(-1L, 500_000L))
    }

    @Test
    fun restartPromptRequiresAMovieOrEpisodeResumedAtLeastOneMinuteIn() {
        assertEquals(60_000L, restartPromptPosition(episodeKey, 60_000L))
        assertEquals(120_000L, restartPromptPosition(episodeKey.copy(mediaType = "TV"), 120_000L))
        assertNull(restartPromptPosition(episodeKey, 59_999L))
        assertNull(restartPromptPosition(null, 120_000L))
        assertNull(restartPromptPosition(episodeKey.copy(mediaType = "cloudstream"), 120_000L))
        assertEquals(
            120_000L,
            restartPromptPosition(episodeKey.copy(mediaType = "movie"), 120_000L),
        )
    }

    @Test
    fun fallbackBingeKeysIncludeSeasonAndEpisode() {
        val seasonTwoEpisodeThree = BingeEpisode(
            tmdbId = 42L,
            title = "Example Show",
            seasonNumber = 2,
            episodeNumber = 3,
            episodeTitle = "The Example",
        )
        val seasonTwoEpisodeFour = seasonTwoEpisodeThree.copy(episodeNumber = 4)

        val firstKey = progressKeyForBingeEpisode(seasonTwoEpisodeThree)
        val nextKey = progressKeyForBingeEpisode(seasonTwoEpisodeFour)

        assertTrue(firstKey.title.contains("S2E3"))
        assertTrue(nextKey.title.contains("S2E4"))
        assertFalse(firstKey.title == nextKey.title)
        assertEquals("tv", firstKey.mediaType)
    }

    @Test
    fun fallbackPreservesAnExplicitProgressKey() {
        val explicitKey = episodeKey.copy(tmdbId = 42L)
        val episode = BingeEpisode(
            tmdbId = 42L,
            title = "Example Show",
            seasonNumber = 2,
            episodeNumber = 3,
            progressKey = explicitKey,
        )

        assertEquals(explicitKey, progressKeyForBingeEpisode(episode))
    }

    @Test
    fun nextEpisodeGetsAVisibleContinueWatchingMarker() {
        val nextEpisode = BingeEpisode(
            tmdbId = 42L,
            title = "Example Show",
            seasonNumber = 2,
            episodeNumber = 4,
            episodeTitle = "The Next Example",
        )

        val marker = continueWatchingEntryForNextEpisode(
            episode = nextEpisode,
            existing = null,
            updatedAt = 123L,
        )

        assertEquals(42L, marker.tmdbId)
        assertEquals("tv", marker.mediaType)
        assertEquals(2, marker.seasonNumber)
        assertEquals(4, marker.episodeNumber)
        assertEquals(CONTINUE_WATCHING_MARKER_POSITION_MS, marker.positionMs)
        assertEquals(0L, marker.durationMs)
        assertEquals("sources:tv|||2|||4", marker.sourceRoute)
        assertTrue(
            shouldPersistWatchProgress(
                marker.positionMs,
                marker.durationMs,
                playbackEnded = false,
                completionHandled = false,
            ),
        )
    }

    @Test
    fun nextEpisodeMarkerPreservesAnExistingResumePoint() {
        val nextEpisode = BingeEpisode(42L, "Example Show", 2, 4)
        val existing = progress(
            tmdbId = 42L,
            title = "Example Show S2E4",
            positionMs = 120_000L,
            durationMs = 1_200_000L,
            seasonNumber = 2,
            episodeNumber = 4,
            updatedAt = 100L,
        )

        val marker = continueWatchingEntryForNextEpisode(nextEpisode, existing, updatedAt = 123L)

        assertEquals(existing.copy(updatedAt = 123L), marker)
    }

    @Test
    fun continueWatchingUsesTheLatestEpisodeEvenWhenProgressIsBelowOnePercent() {
        val olderEpisode = progress(
            tmdbId = 700L,
            title = "The Rookie S02E05",
            positionMs = 60_000L,
            durationMs = 1_000_000L,
            seasonNumber = 2,
            episodeNumber = 5,
            updatedAt = 100L,
        )
        val currentEpisode = progress(
            tmdbId = 700L,
            title = "The Rookie S02E09",
            positionMs = 10_000L,
            durationMs = 2_400_000L,
            seasonNumber = 2,
            episodeNumber = 9,
            updatedAt = 200L,
        )
        val movie = progress(
            tmdbId = 808L,
            mediaType = "movie",
            positionMs = 120_000L,
            durationMs = 1_000_000L,
            updatedAt = 150L,
        )

        assertEquals(
            listOf(currentEpisode, movie),
            latestContinueWatchingByTitle(listOf(olderEpisode, currentEpisode, movie)),
        )
    }

    @Test
    fun continueWatchingBreaksEqualTimestampsBySeasonAndEpisode() {
        val episodeFive = progress(
            tmdbId = 700L,
            seasonNumber = 2,
            episodeNumber = 5,
            updatedAt = 200L,
        )
        val episodeNine = progress(
            tmdbId = 700L,
            seasonNumber = 2,
            episodeNumber = 9,
            updatedAt = 200L,
        )

        assertEquals(
            listOf(episodeNine),
            latestContinueWatchingByTitle(listOf(episodeFive, episodeNine)),
        )
    }

    @Test
    fun continueWatchingRecoversLegacyEpisodeIdentityFromTitle() {
        val target = continueWatchingResumeTarget(
            progress(
                title = "From S01E01 · Long Day's Journey Into Night",
                mediaType = "tv",
            ),
        )

        assertEquals("tv", target.mediaType)
        assertEquals(1, target.seasonNumber)
        assertEquals(1, target.episodeNumber)
    }

    @Test
    fun continueWatchingRecoversEpisodeIdentityFromSourceRoute() {
        val target = continueWatchingResumeTarget(
            progress(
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
    fun continueWatchingKeepsMovieTargetWithoutEpisodeNumbers() {
        val target = continueWatchingResumeTarget(
            progress(title = "Meet the Parents", mediaType = "movie"),
        )

        assertEquals("movie", target.mediaType)
        assertNull(target.seasonNumber)
        assertNull(target.episodeNumber)
    }

    private fun progress(
        tmdbId: Long = episodeKey.tmdbId,
        title: String = episodeKey.title,
        mediaType: String = episodeKey.mediaType,
        positionMs: Long = 40_000L,
        durationMs: Long = 100_000L,
        sourceRoute: String? = null,
        seasonNumber: Int = 0,
        episodeNumber: Int = 0,
        updatedAt: Long = 0L,
    ) = WatchProgressEntity(
        tmdbId = tmdbId,
        title = title,
        posterUrl = null,
        mediaType = mediaType,
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAt = updatedAt,
        sourceRoute = sourceRoute,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
    )


    @Test
    fun systemBrightnessGestureStartsFromTheCurrentDeviceValue() {
        assertEquals(128, adjustedSystemBrightness(128, 0f))
        assertEquals(192, adjustedSystemBrightness(128, 64f / 255f))
        assertEquals(64, adjustedSystemBrightness(128, -64f / 255f))
    }

    @Test
    fun systemBrightnessGestureClampsToVisibleLevels() {
        assertEquals(1, adjustedSystemBrightness(128, -2f))
        assertEquals(255, adjustedSystemBrightness(128, 2f))
        assertEquals(1, adjustedSystemBrightness(0, 0f))
    }

    @Test
    fun systemBrightnessOverlayUsesDeviceLevel() {
        assertEquals(128f / 255f, systemBrightnessFraction(128), 0.0001f)
        assertEquals(1f / 255f, systemBrightnessFraction(0), 0.0001f)
        assertEquals(1f, systemBrightnessFraction(300), 0f)
    }
}