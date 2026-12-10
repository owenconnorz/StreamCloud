package com.streamcloud.app.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearAutoOpenPolicyTest {

    @Test
    fun opensForActivePhonePlaybackWhenNoRecentLaunchExists() {
        assertTrue(
            shouldAutoOpenWearNowPlaying(
                isPlaying = true,
                sonosOwnsPlayback = false,
                nowMs = 60_000L,
                lastOpenedAtMs = 0L,
            ),
        )
    }

    @Test
    fun doesNotOpenWhenPlaybackIsPausedOrSonosOwnsOutput() {
        assertFalse(
            shouldAutoOpenWearNowPlaying(
                isPlaying = false,
                sonosOwnsPlayback = false,
                nowMs = 60_000L,
                lastOpenedAtMs = 0L,
            ),
        )
        assertFalse(
            shouldAutoOpenWearNowPlaying(
                isPlaying = true,
                sonosOwnsPlayback = true,
                nowMs = 60_000L,
                lastOpenedAtMs = 0L,
            ),
        )
    }

    @Test
    fun throttlesRepeatedRemoteLaunches() {
        assertFalse(
            shouldAutoOpenWearNowPlaying(
                isPlaying = true,
                sonosOwnsPlayback = false,
                nowMs = 89_999L,
                lastOpenedAtMs = 60_000L,
            ),
        )
        assertTrue(
            shouldAutoOpenWearNowPlaying(
                isPlaying = true,
                sonosOwnsPlayback = false,
                nowMs = 90_000L,
                lastOpenedAtMs = 60_000L,
            ),
        )
    }
}
