package com.newtube.mobile.ui.playback

import kotlin.jvm.JvmName
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.newtube.mobile.ui.common.GlowProgressBar
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

open class MeeTunePlayerSeekBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    private val trackHeightDp: Float = 8f,
    private val supportsPictureThumb: Boolean = true,
) : ComposeView(context, attrs) {
    fun interface OnValueChangeListener {
        fun onProgressChanged(bar: MeeTunePlayerSeekBarView, progress: Int, fromUser: Boolean)
        fun onStartTrackingTouch(bar: MeeTunePlayerSeekBarView) {}
        fun onStopTrackingTouch(bar: MeeTunePlayerSeekBarView) {}
    }

    @get:JvmName("getComposeProgress")
    @set:JvmName("setComposeProgress")
    private var progress by mutableIntStateOf(0)
    private var maximum by mutableIntStateOf(100)
    private var barMode by mutableIntStateOf(0)
    @get:JvmName("getComposeWavy")
    @set:JvmName("setComposeWavy")
    private var wavy by mutableStateOf(false)
    @get:JvmName("getComposeWaveColor")
    @set:JvmName("setComposeWaveColor")
    private var waveColor by mutableIntStateOf(0xFFF2F2F2.toInt())
    @get:JvmName("getComposeMoving")
    @set:JvmName("setComposeMoving")
    private var moving by mutableStateOf(false)
    private var windowFocused by mutableStateOf(true)
    private var thumbEnabled by mutableStateOf(false)
    private var thumbPlaying by mutableStateOf(true)
    private var thumbDrawable by mutableStateOf<Drawable?>(null)
    private var padStart by mutableIntStateOf(if (supportsPictureThumb) 0 else (12 * resources.displayMetrics.density).toInt())
    private var padEnd by mutableIntStateOf(if (supportsPictureThumb) 0 else (12 * resources.displayMetrics.density).toInt())
    private var tracking by mutableStateOf(false)
    private var composeEnabled by mutableStateOf(true)
    private var listener: OnValueChangeListener? = null
    private val head = GlowProgressBar.Head()
    private val drawableHandler = Handler(Looper.getMainLooper())
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x73FFFFFF
        maskFilter = BlurMaskFilter(7 * resources.displayMetrics.density, BlurMaskFilter.Blur.NORMAL)
    }
    private val thumbCallback = object : Drawable.Callback {
        override fun invalidateDrawable(who: Drawable) {
            if (who === thumbDrawable) invalidate()
        }

        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
            drawableHandler.postAtTime(what, `when`)
        }

        override fun unscheduleDrawable(who: Drawable, what: Runnable) {
            drawableHandler.removeCallbacks(what)
        }
    }

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            SeekBarContent(
                progress = progress,
                maximum = maximum,
                trackHeightDp = trackHeightDp,
                barMode = barMode,
                wavy = wavy,
                waveColor = waveColor,
                moving = moving,
                windowFocused = windowFocused,
                thumbDrawable = thumbDrawable,
                enabled = composeEnabled,
                padStartPx = padStart,
                padEndPx = padEnd,
                context = context,
                head = head,
                haloPaint = haloPaint,
                onProgressFromUser = ::setProgressFromUser,
                onStart = ::startTracking,
                onStop = ::stopTracking,
            )
        }
    }

    fun setMax(value: Int) {
        maximum = value.coerceAtLeast(0)
        setProgress(progress.coerceAtMost(maximum))
    }

    fun getMax(): Int = maximum

    fun setProgress(value: Int) {
        val next = value.coerceIn(0, maximum)
        if (progress == next) return
        progress = next
        listener?.onProgressChanged(this, next, false)
    }

    fun getProgress(): Int = progress

    fun setOnValueChangeListener(value: OnValueChangeListener?) {
        listener = value
    }

    fun setBar(value: Int) {
        barMode = value
    }

    fun setWavy(value: Boolean) {
        wavy = value
    }

    fun setWaveColor(value: Int) {
        waveColor = value
    }

    fun setMoving(value: Boolean) {
        moving = value
    }

    fun setPictureThumb(value: Boolean) {
        thumbEnabled = value && supportsPictureThumb
        if (isAttachedToWindow) loadThumb() else dropThumb()
    }

    fun setPicturePlaying(value: Boolean) {
        thumbPlaying = value
        SeekThumb.setMoving(thumbDrawable, value)
    }

    fun setSeekPadding(left: Int, top: Int, right: Int, bottom: Int) {
        padStart = left
        padEnd = right
    }

    fun isTracking(): Boolean = tracking

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        composeEnabled = enabled
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        windowFocused = hasWindowFocus
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        loadThumb()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) {
            dropThumb()
            loadThumb()
        }
    }

    override fun onDetachedFromWindow() {
        dropThumb()
        super.onDetachedFromWindow()
    }

    private fun loadThumb() {
        if (!thumbEnabled || !isAttachedToWindow) return
        dropThumb()
        thumbDrawable = SeekThumb.load(context, true)?.also {
            it.callback = thumbCallback
            SeekThumb.setMoving(it, thumbPlaying)
        }
    }

    private fun dropThumb() {
        thumbDrawable?.let {
            it.callback = null
            SeekThumb.setMoving(it, false)
        }
        thumbDrawable = null
    }

    private fun setProgressFromUser(value: Int) {
        val next = value.coerceIn(0, maximum)
        if (progress == next) return
        progress = next
        listener?.onProgressChanged(this, next, true)
    }

    private fun startTracking() {
        if (tracking || !isEnabled) return
        tracking = true
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        listener?.onStartTrackingTouch(this)
    }

    private fun stopTracking() {
        if (!tracking) return
        tracking = false
        listener?.onStopTrackingTouch(this)
    }

    companion object {
        const val CAPSULE = 1
        const val WAVEFORM = 2
        const val THUMB_DP = 11f
    }
}

class MeeTunePlayerVolumeBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MeeTunePlayerSeekBarView(context, attrs, 4f, false)

@Composable
private fun SeekBarContent(
    progress: Int,
    maximum: Int,
    trackHeightDp: Float,
    barMode: Int,
    wavy: Boolean,
    waveColor: Int,
    moving: Boolean,
    windowFocused: Boolean,
    thumbDrawable: Drawable?,
    enabled: Boolean,
    padStartPx: Int,
    padEndPx: Int,
    context: Context,
    head: GlowProgressBar.Head,
    haloPaint: Paint,
    onProgressFromUser: (Int) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val pop = remember { Animatable(0f) }
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(moving, windowFocused) {
        if (moving && windowFocused) {
            var previousFrame = 0L
            while (true) {
                val frame = withFrameNanos { it }
                if (previousFrame != 0L) {
                    phase = (phase + (frame - previousFrame) / 1_000_000f * WAVE_SPEED) % (2f * PI.toFloat())
                }
                previousFrame = frame
            }
        }
    }

    val value = progress.coerceIn(0, maximum.coerceAtLeast(0))
    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(maximum, enabled, padStartPx, padEndPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!enabled || maximum <= 0) return@awaitEachGesture
                    onStart()
                    scope.launch { pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessLow)) }
                    val usableWidth = (size.width - padStartPx - padEndPx).coerceAtLeast(1)
                    fun update(x: Float) {
                        val fraction = ((x - padStartPx) / usableWidth).coerceIn(0f, 1f)
                        onProgressFromUser((fraction * maximum).roundToInt())
                    }
                    update(down.position.x)
                    down.consume()
                    try {
                        var finished = false
                        while (!finished) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                finished = true
                            } else {
                                update(change.position.x)
                                change.consume()
                            }
                        }
                    } finally {
                        onStop()
                        scope.launch { pop.animateTo(0f, tween(320)) }
                    }
                }
            }
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..maximum.coerceAtLeast(1).toFloat())
                setProgress { requested ->
                    if (!enabled) return@setProgress false
                    onStart()
                    onProgressFromUser(requested.roundToInt().coerceIn(0, maximum))
                    onStop()
                    true
                }
            },
    ) {
        val width = size.width
        val height = size.height
        val left = padStartPx.toFloat()
        val right = (width - padEndPx).coerceAtLeast(left)
        val span = right - left
        val fraction = if (maximum > 0) value.toFloat() / maximum else 0f
        val x = left + span * fraction
        val cy = height / 2f
        val popValue = pop.value

        when {
            barMode == MeeTunePlayerSeekBarView.CAPSULE -> {
                val half = with(density) { 3.5.dp.toPx() } * (1f + 0.7f * popValue)
                val radius = CornerRadius(half, half)
                drawRoundRect(Color(0x47FFFFFF), Offset(left, cy - half), Size(span, half * 2), radius)
                drawRoundRect(Color(0xF2FFFFFF), Offset(left, cy - half), Size(span * fraction, half * 2), radius)
            }
            barMode == MeeTunePlayerSeekBarView.WAVEFORM -> drawWaveform(
                x = x,
                width = width,
                height = height,
                density = density,
                pop = popValue,
            )
            wavy -> drawWave(
                x = x,
                width = width,
                height = height,
                density = density,
                pop = popValue,
                phase = phase,
                waveColor = waveColor,
                showDot = thumbDrawable == null,
            )
            else -> {
                val line = with(density) { trackHeightDp.dp.toPx() }
                val half = line / 2f * (1f + 0.6f * popValue)
                val thin = trackHeightDp < 6f
                drawRoundRect(
                    color = if (thin) Color(0x26FFFFFF) else Color(0x40FFFFFF),
                    topLeft = Offset(left, cy - line / 2),
                    size = Size(span, line),
                    cornerRadius = CornerRadius(line / 2, line / 2),
                )
                if (maximum > 0 && fraction > 0f && GlowProgressBar.enabled(context)) {
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        haloPaint.color = if (thin) 0x33FFFFFF else 0x73FFFFFF
                        native.drawRoundRect(RectF(left, cy - half, x, cy + half), half, half, haloPaint)
                        if (fraction < 1f) {
                            head.draw(
                                context,
                                native,
                                x,
                                cy,
                                (if (thin) 12f else 20f) * density.density * (1f + 0.5f * popValue),
                                if (thin) 0x80FFFFFF.toInt() else 0xFFFFFFFF.toInt(),
                            )
                        }
                    }
                }
                if (fraction > 0f) {
                    val playedWidth = max(span * fraction, 2f * half).coerceAtMost(span)
                    drawRoundRect(
                        color = if (thin) Color(0x99FFFFFF) else Color(0xF2FFFFFF),
                        topLeft = Offset(left, cy - half),
                        size = Size(playedWidth, half * 2),
                        cornerRadius = CornerRadius(half, half),
                    )
                }
            }
        }

        if (maximum > 0 && thumbDrawable != null) {
            drawPictureThumb(thumbDrawable, x, cy, density, popValue)
        }
    }
}

