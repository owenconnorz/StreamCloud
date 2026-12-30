package com.newtube.mobile.ui.browse

import android.content.Context
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.playback.PlayerTransitionBridge

/**
 * Compose rendering for a Shorts tile. AndroidView is limited to the existing Glide-backed image
 * request so thumbnail decoding, caching, and fallback behavior remain unchanged.
 */
class ComposeShortTileView(
    context: Context,
    private val clickListener: VideoCardAdapter.OnVideoClickListener?,
    private val longClickListener: VideoCardAdapter.OnVideoLongClickListener?,
) : FrameLayout(context) {
    private var video by mutableStateOf<Video?>(null)
    private var thumbnailView: ImageView? = null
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
                ShortTile(
                    video = current,
                    showMenu = longClickListener != null,
                    onThumbnailCreated = { thumbnailView = it },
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
        thumbnailView?.let { image ->
            Glide.with(image.context.applicationContext).clear(image)
        }
        thumbnailView = null
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShortTile(
    video: Video,
    showMenu: Boolean,
    onThumbnailCreated: (ImageView) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Boolean,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val defaultRadius = with(density) { 12.dp.toPx() }
    val radiusPx = com.newtube.mobile.ui.common.YouTubeMode.cornerPx(context, true, defaultRadius)
    val shape = RoundedCornerShape(with(density) { radiusPx.toDp() })
    val title = video.getTitle().orEmpty()
    val views = shortViews(video.getSecondTitle())

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(9f / 16f)
            .clip(shape)
            .background(colorResource(R.color.mobile_color_placeholder))
            .semantics {
                contentDescription = title
                role = Role.Button
            }
            .combinedClickable(
                onClick = onClick,
                onLongClick = if (showMenu) ({ onLongClick(); }) else null,
            ),
    ) {
        ShortTileThumbnail(video, onThumbnailCreated)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(56.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0xA6000000)),
                    ),
                ),
        )
        if (views.isNotEmpty()) {
            Text(
                text = views,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
                color = Color.White,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(shadow = Shadow(color = Color(0xB3000000), blurRadius = 3f)),
            )
        }
        if (showMenu) {
            ShortTileMenu(
                modifier = Modifier.align(Alignment.TopEnd),
                onClick = { onLongClick() },
            )
        }
    }
}

@Composable
private fun ShortTileThumbnail(video: Video, onCreated: (ImageView) -> Unit) {
    val context = LocalContext.current
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { viewContext ->
            ImageView(viewContext).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO
                onCreated(this)
            }
        },
        update = { image ->
            val fallback = VideoCardAdapter.VideoViewHolder.shortsFallback(
                context,
                video.videoId,
                TILE_WIDTH,
                TILE_HEIGHT,
            )
            Glide.with(image)
                .load(VideoCardAdapter.VideoViewHolder.thumbnailUrl(context, video))
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .format(DecodeFormat.PREFER_RGB_565)
                .override(TILE_WIDTH, TILE_HEIGHT)
                .centerCrop()
                .transition(
                    com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(150),
                )
                .error(fallback)
                .into(image)
        },
    )
}

@Composable
private fun BoxScope.ShortTileMenu(
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val description = stringResource(R.string.mobile_menu_more)
    Box(
        modifier = modifier
            .size(36.dp)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .combinedClickable(onClick = onClick, onLongClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_mobile_more_vert),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer { rotationZ = 90f },
        )
    }
}

private fun shortViews(info: CharSequence?): String {
    if (info == null) return ""
    return info.toString()
        .split(Regex("[•·]"))
        .map { it.trim() }
        .firstOrNull { text -> !text.startsWith("@") && text.any { it.isDigit() } }
        .orEmpty()
}

private const val TILE_WIDTH = 360
private const val TILE_HEIGHT = 640
