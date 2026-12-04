package com.streamcloud.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import androidx.core.content.ContextCompat
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.downloads.YouTubeVideoDownloadRepository
import com.streamcloud.app.data.newpipe.NewPipeRepository
import com.streamcloud.app.data.newpipe.StreamMeta
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.ytmusic.YouTubeComment
import com.streamcloud.app.data.ytmusic.YouTubeCommentsPage
import com.streamcloud.app.data.ytmusic.YouTubeCommentsRepository
import com.streamcloud.app.data.ytmusic.YouTubeActionsRepository
import com.streamcloud.app.data.ytmusic.YouTubeHomeRepository
import com.streamcloud.app.data.ytmusic.YouTubeVideoRating
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

private val WatchBackground = Color(0xFF0F0F0F)
private val WatchSurface = Color(0xFF212121)
private val WatchText = Color(0xFFF1F1F1)
private val WatchMuted = Color(0xFFAAAAAA)
private val WatchRed = Color(0xFFFF0033)

@OptIn(UnstableApi::class)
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
    val services = remember(context) { ServiceLocator.get(context) }
    val cookie by services.settings.ytMusicCookie.collectAsState(initial = "")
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
    var videoRating by remember(videoId) { mutableStateOf<YouTubeVideoRating?>(null) }
    var videoActionPending by remember(videoId) { mutableStateOf(false) }
    var actionMessage by remember(videoId) { mutableStateOf<String?>(null) }
    var savedToWatchLater by remember(videoId) { mutableStateOf(false) }
    var subscribed by remember(metadata?.uploaderUrl) { mutableStateOf(false) }
    var selectedRelatedFilter by remember(videoId) { mutableStateOf("All") }
    var speedMenuExpanded by remember(videoId) { mutableStateOf(false) }
    var playbackSpeed by remember(videoId) { mutableStateOf(1f) }
    var pendingVideoDownload by remember(watchUrl) { mutableStateOf(false) }
    var videoDownloadPending by remember(watchUrl) { mutableStateOf(false) }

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

    LaunchedEffect(watchUrl, retry, reusableSession?.player) {
        if (reusableSession != null) {
            stream = reusableSession.stream
            streamError = null
            return@LaunchedEffect
        }
        stream = null
        streamError = null
        streamError = try {
            stream = NewPipeRepository.resolveVerifiedMuxedVideoStream(watchUrl)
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
    val player = remember(reusableSession?.player, activeStream?.url, activeStream?.userAgent) {
        reusableSession?.player ?: activeStream?.let { resolved ->
            val requestHeaders = mapOf("User-Agent" to resolved.userAgent)
            val httpFactory = DefaultHttpDataSource.Factory()
                .setUserAgent(resolved.userAgent)
                .setDefaultRequestProperties(requestHeaders - "User-Agent")
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
                .build()
                .apply {
                    setMediaItem(MediaItem.fromUri(resolved.url))
                    playWhenReady = true
                    prepare()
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
        minimizeVideo()
    }

    LaunchedEffect(playerSession) {
        playerSession?.let(onSessionAvailable)
    }
    DisposableEffect(player, playerSession) {
        val listener = object : Player.Listener {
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

    Box(Modifier.fillMaxSize().background(WatchBackground)) {
        if (videoId != null) {
            AsyncImage(
                model = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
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
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.34f),
                        WatchBackground.copy(alpha = 0.66f),
                        WatchBackground.copy(alpha = 0.94f),
                    ),
                ),
            ),
        )
        Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black),
        ) {
            when {
                player != null -> {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { viewContext ->
                            PlayerView(viewContext).apply {
                                useController = true
                                controllerShowTimeoutMs = 4_000
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setShowNextButton(false)
                                setShowPreviousButton(false)
                                setShutterBackgroundColor(android.graphics.Color.BLACK)
                                setBackgroundColor(android.graphics.Color.BLACK)
                            }
                        },
                        update = { it.player = player },
                        onRelease = { it.player = null },
                    )
                    if (allowMiniPlayer) {
                        IconButton(
                            onClick = ::minimizeVideo,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .background(Color(0x99000000), CircleShape),
                            colors = IconButtonDefaults.iconButtonColors(contentColor = WatchText),
                        ) {
                            Icon(Icons.Filled.ExpandMore, "Minimize video")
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
                    val displayUploader = meta?.uploaderName
                        ?.takeIf(String::isNotBlank)
                        ?.takeUnless { YouTubeHomeRepository.isPlaceholderCreator(it) }
                        ?: uploader.takeUnless { YouTubeHomeRepository.isPlaceholderCreator(it) }
                        ?: "YouTube channel"
                    if (stats.isNotBlank()) {
                        Text(
                            stats,
                            modifier = Modifier.padding(top = 5.dp),
                            color = WatchMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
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
                        val channelId = remember(channelUrl) {
                            channelUrl?.substringAfter("/channel/", "")
                                ?.substringBefore('/')
                                ?.substringBefore('?')
                                ?.takeIf { it.startsWith("UC") }
                        }
                        if (!channelUrl.isNullOrBlank()) {
                            TextButton(
                                onClick = {
                                    if (channelId == null) {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(channelUrl)))
                                        }
                                    } else if (cookie.isBlank()) {
                                        actionMessage = "Sign in to subscribe to this channel."
                                    } else if (!videoActionPending) {
                                        scope.launch {
                                            videoActionPending = true
                                            val result = YouTubeActionsRepository.subscribe(
                                                cookie,
                                                channelId,
                                                subscribed = !subscribed,
                                            )
                                            if (result.success) subscribed = !subscribed
                                            actionMessage = result.message
                                            videoActionPending = false
                                        }
                                    }
                                },
                                enabled = channelId == null || !videoActionPending,
                            ) {
                                Text(if (subscribed) "Subscribed" else if (channelId == null) "View channel" else "Subscribe")
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WatchAction(
                            icon = {
                                Icon(
                                    Icons.Filled.ThumbUp,
                                    null,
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
                            icon = {
                                Icon(
                                    Icons.Filled.ThumbDown,
                                    null,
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
                            icon = { Icon(Icons.Filled.BookmarkBorder, null, tint = WatchText) },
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
                            icon = { Icon(Icons.Filled.Download, null, tint = WatchText) },
                            label = if (videoDownloadPending) "Downloading" else "Download",
                            selected = videoDownloadPending,
                            enabled = !videoDownloadPending && videoId != null,
                            onClick = ::requestVideoDownload,
                        )
                        Box {
                            TextButton(onClick = { speedMenuExpanded = true }) {
                                Text("${playbackSpeed}×", color = WatchText)
                            }
                            DropdownMenu(
                                expanded = speedMenuExpanded,
                                onDismissRequest = { speedMenuExpanded = false },
                            ) {
                                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { speed ->
                                    DropdownMenuItem(
                                        text = { Text("${speed}×") },
                                        onClick = {
                                            playbackSpeed = speed
                                            player?.playbackParameters = PlaybackParameters(speed)
                                            speedMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, watchUrl)
                                    }.let { Intent.createChooser(it, "Share video") },
                                )
                            },
                        ) {
                            Icon(Icons.Filled.Share, "Share video", tint = WatchText)
                        }
                        IconButton(onClick = onBack) {
                            Icon(Icons.Filled.ArrowBack, "Back", tint = WatchText)
                        }
                    }
                    actionMessage?.let { message ->
                        Text(
                            message,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            color = WatchMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (meta?.description?.isNotBlank() == true) {
                        var descriptionExpanded by remember(videoId) { mutableStateOf(false) }
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable {
                                descriptionExpanded = !descriptionExpanded
                            },
                            color = WatchSurface.copy(alpha = 0.84f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    stats.ifBlank { "Video details" },
                                    color = WatchText,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    meta.description,
                                    modifier = Modifier.padding(top = 5.dp),
                                    color = WatchMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = if (descriptionExpanded) Int.MAX_VALUE else 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    if (descriptionExpanded) "Show less" else "more",
                                    modifier = Modifier.padding(top = 4.dp),
                                    color = WatchText,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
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
                                val next = YouTubeCommentsRepository.load(videoId, cookie, token)
                                commentsPage = commentsPage.copy(
                                    comments = (commentsPage.comments + next.comments)
                                        .distinctBy(YouTubeComment::id),
                                    continuation = next.continuation,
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

@Composable
private fun WatchAction(
    icon: @Composable () -> Unit,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Surface(
        modifier = Modifier
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = if (selected) Color(0xFF303942) else WatchSurface.copy(alpha = 0.86f),
    ) {
        Row(
            Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            icon()
            Text(label, color = WatchText, style = MaterialTheme.typography.labelLarge)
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

private fun formatWatchCount(count: Long): String = when {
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
