package com.newtube.mobile.ui.browse

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.GlowProgressBar
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose watched-progress line for mobile video cards, retaining the app-wide glow setting. */
class ComposeWatchProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MobileComposeView(context, attrs) {
    private var progressState by mutableIntStateOf(0)
    private val glowHead = GlowProgressBar.Head()

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            WatchProgress(
                progress = progressState,
                glowHead = glowHead,
            )
        }
    }

    fun setProgress(value: Int) {
        progressState = value.coerceIn(0, 100)
    }
}

@Composable
private fun WatchProgress(
    progress: Int,
    glowHead: GlowProgressBar.Head,
) {
    val context = LocalContext.current
    val track = colorResource(R.color.mobile_color_progress_track)
    val played = colorResource(R.color.mobile_color_progress)
    Canvas(Modifier.fillMaxSize()) {
        val widthPx = size.width
        val lineHeight = 3.dp.toPx()
        val centerY = size.height - lineHeight / 2f
        val fraction = progress / 100f
        val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
        val headX = if (rtl) widthPx * (1f - fraction) else widthPx * fraction
        val startX = if (rtl) widthPx else 0f
        if (fraction > 0f && fraction < 1f) {
            val radius = (lineHeight * 2.7f).coerceIn(6.dp.toPx(), 10.dp.toPx())
            glowHead.draw(
                context,
                drawContext.canvas.nativeCanvas,
                headX,
                centerY,
                radius,
                played.toArgb(),
            )
        }
        drawLine(
            color = track,
            start = Offset(0f, centerY),
            end = Offset(widthPx, centerY),
            strokeWidth = lineHeight,
            cap = StrokeCap.Round,
        )
        if (fraction > 0f) {
            drawLine(
                color = played,
                start = Offset(startX, centerY),
                end = Offset(headX, centerY),
                strokeWidth = lineHeight,
                cap = StrokeCap.Butt,
            )
            if (fraction < 1f) {
                glowHead.cap(
                    drawContext.canvas.nativeCanvas,
                    headX,
                    centerY,
                    lineHeight,
                    played.toArgb(),
                )
            }
        }
    }
}
