package com.newtube.mobile.ui.channel

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.Haptics
import com.newtube.mobile.ui.common.MobileComposeView

private data class ChannelUploadsToolbarState(
    val title: String = "",
    val showPlayAll: Boolean = false,
)

/** Compose toolbar for channel uploads and playlist contents. */
class ComposeChannelUploadsToolbarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : MobileComposeView(context, attrs, defStyleAttr) {
    private var state by mutableStateOf(ChannelUploadsToolbarState())
    private var titleAlphaState by mutableFloatStateOf(1f)
    private var onBack: Runnable? = null
    private var onPlayAll: Runnable? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            ChannelUploadsToolbar(
                state = state,
                titleAlpha = titleAlphaState,
                onBack = {
                    Haptics.click(this)
                    onBack?.run()
                },
                onPlayAll = {
                    Haptics.click(this)
                    onPlayAll?.run()
                },
            )
        }
    }

    fun setTitle(value: CharSequence?) {
        state = state.copy(title = value?.toString().orEmpty())
    }

    fun titleText(): String = state.title

    fun setTitleAlpha(value: Float) {
        titleAlphaState = value.coerceIn(0f, 1f)
    }

    fun setPlayAllVisible(visible: Boolean) {
        state = state.copy(showPlayAll = visible)
    }

    fun setActions(back: Runnable, playAll: Runnable) {
        onBack = back
        onPlayAll = playAll
    }
}

@Composable
private fun ChannelUploadsToolbar(
    state: ChannelUploadsToolbarState,
    titleAlpha: Float,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.medium(context)) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(dimensionResource(R.dimen.mobile_title_bar_height)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .padding(start = 12.dp, end = 12.dp)
                .size(40.dp)
                .background(colorResource(R.color.mobile_color_pill), CircleShape),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_mobile_back_arrow),
                contentDescription = stringResource(R.string.mobile_back),
                tint = colorResource(R.color.mobile_color_on_surface),
            )
        }
        Text(
            text = state.title,
            modifier = Modifier
                .weight(1f)
                .alpha(titleAlpha)
                .padding(end = 16.dp),
            color = colorResource(R.color.mobile_color_on_surface),
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (state.showPlayAll) {
            Button(
                onClick = onPlayAll,
                modifier = Modifier.padding(end = 12.dp),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorResource(R.color.mobile_color_inverse_surface),
                    contentColor = colorResource(R.color.mobile_color_on_inverse_surface),
                ),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_player_play),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.mobile_playlist_play_all),
                    modifier = Modifier.padding(start = 6.dp),
                    fontFamily = fontFamily,
                    fontSize = 14.sp,
                    maxLines = 1,
                )
            }
        }
    }
}
