package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import android.graphics.Paint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.Haptics
import kotlin.math.floor
import kotlin.math.roundToInt

/** Seven-band manual equalizer, drawn and controlled by Compose. */
class MeeTuneBandSlidersView(
    context: Context,
    initialGains: FloatArray,
) : ComposeView(context) {
    fun interface OnChanged {
        fun changed(gains: FloatArray, done: Boolean)
    }

    private var gains by mutableStateOf(initialGains.toList())
    private var activeBand by mutableIntStateOf(-1)
    private var listener: OnChanged? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            BandSliders(
                gains = gains,
                activeBand = activeBand,
                onActiveBand = { activeBand = it },
                onGainChanged = ::setGain,
                onDragFinished = { listener?.changed(gains.toFloatArray(), true) },
            )
        }
    }

    fun setOnChanged(onChanged: OnChanged?) {
        listener = onChanged
    }

    fun show(nextGains: FloatArray) {
        gains = nextGains.toList()
    }

    private fun setGain(band: Int, value: Float) {
        val current = gains
        if (value == current[band]) return
        if (floor(value) != floor(current[band])) Haptics.tick(this)
        gains = current.toMutableList().also { it[band] = value }
        listener?.changed(gains.toFloatArray(), false)
    }
}

@Composable
private fun BandSliders(
    gains: List<Float>,
    activeBand: Int,
    onActiveBand: (Int) -> Unit,
    onGainChanged: (Int, Float) -> Unit,
    onDragFinished: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val density = LocalDensity.current
    val primary = colorResource(R.color.mobile_color_on_surface)
    val secondary = colorResource(R.color.mobile_color_on_surface_secondary)
    val maxDb = StreamCloudMusicEq.MAX_DB
    val latestGains by rememberUpdatedState(gains)
    val latestSetGain by rememberUpdatedState(onGainChanged)
    val regular = remember(context) { AppFont.regular(context) }
    val bold = remember(context) { AppFont.bold(context) }
    val textPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER } }
    val lift by animateFloatAsState(
        targetValue = if (activeBand >= 0) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 250f),
        label = "eq_band_knob_lift",
    )
    val description = gains.mapIndexed { index, db ->
        "${StreamCloudMusicEq.LABELS[index]}: ${signedGain(db)} dB"
    }.joinToString(". ")
    val topPx = with(density) { 44.dp.toPx() }
    val bottomInset = with(density) { 44.dp.toPx() }
    val trackWidth = with(density) { 5.dp.toPx() }
    val textSize = with(density) { 13.sp.toPx() }
    val knobBase = with(density) { 12.dp.toPx() }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(270.dp)
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val band = (down.position.x / size.width * latestGains.size)
                        .toInt().coerceIn(0, latestGains.lastIndex)
                    onActiveBand(band)
                    fun update(y: Float) {
                        val bottom = size.height - bottomInset
                        val zero = (topPx + bottom) / 2f
                        val halfRange = (bottom - topPx) / 2f
                        if (halfRange <= 0f) return
                        val raw = ((zero - y) / halfRange * maxDb)
                            .coerceIn(-maxDb, maxDb)
                        val snapped = (raw * 2f).roundToInt() / 2f
                        latestSetGain(band, snapped)
                    }
                    down.consume()
                    update(down.position.y)
                    var released = false
                    while (!released) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            update(change.position.y)
                            change.consume()
                        } else {
                            change.consume()
                            released = true
                        }
                    }
                    onActiveBand(-1)
                    onDragFinished()
                }
            },
    ) {
        val top = topPx
        val bottom = size.height - bottomInset
        val zero = (top + bottom) / 2f
        val halfRange = (bottom - top) / 2f
        for (index in gains.indices) {
            val x = size.width * (index + 0.5f) / gains.size
            val value = gains[index]
            val knobY = zero - value / maxDb * halfRange
            drawLine(
                color = primary.copy(alpha = 0.15f),
                start = Offset(x, top),
                end = Offset(x, bottom),
                strokeWidth = trackWidth,
                cap = StrokeCap.Round,
            )
            if (value != 0f) {
                drawLine(
                    color = primary,
                    start = Offset(x, zero),
                    end = Offset(x, knobY),
                    strokeWidth = trackWidth,
                    cap = StrokeCap.Round,
                )
            }
            val bandLift = if (activeBand == index) lift else 0f
            val radius = knobBase + with(density) { 4.dp.toPx() } * bandLift
            drawCircle(
                color = Color.Black.copy(alpha = 0.18f + 0.08f * bandLift),
                radius = radius,
                center = Offset(x, knobY + with(density) { (1f + 2f * bandLift).dp.toPx() }),
            )
            drawCircle(
                color = Color.White.copy(alpha = 1f - 0.84f * bandLift),
                radius = radius,
                center = Offset(x, knobY),
            )
            if (bandLift > 0f) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.92f * bandLift),
                    radius = radius,
                    center = Offset(x, knobY),
                    style = Stroke(with(density) { 0.9.dp.toPx() }),
                )
                drawArc(
                    color = Color.White.copy(alpha = 0.43f * bandLift),
                    startAngle = 200f,
                    sweepAngle = 80f,
                    useCenter = false,
                    topLeft = Offset(x - radius + with(density) { 3.dp.toPx() }, knobY - radius + with(density) { 3.dp.toPx() }),
                    size = Size(2 * (radius - with(density) { 3.dp.toPx() }), 2 * (radius - with(density) { 3.dp.toPx() })),
                    style = Stroke(width = with(density) { 1.6.dp.toPx() }, cap = StrokeCap.Round),
                )
            }
        }
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            textPaint.textSize = textSize
            gains.forEachIndexed { index, value ->
                val x = size.width * (index + 0.5f) / gains.size
                textPaint.color = (if (value != 0f) primary else secondary).toArgb()
                textPaint.typeface = if (value != 0f) bold else regular
                native.drawText(signedGain(value), x, top - with(density) { 18.dp.toPx() }, textPaint)
                textPaint.color = secondary.toArgb()
                textPaint.typeface = regular
                native.drawText(StreamCloudMusicEq.LABELS[index], x, bottom + with(density) { 30.dp.toPx() }, textPaint)
            }
        }
    }
}

private fun signedGain(value: Float): String {
    val number = if (value == value.roundToInt().toFloat()) value.roundToInt().toString()
    else String.format(java.util.Locale.US, "%.1f", value)
    return if (value > 0f) "+$number" else number
}
