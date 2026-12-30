package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import com.liskovsoft.smartyoutubetv2.tv.R
import kotlin.math.sin

open class MeeTunePlayerSkipButtonView(
    context: Context,
    attrs: AttributeSet?,
    private val forward: Boolean,
) : ComposeView(context, attrs) {
    private var iconResource by mutableIntStateOf(
        if (forward) R.drawable.ic_streamcloud_music_forward else R.drawable.ic_streamcloud_music_rewind,
    )
    private var tint by mutableIntStateOf(android.graphics.Color.WHITE)
    @get:JvmName("getComposePlain")
    @set:JvmName("setComposePlain")
    private var plain by mutableStateOf(false)
    private var padLeft by mutableIntStateOf((16 * resources.displayMetrics.density).toInt())
    private var padTop by mutableIntStateOf((16 * resources.displayMetrics.density).toInt())
    private var padRight by mutableIntStateOf((16 * resources.displayMetrics.density).toInt())
    private var padBottom by mutableIntStateOf((16 * resources.displayMetrics.density).toInt())
    private var dashVersion by mutableIntStateOf(0)
    private var dashDirection by mutableIntStateOf(if (forward) 1 else -1)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            SkipButton(
                iconResource = iconResource,
                tint = tint,
                plain = plain,
                padLeft = padLeft,
                padTop = padTop,
                padRight = padRight,
                padBottom = padBottom,
                dashVersion = dashVersion,
                dashDirection = dashDirection,
                onClick = { performClick() },
            )
        }
    }

    fun setPlain(isPlain: Boolean) {
        plain = isPlain
    }

    fun setImageTintList(colors: ColorStateList?) {
        tint = colors?.defaultColor ?: android.graphics.Color.WHITE
    }

    fun setIconPadding(left: Int, top: Int, right: Int, bottom: Int) {
        padLeft = left
        padTop = top
        padRight = right
        padBottom = bottom
    }

    fun dash(direction: Int) {
        dashDirection = if (direction >= 0) 1 else -1
        dashVersion += 1
    }
}

class MeeTunePlayerPreviousButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MeeTunePlayerSkipButtonView(context, attrs, false)

class MeeTunePlayerNextButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MeeTunePlayerSkipButtonView(context, attrs, true)

@Composable
private fun SkipButton(
    iconResource: Int,
    tint: Int,
    plain: Boolean,
    padLeft: Int,
    padTop: Int,
    padRight: Int,
    padBottom: Int,
    dashVersion: Int,
    dashDirection: Int,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val density = LocalDensity.current
    val dashProgress = remember { Animatable(1f) }
    LaunchedEffect(dashVersion) {
        if (dashVersion > 0) {
            dashProgress.snapTo(0f)
            dashProgress.animateTo(1f, tween(380))
        }
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = minOf(size.width, size.height) * 0.46f
            if (!plain) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.25f), Color.Transparent),
                        radius = radius,
                    ),
                    radius = radius,
                )
            }
            if (pressed) {
                drawCircle(Color.White.copy(alpha = 0.16f), radius = radius * 0.78f)
                drawCircle(Color.White.copy(alpha = 0.3f), radius = radius * 0.78f, style = Stroke(1.dp.toPx()))
            }
        }
        if (dashVersion == 0 || dashProgress.value <= 0f || dashProgress.value >= 1f) {
            SkipIcon(
                resource = iconResource,
                tint = tint,
                padLeft = padLeft,
                padTop = padTop,
                padRight = padRight,
                padBottom = padBottom,
            )
        } else {
            val next = dashDirection > 0
            val progress = dashProgress.value
            for (index in 0..1) {
                val leading = index == 0
                val start = if (leading) 0f else 0.25f
                val t = ((progress - start) / (1f - start)).coerceIn(0f, 1f)
                val right = leading == next
                val resource = when {
                    next && right -> R.drawable.ic_streamcloud_music_forward_b
                    next -> R.drawable.ic_streamcloud_music_forward_a
                    right -> R.drawable.ic_streamcloud_music_rewind_b
                    else -> R.drawable.ic_streamcloud_music_rewind_a
                }
                val shiftPx = with(density) { maxWidth.toPx() * 0.09f }
                val dx = with(density) {
                    (dashDirection * shiftPx * sin(Math.PI * t).toFloat()).toDp()
                }
                SkipIcon(
                    resource = resource,
                    tint = tint,
                    padLeft = padLeft,
                    padTop = padTop,
                    padRight = padRight,
                    padBottom = padBottom,
                    alpha = 1f,
                    offsetX = dx,
                )
            }
        }
    }
}

@Composable
private fun SkipIcon(
    resource: Int,
    tint: Int,
    padLeft: Int,
    padTop: Int,
    padRight: Int,
    padBottom: Int,
    alpha: Float = 1f,
    offsetX: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val density = LocalDensity.current
    Image(
        painter = painterResource(resource),
        contentDescription = null,
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = with(density) { padLeft.toDp() },
                top = with(density) { padTop.toDp() },
                end = with(density) { padRight.toDp() },
                bottom = with(density) { padBottom.toDp() },
            )
            .offset(x = offsetX),
        colorFilter = ColorFilter.tint(Color(tint)),
        alpha = alpha,
    )
}
