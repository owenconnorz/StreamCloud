package com.streamcloud.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.streamcloud.app.data.newpipe.NewPipeRepository
import com.streamcloud.app.data.youtube.YouTubeVideoApi
import com.streamcloud.app.data.ytmusic.YouTubeActionsRepository
import com.streamcloud.app.data.ytmusic.YouTubeComment
import com.streamcloud.app.data.ytmusic.YouTubeCommentsPage
import com.streamcloud.app.data.ytmusic.YouTubeCommentsRepository
import com.streamcloud.app.data.ytmusic.YouTubeFeedVideo
import com.streamcloud.app.data.ytmusic.YouTubeVideoRating
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged

private val ShortsBlack = Color(0xFF050505)
private val ShortsText = Color.White
private val ShortsMuted = Color(0xFFD4D4D4)
private val ShortsBlue = Color(0xFF3EA6FF)

@OptIn(UnstableApi::class)
@Composable
internal fun YouTubeShortsViewer(
    videos: List<YouTubeFeedVideo>,
    cookie: String,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onLoadMore: () -> Unit,
    onDownload: (YouTubeFeedVideo) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val loadMore by rememberUpdatedState(onLoadMore)
    val currentIndex = listState.firstVisibleItemIndex.coerceIn(0, (videos.size - 1).coerceAtLeast(0))
    val current = videos.getOrNull(currentIndex)
    val prefetchedStreams = remember {
        mutableStateMapOf<String, NewPipeRepository.ExtractedVideoStream>()
    }
    val videoId = remember(current?.track?.url) {
        current?.track?.url?.substringAfter("v=", "")?.substringBefore('&')
            ?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    }
    var streamError by remember(current?.track?.url) { mutableStateOf<String?>(null) }
    var actionMessage by remember(current?.track?.url) { mutableStateOf<String?>(null) }
    var rating by remember(current?.track?.url) { mutableStateOf<YouTubeVideoRating?>(null) }
    var actionPending by remember(current?.track?.url) { mutableStateOf(false) }
    var saved by remember(current?.track?.url) { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var commentsOpen by remember { mutableStateOf(false) }
    var commentsLoading by remember { mutableStateOf(false) }
    var commentsPage by remember(videoId) { mutableStateOf(YouTubeCommentsPage()) }
    var commentsRetry by remember(videoId) { mutableStateOf(0) }
    var retryStream by remember(current?.track?.url) { mutableStateOf(0) }
    var isPreparing by remember(current?.track?.url) { mutableStateOf(false) }
    var renderedVideoId by remember(current?.track?.url) { mutableStateOf<String?>(null) }
    var playerVideoId by remember { mutableStateOf<String?>(null) }
    val visiblePlayerVideoId by rememberUpdatedState(playerVideoId)

    val player = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
            volume = if (muted) 0f else 1f
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { index ->
                if (videos.isNotEmpty() && index >= videos.size - 2) loadMore()
            }
    }

    LaunchedEffect(videoId, retryStream) {
        streamError = null
        actionMessage = null
        rating = null
        saved = false
        renderedVideoId = null
        if (videoId == null || current == null) {
            player.stop()
            player.clearMediaItems()
            playerVideoId = null
            isPreparing = false
            return@LaunchedEffect
        }
        isPreparing = true
        player.pause()
        try {
            val resolved = prefetchedStreams.remove(current.track.url)
                ?: YouTubeVideoApi.resolveMuxedStream(current.track.url)
                ?: throw IllegalStateException("This Short couldn't be played.")
            val headers = mapOf("User-Agent" to resolved.userAgent)
            val sourceFactory = DefaultHttpDataSource.Factory()
                .setUserAgent(resolved.userAgent)
                .setDefaultRequestProperties(headers - "User-Agent")
            player.setMediaSource(
                DefaultMediaSourceFactory(sourceFactory)
                    .createMediaSource(MediaItem.fromUri(resolved.url)),
            )
            playerVideoId = videoId
            player.prepare()
            player.play()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            streamError = error.message ?: "This Short couldn't be played."
            isPreparing = false
        }
    }

    LaunchedEffect(currentIndex, videos, isPreparing) {
        if (isPreparing) return@LaunchedEffect
        val next = videos.getOrNull(currentIndex + 1) ?: return@LaunchedEffect
        val nextUrl = next.track.url
        if (prefetchedStreams.containsKey(nextUrl)) return@LaunchedEffect
        delay(300L)
        try {
            val resolved = YouTubeVideoApi.resolveMuxedStream(nextUrl)
            if (resolved != null) {
                prefetchedStreams.keys
                    .filter { it != nextUrl }
                    .forEach { prefetchedStreams.remove(it) }
                prefetchedStreams[nextUrl] = resolved
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Resolve again on demand if the preview request fails.
        }
    }

    LaunchedEffect(videoId, commentsOpen, commentsRetry, cookie) {
        if (!commentsOpen || videoId == null) return@LaunchedEffect
        commentsLoading = true
        commentsPage = YouTubeCommentsRepository.load(videoId, cookie)
        commentsLoading = false
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                renderedVideoId = visiblePlayerVideoId
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isPreparing = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                streamError = error.message ?: "This Short couldn't be played."
                isPreparing = false
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    Box(Modifier.fillMaxSize().background(ShortsBlack)) {
        current?.track?.thumbnail?.let { image ->
            AsyncImage(
                model = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    keepScreenOn = true
                }
            },
            update = { it.player = player },
            onRelease = { it.player = null },
        )
        if (current != null && renderedVideoId != videoId) {
            AsyncImage(
                model = current.track.thumbnail,
                contentDescription = current.track.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0x66000000),
                    0.28f to Color.Transparent,
                    0.62f to Color.Transparent,
                    1f to Color(0xCC000000),
                ),
            ),
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            flingBehavior = rememberSnapFlingBehavior(lazyListState = listState),
        ) {
            itemsIndexed(videos, key = { _, item -> item.track.url }) { index, item ->
                Box(Modifier.fillParentMaxSize()) {
                    if (index == currentIndex) {
                        ShortsOverlay(
                            item = item,
                            muted = muted,
                            rating = rating,
                            saved = saved,
                            message = actionMessage,
                            onBack = onBack,
                            onSearch = onOpenSearch,
                            onMute = {
                                muted = !muted
                                player.volume = if (muted) 0f else 1f
                            },
                            onDownload = { onDownload(item) },
                            onLike = {
                                if (videoId == null) return@ShortsOverlay
                                if (cookie.isBlank()) {
                                    actionMessage = "Sign in to your YouTube account to rate Shorts."
                                } else if (!actionPending) {
                                    scope.launch {
                                        actionPending = true
                                        val target = if (rating == YouTubeVideoRating.Like) {
                                            YouTubeVideoRating.None
                                        } else {
                                            YouTubeVideoRating.Like
                                        }
                                        val result = if (target == YouTubeVideoRating.None) {
                                            YouTubeActionsRepository.removeVideoRating(
                                                cookie,
                                                videoId,
                                                YouTubeVideoRating.Like,
                                            )
                                        } else {
                                            YouTubeActionsRepository.rateVideo(cookie, videoId, target)
                                        }
                                        if (result.success) rating = target
                                        actionMessage = result.message
                                        actionPending = false
                                    }
                                }
                            },
                            onDislike = {
                                if (videoId == null) return@ShortsOverlay
                                if (cookie.isBlank()) {
                                    actionMessage = "Sign in to your YouTube account to rate Shorts."
                                } else if (!actionPending) {
                                    scope.launch {
                                        actionPending = true
                                        val target = if (rating == YouTubeVideoRating.Dislike) {
                                            YouTubeVideoRating.None
                                        } else {
                                            YouTubeVideoRating.Dislike
                                        }
                                        val result = if (target == YouTubeVideoRating.None) {
                                            YouTubeActionsRepository.removeVideoRating(
                                                cookie,
                                                videoId,
                                                YouTubeVideoRating.Dislike,
                                            )
                                        } else {
                                            YouTubeActionsRepository.rateVideo(cookie, videoId, target)
                                        }
                                        if (result.success) rating = target
                                        actionMessage = result.message
                                        actionPending = false
                                    }
                                }
                            },
                            onComments = { commentsOpen = true },
                            onShare = {
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(
                                            Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, item.track.url)
                                            },
                                            "Share Short",
                                        ),
                                    )
                                }.onFailure { actionMessage = "Sharing isn't available on this device." }
                            },
                            onSave = {
                                if (videoId == null) return@ShortsOverlay
                                if (cookie.isBlank()) {
                                    actionMessage = "Sign in to save Shorts to Watch Later."
                                } else if (!actionPending) {
                                    scope.launch {
                                        actionPending = true
                                        val shouldSave = !saved
                                        val result = if (shouldSave) {
                                            YouTubeActionsRepository.saveToWatchLater(cookie, videoId)
                                        } else {
                                            YouTubeActionsRepository.removeFromWatchLater(cookie, videoId)
                                        }
                                        if (result.success) saved = shouldSave
                                        actionMessage = result.message ?: if (result.success) {
                                            if (shouldSave) "Saved to Watch Later." else "Removed from Watch Later."
                                        } else null
                                        actionPending = false
                                    }
                                }
                            },
                            onMore = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.track.url)))
                                }.onFailure { actionMessage = "YouTube couldn't open this Short." }
                            },
                        )
                    }
                }
            }
        }
        if (streamError != null) {
            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(streamError.orEmpty(), color = ShortsText, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { retryStream++ }) {
                    Text("Try again", color = ShortsText)
                }
            }
        } else if (current != null && isPreparing) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = ShortsText,
            )
        }
        if (commentsOpen && videoId != null) {
            ShortsCommentsDialog(
                page = commentsPage,
                loading = commentsLoading,
                cookie = cookie,
                videoId = videoId,
                onDismiss = { commentsOpen = false },
                onRetry = { commentsRetry++ },
                onCommentChanged = { commentsRetry++ },
                    onLoadMore = {
                        val token = commentsPage.continuation
                        if (token != null && !commentsLoading) {
                            scope.launch {
                                commentsLoading = true
                                try {
                                    val next = YouTubeCommentsRepository.load(
                                        videoId,
                                        cookie,
                                        token,
                                        commentsPage.visitorData,
                                    )
                                    commentsPage = commentsPage.copy(
                                        comments = (commentsPage.comments + next.comments).distinctBy(YouTubeComment::id),
                                        continuation = next.continuation,
                                        visitorData = next.visitorData ?: commentsPage.visitorData,
                                        failureReason = next.failureReason,
                                    )
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    onMessage(error.message ?: "More comments couldn't be loaded.")
                                } finally {
                                    commentsLoading = false
                                }
                            }
                        }
                    },
                onMessage = onMessage,
            )
        }
    }
}

