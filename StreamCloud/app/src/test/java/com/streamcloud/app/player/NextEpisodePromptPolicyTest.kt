package com.streamcloud.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NextEpisodePromptPolicyTest {
    @Test
    fun autoplayCountdownIsTenSeconds() {
        assertEquals(10, NEXT_EPISODE_AUTOPLAY_COUNTDOWN_SECONDS)
    }

    @Test
    fun promptShowsAtNuviosDefaultNinetyNinePercentThreshold() {
        assertFalse(shouldShowNextEpisodePrompt(
            hasNextEpisode = true,
            canPlayNext = true,
            dismissed = false,
            playbackEnded = false,
        ))
        assertFalse(shouldShowNextEpisodePrompt(
            hasNextEpisode = true,
            canPlayNext = true,
            dismissed = false,
            playbackEnded = false,
            positionMs = 989_999L,
            durationMs = 1_000_000L,
        ))
        assertTrue(shouldShowNextEpisodePrompt(
            hasNextEpisode = true,
            canPlayNext = true,
            dismissed = false,
            playbackEnded = false,
            positionMs = 990_000L,
            durationMs = 1_000_000L,
        ))
    }

    @Test
    fun detectedOutroCanAdvancePromptToOutroStartWhenCreditsReachTheEnd() {
        val outro = SkipInterval(startMs = 900_000L, endMs = 995_000L, type = "outro")

        assertEquals(900_000L, nextEpisodePromptPositionMs(1_000_000L, listOf(outro)))
        assertTrue(shouldShowNextEpisodePrompt(
            hasNextEpisode = true,
            canPlayNext = true,
            dismissed = false,
            playbackEnded = false,
            skipIntervals = listOf(outro),
            positionMs = 900_000L,
            durationMs = 1_000_000L,
        ))
    }

    @Test
    fun outroWithLongGapUsesNinetyNinePercentFallbackAndPostCreditsAreRespected() {
        val earlyOutro = SkipInterval(startMs = 850_000L, endMs = 940_000L, type = "credits")
        assertEquals(990_000L, nextEpisodePromptPositionMs(1_000_000L, listOf(earlyOutro)))

        val outro = SkipInterval(startMs = 900_000L, endMs = 950_000L, type = "outro")
        val postCredits = SkipInterval(startMs = 992_000L, endMs = 998_000L, type = "post-credits")
        assertEquals(
            998_000L,
            nextEpisodePromptPositionMs(1_000_000L, listOf(outro, postCredits)),
        )
    }

    @Test
    fun countdownUsesPlaybackPositionAndUnknownDurationCanUseEndFallback() {
        assertEquals(10, nextEpisodeCountdownSeconds(990_000L, 1_000_000L))
        assertEquals(1, nextEpisodeCountdownSeconds(999_500L, 1_000_000L))
        assertEquals(0, nextEpisodeCountdownSeconds(1_000_000L, 1_000_000L))
        assertEquals(null, nextEpisodeCountdownSeconds(10_000L, 0L))
        assertEquals(10, nextEpisodeCountdownTotalSeconds(1_000_000L))
        assertEquals(1, nextEpisodeCountdownTotalSeconds(10_000L))
        assertEquals(10, nextEpisodeCountdownTotalSeconds(0L))
        assertEquals(
            100,
            nextEpisodeCountdownTotalSeconds(
                1_000_000L,
                listOf(SkipInterval(startMs = 900_000L, endMs = 995_000L, type = "outro")),
            ),
        )
    }

    @Test
    fun promptStillShowsAfterPlaybackEndsAndHonorsDismissal() {
        val ended = shouldShowNextEpisodePrompt(
            hasNextEpisode = true,
            canPlayNext = true,
            dismissed = false,
            playbackEnded = true,
        )
        val dismissed = shouldShowNextEpisodePrompt(
            hasNextEpisode = true,
            canPlayNext = true,
            dismissed = true,
            playbackEnded = false,
            positionMs = 90_000L,
            durationMs = 100_000L,
        )

        assertTrue(ended)
        assertFalse(dismissed)
    }
}
