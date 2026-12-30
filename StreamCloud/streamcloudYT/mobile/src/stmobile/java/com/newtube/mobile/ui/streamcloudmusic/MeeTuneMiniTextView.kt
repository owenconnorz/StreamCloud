package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

/** One line of the mini-player's track metadata, kept as a small Compose surface. */
abstract class MeeTuneMiniTextView(
    context: Context,
    attrs: AttributeSet?,
    private val isTitle: Boolean,
) : ComposeView(context, attrs) {
    private var value by mutableStateOf("")

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent { MiniText(value, isTitle) }
    }

    fun setText(text: String?) {
        value = text.orEmpty()
    }
}

class MeeTuneMiniTitleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MeeTuneMiniTextView(context, attrs, true)

class MeeTuneMiniArtistView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MeeTuneMiniTextView(context, attrs, false)

@Composable
private fun MiniText(value: String, isTitle: Boolean) {
    val context = LocalContext.current
    val font = remember(context, isTitle) {
        FontFamily(if (isTitle) AppFont.medium(context) else AppFont.regular(context))
    }
    Text(
        text = value,
        modifier = Modifier.fillMaxWidth(),
        color = colorResource(
            if (isTitle) R.color.mobile_color_on_surface else R.color.mobile_color_on_surface_secondary,
        ),
        fontSize = if (isTitle) 14.sp else 12.sp,
        fontFamily = font,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
