package com.newtube.mobile.ui.playback

import kotlin.jvm.JvmName
import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import androidx.core.content.ContextCompat

/** Optional secondary-language line under the native word-hit-test transcript text. */
class ComposeTranscriptTranslationView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var translation by mutableStateOf("")
    @get:JvmName("getComposeTextColor")
    @set:JvmName("setComposeTextColor")
    private var textColor by mutableIntStateOf(0)

    init {
        textColor = ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary)
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent { TranscriptTranslation(translation, textColor) }
    }

    fun setText(value: CharSequence?) {
        translation = value?.toString().orEmpty()
        contentDescription = translation
    }

    fun setTextColor(value: Int) {
        textColor = value
    }
}

@Composable
private fun TranscriptTranslation(translation: String, color: Int) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.regular(context)) }
    Text(
        text = translation,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = translation },
        color = if (color == 0) colorResource(R.color.mobile_color_on_surface_secondary) else Color(color),
        fontFamily = fontFamily,
        fontSize = 13.sp,
        lineHeight = 14.3.sp,
    )
}
