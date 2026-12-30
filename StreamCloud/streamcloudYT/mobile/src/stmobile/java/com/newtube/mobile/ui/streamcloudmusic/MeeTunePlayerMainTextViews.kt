package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newtube.mobile.ui.common.AppFont

abstract class MeeTunePlayerMainTextView(
    context: Context,
    attrs: AttributeSet?,
    private val title: Boolean,
) : ComposeView(context, attrs) {
    private var text by mutableStateOf("")
    @get:JvmName("getComposeTypeface")
    @set:JvmName("setComposeTypeface")
    private var typeface by mutableStateOf(
        if (title) AppFont.medium(context) else Typeface.DEFAULT,
    )
    @get:JvmName("getComposeTextColor")
    @set:JvmName("setComposeTextColor")
    private var textColor by mutableIntStateOf(if (title) 0xFFFFFFFF.toInt() else 0xB3FFFFFF.toInt())
    private var sizeSp by mutableFloatStateOf(if (title) 22f else 16f)
    private var marqueeSelected by mutableStateOf(false)
    private var fadingEdgePx by mutableFloatStateOf(20f * resources.displayMetrics.density)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            PlayerMainText(
                text = text,
                typeface = typeface,
                color = textColor,
                sizeSp = sizeSp,
                title = title,
                marqueeSelected = marqueeSelected,
                fadingEdgePx = fadingEdgePx,
            )
        }
    }

    fun setText(value: CharSequence?) {
        text = value?.toString().orEmpty()
    }

    fun setTextSize(value: Float) {
        sizeSp = value
    }

    fun setTextColor(color: Int) {
        textColor = color
    }

    fun setTypeface(value: Typeface?) {
        typeface = value ?: Typeface.DEFAULT
    }

    fun setTypeface(value: Typeface?, style: Int) {
        typeface = Typeface.create(value ?: Typeface.DEFAULT, style)
    }

    fun getTypeface(): Typeface = typeface

    override fun setFadingEdgeLength(length: Int) {
        fadingEdgePx = length.toFloat()
    }

    override fun setSelected(selected: Boolean) {
        super.setSelected(selected)
        marqueeSelected = title && selected
    }
}

class MeeTunePlayerMainTitleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MeeTunePlayerMainTextView(context, attrs, true)

class MeeTunePlayerMainArtistView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MeeTunePlayerMainTextView(context, attrs, false)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayerMainText(
    text: String,
    typeface: Typeface,
    color: Int,
    sizeSp: Float,
    title: Boolean,
    marqueeSelected: Boolean,
    fadingEdgePx: Float,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val fontFamily = androidx.compose.runtime.remember(context, typeface) { FontFamily(typeface) }
    val marquee = if (title && marqueeSelected) {
        Modifier.basicMarquee(iterations = Int.MAX_VALUE)
    } else {
        Modifier
    }
    val fade = if (title && marqueeSelected) {
        Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val edge = fadingEdgePx.coerceAtMost(size.width / 2f)
                if (edge > 0f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, Color.Black),
                            startX = 0f,
                            endX = edge,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Black, Color.Transparent),
                            startX = size.width - edge,
                            endX = size.width,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
    } else {
        Modifier
    }
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .then(marquee)
            .then(fade),
        style = TextStyle(
            color = Color(color),
            fontFamily = fontFamily,
            fontSize = sizeSp.sp,
        ),
        maxLines = 1,
        overflow = TextOverflow.Clip,
    )
}
