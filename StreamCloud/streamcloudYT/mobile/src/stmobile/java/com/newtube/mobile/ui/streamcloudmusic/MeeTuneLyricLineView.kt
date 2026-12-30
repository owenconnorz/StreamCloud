package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.util.AttributeSet
import android.util.TypedValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em

/** Compose lyric row with the small TextView-compatible API used by the playback synchronizer. */
class MeeTuneLyricLineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    private var lyric by mutableStateOf<CharSequence>("")
    @get:JvmName("getComposeTypeface")
    @set:JvmName("setComposeTypeface")
    private var typeface by mutableStateOf(Typeface.DEFAULT_BOLD)
    @get:JvmName("getComposeTextColor")
    @set:JvmName("setComposeTextColor")
    private var textColor by mutableIntStateOf(0xFFFFFFFF.toInt())
    private var sizePx by mutableFloatStateOf(22f * resources.displayMetrics.scaledDensity)
    private var spacingAddPx by mutableFloatStateOf(0f)
    private var spacingMultiplier by mutableFloatStateOf(1f)
    private var paddingStartPx by mutableIntStateOf(0)
    private var paddingTopPx by mutableIntStateOf(0)
    private var paddingEndPx by mutableIntStateOf(0)
    private var paddingBottomPx by mutableIntStateOf(0)
    private var shadowRadiusPx by mutableFloatStateOf(0f)
    private var shadowDxPx by mutableFloatStateOf(0f)
    private var shadowDyPx by mutableFloatStateOf(0f)
    private var shadowColor by mutableIntStateOf(0)
    private var lineClick by mutableStateOf<(() -> Unit)?>(null)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            LyricText(
                lyric = lyric,
                typeface = typeface,
                color = textColor,
                sizePx = sizePx,
                spacingAddPx = spacingAddPx,
                spacingMultiplier = spacingMultiplier,
                paddingStartPx = paddingStartPx,
                paddingTopPx = paddingTopPx,
                paddingEndPx = paddingEndPx,
                paddingBottomPx = paddingBottomPx,
                shadowRadiusPx = shadowRadiusPx,
                shadowDxPx = shadowDxPx,
                shadowDyPx = shadowDyPx,
                shadowColor = shadowColor,
                lineClick = lineClick,
            )
        }
    }

    fun setText(value: CharSequence?) {
        lyric = value ?: ""
    }

    fun getText(): CharSequence = lyric

    fun setTypeface(value: Typeface?) {
        typeface = value ?: Typeface.DEFAULT
    }

    fun getTypeface(): Typeface = typeface

    fun setTextColor(color: Int) {
        textColor = color
    }

    fun getCurrentTextColor(): Int = textColor

    fun setTextSize(unit: Int, value: Float) {
        sizePx = TypedValue.applyDimension(unit, value, resources.displayMetrics)
    }

    fun getTextSize(): Float = sizePx

    fun getLineHeight(): Int {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizePx
            this.typeface = this@MeeTuneLyricLineView.typeface
        }
        val metrics = paint.fontMetricsInt
        return metrics.bottom - metrics.top
    }

    fun setLineSpacing(add: Float, multiplier: Float) {
        spacingAddPx = add
        spacingMultiplier = multiplier
    }

    fun setLinePadding(left: Int, top: Int, right: Int, bottom: Int) {
        paddingStartPx = left
        paddingTopPx = top
        paddingEndPx = right
        paddingBottomPx = bottom
    }

    fun getLinePaddingBottom(): Int = paddingBottomPx

    fun setShadowLayer(radius: Float, dx: Float, dy: Float, color: Int) {
        shadowRadiusPx = radius
        shadowDxPx = dx
        shadowDyPx = dy
        shadowColor = color
    }

    fun getShadowRadius(): Float = shadowRadiusPx

    fun setOnLineClickListener(action: Runnable?) {
        lineClick = action?.let { callback -> { callback.run() } }
    }
}

@Composable
private fun LyricText(
    lyric: CharSequence,
    typeface: Typeface,
    color: Int,
    sizePx: Float,
    spacingAddPx: Float,
    spacingMultiplier: Float,
    paddingStartPx: Int,
    paddingTopPx: Int,
    paddingEndPx: Int,
    paddingBottomPx: Int,
    shadowRadiusPx: Float,
    shadowDxPx: Float,
    shadowDyPx: Float,
    shadowColor: Int,
    lineClick: (() -> Unit)?,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val fontFamily = remember(context, typeface) { FontFamily(typeface) }
    val text = remember(lyric) { lyric.toAnnotatedString() }
    val lineHeightPx = remember(typeface, sizePx, spacingAddPx, spacingMultiplier) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizePx
            this.typeface = typeface
        }
        val metrics = paint.fontMetricsInt
        ((metrics.bottom - metrics.top) + spacingAddPx) * spacingMultiplier
    }
    val style = TextStyle(
        color = Color(color),
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = with(density) { sizePx.toSp() },
        lineHeight = with(density) { lineHeightPx.toSp() },
        shadow = if (shadowRadiusPx > 0f) {
            Shadow(
                color = Color(shadowColor),
                offset = Offset(shadowDxPx, shadowDyPx),
                blurRadius = shadowRadiusPx,
            )
        } else null,
    )
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = with(density) { paddingStartPx.toDp() },
                top = with(density) { paddingTopPx.toDp() },
                end = with(density) { paddingEndPx.toDp() },
                bottom = with(density) { paddingBottomPx.toDp() },
            )
            .clickable(enabled = lineClick != null) { lineClick?.invoke() },
        style = style,
        overflow = TextOverflow.Clip,
    )
}

private fun CharSequence.toAnnotatedString(): AnnotatedString = buildAnnotatedString {
    append(toString())
    val spanned = this@toAnnotatedString as? Spanned ?: return@buildAnnotatedString
    spanned.getSpans(0, spanned.length, Any::class.java).forEach { span ->
        val start = spanned.getSpanStart(span).coerceIn(0, length)
        val end = spanned.getSpanEnd(span).coerceIn(start, length)
        if (start == end) return@forEach
        val style = when (span) {
            is ForegroundColorSpan -> SpanStyle(color = Color(span.foregroundColor))
            is RelativeSizeSpan -> SpanStyle(fontSize = span.sizeChange.em)
            is UnderlineSpan -> SpanStyle(textDecoration = TextDecoration.Underline)
            is StyleSpan -> SpanStyle(
                fontWeight = if (span.style == Typeface.BOLD || span.style == Typeface.BOLD_ITALIC) {
                    FontWeight.Bold
                } else {
                    FontWeight.Normal
                },
                fontStyle = if (span.style == Typeface.ITALIC || span.style == Typeface.BOLD_ITALIC) {
                    FontStyle.Italic
                } else null,
            )
            else -> null
        }
        if (style != null) addStyle(style, start, end)
    }
}
