package com.newtube.mobile.ui.browse

import kotlin.jvm.JvmName
import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import com.newtube.mobile.ui.common.AppFont

/** Compose download progress text over a still-downloading video thumbnail. */
class ComposeDownloadProgressView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var head by mutableStateOf("")
    private var speed by mutableStateOf<String?>(null)
    @get:JvmName("getComposeCompactState")
    @set:JvmName("setComposeCompactState")
    private var compact by mutableStateOf(false)

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        visibility = View.GONE
        setContent {
            DownloadProgress(head, speed, compact)
        }
    }

    fun setCompact(value: Boolean) {
        compact = value
    }

    fun bind(visible: Boolean, label: String, rate: String?) {
        head = label
        speed = rate
        visibility = if (visible) View.VISIBLE else View.GONE
    }
}

@Composable
private fun DownloadProgress(head: String, speed: String?, compact: Boolean) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.bold(context)) }
    val fontSize = if (compact) 14.sp else 20.sp
    val text = buildAnnotatedString {
        append(head)
        if (!speed.isNullOrEmpty()) {
            append('\n')
            withStyle(SpanStyle(fontSize = (if (compact) 8.4f else 12f).sp)) {
                append(speed)
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x59000000))
            .semantics { contentDescription = listOfNotNull(head, speed).joinToString(", ") },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = fontSize,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
        )
    }
}
