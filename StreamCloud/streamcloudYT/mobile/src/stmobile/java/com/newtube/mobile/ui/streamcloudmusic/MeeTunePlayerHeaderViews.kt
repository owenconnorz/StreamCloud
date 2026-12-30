package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

abstract class MeeTunePlayerHeaderTextView(
    context: Context,
    attrs: AttributeSet?,
    private val title: Boolean,
) : ComposeView(context, attrs) {
    private var text by mutableStateOf("")

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent { PlayerHeaderText(text, title) }
    }

    fun setText(value: CharSequence?) {
        text = value?.toString().orEmpty()
    }
}

class MeeTunePlayerHeaderTitleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MeeTunePlayerHeaderTextView(context, attrs, true)

class MeeTunePlayerHeaderArtistView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MeeTunePlayerHeaderTextView(context, attrs, false)

/** Small Compose icon whose drawable can still be changed by the existing player controller. */
class MeeTunePlayerHeaderIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    private var icon by mutableIntStateOf(R.drawable.ic_streamcloud_music_more)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(icon),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White),
                )
            }
        }
    }

    fun setImageResource(resource: Int) {
        icon = resource
    }
}

@Composable
private fun PlayerHeaderText(text: String, title: Boolean) {
    val context = LocalContext.current
    val font = remember(context, title) {
        FontFamily(if (title) AppFont.medium(context) else AppFont.regular(context))
    }
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        color = Color.White.copy(alpha = if (title) 1f else 0.7f),
        fontSize = if (title) 16.sp else 15.sp,
        fontFamily = font,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
