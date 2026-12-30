package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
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

class MeeTunePlayButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    private var iconResource by mutableIntStateOf(R.drawable.ic_streamcloud_music_pause)
    private var tint by mutableIntStateOf(android.graphics.Color.WHITE)
    @get:JvmName("getComposePlain")
    @set:JvmName("setComposePlain")
    private var plain by mutableStateOf(false)
    private var padLeft by mutableIntStateOf((20 * resources.displayMetrics.density).toInt())
    private var padTop by mutableIntStateOf((20 * resources.displayMetrics.density).toInt())
    private var padRight by mutableIntStateOf((20 * resources.displayMetrics.density).toInt())
    private var padBottom by mutableIntStateOf((20 * resources.displayMetrics.density).toInt())

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            PlayButton(
                iconResource = iconResource,
                tint = tint,
                plain = plain,
                padLeft = padLeft,
                padTop = padTop,
                padRight = padRight,
                padBottom = padBottom,
                onClick = { performClick() },
            )
        }
    }

    fun setImageResource(resource: Int) {
        iconResource = resource
    }

    fun setImageTintList(colors: ColorStateList?) {
        tint = colors?.defaultColor ?: android.graphics.Color.WHITE
    }

    fun setPlain(isPlain: Boolean) {
        plain = isPlain
    }

    fun setIconPadding(left: Int, top: Int, right: Int, bottom: Int) {
        padLeft = left
        padTop = top
        padRight = right
        padBottom = bottom
    }
}

@Composable
private fun PlayButton(
    iconResource: Int,
    tint: Int,
    plain: Boolean,
    padLeft: Int,
    padTop: Int,
    padRight: Int,
    padBottom: Int,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val density = LocalDensity.current
    val pressed by interactionSource.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = minOf(size.width, size.height) * 0.46f
            if (!plain) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                        radius = radius,
                    ),
                    radius = radius,
                )
            }
            if (pressed) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.22f),
                    radius = radius * 0.82f,
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.35f),
                    radius = radius * 0.82f,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }
        Image(
            painter = painterResource(iconResource),
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = with(density) { padLeft.toDp() },
                    top = with(density) { padTop.toDp() },
                    end = with(density) { padRight.toDp() },
                    bottom = with(density) { padBottom.toDp() },
                ),
            colorFilter = ColorFilter.tint(Color(tint)),
        )
    }
}
