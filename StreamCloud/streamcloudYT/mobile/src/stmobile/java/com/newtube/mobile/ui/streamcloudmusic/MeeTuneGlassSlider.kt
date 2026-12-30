package com.newtube.mobile.ui.streamcloudmusic

import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.BatterySaver
import com.newtube.mobile.ui.common.Haptics
import com.newtube.mobile.ui.common.NavLens
import kotlin.math.abs
import kotlin.math.roundToInt

/** Glass slider rendered in Compose, with the same touch range and accessible value actions. */
@Composable
internal fun MeeTuneGlassSlider(
    hostView: View,
    progress: Int,
    max: Int,
    description: String,
    snapTo: Int?,
    hapticOnProgressChange: Boolean,
    onProgressChanged: (Int) -> Unit,
    onDraggingChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val latestProgress by rememberUpdatedState(progress)
    val latestChange by rememberUpdatedState(onProgressChanged)
    val latestDragging by rememberUpdatedState(onDraggingChanged)
    val rail = colorResource(R.color.meetube_switch_off)
    val fill = colorResource(R.color.meetube_accent)
    val animations = BatterySaver.animationsEnabled(context) && !NavLens.lowEnd(context)
    var dragging by remember { mutableStateOf(false) }
    val lift by animateFloatAsState(
        targetValue = if (dragging && animations) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 450f),
        label = "music_glass_slider_lift",
    )
    val position by animateFloatAsState(
        targetValue = (progress.toFloat() / max.coerceAtLeast(1)).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "music_glass_slider_position",
    )
    val sideRoom = with(density) { 29.dp.toPx() }
    val endInset = with(density) { 19.dp.toPx() }
    val railHeight = with(density) { 6.dp.toPx() }
    val lensWidth = with(density) { 58.dp.toPx() }
    val lensHeight = with(density) { 38.dp.toPx() }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .semantics {
                contentDescription = description
                role = Role.Slider
                progressBarRangeInfo = ProgressBarRangeInfo(progress.toFloat(), 0f, max.toFloat(), max - 1)
                setProgress { requested ->
                    var next = requested.roundToInt().coerceIn(0, max)
                    if (snapTo != null && next != snapTo && abs(next - snapTo) <= 3) next = snapTo
                    latestChange(next)
                    true
                }
            }
            .pointerInput(max, snapTo, hapticOnProgressChange) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    dragging = true
                    latestDragging(true)
                    Haptics.tick(hostView)
                    fun update(x: Float) {
                        val span = (size.width - 2 * sideRoom).coerceAtLeast(1f)
                        val fraction = ((x - sideRoom) / span).coerceIn(0f, 1f)
                        var next = (fraction * max).roundToInt()
                        if (snapTo != null && next != snapTo && abs(next - snapTo) <= 3) {
                            next = snapTo
                            Haptics.tick(hostView)
                        }
                        if (next != latestProgress) {
                            if (hapticOnProgressChange) Haptics.tick(hostView)
                            latestChange(next)
                        }
                    }
                    down.consume()
                    update(down.position.x)
                    var released = false
                    while (!released) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            update(change.position.x)
                            change.consume()
                        } else {
                            change.consume()
                            released = true
                        }
                    }
                    dragging = false
                    latestDragging(false)
                }
            },
    ) {
        val width = size.width
        val centerY = size.height / 2f
        val railLeft = sideRoom - endInset
        val railRight = width - railLeft
        val travel = width - 2 * sideRoom
        val knobX = sideRoom + travel * position
        drawRoundRect(
            color = rail,
            topLeft = Offset(railLeft, centerY - railHeight / 2),
            size = Size(railRight - railLeft, railHeight),
            cornerRadius = CornerRadius(railHeight / 2),
        )
        drawRoundRect(
            color = fill,
            topLeft = Offset(railLeft, centerY - railHeight / 2),
            size = Size((knobX - railLeft).coerceAtLeast(0f), railHeight),
            cornerRadius = CornerRadius(railHeight / 2),
        )
        val scale = 0.655f + 0.345f * lift
        val knobWidth = lensWidth * scale
        val knobHeight = lensHeight * scale
        val bounds = Size(knobWidth, knobHeight)
        val topLeft = Offset(knobX - knobWidth / 2, centerY - knobHeight / 2)
        val radius = CornerRadius(knobHeight / 2)
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.18f + 0.08f * lift),
            topLeft = topLeft + Offset(0f, with(density) { (1f + 2f * lift).dp.toPx() }),
            size = bounds,
            cornerRadius = radius,
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 1f - 0.84f * lift),
            topLeft = topLeft,
            size = bounds,
            cornerRadius = radius,
        )
        if (lift > 0f && animations) {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.92f * lift),
                topLeft = topLeft,
                size = bounds,
                cornerRadius = radius,
                style = Stroke(with(density) { 0.9.dp.toPx() }),
            )
            val inset = with(density) { 3.dp.toPx() }
            drawArc(
                color = Color.White.copy(alpha = 0.43f * lift),
                startAngle = 200f,
                sweepAngle = 80f,
                useCenter = false,
                topLeft = topLeft + Offset(inset, inset),
                size = Size(knobWidth - 2 * inset, knobHeight - 2 * inset),
                style = Stroke(width = with(density) { 1.6.dp.toPx() }, cap = StrokeCap.Round),
            )
        }
    }
}