@Composable
private fun ShortsOverlay(
    item: YouTubeFeedVideo,
    muted: Boolean,
    rating: YouTubeVideoRating?,
    saved: Boolean,
    message: String?,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onMute: () -> Unit,
    onDownload: () -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    onComments: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onMore: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, "Back from Shorts", tint = ShortsText)
            }
            Text(
                "Shorts",
                modifier = Modifier.weight(1f),
                color = ShortsText,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            IconButton(onClick = onDownload) {
                Icon(Icons.Filled.Download, "Download Short", tint = ShortsText)
            }
            IconButton(onClick = onMute) {
                Icon(
                    if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                    if (muted) "Unmute" else "Mute",
                    tint = ShortsText,
                )
            }
            IconButton(onClick = onSearch) {
                Icon(Icons.Filled.Search, "Search Shorts", tint = ShortsText)
            }
        }

        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ShortsAction(Icons.Filled.ThumbUp, "Like", rating == YouTubeVideoRating.Like, onLike)
            Spacer(Modifier.height(8.dp))
            ShortsAction(Icons.Filled.ThumbDown, "Dislike", rating == YouTubeVideoRating.Dislike, onDislike)
            Text("Dislike", color = ShortsText, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(8.dp))
            ShortsAction(Icons.Filled.ChatBubbleOutline, "Comments", false, onComments)
            Text("Comments", color = ShortsText, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(8.dp))
            ShortsAction(Icons.Filled.Share, "Share", false, onShare)
            Text("Share", color = ShortsText, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(8.dp))
            ShortsAction(Icons.Filled.BookmarkBorder, "Save", saved, onSave)
            Text(if (saved) "Saved" else "Save", color = ShortsText, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(8.dp))
            ShortsAction(Icons.Filled.MoreVert, "More options", false, onMore)
        }

        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth(0.78f).padding(start = 16.dp, end = 8.dp, bottom = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val avatar = item.uploaderAvatar
                if (!avatar.isNullOrBlank()) {
                    AsyncImage(
                        model = avatar,
                        contentDescription = null,
                        modifier = Modifier.size(38.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF555555)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            item.track.uploader.firstOrNull()?.uppercase() ?: "Y",
                            color = ShortsText,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Text(
                    item.track.uploader.ifBlank { "YouTube creator" },
                    modifier = Modifier.padding(start = 9.dp),
                    color = ShortsText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                item.track.title,
                modifier = Modifier.padding(top = 10.dp),
                color = ShortsText,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    item.viewLabel.takeIf(String::isNotBlank),
                    item.publishedLabel.takeIf(String::isNotBlank),
                ).joinToString(" · "),
                modifier = Modifier.padding(top = 4.dp),
                color = ShortsMuted,
                style = MaterialTheme.typography.bodySmall,
            )
            message?.let {
                Text(
                    it,
                    modifier = Modifier.padding(top = 6.dp),
                    color = ShortsMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ShortsAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color(0x55000000)),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (selected) ShortsBlue else ShortsText,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun ShortsCommentsDialog(
    page: YouTubeCommentsPage,
    loading: Boolean,
    cookie: String,
    videoId: String,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onCommentChanged: () -> Unit,
    onLoadMore: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var draft by remember(videoId) { mutableStateOf("") }
    var sending by remember(videoId) { mutableStateOf(false) }
    var replyTarget by remember(videoId) { mutableStateOf<YouTubeComment?>(null) }
    var likedOverrides by remember(videoId) { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var reactionPendingId by remember(videoId) { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (page.countLabel.isBlank()) "Comments" else "Comments ${page.countLabel}",
            )
        },
        text = {
            Column {
                when {
                    loading && page.comments.isEmpty() -> CircularProgressIndicator()
                    page.comments.isEmpty() -> {
                        Text(page.failureReason ?: "No comments are available.")
                        TextButton(onClick = onRetry, enabled = !loading) {
                            Text(if (loading) "Retrying…" else "Retry")
                        }
                    }
                    else -> LazyColumn(Modifier.height(280.dp)) {
                        items(page.comments.take(20), key = { it.id }) { comment ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        comment.author,
                                        modifier = Modifier.weight(1f),
                                        color = ShortsText,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    val liked = likedOverrides[comment.id] ?: comment.isLiked
                                    TextButton(
                                        enabled = reactionPendingId != comment.id,
                                        onClick = {
                                            if (cookie.isBlank()) {
                                                onMessage("Sign in to react to comments.")
                                            } else {
                                                val params = if (liked) {
                                                    comment.unlikeActionParams
                                                } else {
                                                    comment.likeActionParams
                                                }
                                                if (params.isNullOrBlank()) {
                                                    onMessage("YouTube didn't provide a reaction action.")
                                                } else {
                                                    scope.launch {
                                                        reactionPendingId = comment.id
                                                        val result = YouTubeCommentsRepository.toggleCommentReaction(cookie, params)
                                                        if (result.success) {
                                                            likedOverrides = likedOverrides + (comment.id to !liked)
                                                        }
                                                        onMessage(result.message ?: if (result.success) "Comment updated." else "Comment reaction failed.")
                                                        reactionPendingId = null
                                                    }
                                                }
                                            }
                                        },
                                    ) {
                                        Text("${if (liked) "Liked" else "Like"} ${comment.likeLabel}".trim())
                                    }
                                    TextButton(onClick = {
                                        replyTarget = comment
                                        draft = ""
                                    }) {
                                        Text("Reply")
                                    }
                                }
                                Text(comment.text, color = ShortsText, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                if (page.continuation != null) {
                    TextButton(onClick = onLoadMore, enabled = !loading) {
                        Text(if (loading) "Loading…" else "Load more comments")
                    }
                }
                replyTarget?.let {
                    Text("Replying to ${it.author}", modifier = Modifier.padding(top = 6.dp))
                }
                if (cookie.isNotBlank()) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        placeholder = { Text(if (replyTarget == null) "Add a comment…" else "Write a reply…") },
                        maxLines = 3,
                    )
                } else {
                    Text("Sign in to comment.", modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            if (cookie.isNotBlank()) {
                TextButton(
                    onClick = {
                        if (!sending && draft.isNotBlank()) {
                            scope.launch {
                                sending = true
                                val target = replyTarget
                                val result = if (target == null) {
                                    YouTubeCommentsRepository.createComment(
                                        videoId,
                                        cookie,
                                        draft,
                                        page.createCommentParams,
                                    )
                                } else {
                                    YouTubeCommentsRepository.replyToComment(
                                        videoId,
                                        target.id,
                                        cookie,
                                        draft,
                                        replyParams = target.replyParams,
                                    )
                                }
                                if (result.success) {
                                    draft = ""
                                    replyTarget = null
                                    onCommentChanged()
                                    onMessage(if (target == null) "Comment posted." else "Reply posted.")
                                } else {
                                    onMessage(result.message ?: "YouTube couldn't post your comment.")
                                }
                                sending = false
                            }
                        }
                    },
                    enabled = !sending && draft.isNotBlank(),
                ) {
                    Text(if (sending) "Sending…" else if (replyTarget == null) "Send" else "Reply")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
