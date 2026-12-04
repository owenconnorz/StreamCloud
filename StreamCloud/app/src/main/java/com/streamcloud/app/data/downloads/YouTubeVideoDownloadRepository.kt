package com.streamcloud.app.data.downloads

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.streamcloud.app.data.newpipe.NewPipeDownloader
import com.streamcloud.app.data.newpipe.NewPipeRepository
import com.streamcloud.app.data.newpipe.YtTrack
import kotlinx.coroutines.CancellationException

data class YouTubeVideoDownloadResult(
    val success: Boolean,
    val message: String,
    val downloadId: Long? = null,
)

object YouTubeVideoDownloadRepository {
    suspend fun enqueue(
        context: Context,
        track: YtTrack,
        cookie: String,
    ): YouTubeVideoDownloadResult {
        val videoId = track.url.substringAfter("v=", "").substringBefore('&')
        if (!videoId.matches(Regex("[A-Za-z0-9_-]{11}"))) {
            return YouTubeVideoDownloadResult(false, "This YouTube video link is invalid.")
        }
        return try {
            NewPipeDownloader.instance.ytMusicCookie = cookie
            val stream = NewPipeRepository.resolveVerifiedMuxedVideoStream(track.url)
                ?: return YouTubeVideoDownloadResult(false, "YouTube did not provide a downloadable video stream.")
            val streamUri = runCatching { Uri.parse(stream.url) }.getOrNull()
                ?: return YouTubeVideoDownloadResult(false, "The video download link is invalid.")
            val host = streamUri.host.orEmpty()
            if (streamUri.scheme != "https" ||
                (host != "googlevideo.com" && !host.endsWith(".googlevideo.com"))
            ) {
                return YouTubeVideoDownloadResult(false, "YouTube returned an unsupported download host.")
            }
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                ?: return YouTubeVideoDownloadResult(false, "Android downloads are unavailable on this device.")
            val request = DownloadManager.Request(streamUri)
                .setTitle(track.title.ifBlank { "YouTube video" })
                .setDescription("Downloading video")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_MOVIES,
                    "StreamCloud/YouTube/${safeFileName(track.title, videoId)}.${safeExtension(stream.container)}",
                )
                .addRequestHeader("User-Agent", stream.userAgent)
                .addRequestHeader("Accept", "*/*")
            val id = manager.enqueue(request)
            YouTubeVideoDownloadResult(true, "Download queued. Android will show its progress.", id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SecurityException) {
            YouTubeVideoDownloadResult(false, "Android couldn't save this video to Movies.")
        } catch (error: Exception) {
            YouTubeVideoDownloadResult(
                false,
                error.message?.takeIf(String::isNotBlank) ?: "YouTube couldn't start this download.",
            )
        }
    }

    private fun safeFileName(title: String, fallback: String): String =
        title.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim('.',' ')
            .take(100)
            .ifBlank { fallback }

    private fun safeExtension(container: String?): String =
        container?.lowercase()?.takeIf { it in setOf("mp4", "webm", "mkv", "3gp") } ?: "mp4"
}
