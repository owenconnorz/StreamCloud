package com.streamcloud.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeVideoGesturePolicyTest {
    @Test
    fun doubleTapOnLeftSeeksBackwardTenSeconds() {
        assertEquals(-10_000L, youtubeDoubleTapSeekDelta(tapX = 100f, videoWidth = 1_000f))
    }

    @Test
    fun doubleTapOnRightSeeksForwardTenSeconds() {
        assertEquals(10_000L, youtubeDoubleTapSeekDelta(tapX = 900f, videoWidth = 1_000f))
    }

    @Test
    fun invalidVideoWidthDoesNotSeek() {
        assertNull(youtubeDoubleTapSeekDelta(tapX = 10f, videoWidth = 0f))
    }

    @Test
    fun pinchInZoomsAndPinchOutRestoresFit() {
        assertEquals(true, youtubeZoomedForScale(currentlyZoomed = false, gestureScale = 1.1f))
        assertEquals(false, youtubeZoomedForScale(currentlyZoomed = true, gestureScale = 0.9f))
        assertEquals(true, youtubeZoomedForScale(currentlyZoomed = true, gestureScale = 1f))
    }
}
