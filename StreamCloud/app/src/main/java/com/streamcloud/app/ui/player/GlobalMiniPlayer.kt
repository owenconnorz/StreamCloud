package com.streamcloud.app.ui.player

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import com.streamcloud.app.audio.MusicController
import com.streamcloud.app.audio.PlaybackBus
import com.streamcloud.app.cast.MusicRemoteCast
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.library.LibraryDb
import com.streamcloud.app.data.spotify.SpotifyPlaylistRepository
import com.streamcloud.app.data.sonos.SonosRepository
import com.streamcloud.app.data.ytmusic.YtMusicLibraryRepository
import com.streamcloud.app.ui.theme.AlbumArtThemeBus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
@Composable
fun GlobalMiniPlayer(
    modifier: Modifier = Modifier,
    playerSurfaceState: PlayerSurfaceState,
    onExpand: () -> Unit = { PlayerExpandBus.requestExpand() },
    onDismiss: () -> Unit = {},
    forceSpotifyStyle: Boolean = false,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.roundToPx() }
    val scope = rememberCoroutineScope()
    val sl = remember(context) { ServiceLocator.get(context) }
    val ytCookie by sl.settings.ytMusicCookie.collectAsState(initial = "")
    val spotifyCookie by sl.settings.spotifyCookie.collectAsState(initial = "")
    val dynamicMiniThemeSetting by sl.settings.dynamicMiniPlayerTheme.collectAsState(initial = true)
    val dynamicMiniTheme = dynamicMiniThemeSetting && !forceSpotifyStyle

    var controller by remember { mutableStateOf<Player?>(null) }
    var title by remember { mutableStateOf<String?>(null) }
    var artist by remember { mutableStateOf<String?>(null) }
    var album by remember { mutableStateOf<String?>(null) }
    var artworkUri by remember { mutableStateOf<String?>(null) }
    var spotifyTrackId by remember { mutableStateOf<String?>(null) }
    var likeActionBusy by remember { mutableStateOf(false) }

    fun applyMediaItem(item: androidx.media3.common.MediaItem?) {
        val metadata = item?.mediaMetadata ?: return
        title = metadata.title?.toString()
        artist = metadata.artist?.toString()
        album = metadata.albumTitle?.toString()
        artworkUri = metadata.artworkUri?.toString()
        spotifyTrackId = metadata.extras
            ?.getString(com.streamcloud.app.data.ytmusic.YtPlayback.EXTRA_SPOTIFY_TRACK_ID)
            ?.takeIf(String::isNotBlank)
    }

    val isPlaying by PlaybackBus.isPlaying.collectAsState()
    val nowMediaId by PlaybackBus.nowPlayingMediaId.collectAsState()
    val sonosCastState by SonosRepository.castState.collectAsState()
    val sonosIsPlaying by SonosRepository.isSonosPlaying.collectAsState()
    val isSonosCasting = sonosCastState is SonosRepository.CastState.Casting
    val networkCastState by MusicRemoteCast.state.collectAsState()
    val remotePlaybackState by MusicRemoteCast.remoteState.collectAsState()
    val isNetworkCasting = networkCastState is MusicRemoteCast.State.Casting
    val displayIsPlaying = when {
        isSonosCasting -> sonosIsPlaying
        isNetworkCasting -> remotePlaybackState?.isPlaying ?: isPlaying
        else -> isPlaying
    }

    var isLiked by remember(nowMediaId) { mutableStateOf(false) }
    var showPlayHint by remember { mutableStateOf(false) }
    var showSonosPicker by remember { mutableStateOf(false) }
    val videoId = remember(nowMediaId) {
        nowMediaId?.let { id ->
            id.substringAfter("v=").substringBefore("&").takeIf { it.length in 6..15 } ?: id
        } ?: ""
    }

    LaunchedEffect(showPlayHint) {
        if (showPlayHint) {
            delay(1300L)
            showPlayHint = false
        }
    }

    val miniPlayerBgColor by AlbumArtThemeBus.miniPlayerBg.collectAsState()

    val bgColor by animateColorAsState(
        targetValue = when {
            forceSpotifyStyle -> Color(0xFF121212)
            dynamicMiniTheme -> miniPlayerBgColor
            else -> Color(0xFF1C1C1E)
        },
        animationSpec = tween(600),
        label = "miniPlayerBg",
    )
    val miniPlayerContentColor = if (dynamicMiniTheme && bgColor.luminance() > 0.18f) {
        Color.Black
    } else {
        Color.White
    }

    val ringColor by animateColorAsState(
        targetValue = when {
            forceSpotifyStyle -> Color(0xFF1ED760)
            dynamicMiniTheme -> miniPlayerContentColor
            else -> Color.White
        },
        animationSpec = tween(600),
        label = "miniRingColor",
    )
    val themedControlBackground = when {
        forceSpotifyStyle -> Color(0xFF242424)
        dynamicMiniTheme -> miniPlayerContentColor.copy(alpha = 0.12f)
        else -> Color(0xFF2C2C2E)
    }
    val themedControlActiveBackground = when {
        forceSpotifyStyle -> Color(0xFF1ED760)
        dynamicMiniTheme -> miniPlayerContentColor
        else -> Color(0xFF2C2C2E)
    }
    val themedControlIcon = when {
        forceSpotifyStyle -> Color(0xFF1ED760)
        dynamicMiniTheme -> miniPlayerContentColor
        else -> Color.White
    }
    val onThemedControlActive = when {
        forceSpotifyStyle -> Color.Black
        dynamicMiniTheme && miniPlayerContentColor == Color.Black -> Color.White
        dynamicMiniTheme -> Color.Black
        else -> Color.White
    }

    var localPlaybackProgress by remember { mutableStateOf(0f) }
    LaunchedEffect(controller) {
        while (true) {
            val c = controller
            if (c != null) {
                val dur = c.duration
                if (dur > 0L) {
                    localPlaybackProgress =
                        (c.currentPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                }
            }
            delay(100L)
        }
    }
    val playbackProgress = if (
        isNetworkCasting &&
        remotePlaybackState?.positionMs != null &&
        (remotePlaybackState?.durationMs ?: 0L) > 0L
    ) {
        (
            remotePlaybackState!!.positionMs!!.toFloat() /
                remotePlaybackState!!.durationMs!!.toFloat()
            ).coerceIn(0f, 1f)
    } else {
        localPlaybackProgress
    }

    LaunchedEffect(Unit) {
        runCatching { MusicController.get(context.applicationContext) }
            .onSuccess { c ->
                controller = c
                applyMediaItem(c.currentMediaItem)
            }
    }

    DisposableEffect(controller) {
        val activeController = controller
        if (activeController == null) {
            onDispose {}
        } else {
            val listener = object : Player.Listener {
                override fun onMediaItemTransition(
                    mediaItem: androidx.media3.common.MediaItem?,
                    reason: Int,
                ) {
                    applyMediaItem(mediaItem ?: activeController.currentMediaItem)
                }

                override fun onMediaMetadataChanged(md: androidx.media3.common.MediaMetadata) {
                    title = md.title?.toString()
                    artist = md.artist?.toString()
                    album = md.albumTitle?.toString()
                    artworkUri = md.artworkUri?.toString()
                }
            }
            activeController.addListener(listener)
            onDispose { activeController.removeListener(listener) }
        }
    }

    LaunchedEffect(controller, nowMediaId) {
        val activeController = controller ?: return@LaunchedEffect
        val mediaItem = activeController.currentMediaItem ?: return@LaunchedEffect
        if (nowMediaId == null || mediaItem.mediaId == nowMediaId) {
            applyMediaItem(mediaItem)
        }
    }

    LaunchedEffect(nowMediaId, spotifyTrackId, spotifyCookie) {
        val mediaId = nowMediaId ?: return@LaunchedEffect
        if (!spotifyTrackId.isNullOrBlank() && spotifyCookie.isNotBlank()) {
            try {
                isLiked = SpotifyPlaylistRepository.isTrackSaved(
                    spotifyCookie,
                    spotifyTrackId.orEmpty(),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                isLiked = withContext(Dispatchers.IO) {
                    LibraryDb.get(context).tracks().byUrl(mediaId)?.likedAt != null
                }
            }
        } else {
            isLiked = withContext(Dispatchers.IO) {
            val track = LibraryDb.get(context).tracks().byUrl(mediaId)
                track?.likedAt != null
            }
        }
    }

    val swipeOffsetX = remember { Animatable(0f) }
    var dragStartTime by remember { mutableStateOf(0L) }
    var totalDragDistance by remember { mutableStateOf(0f) }
    var totalGestureX by remember { mutableStateOf(0f) }
    var totalGestureY by remember { mutableStateOf(0f) }
    var dragAxis by remember { mutableStateOf(MiniPlayerDragAxis.Undecided) }

    AnimatedVisibility(
        visible = title != null,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .offset {
                    IntOffset(
                        swipeOffsetX.value.roundToInt(),
                        0,
                    )
                }
                .graphicsLayer {
                    alpha = 1f - (playerSurfaceState.progress * 4f).coerceIn(0f, 1f)
                }
                .then(
                    if (playerSurfaceState.progress >= 0.25f) {
                        Modifier.clearAndSetSemantics {}
                    } else {
                        Modifier
                    },
                )
                .clip(RoundedCornerShape(20.dp))
                .background(bgColor)
                .pointerInput(controller, onExpand, onDismiss, playerSurfaceState, screenHeightPx) {
                    detectDragGestures(
                        onDragStart = {
                            dragStartTime = System.currentTimeMillis()
                            totalDragDistance = 0f
                            totalGestureX = 0f
                            totalGestureY = 0f
                            dragAxis = MiniPlayerDragAxis.Undecided
                        },
                        onDragCancel = {
                            playerSurfaceState.collapse()
                            scope.launch {
                                swipeOffsetX.animateTo(0f, spring(dampingRatio = 0.72f))
                            }
                        },
                        onDragEnd = {
                            scope.launch {
                                val dragDuration = System.currentTimeMillis() - dragStartTime
                                when (dragAxis) {
                                    MiniPlayerDragAxis.Horizontal -> {
                                        val currentOffset = swipeOffsetX.value
                                        val canChangeSong = when {
                                            currentOffset < 0f -> controller?.hasNextMediaItem() == true
                                            currentOffset > 0f -> controller?.hasPreviousMediaItem() == true
                                            else -> false
                                        }
                                        val shouldChangeSong = shouldCommitMiniPlayerTrackSwipe(
                                            offsetX = currentOffset,
                                            totalDistance = totalDragDistance,
                                            durationMs = dragDuration,
                                            canChangeSong = canChangeSong,
                                        )
                                        when (
                                            if (shouldChangeSong) {
                                                resolveMiniPlayerSwipeAction(currentOffset)
                                            } else {
                                                MiniPlayerSwipeAction.SnapBack
                                            }
                                        ) {
                                            MiniPlayerSwipeAction.SeekNext -> {
                                                swipeOffsetX.animateTo(-90f, tween(100))
                                                if (isSonosCasting) {
                                                    controller?.playWhenReady = false
                                                    controller?.pause()
                                                }
                                                controller?.seekToNextMediaItem()
                                                if (isSonosCasting) controller?.playWhenReady = false
                                                swipeOffsetX.snapTo(90f)
                                                swipeOffsetX.animateTo(0f, tween(220))
                                            }

                                            MiniPlayerSwipeAction.SeekPrev -> {
                                                swipeOffsetX.animateTo(90f, tween(100))
                                                if (isSonosCasting) {
                                                    controller?.playWhenReady = false
                                                    controller?.pause()
                                                }
                                                controller?.seekToPreviousMediaItem()
                                                if (isSonosCasting) controller?.playWhenReady = false
                                                swipeOffsetX.snapTo(-90f)
                                                swipeOffsetX.animateTo(0f, tween(220))
                                            }

                                            MiniPlayerSwipeAction.SnapBack ->
                                                swipeOffsetX.animateTo(0f, spring(dampingRatio = 0.72f))
                                        }
                                    }
                                    MiniPlayerDragAxis.Vertical -> {
                                        if (
                                            shouldDismissMiniPlayer(
                                                totalY = totalGestureY,
                                                totalX = totalGestureX,
                                                surfaceProgress = playerSurfaceState.progress,
                                            )
                                        ) {
                                            onDismiss()
                                            controller?.stop()
                                        } else {
                                            val velocityY = if (dragDuration > 0) {
                                                totalGestureY / dragDuration
                                            } else {
                                                0f
                                            }
                                            when (
                                                settlePlayerSurfaceProgress(
                                                    progress = playerSurfaceState.progress,
                                                    velocityYpxPerMs = velocityY,
                                                )
                                            ) {
                                                MiniPlayerVerticalAction.Expand -> playerSurfaceState.expand()
                                                MiniPlayerVerticalAction.SnapBack -> playerSurfaceState.collapse()
                                            }
                                        }
                                    }
                                    MiniPlayerDragAxis.Undecided -> Unit
                                }
                            }
                        },
                        onDrag = { change, dragAmount ->
                            totalGestureX += dragAmount.x
                            totalGestureY += dragAmount.y
                            val previousAxis = dragAxis
                            if (dragAxis == MiniPlayerDragAxis.Undecided) {
                                dragAxis = resolveMiniPlayerDragAxis(
                                    totalX = totalGestureX,
                                    totalY = totalGestureY,
                                    touchSlop = viewConfiguration.touchSlop,
                                )
                            }
                            val justLocked = previousAxis == MiniPlayerDragAxis.Undecided &&
                                dragAxis != MiniPlayerDragAxis.Undecided
                            when (dragAxis) {
                                MiniPlayerDragAxis.Horizontal -> {
                                    val horizontalDelta =
                                        if (justLocked) totalGestureX else dragAmount.x
                                    val canDrag = when {
                                        horizontalDelta < 0f -> controller?.hasNextMediaItem() == true
                                        horizontalDelta > 0f -> controller?.hasPreviousMediaItem() == true
                                        else -> false
                                    }
                                    totalDragDistance += kotlin.math.abs(horizontalDelta)
                                    if (canDrag) {
                                        scope.launch {
                                            swipeOffsetX.snapTo(
                                                (swipeOffsetX.value + horizontalDelta).coerceIn(
                                                    -SWIPE_HORIZONTAL_AUTO_THRESHOLD_PX,
                                                    SWIPE_HORIZONTAL_AUTO_THRESHOLD_PX,
                                                ),
                                            )
                                        }
                                    }
                                }
                                MiniPlayerDragAxis.Vertical -> {
                                    val verticalDelta =
                                        if (justLocked) totalGestureY else dragAmount.y
                                    // This updates the same anchor progress that translates
                                    // the full player, so the full surface follows the finger.
                                    playerSurfaceState.dragByPixels(verticalDelta, screenHeightPx)
                                }
                                MiniPlayerDragAxis.Undecided -> Unit
                            }
                            if (dragAxis != MiniPlayerDragAxis.Undecided) {
                                change.consume()
                            }
                        },
                    )
                }
                .clickable {
                    onExpand()
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(56.dp),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 3.dp.toPx()
                    val halfStroke = strokePx / 2f
                    val arcSize = Size(size.width - strokePx, size.height - strokePx)
                    val arcOffset = Offset(halfStroke, halfStroke)
                    drawArc(
                        color = Color.White.copy(alpha = 0.15f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = arcOffset,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                    if (playbackProgress > 0f) {
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * playbackProgress,
                            useCenter = false,
                            topLeft = arcOffset,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable {
                            if (isSonosCasting) {
                                if (sonosIsPlaying) SonosRepository.pause()
                                else SonosRepository.resume()
                            } else if (isNetworkCasting) {
                                MusicRemoteCast.togglePlayPause()
                            } else {
                                controller?.let { if (it.isPlaying) it.pause() else it.play() }
                            }
                            showPlayHint = true
                        },
                ) {
                    AsyncImage(
                        model = artworkUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape),
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showPlayHint,
                        enter = fadeIn(tween(120)),
                        exit = fadeOut(tween(450)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.50f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (displayIsPlaying) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = title.orEmpty(),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = miniPlayerContentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = artist.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = miniPlayerContentColor.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
            }

            Spacer(Modifier.width(8.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            forceSpotifyStyle && isLiked -> themedControlActiveBackground
                            forceSpotifyStyle -> themedControlBackground
                            dynamicMiniTheme && isLiked -> themedControlActiveBackground
                            dynamicMiniTheme -> themedControlBackground
                            isLiked -> Color(0xFFE91E63)
                            else -> themedControlBackground
                        },
                    )
                    .clickable(enabled = !likeActionBusy) {
                        val mediaId = nowMediaId ?: return@clickable
                        val nowLiked = isLiked
                        scope.launch {
                            val sourceTrackId = spotifyTrackId
                            if (!sourceTrackId.isNullOrBlank()) {
                                if (spotifyCookie.isBlank()) {
                                    Toast.makeText(
                                        context,
                                        "Sign in to Spotify to change Liked Songs.",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    return@launch
                                }
                                likeActionBusy = true
                                try {
                                    val currentlySaved = SpotifyPlaylistRepository.isTrackSaved(
                                        spotifyCookie,
                                        sourceTrackId,
                                    )
                                    val nextLiked = !currentlySaved
                                    SpotifyPlaylistRepository.saveTrack(
                                        spotifyCookie,
                                        sourceTrackId,
                                        saved = nextLiked,
                                    )
                                    withContext(Dispatchers.IO) {
                                        LibraryDb.get(context).tracks().setLikedAt(
                                            mediaId,
                                            if (nextLiked) System.currentTimeMillis() else null,
                                        )
                                    }
                                    isLiked = nextLiked
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    Toast.makeText(
                                        context,
                                        failure.message ?: "Spotify couldn't update Liked Songs.",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                } finally {
                                    likeActionBusy = false
                                }
                            } else {
                                withContext(Dispatchers.IO) {
                                    val dao = LibraryDb.get(context).tracks()
                                    dao.setLikedAt(mediaId, if (nowLiked) null else System.currentTimeMillis())
                                    isLiked = !nowLiked
                                    val videoId = mediaId.substringAfter("v=").substringBefore("&")
                                        .takeIf { it.isNotBlank() } ?: return@withContext
                                    if (nowLiked) YtMusicLibraryRepository.unlikeSong(ytCookie, videoId)
                                    else YtMusicLibraryRepository.likeSong(ytCookie, videoId)
                                }
                            }
                        }
                    },
            ) {
                Icon(
                    imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (isLiked) "Unlike" else "Like",
                    tint = when {
                        forceSpotifyStyle && isLiked -> Color.Black
                        forceSpotifyStyle -> Color(0xFF1ED760)
                        dynamicMiniTheme && isLiked -> onThemedControlActive
                        dynamicMiniTheme -> themedControlIcon
                        else -> Color.White
                    },
                    modifier = Modifier.size(20.dp),
                )
            }

            Spacer(Modifier.width(6.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if ((dynamicMiniTheme || forceSpotifyStyle) && (isNetworkCasting || isSonosCasting)) {
                            themedControlActiveBackground
                        } else {
                            themedControlBackground
                        },
                    )
                    .clickable { showSonosPicker = true },
            ) {
                Icon(
                    imageVector = Icons.Default.Cast,
                    contentDescription = if (isNetworkCasting || isSonosCasting) "Casting to device" else "Cast to devices",
                    tint = when {
                        forceSpotifyStyle && (isNetworkCasting || isSonosCasting) -> Color.Black
                        forceSpotifyStyle -> Color(0xFF1ED760)
                        dynamicMiniTheme && (isNetworkCasting || isSonosCasting) -> onThemedControlActive
                        dynamicMiniTheme -> themedControlIcon
                        isNetworkCasting || isSonosCasting -> Color(0xFF66D9A6)
                        else -> Color.White
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }

    if (showSonosPicker) {
        SonosDevicePickerSheet(
            videoId  = videoId,
            title    = title.orEmpty(),
            watchUrl = nowMediaId ?: "",
            artist = artist.orEmpty(),
            album = album.orEmpty(),
            artworkUrl = artworkUri,
            onDismiss = { showSonosPicker = false },
        )
    }
}
