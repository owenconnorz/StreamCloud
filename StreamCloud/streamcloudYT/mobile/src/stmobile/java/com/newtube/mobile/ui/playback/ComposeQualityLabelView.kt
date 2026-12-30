package com.newtube.mobile.ui.playback

import android.content.Context
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.util.AttributeSet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

/** Compose replacement for the shared quality, language, and lyrics-choice label. */
class ComposeQualityLabelView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var label by mutableStateOf(AnnotatedString(""))

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { QualityLabel(label) }
    }

    fun setText(value: CharSequence?) {
        val plain = value?.toString().orEmpty()
        label = if (value is Spanned) value.toAnnotatedString() else AnnotatedString(plain)
        contentDescription = plain.replace('\n', ' ')
    }

    fun setTextResource(resourceId: Int) {
        setText(context.getText(resourceId))
    }
}

private fun CharSequence.toAnnotatedString(): AnnotatedString {
    val text = toString()
    val builder = AnnotatedString.Builder(text)
    val spanned = this as? Spanned ?: return builder.toAnnotatedString()

    spanned.getSpans(0, length, ForegroundColorSpan::class.java).forEach { span ->
        val start = spanned.getSpanStart(span).coerceIn(0, text.length)
        val end = spanned.getSpanEnd(span).coerceIn(start, text.length)
        if (start < end) {
            builder.addStyle(SpanStyle(color = Color(span.foregroundColor)), start, end)
        }
    }
    spanned.getSpans(0, length, RelativeSizeSpan::class.java).forEach { span ->
        val start = spanned.getSpanStart(span).coerceIn(0, text.length)
        val end = spanned.getSpanEnd(span).coerceIn(start, text.length)
        if (start < end) {
            builder.addStyle(SpanStyle(fontSize = (15f * span.sizeChange).sp), start, end)
        }
    }
    spanned.getSpans(0, length, StyleSpan::class.java).forEach { span ->
        val start = spanned.getSpanStart(span).coerceIn(0, text.length)
        val end = spanned.getSpanEnd(span).coerceIn(start, text.length)
        if (start < end) {
            val style = when (span.style) {
                android.graphics.Typeface.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                android.graphics.Typeface.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                android.graphics.Typeface.BOLD_ITALIC -> SpanStyle(
                    fontWeight = FontWeight.Bold,
                    fontStyle = FontStyle.Italic,
                )
                else -> null
            }
            if (style != null) builder.addStyle(style, start, end)
        }
    }
    return builder.toAnnotatedString()
}

@Composable
private fun QualityLabel(label: AnnotatedString) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    Text(
        text = label,
        modifier = Modifier.semantics { contentDescription = label.text.replace('\n', ' ') },
        color = colorResource(R.color.mobile_color_on_surface),
        fontFamily = fontFamily,
        fontSize = 15.sp,
    )
}
