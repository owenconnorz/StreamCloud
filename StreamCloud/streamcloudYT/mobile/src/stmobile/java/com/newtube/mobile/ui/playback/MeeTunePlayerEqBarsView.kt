package com.newtube.mobile.ui.playback

import kotlin.jvm.JvmName
import android.content.Context
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.util.AttributeSet
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicBars
import kotlin.math.max
import kotlin.math.min

/** Five cover-colored equalizer bars, animated only while the queue row is visible. */
class MeeTunePlayerEqBarsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    @get:JvmName("getComposePlayingState")
    @set:JvmName("setComposePlayingState")
    private var playing by mutableStateOf(false)
    private var accent by mutableStateOf(0xFF5BE38A.toInt())
    private var windowFocused by mutableStateOf(true)
    private var shown by mutableStateOf(false)

    init {
        if (Build.VERSION.SDK_INT < 28) setLayerType(LAYER_TYPE_SOFTWARE, null)
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            PlayerEqBars(
                playing = playing,
                accent = accent,
                windowFocused = windowFocused,
                shown = shown,
            )
        }
    }

    fun setColor(color: Int) {
        accent = color
    }

    fun setPlaying(value: Boolean) {
        playing = value
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        windowFocused = hasWindowFocus
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        shown = isShown
    }

    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        shown = isShown
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        shown = isShown
    }

    override fun onDetachedFromWindow() {
        shown = false
        super.onDetachedFromWindow()
    }
}

@Composable
private fun PlayerEqBars(
    playing: Boolean,
    accent: Int,
    windowFocused: Boolean,
    shown: Boolean,
) {
    val color by animateColorAsState(
        targetValue = Color(accent),
        animationSpec = tween(durationMillis = 600),
        label = "music_player_eq_color",
    )
    val density = LocalDensity.current
    val audioBars = remember { StreamCloudMusicBars(5) }
    val rest = remember { floatArrayOf(0.3f, 0.55f, 0.8f, 0.55f, 0.3f) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val rect = remember { RectF() }
    var motion by remember { mutableFloatStateOf(0f) }
    var levels by remember { mutableStateOf(List(5) { 0f }) }

    LaunchedEffect(playing, windowFocused, shown) {
        if (!shown) return@LaunchedEffect
        var previousFrame = 0L
        while (playing && windowFocused || motion > 0f) {
            val frame = withFrameNanos { it }
            if (previousFrame != 0L) {
                val moving = playing && windowFocused
                if (moving) {
                    audioBars.update()
                    levels = audioBars.level.toList()
                }
                motion = max(0f, min(1f, motion + if (moving) 0.08f else -0.06f))
            }
            previousFrame = frame
        }
        if (!playing || !windowFocused) motion = 0f
    }

    Canvas(Modifier.fillMaxSize()) {
        val inset = if (size.width <= with(density) { 18.dp.toPx() }) 0f else 6.dp.toPx()
        val width = (size.width - inset * 2).coerceAtLeast(0f)
        val height = (size.height - inset * 2).coerceAtLeast(0f)
        if (width <= 0f || height <= 0f) return@Canvas
        val barWidth = width / 9f
        val gap = (width - 5f * barWidth) / 4f
        val colorInt = color.toArgb()
        paint.color = colorInt
        paint.setShadowLayer(6.dp.toPx(), 0f, 0f, (colorInt and 0x00FFFFFF) or 0xCC000000.toInt())
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            native.translate(inset, inset)
            for (index in 0 until 5) {
                val dance = 0.15f + 0.85f * levels[index]
                val level = rest[index] + (dance - rest[index]) * motion
                val barHeight = max(barWidth, height * 0.8f * level)
                val left = index * (barWidth + gap)
                rect.set(left, (height - barHeight) / 2f, left + barWidth, (height + barHeight) / 2f)
                native.drawRoundRect(rect, barWidth / 2f, barWidth / 2f, paint)
            }
            native.restore()
        }
    }
}
