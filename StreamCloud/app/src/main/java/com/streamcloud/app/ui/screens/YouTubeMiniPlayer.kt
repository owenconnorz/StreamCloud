package com.streamcloud.app.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.streamcloud.app.data.newpipe.NewPipeRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal data class YouTubeMiniPlayerSession(
    val watchUrl: String,
    val title: String,
    val uploader: String,
    val stream: NewPipeRepository.ExtractedVideoStream,
    val player: ExoPlayer,
)

@OptIn(UnstableApi::class)
@Composable
internal fun YouTubeMiniPlayerOverlay(
    session: YouTubeMiniPlayerSession,
    onExpand: () -> Unit,
    onDismissed: () -> Unit,
) {
    var dragOffset by remember(session) { mutableStateOf(IntOffset.Zero) }
    var isPlaying by remember(session) { mutableStateOf(session.player.isPlaying) }
    val boundsProgress = remember(session) { Animatable(0f) }
    val dismissAlpha = remember(session) { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    LaunchedEffect(session) {
        boundsProgress.animateTo(
            1f,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
        )
    }

    fun expandMiniPlayer() {
        scope.launch {
            boundsProgress.animateTo(
                0f,
                animationSpec = spring(
                    dampingRatio = 0.86f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
            onExpand()
        }
    }

    DisposableEffect(session) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        session.player.addListener(listener)
        onDispose { session.player.removeListener(listener) }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize(),
    ) {
        // Springs can briefly overshoot their target (including below zero when
        // returning to the full-size player). Keep visual values in range so
        // animated corner sizes never become invalid Compose shapes.
        val progress = boundsProgress.value.coerceIn(0f, 1f)
        val miniWidth = 216.dp.coerceAtMost(maxWidth * 0.68f)
        val miniHeight = miniWidth * 9f / 16f
        val endX = (maxWidth - miniWidth).coerceAtLeast(0.dp)
        val endY = (maxHeight - miniHeight - 100.dp).coerceAtLeast(0.dp)
        val endXPx = with(density) { endX.roundToPx() }
        val endYPx = with(density) { endY.roundToPx() }
        val animatedWidth = maxWidth * (1f - progress) + miniWidth * progress
        val targetTranslationX = endXPx * progress + dragOffset.x.coerceIn(-endXPx, 0) * progress
        val targetTranslationY = endYPx * progress + dragOffset.y.coerceIn(-endYPx, 0) * progress

        Box(
            modifier = Modifier
                .width(animatedWidth)
                .aspectRatio(16f / 9f)
                .graphicsLayer {
                    translationX = targetTranslationX
                    translationY = targetTranslationY
                    alpha = dismissAlpha.value
                    shadowElevation = 16.dp.toPx() * progress
                    clip = true
                    shape = RoundedCornerShape(12.dp * progress)
                }
                .clip(RoundedCornerShape(12.dp * progress))
                .background(Color.Black)
                .clickable(onClick = ::expandMiniPlayer)
                .pointerInput(session, endXPx, endYPx) {
                    detectDragGestures { change, dragAmount ->
                        if (boundsProgress.value > 0.98f) {
                            change.consume()
                            dragOffset = IntOffset(
                                x = (dragOffset.x + dragAmount.x).roundToInt().coerceIn(-endXPx, 0),
                                y = (dragOffset.y + dragAmount.y).roundToInt().coerceIn(-endYPx, 0),
                            )
                        }
                    }
                },
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    PlayerView(context).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { it.player = session.player },
                onRelease = { it.player = null },
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .graphicsLayer { alpha = progress }
                    .background(Color(0x99000000), RoundedCornerShape(bottomStart = 12.dp))
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        if (isPlaying) session.player.pause()
                        else session.player.play()
                    },
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause video" else "Play video",
                        tint = Color.White,
                    )
                }
                IconButton(
                    onClick = {
                        scope.launch {
                            dismissAlpha.animateTo(0f, tween(150))
                            delay(20L)
                            onDismissed()
                        }
                    },
                ) {
                    Icon(Icons.Filled.Close, "Close mini player", tint = Color.White)
                }
            }
        }
    }
}
