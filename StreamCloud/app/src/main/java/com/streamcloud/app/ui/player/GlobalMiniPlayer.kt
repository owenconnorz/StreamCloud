package com.streamcloud.app.ui.player

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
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
import com.streamcloud.app.ui.haptics.performSystemClickHaptic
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
    compactDocked: Boolean = false,
    fillDockHeight: Boolean = false,
) {
    val context = LocalContext.current
    val hapticView = LocalView.current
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
    var showPlayHint by remember(nowMediaId) { mutableStateOf(false) }
    var playHintIsPlaying by remember(nowMediaId) { mutableStateOf(false) }
    var playHintSequence by remember(nowMediaId) { mutableIntStateOf(0) }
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
    var showSonosPicker by remember { mutableStateOf(false) }
    val videoId = remember(nowMediaId) {
        nowMediaId?.let { id ->
            id.substringAfter("v=").substringBefore("&").takeIf { it.length in 6..15 } ?: id
        } ?: ""
    }

    LaunchedEffect(playHintSequence) {
        if (playHintSequence > 0) {
            showPlayHint = true
            delay(950L)
            showPlayHint = false
        }
    }

    val hasAlbumArt by AlbumArtThemeBus.hasArtwork.collectAsState()
    val albumArtAccent by AlbumArtThemeBus.accent.collectAsState()
    val albumArtMiniPlayerBg by AlbumArtThemeBus.miniPlayerBg.collectAsState()
    val miniPlayerAccent by animateColorAsState(
        targetValue = if (dynamicMiniTheme && hasAlbumArt) {
            albumArtAccent
        } else if (dynamicMiniTheme) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.White
        },
        animationSpec = tween(450),
        label = "miniPlayerAccent",
    )

    val bgColor by animateColorAsState(
        targetValue = when {
            forceSpotifyStyle -> Color(0xFF121212)
            dynamicMiniTheme && hasAlbumArt -> albumArtMiniPlayerBg
            dynamicMiniTheme -> MaterialTheme.colorScheme.surfaceContainer
            else -> Color(0xFF1C1C1E)
        },
        animationSpec = tween(450),
        label = "miniPlayerBg",
    )
    val miniPlayerContentColor = when {
        forceSpotifyStyle -> Color.White
        dynamicMiniTheme && bgColor.luminance() > 0.42f -> Color.Black
        dynamicMiniTheme && hasAlbumArt -> Color.White
        dynamicMiniTheme -> MaterialTheme.colorScheme.onSurface
        else -> Color.White
    }
    val actionButtonSize by animateDpAsState(
        targetValue = if (compactDocked) 36.dp else 40.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
        label = "miniPlayerActionSize",
    )
    val contentHorizontalPadding by animateDpAsState(
        targetValue = if (compactDocked) 8.dp else 12.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
        label = "miniPlayerContentPadding",
    )
    val contentGap by animateDpAsState(
        targetValue = if (compactDocked) 6.dp else 10.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
        label = "miniPlayerContentGap",
    )
    val controlGap by animateDpAsState(
        targetValue = if (compactDocked) 4.dp else 8.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
        label = "miniPlayerControlGap",
    )
    val actionIconSize by animateDpAsState(
        targetValue = if (compactDocked) 18.dp else 20.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
        label = "miniPlayerActionIconSize",
    )

    val themedControlBackground = when {
        forceSpotifyStyle -> Color(0xFF242424)
        dynamicMiniTheme -> miniPlayerContentColor.copy(alpha = 0.12f)
        else -> Color(0xFF2C2C2E)
    }
    val themedControlActiveBackground = when {
        forceSpotifyStyle -> Color(0xFF1ED760)
        dynamicMiniTheme -> miniPlayerAccent
        else -> Color(0xFF2C2C2E)
    }
    val themedControlIcon = when {
        forceSpotifyStyle -> Color(0xFF1ED760)
        dynamicMiniTheme -> miniPlayerContentColor
        else -> Color.White
    }
    val onThemedControlActive = when {
        forceSpotifyStyle -> Color.Black
        dynamicMiniTheme -> if (miniPlayerAccent.luminance() > 0.60f) Color.Black else Color.White
        else -> Color.White
    }

    var localPlaybackProgress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(controller) {
        while (true) {
            val activeController = controller
            if (activeController != null) {
                val duration = activeController.duration
                if (duration > 0L) {
                    localPlaybackProgress =
                        (activeController.currentPosition.toFloat() / duration.toFloat())
                            .coerceIn(0f, 1f)
                }
            }
            delay(100L)
        }
    }
    val remoteDuration = remotePlaybackState?.durationMs ?: 0L
    val playbackProgress = if (
        isNetworkCasting &&
        remotePlaybackState?.positionMs != null &&
        remoteDuration > 0L
    ) {
        (remotePlaybackState!!.positionMs!!.toFloat() / remoteDuration.toFloat()).coerceIn(0f, 1f)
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
        enter = slideInVertically(
            initialOffsetY = { it },
            animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
        ) + fadeIn(tween(150)),
        exit = slideOutVertically(
            targetOffsetY = { it },
            animationSpec = tween(160),
        ) + fadeOut(tween(120)),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fillDockHeight) Modifier.fillMaxHeight() else Modifier)
                .padding(horizontal = 16.dp, vertical = if (fillDockHeight) 2.dp else 4.dp)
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
                .clip(RoundedCornerShape(30.dp))
                .background(bgColor)
                .border(1.dp, miniPlayerContentColor.copy(alpha = 0.08f), RoundedCornerShape(30.dp))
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
                    hapticView.performSystemClickHaptic()
                    onExpand()
                }
                .padding(
                    horizontal = contentHorizontalPadding,
                    vertical = if (fillDockHeight) 2.dp else 4.dp,
                ),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(56.dp),
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val strokePx = 2.5.dp.toPx()
                    val inset = strokePx / 2f
                    val ringSize = Size(size.width - strokePx, size.height - strokePx)
                    val ringOffset = Offset(inset, inset)
                    drawArc(
                        color = miniPlayerContentColor.copy(alpha = 0.18f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = ringOffset,
                        size = ringSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                    if (playbackProgress > 0f) {
                        drawArc(
                            color = miniPlayerAccent,
                            startAngle = -90f,
                            sweepAngle = 360f * playbackProgress,
                            useCenter = false,
                            topLeft = ringOffset,
                            size = ringSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(
                            onClickLabel = if (displayIsPlaying) "Pause track" else "Play track",
                        ) {
                            hapticView.performSystemClickHaptic()
                            playHintIsPlaying = !displayIsPlaying
                            if (isSonosCasting) {
                                if (sonosIsPlaying) SonosRepository.pause()
                                else SonosRepository.resume()
                            } else if (isNetworkCasting) {
                                MusicRemoteCast.togglePlayPause()
                            } else {
                                controller?.let { if (it.isPlaying) it.pause() else it.play() }
                            }
                            playHintSequence++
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
                    Crossfade(
                        targetState = showPlayHint,
                        animationSpec = tween(180),
                        label = "miniPlayerPlayPauseHint",
                    ) { visible ->
                        if (visible) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.48f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (playHintIsPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.width(contentGap))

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

            Spacer(Modifier.width(contentGap))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(actionButtonSize)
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
                        hapticView.performSystemClickHaptic()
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
                    modifier = Modifier.size(actionIconSize),
                )
            }

            Spacer(Modifier.width(controlGap))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(actionButtonSize)
                    .clip(CircleShape)
                    .background(
                        if ((dynamicMiniTheme || forceSpotifyStyle) && (isNetworkCasting || isSonosCasting)) {
                            themedControlActiveBackground
                        } else {
                            themedControlBackground
                        },
                    )
                    .clickable {
                        hapticView.performSystemClickHaptic()
                        showSonosPicker = true
                    },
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
                    modifier = Modifier.size(actionIconSize),
                )
            }

        }
    }

    val activePickerPlayer = controller
    if (showSonosPicker && activePickerPlayer != null) {
        SonosDevicePickerSheet(
            player = activePickerPlayer,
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
