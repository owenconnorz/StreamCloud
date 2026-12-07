package com.streamcloud.app.ui.screens

import android.text.style.URLSpan
import android.text.SpannableString
import android.text.util.Linkify
import androidx.compose.foundation.text.ClickableText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.core.text.HtmlCompat

private const val DESCRIPTION_URL_TAG = "youtube-description-url"

@Composable
internal fun YouTubeDescriptionText(
    html: String,
    expanded: Boolean,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    collapsedMaxLines: Int = 2,
    onOpenLink: (String) -> Unit,
) {
    val text = remember(html) { descriptionHtmlToAnnotatedString(html) }
    ClickableText(
        text = text,
        modifier = modifier,
        style = style.copy(color = color, lineHeight = 19.sp),
        maxLines = if (expanded) Int.MAX_VALUE else collapsedMaxLines,
        overflow = TextOverflow.Ellipsis,
        onClick = { offset ->
            text.getStringAnnotations(
                tag = DESCRIPTION_URL_TAG,
                start = offset,
                end = offset,
            ).firstOrNull()?.item?.let(onOpenLink)
        },
    )
}

private fun descriptionHtmlToAnnotatedString(html: String): AnnotatedString {
    val linkedText = SpannableString(HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT))
    Linkify.addLinks(linkedText, Linkify.WEB_URLS)
    val visibleText = linkedText.toString().trimEnd()
    return buildAnnotatedString {
        append(visibleText)
        linkedText.getSpans(0, linkedText.length, URLSpan::class.java).forEach { span ->
            val start = linkedText.getSpanStart(span)
            val end = linkedText.getSpanEnd(span).coerceAtMost(visibleText.length)
            if (start < 0 || start >= end) return@forEach
            addStringAnnotation(
                tag = DESCRIPTION_URL_TAG,
                annotation = span.url,
                start = start,
                end = end,
            )
            addStyle(
                SpanStyle(
                    color = Color(0xFF3EA6FF),
                    fontWeight = FontWeight.Medium,
                    textDecoration = TextDecoration.Underline,
                ),
                start = start,
                end = end,
            )
        }
    }
}
