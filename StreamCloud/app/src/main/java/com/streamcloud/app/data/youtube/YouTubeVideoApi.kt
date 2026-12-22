package com.streamcloud.app.data.youtube

import com.streamcloud.app.data.newpipe.NewPipeRepository
import com.streamcloud.app.data.newpipe.PipePipeDownloader
import com.streamcloud.app.data.newpipe.StreamMeta
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.newpipe.YouTubeVideoSection
import com.streamcloud.app.data.ytmusic.YouTubeFeedPage
import com.streamcloud.app.data.ytmusic.YouTubeHomeRepository
import com.streamcloud.app.data.ytmusic.YouTubeSubscribedChannel
import com.streamcloud.app.data.ytmusic.YtPlayerUtils

/**
 * Video-only entry point for regular YouTube screens.
 *
 * Feed and player requests use StreamCloud's existing InnerTube implementation, with the
 * maintained extractor fallback retained for streams that InnerTube cannot resolve. Music
 * playback continues to call its existing repositories directly.
 */
object YouTubeVideoApi {
    suspend fun home(cookie: String): YouTubeFeedPage =
        YouTubeHomeRepository.home(cookie)

    suspend fun subscriptions(cookie: String): YouTubeFeedPage =
        YouTubeHomeRepository.subscriptions(cookie)

    suspend fun subscriptionChannels(cookie: String): List<YouTubeSubscribedChannel> =
        YouTubeHomeRepository.subscriptionChannels(cookie)

    suspend fun shorts(cookie: String): YouTubeFeedPage =
        YouTubeHomeRepository.shorts(cookie)

    suspend fun history(cookie: String): YouTubeFeedPage =
        YouTubeHomeRepository.history(cookie)

    suspend fun watchLater(cookie: String): YouTubeFeedPage =
        YouTubeHomeRepository.watchLater(cookie)

    suspend fun likedVideos(cookie: String): YouTubeFeedPage =
        YouTubeHomeRepository.likedVideos(cookie)

    suspend fun library(cookie: String): YouTubeFeedPage =
        YouTubeHomeRepository.library(cookie)

    suspend fun channel(cookie: String, channelId: String): YouTubeFeedPage =
        YouTubeHomeRepository.channel(cookie, channelId)

    suspend fun playlist(cookie: String, playlistId: String): YouTubeFeedPage =
        YouTubeHomeRepository.playlist(cookie, playlistId)

    suspend fun searchPage(
        cookie: String,
        query: String,
        params: String? = null,
    ): YouTubeFeedPage =
        YouTubeHomeRepository.searchVideos(cookie, query, params)

    suspend fun continueFeed(
        cookie: String,
        token: String,
        endpoint: String,
    ): YouTubeFeedPage =
        YouTubeHomeRepository.continueFeed(cookie, token, endpoint)

    suspend fun continueShorts(
        cookie: String,
        token: String,
        endpoint: String,
    ): YouTubeFeedPage =
        YouTubeHomeRepository.continueShorts(cookie, token, endpoint)

    fun preferAccountFeed(
        primary: YouTubeFeedPage,
        fallback: YouTubeFeedPage?,
    ): YouTubeFeedPage =
        YouTubeHomeRepository.preferAccountFeed(primary, fallback)

    fun isPlaceholderCreator(name: String): Boolean =
        YouTubeHomeRepository.isPlaceholderCreator(name)

    fun preferredThumbnail(videoId: String): String? =
        YouTubeHomeRepository.preferredVideoThumbnail(videoId)

    suspend fun search(query: String, cookie: String = ""): List<YtTrack> =
        NewPipeRepository.searchYouTubeVideos(query, cookie)

    suspend fun browse(cookie: String = ""): List<YouTubeVideoSection> =
        NewPipeRepository.browseYouTubeVideos(cookie)

    suspend fun searchSuggestions(query: String): List<String> =
        NewPipeRepository.searchSuggestions(query)

    suspend fun fetchMetadata(
        videoId: String,
        includeRelatedVideos: Boolean = false,
    ): StreamMeta =
        NewPipeRepository.fetchStreamMeta(videoId, includeRelatedVideos)

    suspend fun resolveMuxedStream(url: String): NewPipeRepository.ExtractedVideoStream? =
        NewPipeRepository.resolveVerifiedMuxedVideoStream(url)

    suspend fun resolveWatchStream(
        watchUrl: String,
        videoId: String?,
    ): NewPipeRepository.ExtractedVideoStream? =
        NewPipeRepository.resolveVerifiedDashManifest(watchUrl)
            ?: videoId?.let { id ->
                YtPlayerUtils.resolveVideoStream(id, requireAudioTrack = true)
                    .takeIf { it.hasAudioTrack }
                    ?.let { result ->
                        result.url?.let { url ->
                            NewPipeRepository.ExtractedVideoStream(
                                url = url,
                                resolverLabel = "INNERTUBE",
                                userAgent = result.userAgent ?: PipePipeDownloader.PLAYBACK_USER_AGENT,
                                audioUrl = result.audioUrl,
                            )
                        }
                    }
            }
            ?: NewPipeRepository.resolveVerifiedMuxedVideoStream(watchUrl)
}
