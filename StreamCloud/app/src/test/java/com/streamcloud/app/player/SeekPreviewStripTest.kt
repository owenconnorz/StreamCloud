package com.streamcloud.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekPreviewStripTest {
    @Test
    fun previewWindowContainsAtMostFiveOrderedUniquePositions() {
        val positions = seekPreviewPositions(
            durationMs = 2 * 60 * 60_000L,
            centerPositionMs = 60 * 60_000L,
        )

        assertEquals(MAX_SEEK_PREVIEW_FRAME_COUNT, positions.size)
        assertEquals(positions.sorted(), positions)
        assertEquals(positions.size, positions.distinct().size)
        assertTrue(positions.all { it in 0L until 2 * 60 * 60_000L })
    }

    @Test
    fun shortMediaDoesNotCreateDuplicateOrOutOfRangePositions() {
        val positions = seekPreviewPositions(
            durationMs = 8_000L,
            centerPositionMs = 7_500L,
        )

        assertTrue(positions.size <= MAX_SEEK_PREVIEW_FRAME_COUNT)
        assertEquals(positions.size, positions.distinct().size)
        assertTrue(positions.all { it in 0L until 8_000L })
    }
}