private fun DrawScope.drawWaveform(
    x: Float,
    width: Float,
    height: Float,
    density: androidx.compose.ui.unit.Density,
    pop: Float,
) {
    val cy = height / 2f
    val bar = with(density) { 3.dp.toPx() }
    val step = with(density) { 5.5.dp.toPx() }
    val count = ((width + step - bar) / step).toInt()
    val lead = (width - (count * step - (step - bar))) / 2f
    for (i in 0 until count) {
        val left = lead + i * step
        val level = 0.5 + 0.28 * sin(i * 0.55) + 0.22 * sin(i * 1.9 + 1)
        val half = ((2 + 9 * level) * density.density).toFloat() * (1f + 0.15f * pop)
        drawRoundRect(
            Color(0x47FFFFFF),
            Offset(left, cy - half),
            Size(bar, half * 2),
            CornerRadius(bar / 2, bar / 2),
        )
        val done = ((x - left) / bar).coerceIn(0f, 1f)
        if (done > 0f) {
            drawRoundRect(
                Color(1f, 1f, 1f, (0xF2 / 255f) * done),
                Offset(left, cy - half),
                Size(bar, half * 2),
                CornerRadius(bar / 2, bar / 2),
            )
        }
    }
}

private fun DrawScope.drawWave(
    x: Float,
    width: Float,
    height: Float,
    density: androidx.compose.ui.unit.Density,
    pop: Float,
    phase: Float,
    waveColor: Int,
    showDot: Boolean,
) {
    val cy = height / 2f
    val stroke = with(density) { 4.dp.toPx() }
    val gap = with(density) { 4.dp.toPx() }
    val radius = with(density) { MeeTunePlayerSeekBarView.THUMB_DP.dp.toPx() } * (1f + 0.2f * pop)
    val start = stroke / 2f
    val end = width - stroke / 2f
    if (x + radius + gap < end) {
        drawLine(Color(0x40FFFFFF), Offset(x + radius + gap, cy), Offset(end, cy), stroke, StrokeCap.Round)
    }
    val played = x - radius - gap
    if (played > start) {
        val amplitude = with(density) { 3.dp.toPx() } * (1f - pop)
        val wavelength = with(density) { 32.dp.toPx() }
        val increment = density.density
        val path = Path().apply {
            moveTo(start, cy + amplitude * sin(-phase.toDouble()).toFloat())
            var position = start + increment
            while (position < played) {
                lineTo(position, cy + amplitude * sin((2f * PI.toFloat() * (position - start) / wavelength - phase).toDouble()).toFloat())
                position += increment
            }
            lineTo(played, cy + amplitude * sin((2f * PI.toFloat() * (played - start) / wavelength - phase).toDouble()).toFloat())
        }
        drawPath(path, Color(waveColor), style = Stroke(stroke, cap = StrokeCap.Round))
    }
    if (showDot) {
        drawCircle(Color.White, radius = radius, center = Offset(x, cy))
        drawCircle(Color(waveColor), radius = radius - with(density) { 3.5.dp.toPx() }, center = Offset(x, cy))
    }
}

private fun DrawScope.drawPictureThumb(
    drawable: Drawable,
    x: Float,
    cy: Float,
    density: androidx.compose.ui.unit.Density,
    pop: Float,
) {
    val half = with(density) { MeeTunePlayerSeekBarView.THUMB_DP.dp.toPx() } * (1f + 0.2f * pop)
    val center = x.coerceIn(half, size.width - half)
    drawIntoCanvas { canvas ->
        drawable.setBounds(
            (center - half).roundToInt(),
            (cy - half).roundToInt(),
            (center + half).roundToInt(),
            (cy + half).roundToInt(),
        )
        drawable.draw(canvas.nativeCanvas)
    }
}

private val WAVE_SPEED = (2.0 * PI / 1500.0).toFloat()
