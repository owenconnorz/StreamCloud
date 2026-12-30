package com.newtube.mobile.ui.settings

import android.content.Context
import android.graphics.Typeface
import android.text.Spanned
import android.text.style.StyleSpan
import android.util.AttributeSet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

class ComposeSettingsSearchTitleView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var title by mutableStateOf(AnnotatedString(""))

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { SettingsSearchTitle(title) }
    }

    fun setText(value: CharSequence?) {
        title = annotatedTitle(value)
    }
}

class ComposeSettingsSearchPathView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var path by mutableStateOf("")

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { SettingsSearchPath(path) }
    }

    fun setText(value: CharSequence?) {
        path = value?.toString().orEmpty()
    }
}

private fun annotatedTitle(value: CharSequence?): AnnotatedString {
    val text = value?.toString().orEmpty()
    val builder = AnnotatedString.Builder(text)
    if (value is Spanned && text.isNotEmpty()) {
        for (span in value.getSpans(0, text.length, StyleSpan::class.java)) {
            if ((span.style and Typeface.BOLD) != 0) {
                builder.addStyle(
                    SpanStyle(fontWeight = FontWeight.Bold),
                    value.getSpanStart(span),
                    value.getSpanEnd(span),
                )
            }
        }
    }
    return builder.toAnnotatedString()
}

@Composable
private fun SettingsSearchTitle(title: AnnotatedString) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    Text(
        text = title,
        color = colorResource(R.color.mobile_color_on_surface),
        fontFamily = fontFamily,
        fontSize = 16.sp,
    )
}

@Composable
private fun SettingsSearchPath(path: String) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    Text(
        text = path,
        color = colorResource(R.color.mobile_color_on_surface_secondary),
        fontFamily = fontFamily,
        fontSize = 14.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}
