package com.streamcloud.app.ui.screens

import android.app.Activity
import android.Manifest
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import androidx.core.content.ContextCompat
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.cast.CastButton
import com.streamcloud.app.data.downloads.YouTubeVideoDownloadRepository
import com.streamcloud.app.data.newpipe.NewPipeRepository
import com.streamcloud.app.data.newpipe.PipePipeDownloader
import com.streamcloud.app.data.newpipe.StreamMeta
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.ytmusic.YouTubeComment
import com.streamcloud.app.data.ytmusic.YouTubeCommentsPage
import com.streamcloud.app.data.ytmusic.YouTubeCommentsRepository
import com.streamcloud.app.data.ytmusic.YouTubeActionsRepository
import com.streamcloud.app.data.ytmusic.YouTubeHomeRepository
import com.streamcloud.app.data.ytmusic.YouTubeUploadAlertMode
import com.streamcloud.app.data.ytmusic.YouTubeUploadAlertWorker
import com.streamcloud.app.data.ytmusic.YouTubeUploadAlerts
import com.streamcloud.app.data.ytmusic.YouTubeVideoRating
import com.streamcloud.app.data.ytmusic.YtPlayerUtils
import com.streamcloud.app.ui.icons.AppIcons
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import kotlin.math.hypot
import com.streamcloud.app.ui.theme.tvFocusBorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val WatchBackground = Color(0xFF0F0F0F)
private val WatchSurface = Color(0xFF212121)
private val WatchText = Color(0xFFF1F1F1)
private val WatchMuted = Color(0xFFAAAAAA)
private val WatchRed = Color(0xFFFF0033)

@OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun YouTubeWatchPage(
    watchUrl: String,
    title: String,
    uploader: String,
    onBack: () -> Unit,
    onPlayRelated: (YtTrack) -> Unit,
    allowMiniPlayer: Boolean,
    miniPlayerSession: YouTubeMiniPlayerSession?,
    onSessionAvailable: (YouTubeMiniPlayerSession) -> Unit,
    onSessionReleased: (YouTubeMiniPlayerSession) -> Unit,
    onMinimize: (YouTubeMiniPlayerSession) -> Unit,
) {
    val context = LocalContext.current
    val isTv = LocalUiFormFactor.current == UiFormFactor.Tv
    val activity = remember(context) {
        generateSequence(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>()
            .firstOrNull()
    }
    val services = remember(context) { ServiceLocator.get(context) }
    val cookie by services.settings.ytMusicCookie.collectAsState(initial = "")
    val defaultYouTubePlaybackSpeed by services.settings.youtubePlaybackSpeed.collectAsState(initial = "1.0")
    val accountId by services.settings.activeYtMusicAccountId.collectAsState(initial = null)
    val videoId = remember(watchUrl) {
        watchUrl.substringAfter("v=", "").substringBefore('&')
            .takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    }
    val scope = rememberCoroutineScope()
    val reusableSession = miniPlayerSession?.takeIf { it.watchUrl == watchUrl }
    var stream by remember(watchUrl) {
        mutableStateOf(reusableSession?.stream)
    }
    var streamError by remember(watchUrl) { mutableStateOf<String?>(null) }
    var retry by remember(watchUrl) { mutableStateOf(0) }
    var metadata by remember(videoId) { mutableStateOf<StreamMeta?>(null) }
    var commentsPage by remember(videoId) { mutableStateOf(YouTubeCommentsPage()) }
    var commentsLoading by remember(videoId) { mutableStateOf(true) }
    var commentsLoadingMore by remember { mutableStateOf(false) }
    var showAllComments by remember { mutableStateOf(false) }
    var commentsRetry by remember(videoId) { mutableStateOf(0) }
    var playbackError by remember(stream?.url) { mutableStateOf<String?>(null) }
    var isMinimizing by remember(watchUrl) { mutableStateOf(false) }
    var showDescriptionSheet by remember(videoId) { mutableStateOf(false) }
    var videoRating by remember(videoId) { mutableStateOf<YouTubeVideoRating?>(null) }
    var videoActionPending by remember(videoId) { mutableStateOf(false) }
    var actionMessage by remember(videoId) { mutableStateOf<String?>(null) }
    var savedToWatchLater by remember(videoId) { mutableStateOf(false) }
    var subscribed by remember(metadata?.uploaderUrl, videoId) { mutableStateOf<Boolean?>(null) }
    var subscriptionLoading by remember(metadata?.uploaderUrl, videoId) { mutableStateOf(false) }
    var notificationMode by remember { mutableStateOf(YouTubeUploadAlertMode.Personalised) }
    var showNotificationOptions by remember { mutableStateOf(false) }
    val uploaderChannelId = remember(metadata?.uploaderUrl) {
        metadata?.uploaderUrl
            ?.substringAfter("/channel/", "")
            ?.substringBefore('/')
            ?.substringBefore('?')
            ?.takeIf { it.startsWith("UC") }
    }
    var selectedRelatedFilter by remember(videoId) { mutableStateOf("All") }
    var speedMenuExpanded by remember(videoId) { mutableStateOf(false) }
    var qualityMenuExpanded by remember(videoId) { mutableStateOf(false) }
    var audioMenuExpanded by remember(videoId) { mutableStateOf(false) }
    var captionsMenuExpanded by remember(videoId) { mutableStateOf(false) }
    var settingsMenuExpanded by remember(videoId) { mutableStateOf(false) }
    var castDialogVisible by remember(videoId) { mutableStateOf(false) }
    var controlsVisible by remember(watchUrl) { mutableStateOf(true) }
    var controlsRevision by remember(watchUrl) { mutableStateOf(0) }
    var isFullscreen by remember(watchUrl) { mutableStateOf(false) }
    var isVideoZoomed by remember(watchUrl) { mutableStateOf(false) }
    var touchSeekDirection by remember(watchUrl) { mutableStateOf(0) }
    var touchSeekFeedbackRevision by remember(watchUrl) { mutableStateOf(0) }
    val originalOrientation = remember(activity) { activity?.requestedOrientation }
    LaunchedEffect(activity, isFullscreen) {
        activity?.requestedOrientation = if (isFullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            originalOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        if (!isFullscreen) isVideoZoomed = false
    }
    LaunchedEffect(touchSeekFeedbackRevision) {
        if (touchSeekFeedbackRevision == 0) return@LaunchedEffect
        delay(650)
        touchSeekDirection = 0
    }
    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation =
                originalOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    var isScrubbing by remember(watchUrl) { mutableStateOf(false) }
    var sliderProgress by remember(watchUrl) { mutableStateOf(0f) }
    var controlPositionMs by remember(watchUrl) { mutableStateOf(0L) }
    var controlDurationMs by remember(watchUrl) { mutableStateOf(0L) }
    var playbackSpeed by remember(videoId, defaultYouTubePlaybackSpeed) {
        mutableStateOf(defaultYouTubePlaybackSpeed.toFloatOrNull()?.coerceIn(0.5f, 2f) ?: 1f)
    }
    var pendingVideoDownload by remember(watchUrl) { mutableStateOf(false) }
    var videoDownloadPending by remember(watchUrl) { mutableStateOf(false) }
    val tvPlayFocusRequester = remember(watchUrl) { FocusRequester() }

    fun enqueueVideoDownload() {
        scope.launch {
            videoDownloadPending = true
            val track = YtTrack(
                title = title,
                uploader = uploader,
                durationSec = 0L,
                url = watchUrl,
                thumbnail = null,
                isVideo = true,
            )
            val result = YouTubeVideoDownloadRepository.enqueue(context, track, cookie)
            actionMessage = result.message
            videoDownloadPending = false
        }
    }

    val downloadPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val shouldStart = pendingVideoDownload
        pendingVideoDownload = false
        if (granted && shouldStart) enqueueVideoDownload()
        else if (shouldStart) actionMessage = "Storage permission is needed to save video downloads."
    }

    fun requestVideoDownload() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingVideoDownload = true
            downloadPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            enqueueVideoDownload()
        }
    }

    fun openExternalLink(rawUrl: String) {
        val uri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull()
        if (
            uri != null &&
            uri.scheme?.lowercase(Locale.ROOT) in setOf("http", "https") &&
            !uri.host.isNullOrBlank()
        ) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE),
                )
            }.onFailure {
                actionMessage = "Couldn't open that link."
            }
        }
    }

    fun shareVideo() {
        context.startActivity(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, watchUrl)
            }.let { Intent.createChooser(it, "Share video") },
        )
    }

    LaunchedEffect(watchUrl, retry, reusableSession?.player) {
        if (reusableSession != null) {
            stream = reusableSession.stream
            streamError = null
            return@LaunchedEffect
        }
        stream = null
        streamError = null
        streamError = try {
            stream = NewPipeRepository.resolveVerifiedDashManifest(watchUrl)
                ?: run {
                    val playerResult = videoId?.let {
                        YtPlayerUtils.resolveVideoStream(it, requireAudioTrack = true)
                    }
                    val playerStream = playerResult
                        ?.takeIf { it.hasAudioTrack }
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
                    playerStream ?: NewPipeRepository.resolveVerifiedMuxedVideoStream(watchUrl)
                }
                ?: throw IllegalStateException("YouTube couldn't prepare a playable video stream.")
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            failure.message ?: "YouTube couldn't prepare a playable video stream."
        }
    }

    LaunchedEffect(videoId) {
        if (videoId == null) return@LaunchedEffect
        metadata = runCatching {
            NewPipeRepository.fetchStreamMeta(videoId, includeRelatedVideos = true)
        }.getOrNull()
    }

    LaunchedEffect(cookie, uploaderChannelId) {
        subscribed = null
        subscriptionLoading = cookie.isNotBlank() && uploaderChannelId != null
        if (cookie.isBlank() || uploaderChannelId == null) return@LaunchedEffect
        try {
            subscribed = YouTubeActionsRepository.isSubscribed(cookie, uploaderChannelId)
        } finally {
            subscriptionLoading = false
        }
    }

    LaunchedEffect(accountId, uploaderChannelId) {
        val channelId = uploaderChannelId ?: return@LaunchedEffect
        notificationMode = YouTubeUploadAlerts.mode(
            context,
            accountId.orEmpty().ifBlank { "legacy" },
            channelId,
        )
    }

    LaunchedEffect(videoId, cookie, commentsRetry) {
        if (videoId == null) {
            commentsLoading = false
            commentsPage = YouTubeCommentsPage(
                failureReason = "Comments couldn't be loaded because this video URL is invalid.",
            )
            return@LaunchedEffect
        }
        commentsLoading = true
        commentsPage = YouTubeCommentsPage()
        commentsPage = YouTubeCommentsRepository.load(videoId, cookie)
        commentsLoading = false
    }

    val activeStream = stream
    val player = remember(
        reusableSession?.player,
        activeStream?.url,
        activeStream?.audioUrl,
        activeStream?.userAgent,
    ) {
        reusableSession?.player ?: activeStream?.let { resolved ->
            val requestHeaders = mapOf("User-Agent" to resolved.userAgent)
            val httpFactory = DefaultHttpDataSource.Factory()
                .setUserAgent(resolved.userAgent)
                .setDefaultRequestProperties(requestHeaders - "User-Agent")
            val mediaSourceFactory = DefaultMediaSourceFactory(httpFactory)
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(mediaSourceFactory)
                .build()
                .apply {
                    val mediaItem = if (resolved.isDashManifest) {
                        MediaItem.Builder()
                            .setUri(resolved.url)
                            .setMimeType(MimeTypes.APPLICATION_MPD)
                            .build()
                    } else {
                        MediaItem.fromUri(resolved.url)
                    }
                    val mediaSource = resolved.audioUrl?.let { audioUrl ->
                        val videoItem = MediaItem.Builder()
                            .setUri(resolved.url)
                            .setMimeType(MimeTypes.VIDEO_MP4)
                            .build()
                        val audioItem = MediaItem.Builder()
                            .setUri(audioUrl)
                            .setMimeType(MimeTypes.AUDIO_MP4)
                            .build()
                        MergingMediaSource(
                            mediaSourceFactory.createMediaSource(videoItem),
                            mediaSourceFactory.createMediaSource(audioItem),
                        )
                    } ?: mediaSourceFactory.createMediaSource(mediaItem)
                    setMediaSource(mediaSource)
                    playWhenReady = true
                    prepare()
                }
        }
    }
    var playerIsPlaying by remember(player) { mutableStateOf(player?.isPlaying == true) }
    val videoTrackOptions = player?.currentTracks?.groups.orEmpty()
        .filter { it.type == C.TRACK_TYPE_VIDEO }
        .flatMap { group ->
            (0 until group.mediaTrackGroup.length).map { index -> group to index }
        }
        .distinctBy { (group, index) -> group.mediaTrackGroup.getFormat(index).height }
        .sortedByDescending { (group, index) -> group.mediaTrackGroup.getFormat(index).height }
    val audioTrackOptions = player?.currentTracks?.groups.orEmpty()
        .filter { it.type == C.TRACK_TYPE_AUDIO }
        .flatMap { group ->
            (0 until group.mediaTrackGroup.length).map { index -> group to index }
        }
    val captionTrackOptions = player?.currentTracks?.groups.orEmpty()
        .filter { it.type == C.TRACK_TYPE_TEXT }
        .flatMap { group ->
            (0 until group.mediaTrackGroup.length).map { index -> group to index }
        }
    val qualityLabel = player?.videoFormat?.height
        ?.takeIf { it > 0 }
        ?.let { "${it}p" }
        ?: "Auto"

    fun revealControls() {
        controlsVisible = true
        controlsRevision++
    }

    fun seekBy(deltaMs: Long) {
        val duration = player?.duration ?: return
        if (duration <= 0L || duration == C.TIME_UNSET) return
        player.seekTo((player.currentPosition + deltaMs).coerceIn(0L, duration))
        revealControls()
    }

    fun rateVideo(target: YouTubeVideoRating) {
        val id = videoId ?: return
        if (cookie.isBlank()) {
            actionMessage = "Sign in to your YouTube account to rate this video."
            return
        }
        if (videoActionPending) return
        val current = videoRating
        val requested = if (current == target) YouTubeVideoRating.None else target
        scope.launch {
            videoActionPending = true
            val result = if (requested == YouTubeVideoRating.None) {
                YouTubeActionsRepository.removeVideoRating(cookie, id, target)
            } else {
                YouTubeActionsRepository.rateVideo(cookie, id, requested)
            }
            if (result.success) videoRating = requested
            actionMessage = result.message
            videoActionPending = false
        }
    }

    fun toggleWatchLater() {
        val id = videoId ?: return
        if (cookie.isBlank()) {
            actionMessage = "Sign in to save this video to Watch Later."
            return
        }
        if (videoActionPending) return
        scope.launch {
            videoActionPending = true
            val shouldSave = !savedToWatchLater
            val result = if (shouldSave) {
                YouTubeActionsRepository.saveToWatchLater(cookie, id)
            } else {
                YouTubeActionsRepository.removeFromWatchLater(cookie, id)
            }
            if (result.success) savedToWatchLater = shouldSave
            actionMessage = result.message
                ?: if (result.success) {
                    if (shouldSave) "Saved to Watch Later." else "Removed from Watch Later."
                } else {
                    null
                }
            videoActionPending = false
        }
    }

    LaunchedEffect(player) {
        val activePlayer = player ?: return@LaunchedEffect
        while (true) {
            val duration = activePlayer.duration
            if (duration > 0L && duration != C.TIME_UNSET) {
                controlDurationMs = duration
                if (!isScrubbing) {
                    controlPositionMs = activePlayer.currentPosition.coerceIn(0L, duration)
                    sliderProgress = controlPositionMs.toFloat() / duration
                }
            }
            delay(250)
        }
    }
    LaunchedEffect(
        controlsVisible,
        playerIsPlaying,
        isScrubbing,
        controlsRevision,
        speedMenuExpanded,
        qualityMenuExpanded,
        audioMenuExpanded,
        captionsMenuExpanded,
        settingsMenuExpanded,
    ) {
        if (!isTv && controlsVisible && playerIsPlaying && !isScrubbing &&
            !speedMenuExpanded && !qualityMenuExpanded && !audioMenuExpanded &&
            !captionsMenuExpanded && !settingsMenuExpanded
        ) {
            delay(4_000)
            controlsVisible = false
        }
    }
    LaunchedEffect(isTv, player, streamError) {
        if (!isTv || (player == null && streamError == null)) return@LaunchedEffect
        repeat(10) {
            delay(180L)
            if (runCatching { tvPlayFocusRequester.requestFocus() }.getOrDefault(false)) {
                return@LaunchedEffect
            }
        }
    }
    LaunchedEffect(player, playbackSpeed) {
        player?.playbackParameters = PlaybackParameters(playbackSpeed)
    }
    val playerSession = remember(player, watchUrl, activeStream, reusableSession) {
        when {
            player == null || activeStream == null -> null
            reusableSession?.player === player -> reusableSession
            else -> YouTubeMiniPlayerSession(
                watchUrl = watchUrl,
                title = title,
                uploader = uploader,
                stream = activeStream,
                player = player,
            )
        }
    }
    val minimizingCurrentPlayer by rememberUpdatedState(isMinimizing)
    val releaseSession by rememberUpdatedState(onSessionReleased)
    fun minimizeVideo() {
        val session = playerSession
        if (allowMiniPlayer && session != null) {
            isMinimizing = true
            onMinimize(session)
        } else {
            onBack()
        }
    }

    BackHandler {
        if (isFullscreen) isFullscreen = false else minimizeVideo()
    }

    LaunchedEffect(playerSession) {
        playerSession?.let(onSessionAvailable)
    }
    DisposableEffect(player, playerSession) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playerIsPlaying = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                playerIsPlaying = player?.isPlaying == true
            }

            override fun onPlayerError(error: PlaybackException) {
                playbackError = error.message ?: "Playback stopped unexpectedly."
            }
        }
        player?.addListener(listener)
        onDispose {
            player?.removeListener(listener)
            if (!minimizingCurrentPlayer) playerSession?.let(releaseSession)
        }
    }

    val displayUploader = metadata?.uploaderName
        ?.takeIf(String::isNotBlank)
        ?.takeUnless { YouTubeHomeRepository.isPlaceholderCreator(it) }
        ?: uploader.takeUnless { YouTubeHomeRepository.isPlaceholderCreator(it) }
        ?: "YouTube channel"
    val pageContentInsets = if (isFullscreen) Modifier else Modifier.statusBarsPadding()
    Box(Modifier.fillMaxSize().background(WatchBackground)) {
        if (isTv) {
            YouTubeTvWatchLayout(
                title = title,
                uploader = metadata?.uploaderName?.takeIf(String::isNotBlank) ?: uploader,
                viewCount = metadata?.viewCount ?: 0L,
                thumbnailUrl = videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" },
                player = player,
                streamError = streamError,
                playbackError = playbackError,
                playerIsPlaying = playerIsPlaying,
                controlPositionMs = controlPositionMs,
                controlDurationMs = controlDurationMs,
                sliderProgress = sliderProgress,
                videoActionPending = videoActionPending,
                videoDownloadPending = videoDownloadPending,
                savedToWatchLater = savedToWatchLater,
                videoRating = videoRating,
                relatedVideos = metadata?.relatedVideos.orEmpty()
                    .filterNot { it.url == watchUrl }
                    .take(10),
                playFocusRequester = tvPlayFocusRequester,
                onPlayToggle = {
                    if (playerIsPlaying) player?.pause() else player?.play()
                    revealControls()
                },
                onSeekBack = { seekBy(-10_000L) },
                onSeekForward = { seekBy(10_000L) },
                onProgressChange = { progress ->
                    isScrubbing = true
                    sliderProgress = progress
                    if (controlDurationMs > 0L) {
                        controlPositionMs = (progress * controlDurationMs).toLong()
                    }
                    revealControls()
                },
                onProgressFinished = {
                    if (controlDurationMs > 0L) {
                        player?.seekTo((sliderProgress * controlDurationMs).toLong())
                    }
                    isScrubbing = false
                },
                onDescription = { showDescriptionSheet = true },
                onLike = { rateVideo(YouTubeVideoRating.Like) },
                onDislike = { rateVideo(YouTubeVideoRating.Dislike) },
                onSave = ::toggleWatchLater,
                onDownload = ::requestVideoDownload,
                onMinimize = ::minimizeVideo,
                onRetry = { retry++ },
                onPlayRelated = onPlayRelated,
                actionMessage = actionMessage,
            )
        } else {
        if (videoId != null) {
            AsyncImage(
                model = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .then(pageContentInsets)
                    .graphicsLayer {
                        scaleX = 1.35f
                        scaleY = 1.35f
                    }
                    .blur(58.dp),
                contentScale = ContentScale.Crop,
                alpha = 0.82f,
            )
        }
        Box(
            Modifier.fillMaxSize().then(pageContentInsets).background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.34f),
                        WatchBackground.copy(alpha = 0.66f),
                        WatchBackground.copy(alpha = 0.94f),
                    ),
                ),
            ),
        )
        Column(Modifier.fillMaxSize().then(pageContentInsets)) {
        val minimizeSwipeThresholdPx = with(LocalDensity.current) { 88.dp.toPx() }
        Box(
            (if (isFullscreen) {
                Modifier.weight(1f).fillMaxWidth().background(Color.Black)
            } else {
                Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
            }).pointerInput(allowMiniPlayer, isFullscreen, playerSession) {
                if (!allowMiniPlayer || isFullscreen) return@pointerInput
                var downwardDistance = 0f
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        downwardDistance = if (dragAmount > 0f) {
                            downwardDistance + dragAmount
                        } else {
                            0f
                        }
                        if (downwardDistance > 0f) change.consume()
                    },
                    onDragEnd = {
                        if (downwardDistance >= minimizeSwipeThresholdPx) minimizeVideo()
                    },
                    onDragCancel = { downwardDistance = 0f },
                )
            },
        ) {
            when {
                player != null -> {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { viewContext ->
                            PlayerView(viewContext).apply {
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setShutterBackgroundColor(android.graphics.Color.BLACK)
                                setBackgroundColor(android.graphics.Color.BLACK)
                            }
                        },
                        update = {
                            it.player = player
                            it.resizeMode = if (isFullscreen && isVideoZoomed) {
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            } else {
                                AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                        },
                        onRelease = { it.player = null },
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(controlsVisible, playerSession) {
                                detectTapGestures(
                                    onTap = {
                                        if (controlsVisible) controlsVisible = false else revealControls()
                                    },
                                    onDoubleTap = { position ->
                                        val seekDelta = youtubeDoubleTapSeekDelta(
                                            tapX = position.x,
                                            videoWidth = size.width.toFloat(),
                                        )
                                        if (seekDelta == null) {
                                            revealControls()
                                        } else {
                                            seekBy(seekDelta)
                                            touchSeekDirection = if (seekDelta < 0L) -1 else 1
                                            touchSeekFeedbackRevision += 1
                                        }
                                    },
                                )
                            }
                            .pointerInput(isFullscreen) {
                                if (!isFullscreen) return@pointerInput
                                awaitEachGesture {
                                    var gestureScale = 1f
                                    do {
                                        val event = awaitPointerEvent()
                                        val pointers = event.changes.filter { it.pressed }
                                        if (pointers.size >= 2) {
                                            val first = pointers[0]
                                            val second = pointers[1]
                                            val previousDistance = hypot(
                                                (first.previousPosition.x - second.previousPosition.x).toDouble(),
                                                (first.previousPosition.y - second.previousPosition.y).toDouble(),
                                            ).toFloat()
                                            val currentDistance = hypot(
                                                (first.position.x - second.position.x).toDouble(),
                                                (first.position.y - second.position.y).toDouble(),
                                            ).toFloat()
                                            if (previousDistance > 0f) {
                                                gestureScale *= currentDistance / previousDistance
                                                isVideoZoomed = youtubeZoomedForScale(
                                                    currentlyZoomed = isVideoZoomed,
                                                    gestureScale = gestureScale,
                                                )
                                            }
                                            event.changes.forEach { it.consume() }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            },
                    )
                    if (touchSeekDirection != 0) {
                        Row(
                            modifier = Modifier
                                .align(
                                    if (touchSeekDirection < 0) {
                                        Alignment.CenterStart
                                    } else {
                                        Alignment.CenterEnd
                                    },
                                )
                                .padding(horizontal = 28.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (touchSeekDirection < 0) {
                                    AppIcons.Filled.Replay10
                                } else {
                                    AppIcons.Filled.Forward10
                                },
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                            Text("10 sec", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (controlsVisible) {
                        Box(Modifier.fillMaxSize()) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(76.dp)
                                    .align(Alignment.TopCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                                        ),
                                    ),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                PlayerControlIconButton(
                                    image = AppIcons.Filled.ExpandMore,
                                    description = "Minimize video",
                                    onClick = ::minimizeVideo,
                                )
                                Box {
                                    PlayerControlIconButton(
                                        image = Icons.Filled.Headphones,
                                        description = "Audio tracks",
                                        onClick = {
                                            revealControls()
                                            audioMenuExpanded = true
                                        },
                                    )
                                    DropdownMenu(
                                        expanded = audioMenuExpanded,
                                        onDismissRequest = { audioMenuExpanded = false },
                                    ) {
                                        if (audioTrackOptions.size <= 1) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        if (audioTrackOptions.isEmpty()) "No audio tracks available"
                                                        else "No alternate audio tracks",
                                                    )
                                                },
                                                enabled = false,
                                                onClick = {},
                                            )
                                        } else {
                                            audioTrackOptions.forEachIndexed { index, (group, trackIndex) ->
                                                val format = group.mediaTrackGroup.getFormat(trackIndex)
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            format.label?.takeIf(String::isNotBlank)
                                                                ?: format.language?.takeIf(String::isNotBlank)
                                                                ?: "Audio ${index + 1}",
                                                        )
                                                    },
                                                    onClick = {
                                                        player.trackSelectionParameters =
                                                            player.trackSelectionParameters.buildUpon()
                                                                .setDisabledTrackTypes(emptySet())
                                                                .addOverride(
                                                                    TrackSelectionOverride(
                                                                        group.mediaTrackGroup,
                                                                        trackIndex,
                                                                    ),
                                                                )
                                                                .build()
                                                        audioMenuExpanded = false
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                CastButton(
                                    modifier = Modifier,
                                    tint = WatchText,
                                    showDialog = castDialogVisible,
                                    onShowDialogChange = { castDialogVisible = it },
                                )
                                Box {
                                    PlayerControlIconButton(
                                        image = AppIcons.Filled.ClosedCaption,
                                        description = "Captions",
                                        onClick = {
                                            revealControls()
                                            captionsMenuExpanded = true
                                        },
                                    )
                                    DropdownMenu(
                                        expanded = captionsMenuExpanded,
                                        onDismissRequest = { captionsMenuExpanded = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Off") },
                                            onClick = {
                                                player.trackSelectionParameters =
                                                    player.trackSelectionParameters.buildUpon()
                                                        .setDisabledTrackTypes(setOf(C.TRACK_TYPE_TEXT))
                                                        .build()
                                                captionsMenuExpanded = false
                                            },
                                        )
                                        if (captionTrackOptions.isEmpty()) {
                                            DropdownMenuItem(
                                                text = { Text("No captions available") },
                                                enabled = false,
                                                onClick = {},
                                            )
                                        } else {
                                            captionTrackOptions.forEachIndexed { index, (group, trackIndex) ->
                                                val format = group.mediaTrackGroup.getFormat(trackIndex)
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            format.label?.takeIf(String::isNotBlank)
                                                                ?: format.language?.takeIf(String::isNotBlank)
                                                                ?: "Caption ${index + 1}",
                                                        )
                                                    },
                                                    onClick = {
                                                        player.trackSelectionParameters =
                                                            player.trackSelectionParameters.buildUpon()
                                                                .setDisabledTrackTypes(emptySet())
                                                                .addOverride(
                                                                    TrackSelectionOverride(
                                                                        group.mediaTrackGroup,
                                                                        trackIndex,
                                                                    ),
                                                                )
                                                                .build()
                                                        captionsMenuExpanded = false
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                Box {
                                    PlayerControlIconButton(
                                        image = AppIcons.Filled.Settings,
                                        description = "Player settings",
                                        onClick = {
                                            revealControls()
                                            settingsMenuExpanded = true
                                        },
                                    )
                                    DropdownMenu(
                                        expanded = settingsMenuExpanded,
                                        onDismissRequest = { settingsMenuExpanded = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Playback speed · ${formatPlaybackSpeed(playbackSpeed)}") },
                                            onClick = {
                                                settingsMenuExpanded = false
                                                speedMenuExpanded = true
                                                revealControls()
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Quality · $qualityLabel") },
                                            onClick = {
                                                settingsMenuExpanded = false
                                                qualityMenuExpanded = true
                                                revealControls()
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Audio track") },
                                            onClick = {
                                                settingsMenuExpanded = false
                                                audioMenuExpanded = true
                                                revealControls()
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Captions") },
                                            onClick = {
                                                settingsMenuExpanded = false
                                                captionsMenuExpanded = true
                                                revealControls()
                                            },
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.align(Alignment.Center),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PlayerControlIconButton(
                                    image = if (playerIsPlaying) AppIcons.Filled.Pause else AppIcons.Filled.PlayArrow,
                                    description = if (playerIsPlaying) "Pause" else "Play",
                                    size = 58.dp,
                                    iconSize = 34.dp,
                                    onClick = {
                                        if (playerIsPlaying) player.pause() else player.play()
                                        revealControls()
                                    },
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                                        ),
                                    )
                                    .padding(start = 10.dp, end = 8.dp, top = 18.dp, bottom = 2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        "${formatWatchDuration(controlPositionMs / 1_000L)} / " +
                                            formatWatchDuration(controlDurationMs / 1_000L),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.Black.copy(alpha = 0.54f))
                                            .padding(horizontal = 7.dp, vertical = 4.dp),
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Box {
                                        PlayerControlPill(
                                            text = formatPlaybackSpeed(playbackSpeed),
                                            onClick = {
                                                revealControls()
                                                speedMenuExpanded = true
                                            },
                                        )
                                        DropdownMenu(
                                            expanded = speedMenuExpanded,
                                            onDismissRequest = { speedMenuExpanded = false },
                                        ) {
                                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
                                                .forEach { speed ->
                                                    DropdownMenuItem(
                                                        text = { Text(formatPlaybackSpeed(speed)) },
                                                        onClick = {
                                                            playbackSpeed = speed
                                                            player.playbackParameters = PlaybackParameters(speed)
                                                            scope.launch {
                                                                services.settings.setYouTubePlaybackSpeed(speed.toString())
                                                            }
                                                            speedMenuExpanded = false
                                                            revealControls()
                                                        },
                                                    )
                                                }
                                        }
                                    }
                                    Box {
                                        PlayerControlPill(
                                            text = qualityLabel,
                                            onClick = {
                                                revealControls()
                                                qualityMenuExpanded = true
                                            },
                                        )
                                        DropdownMenu(
                                            expanded = qualityMenuExpanded,
                                            onDismissRequest = { qualityMenuExpanded = false },
                                        ) {
                                            if (videoTrackOptions.size <= 1) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            if (qualityLabel == "Auto") "Quality selected automatically"
                                                            else "Only $qualityLabel is available",
                                                        )
                                                    },
                                                    enabled = false,
                                                    onClick = {},
                                                )
                                            } else {
                                                videoTrackOptions.forEach { (group, trackIndex) ->
                                                    val height = group.mediaTrackGroup.getFormat(trackIndex).height
                                                    DropdownMenuItem(
                                                        text = { Text("${height}p") },
                                                        onClick = {
                                                            player.trackSelectionParameters =
                                                                player.trackSelectionParameters.buildUpon()
                                                                    .addOverride(
                                                                        TrackSelectionOverride(
                                                                            group.mediaTrackGroup,
                                                                            trackIndex,
                                                                        ),
                                                                    )
                                                                    .build()
                                                            qualityMenuExpanded = false
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    PlayerControlIconButton(
                                        image = AppIcons.Filled.Fullscreen,
                                        description = if (isFullscreen) "Exit full screen" else "Full screen",
                                        size = 36.dp,
                                        iconSize = 22.dp,
                                        onClick = {
                                            isFullscreen = !isFullscreen
                                            revealControls()
                                        },
                                    )
                                }
                                Slider(
                                    value = sliderProgress.coerceIn(0f, 1f),
                                    onValueChange = {
                                        isScrubbing = true
                                        sliderProgress = it
                                        if (controlDurationMs > 0L) {
                                            controlPositionMs = (it * controlDurationMs).toLong()
                                        }
                                        revealControls()
                                    },
                                    onValueChangeFinished = {
                                        if (controlDurationMs > 0L) {
                                            player.seekTo((sliderProgress * controlDurationMs).toLong())
                                        }
                                        isScrubbing = false
                                    },
                                    enabled = controlDurationMs > 0L,
                                    modifier = Modifier.fillMaxWidth().height(24.dp),
                                    colors = SliderDefaults.colors(
                                        thumbColor = WatchRed,
                                        activeTrackColor = WatchRed,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.46f),
                                    ),
                                )
                            }
                        }
                    }
                }
                streamError != null -> Column(
                    Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        streamError.orEmpty(),
                        color = WatchText,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { retry++ }) { Text("Try again", color = WatchText) }
                }
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = WatchRed)
                }
            }
        }
        if (!isFullscreen) {
        if (playbackError != null) {
            Text(
                playbackError.orEmpty(),
                modifier = Modifier.fillMaxWidth().background(WatchSurface).padding(10.dp),
                color = WatchMuted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            item {
                Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 12.dp)) {
                    Text(
                        title,
                        color = WatchText,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = metadata
                    val stats = listOfNotNull(
                        meta?.viewCount?.takeIf { it > 0 }?.let { "${formatWatchCount(it)} views" },
                        meta?.uploadDate?.takeIf(String::isNotBlank),
                    ).joinToString(" · ")
                    if (stats.isNotBlank() || !meta?.description.isNullOrBlank()) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (stats.isNotBlank()) {
                                Text(
                                    stats,
                                    modifier = Modifier.weight(1f),
                                    color = WatchMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            if (!meta?.description.isNullOrBlank()) {
                                Text(
                                    "…more",
                                    modifier = Modifier
                                        .clickable { showDescriptionSheet = true }
                                        .padding(start = 6.dp),
                                    color = WatchText,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!meta?.uploaderAvatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = meta?.uploaderAvatarUrl,
                                contentDescription = null,
                                modifier = Modifier.size(38.dp).clip(CircleShape),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Box(
                                Modifier.size(38.dp).clip(CircleShape).background(WatchSurface),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    displayUploader.take(1).uppercase(Locale.getDefault()),
                                    color = WatchText,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(
                                displayUploader,
                                color = WatchText,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            meta?.uploaderSubscriberCount?.takeIf { it > 0 }?.let {
                                Text(
                                    "${formatWatchCount(it)} subscribers",
                                    color = WatchMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        val channelUrl = meta?.uploaderUrl
                        val channelId = uploaderChannelId
                        if (!channelUrl.isNullOrBlank()) {
                            val subscriptionLabel = when {
                                channelId == null -> "View channel"
                                subscriptionLoading -> "Checking…"
                                subscribed == true -> "Subscribed"
                                subscribed == false || cookie.isBlank() -> "Subscribe"
                                else -> "Check status"
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable(
                                            enabled = channelId == null ||
                                                (!videoActionPending && !subscriptionLoading),
                                        ) {
                                            if (channelId == null) {
                                                openExternalLink(channelUrl)
                                            } else if (cookie.isBlank()) {
                                                actionMessage = "Sign in to subscribe to this channel."
                                            } else if (!videoActionPending) {
                                                scope.launch {
                                                    videoActionPending = true
                                                    if (subscribed == null) {
                                                        subscribed = YouTubeActionsRepository.isSubscribed(
                                                            cookie,
                                                            channelId,
                                                        )
                                                        if (subscribed == null) {
                                                            actionMessage =
                                                                "YouTube couldn't verify this channel's subscription status. Try again."
                                                        }
                                                    } else {
                                                        val targetSubscribed = subscribed != true
                                                        val result = YouTubeActionsRepository.subscribe(
                                                            cookie,
                                                            channelId,
                                                            subscribed = targetSubscribed,
                                                        )
                                                        if (result.success) {
                                                            subscribed = targetSubscribed
                                                            if (targetSubscribed) {
                                                                val selectedAccount =
                                                                    accountId.orEmpty().ifBlank { "legacy" }
                                                                if (!YouTubeUploadAlerts.hasMode(
                                                                        context,
                                                                        selectedAccount,
                                                                        channelId,
                                                                    )
                                                                ) {
                                                                    notificationMode =
                                                                        YouTubeUploadAlertMode.Personalised
                                                                    YouTubeUploadAlerts.setMode(
                                                                        context,
                                                                        selectedAccount,
                                                                        channelId,
                                                                        displayUploader,
                                                                        YouTubeUploadAlertMode.Personalised,
                                                                    )
                                                                    YouTubeUploadAlertWorker.checkSoon(context)
                                                                }
                                                            }
                                                        }
                                                        actionMessage = result.message
                                                    }
                                                    videoActionPending = false
                                                }
                                            }
                                        },
                                    shape = CircleShape,
                                    color = if (subscribed == true) Color(0xFF303030) else WatchRed,
                                ) {
                                    Text(
                                        subscriptionLabel,
                                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 8.dp),
                                        color = WatchText,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                }
                                if (subscribed == true && channelId != null) {
                                    Surface(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(enabled = cookie.isNotBlank()) {
                                                if (cookie.isBlank()) {
                                                    actionMessage =
                                                        "Sign in to manage upload notifications."
                                                } else {
                                                    val selectedAccount =
                                                        accountId.orEmpty().ifBlank { "legacy" }
                                                    if (!YouTubeUploadAlerts.hasMode(
                                                            context,
                                                            selectedAccount,
                                                            channelId,
                                                        )
                                                    ) {
                                                        notificationMode =
                                                            YouTubeUploadAlertMode.Personalised
                                                        YouTubeUploadAlerts.setMode(
                                                            context,
                                                            selectedAccount,
                                                            channelId,
                                                            displayUploader,
                                                            YouTubeUploadAlertMode.Personalised,
                                                        )
                                                        YouTubeUploadAlertWorker.checkSoon(context)
                                                    }
                                                    showNotificationOptions = true
                                                }
                                            },
                                        shape = CircleShape,
                                        color = Color(0xFF303030),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(
                                                start = 11.dp,
                                                end = 7.dp,
                                                top = 8.dp,
                                                bottom = 8.dp,
                                            ),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = if (
                                                    notificationMode == YouTubeUploadAlertMode.None
                                                ) Icons.Filled.NotificationsNone else Icons.Filled.Notifications,
                                                contentDescription = "Upload notification settings",
                                                tint = WatchText,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Icon(
                                                Icons.Filled.KeyboardArrowDown,
                                                contentDescription = null,
                                                tint = WatchMuted,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WatchAction(
                            modifier = Modifier.weight(1f),
                            icon = {
                                Icon(
                                    Icons.Filled.ThumbUp,
                                    null,
                                    modifier = Modifier.size(17.dp),
                                    tint = if (videoRating == YouTubeVideoRating.Like) Color(0xFF3EA6FF) else WatchText,
                                )
                            },
                            label = meta?.likeCount?.takeIf { it > 0 }?.let(::formatWatchCount) ?: "Like",
                            selected = videoRating == YouTubeVideoRating.Like,
                            enabled = !videoActionPending && videoId != null,
                            onClick = {
                                val current = videoRating
                                if (cookie.isBlank()) {
                                    actionMessage = "Sign in to your YouTube account to rate this video."
                                } else if (!videoActionPending && videoId != null) {
                                    val requested = if (current == YouTubeVideoRating.Like) {
                                        YouTubeVideoRating.None
                                    } else {
                                        YouTubeVideoRating.Like
                                    }
                                    scope.launch {
                                        videoActionPending = true
                                        val result = if (requested == YouTubeVideoRating.None) {
                                            YouTubeActionsRepository.removeVideoRating(
                                                cookie,
                                                videoId,
                                                current ?: YouTubeVideoRating.Like,
                                            )
                                        } else {
                                            YouTubeActionsRepository.rateVideo(cookie, videoId, requested)
                                        }
                                        if (result.success) videoRating = requested
                                        actionMessage = result.message
                                        videoActionPending = false
                                    }
                                }
                            },
                        )
                        WatchAction(
                            modifier = Modifier.weight(1.05f),
                            icon = {
                                Icon(
                                    Icons.Filled.ThumbDown,
                                    null,
                                    modifier = Modifier.size(17.dp),
                                    tint = if (videoRating == YouTubeVideoRating.Dislike) Color(0xFF3EA6FF) else WatchText,
                                )
                            },
                            label = "Dislike",
                            selected = videoRating == YouTubeVideoRating.Dislike,
                            enabled = !videoActionPending && videoId != null,
                            onClick = {
                                val current = videoRating
                                if (cookie.isBlank()) {
                                    actionMessage = "Sign in to your YouTube account to rate this video."
                                } else if (!videoActionPending && videoId != null) {
                                    val requested = if (current == YouTubeVideoRating.Dislike) {
                                        YouTubeVideoRating.None
                                    } else {
                                        YouTubeVideoRating.Dislike
                                    }
                                    scope.launch {
                                        videoActionPending = true
                                        val result = if (requested == YouTubeVideoRating.None) {
                                            YouTubeActionsRepository.removeVideoRating(
                                                cookie,
                                                videoId,
                                                current ?: YouTubeVideoRating.Dislike,
                                            )
                                        } else {
                                            YouTubeActionsRepository.rateVideo(cookie, videoId, requested)
                                        }
                                        if (result.success) videoRating = requested
                                        actionMessage = result.message
                                        videoActionPending = false
                                    }
                                }
                            },
                        )
                        WatchAction(
                            modifier = Modifier.weight(0.95f),
                            icon = {
                                Icon(
                                    Icons.Filled.BookmarkBorder,
                                    null,
                                    modifier = Modifier.size(17.dp),
                                    tint = WatchText,
                                )
                            },
                            label = if (savedToWatchLater) "Saved" else "Save",
                            selected = savedToWatchLater,
                            enabled = !videoActionPending && videoId != null,
                            onClick = {
                                if (cookie.isBlank()) {
                                    actionMessage = "Sign in to save this video to Watch Later."
                                } else if (!videoActionPending && videoId != null) {
                                    scope.launch {
                                        videoActionPending = true
                                        val shouldSave = !savedToWatchLater
                                        val result = if (shouldSave) {
                                            YouTubeActionsRepository.saveToWatchLater(cookie, videoId)
                                        } else {
                                            YouTubeActionsRepository.removeFromWatchLater(cookie, videoId)
                                        }
                                        if (result.success) savedToWatchLater = shouldSave
                                        actionMessage = result.message
                                            ?: if (result.success) {
                                                if (shouldSave) "Saved to Watch Later." else "Removed from Watch Later."
                                            } else {
                                                null
                                            }
                                        videoActionPending = false
                                    }
                                }
                            },
                        )
                        WatchAction(
                            modifier = Modifier.weight(1.2f),
                            icon = {
                                Icon(
                                    Icons.Filled.Download,
                                    null,
                                    modifier = Modifier.size(17.dp),
                                    tint = WatchText,
                                )
                            },
                            label = if (videoDownloadPending) "Saving…" else "Download",
                            selected = videoDownloadPending,
                            enabled = !videoDownloadPending && videoId != null,
                            onClick = ::requestVideoDownload,
                        )
                    }
                    actionMessage?.let { message ->
                        Text(
                            message,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            color = WatchMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            item {
                CommentsSection(
                    page = commentsPage,
                    loading = commentsLoading,
                    loadingMore = commentsLoadingMore,
                    showAll = showAllComments,
                    cookie = cookie,
                    videoId = videoId,
                    onToggle = { showAllComments = !showAllComments },
                    onRetry = { commentsRetry++ },
                    onCommentChanged = { commentsRetry++ },
                    onLoadMore = {
                        val token = commentsPage.continuation
                        if (token != null && !commentsLoadingMore && videoId != null) {
                            scope.launch {
                                commentsLoadingMore = true
                                val next = YouTubeCommentsRepository.load(
                                    videoId,
                                    cookie,
                                    token,
                                    commentsPage.visitorData,
                                )
                                commentsPage = commentsPage.copy(
                                    comments = (commentsPage.comments + next.comments)
                                        .distinctBy(YouTubeComment::id),
                                    continuation = next.continuation,
                                    visitorData = next.visitorData ?: commentsPage.visitorData,
                                    failureReason = next.failureReason,
                                )
                                commentsLoadingMore = false
                            }
                        }
                    },
                )
            }
            val related = metadata?.relatedVideos.orEmpty()
                .filterNot { it.url == watchUrl }
                .take(12)
            if (related.isNotEmpty()) {
                val creatorName = metadata?.uploaderName
                    ?.takeIf(String::isNotBlank)
                    ?.takeUnless { YouTubeHomeRepository.isPlaceholderCreator(it) }
                    ?: uploader
                val fromCreator = related.filter {
                    it.uploader.equals(creatorName, ignoreCase = true)
                }
                val otherCreators = related.filterNot {
                    it.uploader.equals(creatorName, ignoreCase = true)
                }
                val filters = buildList {
                    add("All")
                    if (fromCreator.isNotEmpty()) add("From $creatorName")
                    if (otherCreators.isNotEmpty()) add("Other creators")
                }
                if (selectedRelatedFilter !in filters) selectedRelatedFilter = "All"
                val visibleRelated = when (selectedRelatedFilter) {
                    "From $creatorName" -> fromCreator
                    "Other creators" -> otherCreators
                    else -> related
                }
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp)) {
                        Text(
                            "Up next",
                            modifier = Modifier.padding(start = 14.dp, bottom = 9.dp),
                            color = WatchText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(filters, key = { it }) { filter ->
                                val selected = selectedRelatedFilter == filter
                                Text(
                                    filter,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(
                                            if (selected) WatchText
                                            else WatchSurface.copy(alpha = 0.88f),
                                        )
                                        .clickable { selectedRelatedFilter = filter }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    color = if (selected) WatchBackground else WatchText,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }
                        LazyRow(
                            modifier = Modifier.padding(top = 12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(visibleRelated, key = YtTrack::url) { track ->
                                RelatedVideoCard(
                                    track = track,
                                    onClick = { onPlayRelated(track) },
                                )
                            }
                        }
                    }
                }
            }
        }
        }
        }
        }
        if (showDescriptionSheet) {
            YouTubeDescriptionSheet(
                title = title,
                metadata = metadata,
                onDismiss = { showDescriptionSheet = false },
                onShare = ::shareVideo,
                onOpenLink = ::openExternalLink,
                onOpenChannel = ::openExternalLink,
            )
        }
        if (showNotificationOptions && uploaderChannelId != null) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showNotificationOptions = false },
                sheetState = sheetState,
                containerColor = WatchSurface,
                contentColor = WatchText,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp)
                        .padding(bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "Notifications",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Choose how StreamCloud alerts you about ${displayUploader}'s new videos.",
                        color = WatchMuted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Checks run in the background when Android allows; this does not change YouTube's own bell settings.",
                        color = WatchMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(5.dp))
                    YouTubeNotificationChoice(
                        title = "All",
                        subtitle = "Every upload found in this channel's public feed.",
                        selected = notificationMode == YouTubeUploadAlertMode.All,
                        icon = Icons.Filled.Notifications,
                        onClick = {
                            notificationMode = YouTubeUploadAlertMode.All
                            YouTubeUploadAlerts.setMode(
                                context,
                                accountId.orEmpty().ifBlank { "legacy" },
                                uploaderChannelId,
                                displayUploader,
                                YouTubeUploadAlertMode.All,
                            )
                            showNotificationOptions = false
                            YouTubeUploadAlertWorker.checkSoon(context)
                        },
                    )
                    YouTubeNotificationChoice(
                        title = "Personalised",
                        subtitle = "Videos shown in your signed-in Subscriptions feed.",
                        selected = notificationMode == YouTubeUploadAlertMode.Personalised,
                        icon = Icons.Filled.NotificationsNone,
                        onClick = {
                            notificationMode = YouTubeUploadAlertMode.Personalised
                            YouTubeUploadAlerts.setMode(
                                context,
                                accountId.orEmpty().ifBlank { "legacy" },
                                uploaderChannelId,
                                displayUploader,
                                YouTubeUploadAlertMode.Personalised,
                            )
                            showNotificationOptions = false
                            YouTubeUploadAlertWorker.checkSoon(context)
                        },
                    )
                    YouTubeNotificationChoice(
                        title = "None",
                        subtitle = "Don't send upload alerts for this channel.",
                        selected = notificationMode == YouTubeUploadAlertMode.None,
                        icon = Icons.Filled.NotificationsNone,
                        onClick = {
                            notificationMode = YouTubeUploadAlertMode.None
                            YouTubeUploadAlerts.setMode(
                                context,
                                accountId.orEmpty().ifBlank { "legacy" },
                                uploaderChannelId,
                                displayUploader,
                                YouTubeUploadAlertMode.None,
                            )
                            showNotificationOptions = false
                        },
                    )
                    YouTubeNotificationChoice(
                        title = "Unsubscribe",
                        subtitle = "Remove this channel from your YouTube subscriptions.",
                        selected = false,
                        icon = Icons.Filled.PersonRemove,
                        onClick = {
                            if (!videoActionPending) {
                                scope.launch {
                                    videoActionPending = true
                                    val result = YouTubeActionsRepository.subscribe(
                                        cookie,
                                        uploaderChannelId,
                                        subscribed = false,
                                    )
                                    if (result.success) {
                                        subscribed = false
                                        YouTubeUploadAlerts.setMode(
                                            context,
                                            accountId.orEmpty().ifBlank { "legacy" },
                                            uploaderChannelId,
                                            displayUploader,
                                            YouTubeUploadAlertMode.None,
                                        )
                                    }
                                    actionMessage = result.message
                                    videoActionPending = false
                                    showNotificationOptions = false
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun YouTubeTvWatchLayout(
    title: String,
    uploader: String,
    viewCount: Long,
    thumbnailUrl: String?,
    player: ExoPlayer?,
    streamError: String?,
    playbackError: String?,
    playerIsPlaying: Boolean,
    controlPositionMs: Long,
    controlDurationMs: Long,
    sliderProgress: Float,
    videoActionPending: Boolean,
    videoDownloadPending: Boolean,
    savedToWatchLater: Boolean,
    videoRating: YouTubeVideoRating?,
    relatedVideos: List<YtTrack>,
    playFocusRequester: FocusRequester,
    onPlayToggle: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onProgressChange: (Float) -> Unit,
    onProgressFinished: () -> Unit,
    onDescription: () -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    onSave: () -> Unit,
    onDownload: () -> Unit,
    onMinimize: () -> Unit,
    onRetry: () -> Unit,
    onPlayRelated: (YtTrack) -> Unit,
    actionMessage: String?,
) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (player != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { it.player = player },
                onRelease = { it.player = null },
            )
        } else {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.58f),
                            0.28f to Color.Transparent,
                            0.56f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.92f),
                        ),
                    ),
                ),
        )

        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 48.dp, vertical = 26.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(
                    title,
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    Modifier.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        uploader.ifBlank { "YouTube" },
                        color = Color.White.copy(alpha = 0.92f),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (viewCount > 0L) {
                        Text(
                            "${formatWatchCount(viewCount)} views",
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
            ) {
                if (!playbackError.isNullOrBlank() || !streamError.isNullOrBlank()) {
                    Text(
                        playbackError ?: streamError.orEmpty(),
                        modifier = Modifier.padding(bottom = 8.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${formatWatchDuration(controlPositionMs / 1_000L)} / " +
                            formatWatchDuration(controlDurationMs / 1_000L),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (playerIsPlaying) "Playing" else "Paused",
                        color = Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                Slider(
                    value = sliderProgress.coerceIn(0f, 1f),
                    onValueChange = onProgressChange,
                    onValueChangeFinished = onProgressFinished,
                    enabled = controlDurationMs > 0L,
                    modifier = Modifier.fillMaxWidth().height(32.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = WatchRed,
                        activeTrackColor = WatchRed,
                        inactiveTrackColor = Color.White.copy(alpha = 0.44f),
                    ),
                )
                LazyRow(
                    modifier = Modifier.padding(top = 3.dp),
                    contentPadding = PaddingValues(vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (player != null) {
                        item(key = "back") {
                            YouTubeTvWatchAction(
                                icon = Icons.Filled.ChevronRight,
                                label = "Back",
                                iconRotation = 180f,
                                onClick = onMinimize,
                            )
                        }
                        item(key = "play") {
                            YouTubeTvWatchAction(
                                icon = if (playerIsPlaying) AppIcons.Filled.Pause else AppIcons.Filled.PlayArrow,
                                label = if (playerIsPlaying) "Pause" else "Play",
                                focusRequester = playFocusRequester,
                                onClick = onPlayToggle,
                            )
                        }
                        item(key = "rewind") {
                            YouTubeTvWatchAction(
                                icon = AppIcons.Filled.Replay10,
                                label = "10 seconds",
                                onClick = onSeekBack,
                            )
                        }
                        item(key = "forward") {
                            YouTubeTvWatchAction(
                                icon = AppIcons.Filled.Forward10,
                                label = "10 seconds",
                                onClick = onSeekForward,
                            )
                        }
                        item(key = "description") {
                            YouTubeTvWatchAction(
                                icon = Icons.Filled.MoreHoriz,
                                label = "Description",
                                onClick = onDescription,
                            )
                        }
                        item(key = "like") {
                            YouTubeTvWatchAction(
                                icon = Icons.Filled.ThumbUp,
                                label = "Like",
                                selected = videoRating == YouTubeVideoRating.Like,
                                enabled = !videoActionPending,
                                onClick = onLike,
                            )
                        }
                        item(key = "dislike") {
                            YouTubeTvWatchAction(
                                icon = Icons.Filled.ThumbDown,
                                label = "Dislike",
                                selected = videoRating == YouTubeVideoRating.Dislike,
                                enabled = !videoActionPending,
                                onClick = onDislike,
                            )
                        }
                        item(key = "save") {
                            YouTubeTvWatchAction(
                                icon = Icons.Filled.BookmarkBorder,
                                label = if (savedToWatchLater) "Saved" else "Save",
                                selected = savedToWatchLater,
                                enabled = !videoActionPending,
                                onClick = onSave,
                            )
                        }
                        item(key = "download") {
                            YouTubeTvWatchAction(
                                icon = Icons.Filled.Download,
                                label = if (videoDownloadPending) "Saving…" else "Download",
                                selected = videoDownloadPending,
                                enabled = !videoDownloadPending,
                                onClick = onDownload,
                            )
                        }
                    } else if (!streamError.isNullOrBlank()) {
                        item(key = "retry") {
                            YouTubeTvWatchAction(
                                icon = AppIcons.Filled.PlayArrow,
                                label = "Try again",
                                focusRequester = playFocusRequester,
                                onClick = onRetry,
                            )
                        }
                    }
                }
                if (!actionMessage.isNullOrBlank()) {
                    Text(
                        actionMessage,
                        modifier = Modifier.padding(top = 3.dp),
                        color = Color.White.copy(alpha = 0.84f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (relatedVideos.isNotEmpty()) {
                    Text(
                        "Up next",
                        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    LazyRow(
                        contentPadding = PaddingValues(vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(relatedVideos, key = YtTrack::url) { track ->
                            YouTubeTvSuggestionCard(track = track) {
                                onPlayRelated(track)
                            }
                        }
                    }
                }
            }
        }

        if (player == null && streamError.isNullOrBlank()) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = WatchRed,
            )
        }
    }
}

@Composable
private fun YouTubeTvWatchAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    iconRotation: Float = 0f,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val focusModifier = if (focusRequester != null) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }
    Surface(
        modifier = modifier
            .then(focusModifier)
            .height(48.dp)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
            .focusable(enabled = enabled)
            .tvFocusBorder(shape),
        shape = shape,
        color = if (selected) Color(0xFF393939) else Color(0xC92A2A2A),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(19.dp).rotate(iconRotation),
            )
            Text(
                label,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun YouTubeTvSuggestionCard(
    track: YtTrack,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .width(228.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .focusable()
            .tvFocusBorder(RoundedCornerShape(9.dp))
            .padding(4.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(100.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(WatchSurface),
        ) {
            AsyncImage(
                model = track.thumbnail,
                contentDescription = track.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            if (track.durationSec > 0) {
                Text(
                    formatWatchDuration(track.durationSec),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .background(Color(0xCC000000), RoundedCornerShape(topStart = 5.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Text(
            track.title,
            modifier = Modifier.padding(top = 5.dp, start = 3.dp, end = 3.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PlayerControlIconButton(
    image: ImageVector,
    description: String,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 40.dp,
    iconSize: androidx.compose.ui.unit.Dp = 22.dp,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(size).background(Color.Black.copy(alpha = 0.48f), CircleShape),
        colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
    ) {
        Icon(image, description, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun PlayerControlPill(
    text: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        color = Color.Black.copy(alpha = 0.52f),
        shape = CircleShape,
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun YouTubeNotificationChoice(
    title: String,
    subtitle: String,
    selected: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) Color(0xFF343434) else Color.Transparent,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = WatchText,
                modifier = Modifier.size(22.dp),
            )
            Column(
                modifier = Modifier.weight(1f).padding(start = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    title,
                    color = WatchText,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    subtitle,
                    color = WatchMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = WatchText,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun WatchAction(
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Surface(
        modifier = Modifier
            .then(modifier)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = if (selected) Color(0xFF303942) else WatchSurface.copy(alpha = 0.86f),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            icon()
            Text(
                label,
                modifier = Modifier.padding(start = 4.dp),
                color = WatchText,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 11.sp,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun CommentsSection(
    page: YouTubeCommentsPage,
    loading: Boolean,
    loadingMore: Boolean,
    showAll: Boolean,
    cookie: String,
    videoId: String?,
    onToggle: () -> Unit,
    onRetry: () -> Unit,
    onCommentChanged: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var commentDraft by remember(videoId) { mutableStateOf("") }
    var commentSending by remember(videoId) { mutableStateOf(false) }
    var replyTarget by remember(videoId) { mutableStateOf<YouTubeComment?>(null) }
    var replyDraft by remember(videoId) { mutableStateOf("") }
    var replySending by remember(videoId) { mutableStateOf(false) }
    var mutationMessage by remember(videoId) { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle),
            color = WatchSurface.copy(alpha = 0.88f),
            shape = RoundedCornerShape(12.dp),
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        "Comments",
                        color = WatchText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (page.countLabel.isNotBlank()) {
                        Text(page.countLabel, color = WatchMuted, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(
                        Icons.Filled.ChevronRight,
                        if (showAll) "Hide comments" else "Show comments",
                        modifier = Modifier.rotate(if (showAll) 90f else 0f),
                        tint = WatchText,
                    )
                }
                when {
                    loading && page.comments.isEmpty() -> Row(
                        Modifier.padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            Modifier.size(18.dp),
                            color = WatchRed,
                            strokeWidth = 2.dp,
                        )
                        Text(
                            "Loading comments…",
                            modifier = Modifier.padding(start = 9.dp),
                            color = WatchMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    page.comments.isNotEmpty() -> {
                        if (!showAll) {
                            CommentPreview(page.comments.first())
                        } else {
                            page.comments.forEach { comment ->
                                CommentRow(
                                    comment = comment,
                                    onLike = { params, onResult ->
                                        if (cookie.isBlank()) {
                                            mutationMessage = "Sign in to react to comments."
                                            onResult(false)
                                        } else {
                                            scope.launch {
                                                val result = YouTubeCommentsRepository.toggleCommentReaction(cookie, params)
                                                mutationMessage = result.message
                                                onResult(result.success)
                                            }
                                        }
                                    },
                                    onReply = {
                                        replyTarget = comment
                                        replyDraft = ""
                                        mutationMessage = null
                                    },
                                    onMessage = { mutationMessage = it },
                                )
                            }
                        }
                    }
                    page.failureReason != null -> {
                        Text(
                            page.failureReason,
                            modifier = Modifier.padding(top = 8.dp),
                            color = WatchMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(onClick = onRetry) { Text("Retry", color = WatchText) }
                    }
                    else -> Text(
                        "No comments are available for this video.",
                        modifier = Modifier.padding(top = 8.dp),
                        color = WatchMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        if (showAll) {
            if (cookie.isBlank()) {
                Text(
                    "Sign in to add a comment or reply.",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    color = WatchMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else if (videoId != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = commentDraft,
                        onValueChange = { commentDraft = it },
                        modifier = Modifier.weight(1f),
                        enabled = !commentSending,
                        placeholder = { Text("Add a comment…") },
                        maxLines = 3,
                    )
                    TextButton(
                        onClick = {
                            if (!commentSending && commentDraft.isNotBlank()) {
                                scope.launch {
                                    commentSending = true
                                    val result = YouTubeCommentsRepository.createComment(
                                        videoId,
                                        cookie,
                                        commentDraft,
                                        page.createCommentParams,
                                    )
                                    if (result.success) {
                                        commentDraft = ""
                                        mutationMessage = "Comment posted."
                                        onCommentChanged()
                                    } else {
                                        mutationMessage = result.message
                                    }
                                    commentSending = false
                                }
                            }
                        },
                        enabled = !commentSending && commentDraft.isNotBlank(),
                    ) {
                        Text(if (commentSending) "Sending…" else "Send", color = WatchText)
                    }
                }
            }
        }
        mutationMessage?.let { message ->
            Text(
                message,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                color = WatchMuted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (showAll && page.continuation != null) {
            TextButton(
                onClick = onLoadMore,
                enabled = !loadingMore,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                if (loadingMore) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = WatchRed, strokeWidth = 2.dp)
                } else {
                    Text("Load more comments", color = WatchText)
                }
            }
        }
    }
    val target = replyTarget
    if (target != null && videoId != null) {
        AlertDialog(
            onDismissRequest = { if (!replySending) replyTarget = null },
            title = { Text("Reply to ${target.author}") },
            text = {
                OutlinedTextField(
                    value = replyDraft,
                    onValueChange = { replyDraft = it },
                    enabled = !replySending,
                    placeholder = { Text("Write a reply…") },
                    maxLines = 4,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (!replySending && replyDraft.isNotBlank()) {
                            scope.launch {
                                replySending = true
                                val result = YouTubeCommentsRepository.replyToComment(
                                    videoId,
                                    target.id,
                                    cookie,
                                    replyDraft,
                                    replyParams = target.replyParams,
                                )
                                if (result.success) {
                                    replyTarget = null
                                    replyDraft = ""
                                    mutationMessage = "Reply posted."
                                    onCommentChanged()
                                } else {
                                    mutationMessage = result.message
                                }
                                replySending = false
                            }
                        }
                    },
                    enabled = !replySending && replyDraft.isNotBlank() && cookie.isNotBlank(),
                ) {
                    Text(if (replySending) "Sending…" else "Reply")
                }
            },
            dismissButton = {
                TextButton(onClick = { replyTarget = null }, enabled = !replySending) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun CommentPreview(comment: YouTubeComment) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (!comment.avatar.isNullOrBlank()) {
            AsyncImage(
                model = comment.avatar,
                contentDescription = null,
                modifier = Modifier.size(28.dp).clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF454545)),
                contentAlignment = Alignment.Center,
            ) {
                Text(comment.author.take(1).uppercase(), color = WatchText, style = MaterialTheme.typography.labelSmall)
            }
        }
        Column(Modifier.weight(1f).padding(start = 9.dp)) {
            Text(
                comment.author,
                color = WatchMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                comment.text,
                modifier = Modifier.padding(top = 3.dp),
                color = WatchText,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CommentRow(
    comment: YouTubeComment,
    onLike: (String, (Boolean) -> Unit) -> Unit,
    onReply: () -> Unit,
    onMessage: (String) -> Unit,
) {
    var liked by remember(comment.id) { mutableStateOf(comment.isLiked) }
    Row(
        Modifier.fillMaxWidth().padding(top = 11.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (!comment.avatar.isNullOrBlank()) {
            AsyncImage(
                model = comment.avatar,
                contentDescription = null,
                modifier = Modifier.size(28.dp).clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF454545)),
                contentAlignment = Alignment.Center,
            ) {
                Text(comment.author.take(1).uppercase(), color = WatchText, fontSize = 12.sp)
            }
        }
        Column(Modifier.weight(1f).padding(start = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    comment.author,
                    color = WatchText,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (comment.publishedLabel.isNotBlank()) {
                    Text(
                        "  ${comment.publishedLabel}",
                        color = WatchMuted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Text(
                comment.text,
                modifier = Modifier.padding(top = 4.dp),
                color = WatchText,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
            if (comment.likeLabel.isNotBlank()) {
                Row(
                    modifier = Modifier.padding(top = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.ThumbUp,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = WatchMuted,
                    )
                    Text(
                        comment.likeLabel,
                        modifier = Modifier.padding(start = 5.dp),
                        color = WatchMuted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        val params = if (liked) comment.unlikeActionParams else comment.likeActionParams
                        if (params.isNullOrBlank()) {
                            onMessage("YouTube didn't provide a reaction for this comment.")
                        } else {
                            onLike(params) { success ->
                                if (success) liked = !liked
                            }
                        }
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Filled.ThumbUp,
                        contentDescription = if (liked) "Unlike comment" else "Like comment",
                        modifier = Modifier.size(16.dp),
                        tint = if (liked) Color(0xFF3EA6FF) else WatchMuted,
                    )
                }
                TextButton(onClick = onReply) {
                    Text("Reply", color = WatchMuted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun RelatedVideoCard(
    track: YtTrack,
    onClick: () -> Unit,
) {
    Column(
        Modifier.width(340.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Box(
            Modifier.fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(WatchSurface),
        ) {
            AsyncImage(
                model = track.thumbnail,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            if (track.durationSec > 0) {
                Text(
                    formatWatchDuration(track.durationSec),
                    modifier = Modifier.align(Alignment.BottomEnd)
                        .background(Color(0xCC000000), RoundedCornerShape(topStart = 5.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 9.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(WatchSurface),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    track.uploader.take(1).uppercase(Locale.getDefault()).ifBlank { "Y" },
                    color = WatchText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(
                    track.title,
                    color = WatchText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(
                        track.uploader.takeIf(String::isNotBlank),
                        track.viewCount.takeIf { it > 0 }?.let { "${formatWatchCount(it)} views" },
                    ).joinToString(" · "),
                    modifier = Modifier.padding(top = 4.dp),
                    color = WatchMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Filled.MoreHoriz, "Video options", tint = WatchText)
        }
    }
}

internal fun formatWatchCount(count: Long): String = when {
    count >= 1_000_000_000 -> "%.1fB".format(count / 1_000_000_000.0)
    count >= 1_000_000 -> "%.1fM".format(count / 1_000_000.0)
    count >= 1_000 -> "%.1fK".format(count / 1_000.0)
    else -> count.toString()
}

private fun formatWatchDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}

private fun formatPlaybackSpeed(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"
