package com.streamcloud.app.data.ytmusic

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class YouTubeVideoOpenRequest(
    val videoId: String,
    val title: String,
    val uploader: String,
) {
    fun playerRoute(): String? {
        if (!videoId.matches(VIDEO_ID_PATTERN)) return null
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        val encodedUrl = URLEncoder.encode(watchUrl, StandardCharsets.UTF_8.name())
        val encodedTitle = URLEncoder.encode(title, StandardCharsets.UTF_8.name())
        val encodedUploader = URLEncoder.encode(uploader, StandardCharsets.UTF_8.name())
        return "player/youtube/$encodedUrl/$encodedTitle?uploader=$encodedUploader"
    }

    companion object {
        const val ACTION_OPEN_FROM_UPLOAD_NOTIFICATION =
            "com.streamcloud.app.action.OPEN_YOUTUBE_UPLOAD"
        const val EXTRA_VIDEO_ID = "com.streamcloud.app.extra.YOUTUBE_VIDEO_ID"
        const val EXTRA_TITLE = "com.streamcloud.app.extra.YOUTUBE_VIDEO_TITLE"
        const val EXTRA_UPLOADER = "com.streamcloud.app.extra.YOUTUBE_VIDEO_UPLOADER"

        private val VIDEO_ID_PATTERN = Regex("[A-Za-z0-9_-]{11}")
    }
}
