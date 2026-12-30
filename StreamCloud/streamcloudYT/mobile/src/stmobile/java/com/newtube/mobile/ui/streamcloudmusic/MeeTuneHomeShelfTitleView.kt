package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import android.util.AttributeSet
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.ViewCompositionStrategy

/**
 * Compose version of the reusable Music shelf heading.
 *
 * The surrounding RecyclerView and all shelf/song views remain in place during the pilot, so
 * existing loading, scrolling, and playback actions continue to be owned by the Activity/adapter.
 */
class MeeTuneHomeShelfTitleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    private val composeView = ComposeView(context)

    init {
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        addView(
            composeView,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
    }

    fun bind(
        title: String,
        strapline: String?,
        actionLabel: String?,
        titleColor: Int,
        straplineColor: Int,
        titleGlowColor: Int,
        actionGlowColor: Int,
        action: Runnable?,
    ) {
        composeView.setContent {
            ShelfTitle(
                title = title,
                strapline = strapline,
                actionLabel = actionLabel,
                titleColor = Color(titleColor),
                straplineColor = Color(straplineColor),
                titleGlowColor = Color(titleGlowColor),
                actionGlowColor = Color(actionGlowColor),
                onAction = { action?.run() },
            )
        }
    }
}

@Composable
private fun ShelfTitle(
    title: String,
    strapline: String?,
    actionLabel: String?,
    titleColor: Color,
    straplineColor: Color,
    titleGlowColor: Color,
    actionGlowColor: Color,
    onAction: () -> Unit,
) {
    val density = LocalDensity.current
    val titleBlur = with(density) { 10.dp.toPx() }
    val actionBlur = with(density) { 8.dp.toPx() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, top = 24.dp, end = 20.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (!strapline.isNullOrEmpty()) {
                Text(
                    text = strapline,
                    color = straplineColor,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = true)),
                )
            }
            Text(
                text = title,
                color = titleColor,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                    shadow = Shadow(
                        color = titleGlowColor.copy(alpha = 0.35f),
                        offset = Offset.Zero,
                        blurRadius = titleBlur,
                    ),
                ),
            )
        }

        if (!actionLabel.isNullOrEmpty()) {
            Text(
                text = actionLabel,
                color = titleColor,
                fontSize = 14.sp,
                maxLines = 1,
                modifier = Modifier
                    .padding(4.dp)
                    .clickable(onClick = onAction),
                style = TextStyle(
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                    shadow = Shadow(
                        color = actionGlowColor.copy(alpha = 0.35f),
                        offset = Offset.Zero,
                        blurRadius = actionBlur,
                    ),
                ),
            )
        }
    }
}
