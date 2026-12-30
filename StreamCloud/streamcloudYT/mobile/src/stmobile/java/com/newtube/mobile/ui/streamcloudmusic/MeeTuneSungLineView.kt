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
import android.view.Gravity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em

/** Compose-rendered current lyric line, with TextView-compatible hooks for player layout logic. */
class MeeTuneSungLineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    private var lyric by mutableStateOf<CharSequence?>(null)
    @get:JvmName("getComposeTypeface")
    @set:JvmName("setComposeTypeface")
    private var typeface by mutableStateOf(Typeface.DEFAULT_BOLD)
    @get:JvmName("getComposeTextColor")
    @set:JvmName("setComposeTextColor")
    private var textColor by mutableIntStateOf(0xA6FFFFFF.toInt())
    private var sizePx by mutableFloatStateOf(14f * resources.displayMetrics.scaledDensity)
    @get:JvmName("getComposeMaxLines")
    @set:JvmName("setComposeMaxLines")
    private var maxLines by mutableIntStateOf(2)
    private var centered by mutableStateOf(false)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            SungLine(
                lyric = lyric,
                typeface = typeface,
                color = textColor,
                sizePx = sizePx,
                maxLines = maxLines,
                centered = centered,
            )
        }
    }

    fun setText(value: CharSequence?) {
        lyric = value
    }

    fun getText(): CharSequence = lyric ?: ""

    fun length(): Int = lyric?.length ?: 0

    fun setTypeface(value: Typeface?) {
        typeface = value ?: Typeface.DEFAULT_BOLD
    }

    fun getTypeface(): Typeface = typeface

    fun setTextColor(color: Int) {
        textColor = color
    }

    fun setTextSize(unit: Int, value: Float) {
        sizePx = TypedValue.applyDimension(unit, value, resources.displayMetrics)
    }

    fun getTextSize(): Float = sizePx

    fun getLineHeight(): Int {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizePx
            this.typeface = this@MeeTuneSungLineView.typeface
        }
        val metrics = paint.fontMetricsInt
        return metrics.bottom - metrics.top
    }

    fun setMaxLines(lines: Int) {
        maxLines = lines.coerceAtLeast(1)
    }

    fun setGravity(gravity: Int) {
        centered = (gravity and Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.CENTER_HORIZONTAL
    }
}

@Composable
private fun SungLine(
    lyric: CharSequence?,
    typeface: Typeface,
    color: Int,
    sizePx: Float,
    maxLines: Int,
    centered: Boolean,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val fontFamily = remember(context, typeface) { FontFamily(typeface) }
    val text = remember(lyric) { lyric.toAnnotatedString() }
    val shadow = Shadow(
        color = Color(0x59FFFFFF),
        blurRadius = 14f,
    )
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
    ) {
        Text(
            text = text,
            modifier = Modifier.fillMaxWidth(),
            style = TextStyle(
                color = Color(color),
                fontFamily = fontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = with(density) { sizePx.toSp() },
                shadow = shadow,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            ),
            minLines = 2,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun CharSequence?.toAnnotatedString(): AnnotatedString = buildAnnotatedString {
    if (this@toAnnotatedString == null) return@buildAnnotatedString
    append(toString())
    val spanned = this@toAnnotatedString as? Spanned ?: return@buildAnnotatedString
    spanned.getSpans(0, spanned.length, Any::class.java).forEach { span ->
        val start = spanned.getSpanStart(span).coerceIn(0, length)
        val end = spanned.getSpanEnd(span).coerceIn(start, length)
        if (start == end) return@forEach
        val style = when (span) {
            is ForegroundColorSpan -> SpanStyle(color = Color(span.foregroundColor))
            is RelativeSizeSpan -> SpanStyle(fontSize = span.sizeChange.em)
            is UnderlineSpan -> SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)
            is StyleSpan -> {
                val weight = if (span.style == Typeface.BOLD || span.style == Typeface.BOLD_ITALIC) {
                    FontWeight.Bold
                } else {
                    FontWeight.Normal
                }
                SpanStyle(
                    fontWeight = weight,
                    fontStyle = if (span.style == Typeface.ITALIC || span.style == Typeface.BOLD_ITALIC) {
                        androidx.compose.ui.text.font.FontStyle.Italic
                    } else null,
                )
            }
            else -> null
        }
        if (style != null) addStyle(style, start, end)
    }
}
