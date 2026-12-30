package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import android.util.AttributeSet
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.liskovsoft.smartyoutubetv2.tv.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Compose play/pause icon and cover-coloured progress ring for the music mini-player. */
class MeeTuneMiniPlayButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    private var playing by mutableStateOf(false)
    @get:JvmName("getComposeLevel")
    @set:JvmName("setComposeLevel")
    private var level by mutableFloatStateOf(0f)
    private var accent by mutableIntStateOf(0)
    private var iconTransition by mutableIntStateOf(0)
    private var pulseTransition by mutableIntStateOf(0)
    private var lapTransition by mutableIntStateOf(0)
    private var lapFrom by mutableFloatStateOf(0f)
    private var lapRunning by mutableStateOf(false)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            MiniPlayButton(
                playing = playing,
                level = level,
                accent = accent,
                iconTransition = iconTransition,
                pulseTransition = pulseTransition,
                lapTransition = lapTransition,
                lapFrom = lapFrom,
                lapRunning = lapRunning,
                onLapFinished = { transition ->
                    if (transition == lapTransition) lapRunning = false
                },
            )
        }
    }

    fun setLevel(value: Float) {
        level = value.coerceIn(0f, 1f)
    }

    fun setColor(value: Int) {
        accent = value
    }

    fun setPlaying(value: Boolean, animate: Boolean) {
        if (playing == value) return
        playing = value
        if (animate) {
            iconTransition++
            pulseTransition++
        }
    }

    fun lap() {
        lapFrom = if (lapRunning) 0f else 360f * level
        lapRunning = true
        lapTransition++
    }
}

/** Compose heart control; the host continues to own click, like, and swipe behavior. */
class MeeTuneMiniLikeButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    @get:JvmName("getComposeLiked")
    @set:JvmName("setComposeLiked")
    private var liked by mutableStateOf(false)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(
                        if (liked) R.drawable.ic_streamcloud_music_heart_filled
                        else R.drawable.ic_streamcloud_music_heart,
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                        colorResource(R.color.mobile_color_on_surface),
                    ),
                )
            }
        }
    }

    fun setLiked(value: Boolean) {
        liked = value
    }
}

@Composable
private fun MiniPlayButton(
    playing: Boolean,
    level: Float,
    accent: Int,
    iconTransition: Int,
    pulseTransition: Int,
    lapTransition: Int,
    lapFrom: Float,
    lapRunning: Boolean,
    onLapFinished: (Int) -> Unit,
) {
    val ink = colorResource(R.color.mobile_color_on_surface)
    val songColor = if (accent == 0) ink else Color(accent)
    val iconAlpha = remember { Animatable(1f) }
    val iconScale = remember { Animatable(1f) }
    val pulse = remember { Animatable(1f) }
    val lap = remember { Animatable(0f) }
    val glow by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (playing) 1f else 0.55f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "mini_play_glow",
    )

    LaunchedEffect(iconTransition) {
        if (iconTransition == 0) return@LaunchedEffect
        iconAlpha.snapTo(1f)
        iconScale.snapTo(1f)
        iconAlpha.animateTo(0f, tween(114))
        iconScale.snapTo(0.55f)
        iconAlpha.animateTo(1f, tween(266, easing = FastOutSlowInEasing))
        iconScale.animateTo(1f, tween(266, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(pulseTransition) {
        if (pulseTransition == 0) return@LaunchedEffect
        pulse.snapTo(0f)
        pulse.animateTo(1f, tween(560, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(lapTransition) {
        if (lapTransition == 0) return@LaunchedEffect
        lap.snapTo(0f)
        lap.animateTo(1f, tween(700, easing = LinearEasing))
        onLapFinished(lapTransition)
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val radius = min(size.width, size.height) / 2f - 5.5.dp.toPx()
            val ovalTopLeft = Offset(cx - radius, cy - radius)
            val ovalSize = androidx.compose.ui.geometry.Size(radius * 2, radius * 2)
            val pulseValue = pulse.value
            if (pulseValue < 1f) {
                val edge = min(size.width, size.height) / 2f
                val bloom = min(edge, radius * (0.55f + 0.75f * pulseValue))
                val fade = (1f - pulseValue) * (1f - pulseValue)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            songColor.copy(alpha = 0.5f * fade),
                            songColor.copy(alpha = 0.2f * fade),
                            songColor.copy(alpha = 0f),
                        ),
                        center = Offset(cx, cy),
                        radius = bloom,
                    ),
                    radius = bloom,
                    center = Offset(cx, cy),
                )
                drawCircle(
                    color = songColor.copy(alpha = 0.8f * (1f - pulseValue)),
                    radius = min(edge - 2.dp.toPx(), radius * (1f + 0.22f * pulseValue)),
                    center = Offset(cx, cy),
                    style = Stroke(width = 3.dp.toPx() * (1f - pulseValue)),
                )
            }
            drawOval(
                color = ink.copy(alpha = 0.12f),
                topLeft = ovalTopLeft,
                size = ovalSize,
                style = Stroke(width = 2.dp.toPx()),
            )

            var tail = 0f
            var head = 360f * level
            var ringGlow = glow
            if (lapRunning) {
                val progress = lap.value
                head = lapFrom + (360f - lapFrom) * (1f - (1f - progress) * (1f - progress) * (1f - progress))
                tail = 360f * progress * progress * progress
                ringGlow = 1f
            }
            val sweep = head - tail
            if (sweep <= 0.5f) return@Canvas
            drawArc(
                color = songColor.copy(alpha = 0.22f * ringGlow),
                startAngle = tail - 90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = ovalTopLeft,
                size = ovalSize,
                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
                color = songColor.copy(alpha = 0.95f * ringGlow),
                startAngle = tail - 90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = ovalTopLeft,
                size = ovalSize,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
            val angle = Math.toRadians((head - 90f).toDouble())
            val hx = cx + radius * cos(angle).toFloat()
            val hy = cy + radius * sin(angle).toFloat()
            drawCircle(songColor.copy(alpha = 0.25f * ringGlow), 4.5.dp.toPx(), Offset(hx, hy))
            drawCircle(songColor.copy(alpha = ringGlow), 2.2.dp.toPx(), Offset(hx, hy))
        }
        Image(
            painter = painterResource(
                if (playing) R.drawable.ic_streamcloud_music_pause else R.drawable.ic_streamcloud_music_play,
            ),
            contentDescription = null,
            modifier = Modifier.size(24.dp).graphicsLayer {
                alpha = iconAlpha.value
                scaleX = iconScale.value
                scaleY = iconScale.value
            },
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(ink),
        )
    }
}
