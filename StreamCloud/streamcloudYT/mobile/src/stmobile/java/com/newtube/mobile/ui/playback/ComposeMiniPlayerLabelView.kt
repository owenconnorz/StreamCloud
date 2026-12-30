package com.newtube.mobile.ui.playback

import android.content.Context
import android.util.AttributeSet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextStyle
import androidx.compose.ui.text.Shadow
import androidx.compose.ui.unit.sp
import com.newtube.mobile.ui.common.MobileComposeView

/** Compose text used for the title and channel labels on Browse's floating mini-player. */
open class ComposeMiniPlayerLabelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    private val title: Boolean = false,
) : MobileComposeView(context, attrs) {
    private var value by mutableStateOf("")
    private var textColor by mutableStateOf(
        if (title) Color.White else Color(0xB3FFFFFF),
    )
    private var maxLineCount by mutableIntStateOf(if (title) 2 else 1)
    private var shadowRadius by mutableFloatStateOf(0f)
    private var shadowOffsetY by mutableFloatStateOf(0f)
    private var shadowColor by mutableStateOf(Color(0xCC000000))

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            MiniPlayerLabel(
                text = value,
                title = title,
                color = textColor,
                maxLines = maxLineCount,
                shadowRadius = shadowRadius,
                shadowOffsetY = shadowOffsetY,
                shadowColor = shadowColor,
            )
        }
    }

    fun setText(text: CharSequence?) {
        value = text?.toString().orEmpty()
    }

    fun setDisplayStyle(
        color: Int,
        maxLines: Int,
        shadowRadiusPx: Float,
        shadowOffsetYPx: Float,
        shadowColor: Int,
    ) {
        textColor = Color(color)
        maxLineCount = maxLines.coerceAtLeast(1)
        shadowRadius = shadowRadiusPx.coerceAtLeast(0f)
        shadowOffsetY = shadowOffsetYPx
        this.shadowColor = Color(shadowColor)
    }
}

class ComposeMiniPlayerTitleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeMiniPlayerLabelView(context, attrs, title = true)

class ComposeMiniPlayerChannelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeMiniPlayerLabelView(context, attrs, title = false)

@Composable
private fun MiniPlayerLabel(
    text: String,
    title: Boolean,
    color: Color,
    maxLines: Int,
    shadowRadius: Float,
    shadowOffsetY: Float,
    shadowColor: Color,
) {
    Text(
        text = text,
        color = color,
        fontSize = if (title) 14.sp else 12.sp,
        fontWeight = if (title) FontWeight.Bold else FontWeight.Normal,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            shadow = if (shadowRadius > 0f) {
                Shadow(
                    color = shadowColor,
                    offset = Offset(0f, shadowOffsetY),
                    blurRadius = shadowRadius,
                )
            } else {
                null
            },
        ),
    )
}
