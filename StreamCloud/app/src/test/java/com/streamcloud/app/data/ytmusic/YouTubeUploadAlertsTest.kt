package com.streamcloud.app.data.ytmusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeUploadAlertsTest {
    @Test
    fun firstScanSeedsExistingUploadsWithoutAlerting() {
        val latest = listOf(
            video("newest"),
            video("older"),
        )

        assertEquals(emptyList<YouTubeUploadAlertVideo>(), findNewYouTubeUploads(emptyList(), latest))
        assertEquals(listOf("newest", "older"), mergeSeenYouTubeUploadIds(emptyList(), latest))
    }

    @Test
    fun uploadAfterAnEmptyBaselineIsStillDetected() {
        val latest = listOf(video("abcdefghijk"))

        assertEquals(
            latest,
            findNewYouTubeUploads(
                previouslySeenIds = emptyList(),
                latestFirst = latest,
                hasSeededBaseline = true,
            ),
        )
    }

    @Test
    fun laterScansOnlyReturnVideosNotPreviouslySeen() {
        val latest = listOf(
            video("new"),
            video("known"),
            video("also-known"),
        )

        assertEquals(
            listOf(video("new")),
            findNewYouTubeUploads(listOf("known", "also-known"), latest),
        )
    }

    @Test
    fun seenHistoryKeepsNewestIdsAndRemovesDuplicates() {
        val previous = (1..40).map { "old$it" }
        val latest = listOf(video("fresh"), video("old1"))

        assertEquals(
            listOf("fresh", "old1", "old2", "old3"),
            mergeSeenYouTubeUploadIds(previous, latest).take(4),
        )
        assertEquals(40, mergeSeenYouTubeUploadIds(previous, latest).size)
    }

    @Test
    fun missingThumbnailFallsBackToYouTubeVideoArtwork() {
        assertEquals(
            "https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg",
            defaultYouTubeUploadThumbnailUrl("abcdefghijk"),
        )
        assertNull(defaultYouTubeUploadThumbnailUrl("not-a-video-id"))
    }

    @Test
    fun notificationThumbnailOnlyLoadsFromSecureYouTubeImageHosts() {
        assertTrue(isYouTubeUploadThumbnailUrl("https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg"))
        assertFalse(isYouTubeUploadThumbnailUrl("http://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg"))
        assertFalse(isYouTubeUploadThumbnailUrl("https://ytimg.com.attacker.test/image.jpg"))
        assertFalse(isYouTubeUploadThumbnailUrl("https://example.com/image.jpg"))
    }

    @Test
    fun notificationVideosRouteIntoTheInAppPlayerWithEncodedMetadata() {
        assertEquals(
            "player/youtube/https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3Dabcdefghijk/A+song+%26+story?uploader=Channel%2FName",
            YouTubeVideoOpenRequest(
                videoId = "abcdefghijk",
                title = "A song & story",
                uploader = "Channel/Name",
            ).playerRoute(),
        )
    }

    @Test
    fun notificationRouteRejectsInvalidVideoIds() {
        assertNull(
            YouTubeVideoOpenRequest(
                videoId = "not-a-video-id",
                title = "Video",
                uploader = "Channel",
            ).playerRoute(),
        )
    }

    private fun video(id: String) = YouTubeUploadAlertVideo(
        videoId = id,
        title = "Video $id",
        url = "https://www.youtube.com/watch?v=$id",
    )
}
