package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import android.graphics.Typeface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Compose text inside the existing frosted brand pill. */
class MeeTuneBrandLabelView(context: Context) : ComposeView(context) {
    private var label by mutableStateOf("")
    private var size by mutableFloatStateOf(15f)
    private var ink by mutableStateOf(Color.White)
    private var font by mutableStateOf<FontFamily>(FontFamily.Default)
    private var spacing by mutableFloatStateOf(0f)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            Text(
                text = label,
                color = ink,
                fontSize = size.sp,
                fontFamily = font,
                letterSpacing = spacing.em,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    fun update(value: String, sizeSp: Float, typeface: Typeface?, color: Int, letterSpacing: Float) {
        label = value
        size = sizeSp
        ink = Color(color)
        font = FontFamily(typeface ?: Typeface.DEFAULT)
        spacing = letterSpacing
    }
}
