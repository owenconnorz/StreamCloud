package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import android.util.TypedValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.BatterySaver
import com.newtube.mobile.ui.common.NavLens
import com.newtube.mobile.ui.common.StreamCloudThemeAttributes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Crossfade label, waveform, and slider, all rendered by Compose. */
class MeeTuneCrossfadeControlView(
    context: Context,
    initialSeconds: Int,
) : ComposeView(context) {
    fun interface OnProgressChanged {
        fun changed(seconds: Int)
    }

    private var seconds by mutableIntStateOf(initialSeconds.coerceIn(0, 12))
    private var dragging by mutableStateOf(false)
    private var listener: OnProgressChanged? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            CrossfadeControl(
                seconds = seconds,
                dragging = dragging,
                onSecondsChanged = {
                    seconds = it
                    listener?.changed(it)
                },
                onDraggingChanged = { dragging = it },
            )
        }
    }

    fun setOnProgressChanged(onProgressChanged: OnProgressChanged?) {
        listener = onProgressChanged
    }
}

@Composable
private fun CrossfadeControl(
    seconds: Int,
    dragging: Boolean,
    onSecondsChanged: (Int) -> Unit,
    onDraggingChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val ink = colorResource(R.color.mobile_color_on_surface)
    val font = remember(context) { FontFamily(AppFont.regular(context)) }
    val animations = BatterySaver.animationsEnabled(context) && !NavLens.lowEnd(context)
    val accent = remember(context, ink) {
        TypedValue().let {
            if (context.theme.resolveAttribute(StreamCloudThemeAttributes.ACCENT, it, true)) {
                Color(it.data)
            } else {
                ink
            }
        }
    }
    val valueText = if (seconds == 0) stringResource(R.string.streamcloud_music_crossfade_off)
    else stringResource(R.string.streamcloud_music_crossfade_seconds, seconds)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.streamcloud_music_crossfade),
                modifier = Modifier.weight(1f),
                color = ink,
                fontSize = 17.sp,
                fontFamily = font,
            )
            Text(
                text = valueText,
                color = colorResource(R.color.mobile_color_on_surface_secondary),
                fontSize = 17.sp,
                fontFamily = font,
            )
        }
        CrossfadeWaveform(
            seconds = seconds,
            dragging = dragging && animations,
            animations = animations,
            ink = ink,
            accent = accent,
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, top = 12.dp, end = 8.dp),
        )
        Box(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
            MeeTuneGlassSlider(
                hostView = androidx.compose.ui.platform.LocalView.current,
                progress = seconds,
                max = 12,
                description = context.getString(R.string.streamcloud_music_crossfade),
                snapTo = null,
                hapticOnProgressChange = true,
                onProgressChanged = onSecondsChanged,
                onDraggingChanged = onDraggingChanged,
            )
        }
    }
}

@Composable
private fun CrossfadeWaveform(
    seconds: Int,
    dragging: Boolean,
    animations: Boolean,
    ink: Color,
    accent: Color,
    modifier: Modifier,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val share by animateFloatAsState(
        targetValue = seconds / 12f,
        animationSpec = if (animations) {
            spring(dampingRatio = 0.55f, stiffness = 110f)
        } else {
            snap()
        },
        label = "crossfade_share",
    )
    var phase by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val energy by animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 220),
        label = "crossfade_energy",
    )
    LaunchedEffect(dragging) {
        if (dragging) {
            while (true) {
                withFrameNanos { phase = it / 1_000_000_000f }
            }
        }
    }
    Canvas(modifier = modifier.height(56.dp)) {
        val width = size.width
        val centerY = size.height / 2f
        val half = centerY - with(density) { 2.dp.toPx() }
        val step = with(density) { 5.dp.toPx() }
        val overlap = width * 0.5f * max(0f, share)
        val start = (width - overlap) / 2f
        val bars = (width / step).toInt()
        for (i in 0 until bars) {
            for (song in 0..1) {
                val x = (i + 0.25f + 0.5f * song) * step
                val f = if (overlap < 1f) {
                    if (x < width / 2f) 0f else 1f
                } else {
                    ((x - start) / overlap).coerceIn(0f, 1f)
                }
                val gain = if (song == 0) cos(f * PI / 2).toFloat() else sin(f * PI / 2).toFloat()
                if (gain < 0.03f) continue
                val grain = (sin(i * 12.9898 + song * 78.233) * 43758.5453).let { kotlin.math.abs(it) % 1 }
                var amplitude = (0.42 + 0.3 * sin(i * 0.33 + song * 2.1) + 0.28 * grain).toFloat()
                amplitude *= 1f - 0.4f * energy +
                    0.4f * energy * (0.5f + 0.5f * sin(phase * 11 + i * 0.9 + song * 3).toFloat())
                val height = max(with(density) { 1.3.dp.toPx() }, half * gain * amplitude)
                drawLine(
                    color = (if (song == 0) ink else accent).copy(alpha = 0.3f + 0.7f * gain),
                    start = Offset(x, centerY - height),
                    end = Offset(x, centerY + height),
                    strokeWidth = with(density) { 2.6.dp.toPx() },
                    cap = StrokeCap.Round,
                )
            }
        }
        val seam = 1f - min(1f, overlap / with(density) { 8.dp.toPx() })
        if (seam > 0f) {
            drawLine(
                color = ink.copy(alpha = 120f / 255f * seam),
                start = Offset(width / 2f, 0f),
                end = Offset(width / 2f, size.height),
                strokeWidth = with(density) { 1.2.dp.toPx() },
            )
        }
    }
}
