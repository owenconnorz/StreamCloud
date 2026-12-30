package com.newtube.mobile.ui.browse

import android.content.Context
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.LiveRingView
import com.newtube.mobile.ui.playback.PlayerTransitionBridge

/** Compose channel result row with the existing Glide avatar and animated live-ring view. */
class ComposeChannelCardView(
    context: Context,
    private val clickListener: VideoCardAdapter.OnVideoClickListener?,
    private val longClickListener: VideoCardAdapter.OnVideoLongClickListener?,
) : FrameLayout(context) {
    private var video by mutableStateOf<Video?>(null)
    private var avatarViews: ChannelAvatarViews? = null
    private val composeView = ComposeView(context)

    init {
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
        addView(
            composeView,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        composeView.setContent {
            video?.let { current ->
                ChannelCard(
                    video = current,
                    showMenu = longClickListener != null,
                    onAvatarCreated = { avatarViews = it },
                    onClick = {
                        PlayerTransitionBridge.clear()
                        clickListener?.onVideoClick(current)
                    },
                    onLongClick = {
                        longClickListener?.onVideoLongClick(current) ?: false
                    },
                )
            }
        }
    }

    fun bind(value: Video) {
        video = value
    }

    fun unbind() {
        video = null
        avatarViews?.avatar?.let { avatar ->
            Glide.with(avatar.context.applicationContext).clear(avatar)
        }
        avatarViews = null
    }
}

private data class ChannelAvatarViews(
    val avatar: ImageView,
    val ring: LiveRingView,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelCard(
    video: Video,
    showMenu: Boolean,
    onAvatarCreated: (ChannelAvatarViews) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Boolean,
) {
    val context = LocalContext.current
    val name = video.getTitle().orEmpty()
    val subscribers = video.getSecondTitle()?.toString().orEmpty()
    val videosCount = video.badge.orEmpty()
    val meta = listOf(subscribers, videosCount).filter(String::isNotEmpty)
        .joinToString(com.newtube.mobile.ui.common.MetaSeparator.DOT.toString())

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colorResource(R.color.meetube_glass_fill))
            .border(1.dp, colorResource(R.color.meetube_glass_stroke), RoundedCornerShape(20.dp))
            .semantics {
                contentDescription = name
                role = Role.Button
            }
            .combinedClickable(
                onClick = onClick,
                onLongClick = if (showMenu) ({ onLongClick(); }) else null,
            )
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        AndroidView(
            modifier = Modifier.size(64.dp),
            factory = { viewContext ->
                val size = (64 * viewContext.resources.displayMetrics.density).toInt()
                val avatar = ImageView(viewContext).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    contentDescription = null
                }
                val ring = LiveRingView(viewContext, null)
                val frame = FrameLayout(viewContext).apply {
                    addView(avatar, FrameLayout.LayoutParams(size, size))
                    addView(ring, FrameLayout.LayoutParams(size, size))
                }
                onAvatarCreated(ChannelAvatarViews(avatar, ring))
                frame
            },
            update = { frame ->
                val views = avatarViewsFor(frame)
                com.newtube.mobile.ui.common.ChannelAvatars.put(
                    context,
                    video.channelId,
                    name,
                    video.getCardImageUrl(),
                )
                Glide.with(views.avatar)
                    .load(video.getCardImageUrl())
                    .circleCrop()
                    .placeholder(R.drawable.ic_watch_channel_placeholder)
                    .error(R.drawable.ic_watch_channel_placeholder)
                    .into(views.avatar)
                LiveRingView.bind(
                    views.ring,
                    views.avatar,
                    LiveRingView.isLive(video.channelId),
                    0,
                )
            },
        )
        Spacer(Modifier.width(16.dp))
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = name,
                color = colorResource(R.color.mobile_color_on_surface),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    modifier = Modifier.padding(top = 3.dp),
                    color = colorResource(R.color.mobile_color_on_surface_secondary),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = colorResource(R.color.mobile_color_on_surface_secondary).copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun avatarViewsFor(frame: FrameLayout): ChannelAvatarViews {
    val avatar = frame.getChildAt(0) as ImageView
    val ring = frame.getChildAt(1) as LiveRingView
    return ChannelAvatarViews(avatar, ring)
}
