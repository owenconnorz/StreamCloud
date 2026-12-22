@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.streamcloud.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.newpipe.NewPipeRepository
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.ytmusic.YouTubeHomeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private const val PREVIEW_START_DELAY_MS = 650L
private const val PREVIEW_MAX_DURATION_MS = 7_000L

@Composable
internal fun YouTubeFeedVideoPreview(
    track: YtTrack,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    val settings = remember(context) { ServiceLocator.get(context).settings }
    val previewsEnabled by settings.youtubeFeedPreviews.collectAsState(initial = true)
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState == Lifecycle.State.RESUMED)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (active && previewsEnabled && isResumed) {
        ActiveYouTubeFeedPreview(track = track, modifier = modifier)
    } else {
        YouTubeFeedThumbnail(track = track, modifier = modifier)
    }
}

@Composable
internal fun YouTubeFeedThumbnail(
    track: YtTrack,
    modifier: Modifier = Modifier,
) {
    val candidates = remember(track.url, track.thumbnail) {
        val videoId = track.url.substringAfter("v=", "").substringBefore('&')
        buildList {
            YouTubeHomeRepository.preferredVideoThumbnail(videoId)?.let(::add)
            if (videoId.matches(Regex("[A-Za-z0-9_-]{11}"))) {
                add("https://i.ytimg.com/vi/$videoId/hqdefault.jpg")
            }
            track.thumbnail?.takeIf(String::isNotBlank)?.let(::add)
        }.distinct()
    }
    var candidateIndex by remember(candidates) { mutableStateOf(0) }

    AsyncImage(
        model = candidates.getOrNull(candidateIndex),
        contentDescription = track.title,
        modifier = modifier,
        contentScale = ContentScale.Crop,
        onError = {
            if (candidateIndex < candidates.lastIndex) candidateIndex++
        },
    )
}

@Composable
private fun ActiveYouTubeFeedPreview(
    track: YtTrack,
    modifier: Modifier,
) {
    val context = LocalContext.current.applicationContext
    var player by remember(track.url) { mutableStateOf<ExoPlayer?>(null) }
    var hasRenderedFrame by remember(track.url) { mutableStateOf(false) }
    var previewFinished by remember(track.url) { mutableStateOf(false) }

    LaunchedEffect(track.url) {
        delay(PREVIEW_START_DELAY_MS)
        try {
            val stream = NewPipeRepository.resolveVerifiedMuxedVideoStream(track.url)
            if (stream != null && !previewFinished) {
                val requestHeaders = mapOf("User-Agent" to stream.userAgent)
                val dataSourceFactory = DefaultHttpDataSource.Factory()
                    .setUserAgent(stream.userAgent)
                    .setDefaultRequestProperties(requestHeaders - "User-Agent")
                player = ExoPlayer.Builder(context)
                    .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                    .build()
                    .apply {
                        volume = 0f
                        repeatMode = Player.REPEAT_MODE_OFF
                        setMediaItem(MediaItem.fromUri(stream.url))
                        playWhenReady = true
                        prepare()
                    }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the poster when a preview stream cannot be resolved.
        }
    }

    LaunchedEffect(player) {
        val activePlayer = player ?: return@LaunchedEffect
        delay(PREVIEW_MAX_DURATION_MS)
        if (player === activePlayer) {
            previewFinished = true
            player = null
        }
    }

    DisposableEffect(player) {
        val activePlayer = player
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                hasRenderedFrame = true
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && player === activePlayer) {
                    previewFinished = true
                    player = null
                }
            }
        }
        activePlayer?.addListener(listener)
        onDispose {
            activePlayer?.removeListener(listener)
            activePlayer?.release()
        }
    }

    Box(modifier) {
        player?.let { activePlayer ->
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        keepScreenOn = false
                        player = activePlayer
                    }
                },
                update = { view ->
                    if (view.player !== activePlayer) view.player = activePlayer
                },
                onRelease = { view -> view.player = null },
            )
        }
        if (player == null || !hasRenderedFrame) {
            YouTubeFeedThumbnail(track = track, modifier = Modifier.fillMaxSize())
        }
    }
}
