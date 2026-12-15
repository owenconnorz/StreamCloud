package com.streamcloud.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NextEpisodePromptPolicyTest {
    @Test
    fun autoplayCountdownIsFiveSeconds() {
        assertEquals(5, NEXT_EPISODE_AUTOPLAY_COUNTDOWN_SECONDS)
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
    fun countdownRunsForFiveSecondsAfterThePromptAppears() {
        assertEquals(5, NEXT_EPISODE_AUTOPLAY_COUNTDOWN_SECONDS)
        var secondsRemaining = NEXT_EPISODE_AUTOPLAY_COUNTDOWN_SECONDS
        val observedCountdown = mutableListOf<Int>()
        repeat(NEXT_EPISODE_AUTOPLAY_COUNTDOWN_SECONDS) {
            secondsRemaining = nextEpisodeCountdownAfterTick(secondsRemaining)
            observedCountdown += secondsRemaining
        }
        assertEquals(listOf(4, 3, 2, 1, 0), observedCountdown)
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
