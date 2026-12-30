package com.newtube.mobile.ui.channel

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.Haptics
import com.newtube.mobile.ui.common.MobileComposeView

private data class ChannelPostsToolbarState(val title: String = "")

/** Compose toolbar for the community-posts feed. */
class ComposeChannelPostsToolbarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : MobileComposeView(context, attrs, defStyleAttr) {
    private var state by mutableStateOf(ChannelPostsToolbarState())
    private var onBack: Runnable? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            ChannelPostsToolbar(
                title = state.title,
                onBack = {
                    Haptics.click(this)
                    onBack?.run()
                },
            )
        }
    }

    fun setTitle(value: CharSequence?) {
        state = ChannelPostsToolbarState(value?.toString().orEmpty())
    }

    fun setOnBack(action: Runnable) {
        onBack = action
    }
}

@Composable
private fun ChannelPostsToolbar(
    title: String,
    onBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.medium(context)) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(dimensionResource(R.dimen.mobile_title_bar_height)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(52.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_mobile_back_arrow),
                contentDescription = androidx.compose.ui.res.stringResource(R.string.mobile_back),
                tint = colorResource(R.color.mobile_color_on_surface),
            )
        }
        Text(
            text = title,
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp),
            color = colorResource(R.color.mobile_color_on_surface),
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
