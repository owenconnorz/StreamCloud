package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.Haptics
import kotlin.math.roundToInt

/** Dynamic equalizer tone pad, drawn and controlled by Compose. */
class MeeTuneTonePadView(
    context: Context,
    initialX: Int,
    initialY: Int,
) : ComposeView(context) {
    fun interface OnChanged {
        fun changed(x: Int, y: Int)
    }

    private var toneX by mutableIntStateOf(initialX.coerceIn(-StreamCloudMusicEq.TONE_STEPS, StreamCloudMusicEq.TONE_STEPS))
    private var toneY by mutableIntStateOf(initialY.coerceIn(-StreamCloudMusicEq.TONE_STEPS, StreamCloudMusicEq.TONE_STEPS))
    private var listener: OnChanged? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            TonePad(
                toneX = toneX,
                toneY = toneY,
                onChanged = { x, y ->
                    if (toneX != x || toneY != y) {
                        toneX = x
                        toneY = y
                        Haptics.tick(this@MeeTuneTonePadView)
                        listener?.changed(x, y)
                    }
                },
            )
        }
    }

    fun setOnChanged(onChanged: OnChanged?) {
        listener = onChanged
    }
}

@Composable
private fun TonePad(
    toneX: Int,
    toneY: Int,
    onChanged: (Int, Int) -> Unit,
) {
    val density = LocalDensity.current
    val primary = colorResource(R.color.mobile_color_on_surface)
    val latestOnChanged by rememberUpdatedState(onChanged)
    val latestToneX by rememberUpdatedState(toneX)
    val latestToneY by rememberUpdatedState(toneY)
    var dragging by remember { mutableStateOf(false) }
    var settling by remember { mutableStateOf(false) }
    var targetX by remember { mutableFloatStateOf(0f) }
    var targetY by remember { mutableFloatStateOf(0f) }
    val puckX by animateFloatAsState(
        targetValue = targetX,
        animationSpec = if (settling) tween(durationMillis = 180) else snap(),
        label = "eq_tone_puck_x",
    )
    val puckY by animateFloatAsState(
        targetValue = targetY,
        animationSpec = if (settling) tween(durationMillis = 180) else snap(),
        label = "eq_tone_puck_y",
    )
    val lift by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 250f),
        label = "eq_tone_puck_lift",
    )
    val description = androidx.compose.ui.res.stringResource(
        R.string.streamcloud_music_eq_tone_desc,
        signedStep(toneX),
        signedStep(toneY),
    )
    val steps = StreamCloudMusicEq.TONE_STEPS
    val inset = with(density) { 32.dp.toPx() }
    val faint = primary.copy(alpha = 0.25f)
    val strong = primary.copy(alpha = 0.60f)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(270.dp)
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    dragging = true
                    settling = false
                    targetX = down.position.x
                    targetY = down.position.y
                    down.consume()
                    fun update(position: Offset) {
                        val px = position.x.coerceIn(inset, size.width - inset)
                        val py = position.y.coerceIn(inset, size.height - inset)
                        val cellX = (size.width - 2 * inset) / (steps * 2)
                        val cellY = (size.height - 2 * inset) / (steps * 2)
                        val x = ((px - inset) / cellX).roundToInt() - steps
                        val y = steps - ((py - inset) / cellY).roundToInt()
                        latestOnChanged(
                            x.coerceIn(-steps, steps),
                            y.coerceIn(-steps, steps),
                        )
                    }
                    update(down.position)
                    var released = false
                    while (!released) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            targetX = change.position.x
                            targetY = change.position.y
                            update(change.position)
                            change.consume()
                        } else {
                            change.consume()
                            released = true
                        }
                    }
                    dragging = false
                    if (size.width > 0 && size.height > 0) {
                        settling = true
                        val target = pointFor(latestToneX, latestToneY, size.toSize(), inset, steps)
                        targetX = target.x
                        targetY = target.y
                    }
                }
            },
    ) {
        val cellX = (size.width - 2 * inset) / (steps * 2)
        val cellY = (size.height - 2 * inset) / (steps * 2)
        for (x in -steps..steps) {
            for (y in -steps..steps) {
                drawCircle(
                    color = if (x == 0 || y == 0) strong else faint,
                    radius = with(density) { 2.2.dp.toPx() },
                    center = Offset(inset + (x + steps) * cellX, inset + (steps - y) * cellY),
                )
            }
        }
        val target = pointFor(toneX, toneY, size, inset, steps)
        val center = if (dragging || settling) Offset(puckX, puckY) else target
        val radius = with(density) { (16f + 6f * lift).dp.toPx() }
        drawCircle(
            color = Color.Black.copy(alpha = 0.18f + 0.08f * lift),
            radius = radius,
            center = center + Offset(0f, with(density) { (1f + 2f * lift).dp.toPx() }),
        )
        drawCircle(
            color = Color.White.copy(alpha = 1f - 0.84f * lift),
            radius = radius,
            center = center,
        )
        if (lift > 0f) {
            drawCircle(
                color = Color.White.copy(alpha = 0.92f * lift),
                radius = radius,
                center = center,
                style = Stroke(with(density) { 0.9.dp.toPx() }),
            )
            val insetRadius = radius - with(density) { 3.dp.toPx() }
            drawArc(
                color = Color.White.copy(alpha = 0.43f * lift),
                startAngle = 200f,
                sweepAngle = 80f,
                useCenter = false,
                topLeft = center - Offset(insetRadius, insetRadius),
                size = Size(insetRadius * 2, insetRadius * 2),
                style = Stroke(width = with(density) { 1.6.dp.toPx() }, cap = StrokeCap.Round),
            )
        }
    }
}

private fun pointFor(x: Int, y: Int, size: Size, inset: Float, steps: Int): Offset {
    val cellX = (size.width - 2 * inset) / (steps * 2)
    val cellY = (size.height - 2 * inset) / (steps * 2)
    return Offset(
        inset + (x + steps) * cellX,
        inset + (steps - y) * cellY,
    )
}

private fun signedStep(value: Int): String = if (value > 0) "+$value" else value.toString()
