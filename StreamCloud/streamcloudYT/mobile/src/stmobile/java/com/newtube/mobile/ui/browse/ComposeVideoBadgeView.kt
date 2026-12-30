package com.newtube.mobile.ui.browse

import kotlin.jvm.JvmName
import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

private data class VideoBadgeState(
    val text: String = "",
    val icon: Int = 0,
    val live: Boolean = false,
)

/** Compose duration/live chip that remains a View for the thumbnail-to-player capture handoff. */
class ComposeVideoBadgeView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var state by mutableStateOf(VideoBadgeState())
    @get:JvmName("getComposeCompactState")
    @set:JvmName("setComposeCompactState")
    private var compact by mutableStateOf(false)

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            VideoBadge(state, compact)
        }
    }

    fun bind(text: String?, icon: Int, live: Boolean) {
        state = VideoBadgeState(text.orEmpty(), icon, live)
        visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    fun getText(): CharSequence = state.text

    fun setText(value: CharSequence?) {
        state = state.copy(text = value?.toString().orEmpty())
    }

    fun setCompact(value: Boolean) {
        compact = value
    }
}

@Composable
private fun VideoBadge(state: VideoBadgeState, compact: Boolean) {
    val context = LocalContext.current
    val fontFamily = androidx.compose.runtime.remember(context) { FontFamily(AppFont.bold(context)) }
    val shape = RoundedCornerShape(9.dp)
    Row(
        modifier = Modifier
            .background(
                if (state.live) colorResource(R.color.mobile_color_badge_live_bg)
                else colorResource(R.color.mobile_color_badge_bg),
                shape,
            )
            .border(0.5.dp, Color(0x29FFFFFF), shape)
            .padding(
                horizontal = if (compact) 4.dp else 5.dp,
                vertical = if (compact) 1.dp else 2.dp,
            )
            .semantics { contentDescription = state.text },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.icon != 0) {
            Image(
                painter = painterResource(state.icon),
                contentDescription = null,
                modifier = Modifier.size(if (compact) 11.dp else 12.dp),
            )
            androidx.compose.foundation.layout.Spacer(Modifier.size(3.dp))
        }
        Text(
            text = state.text,
            color = Color.White,
            fontSize = if (compact) 11.sp else 12.sp,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
        )
    }
}
