package com.newtube.mobile.ui.browse

import kotlin.jvm.JvmName
import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

private data class VideoMetaState(
    val text: String,
    val channelPrefixLength: Int,
    val onChannelClick: () -> Unit,
    val onVideoClick: () -> Unit,
    val onLongClick: () -> Unit,
)

/** Compose metadata line with the old channel-prefix click target and the card's long-press menu. */
class ComposeVideoMetaView(
    context: Context,
    attrs: AttributeSet?,
) : ComposeView(context, attrs) {
    private var state by mutableStateOf(
        VideoMetaState("", 0, {}, {}, {}),
    )
    private var sizeSp by mutableStateOf(13f)
    @get:JvmName("getComposeMaxLines")
    @set:JvmName("setComposeMaxLines")
    private var maxLines by mutableIntStateOf(1)

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        setContent {
            VideoMeta(
                state = state,
                sizeSp = sizeSp,
                maxLines = maxLines,
            )
        }
    }

    fun bind(
        text: CharSequence?,
        channelPrefixLength: Int,
        onChannelClick: Runnable,
        onVideoClick: Runnable,
        onLongClick: Runnable,
    ) {
        state = VideoMetaState(
            text = text?.toString().orEmpty(),
            channelPrefixLength = channelPrefixLength,
            onChannelClick = onChannelClick::run,
            onVideoClick = onVideoClick::run,
            onLongClick = onLongClick::run,
        )
    }

    fun setTextSizeSp(value: Float) {
        sizeSp = value
    }

    fun setMaxLines(value: Int) {
        maxLines = value
    }
}

@Composable
private fun VideoMeta(
    state: VideoMetaState,
    sizeSp: Float,
    maxLines: Int,
) {
    val context = LocalContext.current
    val fontFamily = remember(context) { FontFamily(AppFont.regular(context)) }
    var layout by remember(state.text, maxLines) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = state.text,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = state.text
                role = Role.Button
                onClick {
                    state.onVideoClick()
                    true
                }
            }
            .pointerInput(state.text, state.channelPrefixLength, state.onChannelClick, state.onVideoClick) {
                detectTapGestures(
                    onTap = { position ->
                        val offset = layout?.getOffsetForPosition(position) ?: -1
                        if (offset >= 0 && offset < state.channelPrefixLength) {
                            state.onChannelClick()
                        } else {
                            state.onVideoClick()
                        }
                    },
                    onLongPress = { state.onLongClick() },
                )
            },
        onTextLayout = { layout = it },
        color = colorResource(R.color.mobile_color_on_surface_secondary),
        fontFamily = fontFamily,
        fontSize = sizeSp.sp,
        maxLines = maxLines,
        textAlign = TextAlign.Start,
        overflow = TextOverflow.Ellipsis,
    )
}
