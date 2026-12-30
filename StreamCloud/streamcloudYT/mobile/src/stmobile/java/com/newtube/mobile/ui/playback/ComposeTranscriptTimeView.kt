package com.newtube.mobile.ui.playback

import android.content.Context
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

/** Compose time chip text for one transcript line. */
class ComposeTranscriptTimeView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var time by mutableStateOf("")

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { TranscriptTime(time) }
    }

    fun setText(value: CharSequence?) {
        time = value?.toString().orEmpty()
        contentDescription = time
    }
}

@Composable
private fun TranscriptTime(time: String) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    Text(
        text = time,
        modifier = Modifier.semantics { contentDescription = time },
        style = TextStyle(
            color = colorResource(R.color.mobile_color_on_surface),
            fontFamily = fontFamily,
            fontSize = 12.sp,
            fontFeatureSettings = "tnum",
        ),
    )
}
