package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.ImageView
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

class MeeTuneQueueSongRowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    private var title by mutableStateOf("")
    private var artist by mutableStateOf("")
    private var artUrl by mutableStateOf<String?>(null)
    private var nowPlaying by mutableStateOf(false)
    private var gripVisible by mutableStateOf(false)
    private var gripSpace by mutableStateOf(true)
    private var removeVisible by mutableStateOf(false)
    @get:JvmName("getComposePlayingState")
    @set:JvmName("setComposePlayingState")
    private var playing by mutableStateOf(false)
    private var accent by mutableIntStateOf(0xFF5BE38A.toInt())
    private var onTrackClick by mutableStateOf<(() -> Unit)?>(null)
    private var onRemove by mutableStateOf<(() -> Unit)?>(null)
    private var onStartDrag by mutableStateOf<(() -> Unit)?>(null)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            QueueSongRow(
                title = title,
                artist = artist,
                artUrl = artUrl,
                nowPlaying = nowPlaying,
                gripVisible = gripVisible,
                gripSpace = gripSpace,
                removeVisible = removeVisible,
                playing = playing,
                accent = accent,
                onTrackClick = onTrackClick,
                onRemove = onRemove,
                onStartDrag = onStartDrag,
            )
        }
    }

    fun bind(
        title: String?,
        artist: String?,
        artUrl: String?,
        nowPlaying: Boolean,
        gripVisible: Boolean,
        gripSpace: Boolean,
        removeVisible: Boolean,
        playing: Boolean,
        accent: Int,
        onTrackClick: Runnable?,
        onRemove: Runnable?,
    ) {
        this.title = title.orEmpty()
        this.artist = artist.orEmpty()
        this.artUrl = artUrl
        this.nowPlaying = nowPlaying
        this.gripVisible = gripVisible
        this.gripSpace = gripSpace
        this.removeVisible = removeVisible
        this.playing = playing
        this.accent = accent
        this.onTrackClick = onTrackClick?.let { action -> { action.run() } }
        this.onRemove = onRemove?.let { action -> { action.run() } }
    }

    fun setOnStartDragListener(action: Runnable?) {
        onStartDrag = action?.let { callback -> { callback.run() } }
    }

    fun setPlaying(isPlaying: Boolean) {
        playing = isPlaying
    }

    fun setAccentColor(color: Int) {
        accent = color
    }
}

@Composable
private fun QueueSongRow(
    title: String,
    artist: String,
    artUrl: String?,
    nowPlaying: Boolean,
    gripVisible: Boolean,
    gripSpace: Boolean,
    removeVisible: Boolean,
    playing: Boolean,
    accent: Int,
    onTrackClick: (() -> Unit)?,
    onRemove: (() -> Unit)?,
    onStartDrag: (() -> Unit)?,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(start = 22.dp, end = 10.dp)
            .clickable(enabled = onTrackClick != null) { onTrackClick?.invoke() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (gripSpace) {
            AndroidView(
                factory = { viewContext ->
                    ImageView(viewContext).apply {
                        setImageResource(R.drawable.ic_settings_drag_handle)
                        setColorFilter(Color.White.copy(alpha = 0.5f).toArgb())
                        contentDescription = viewContext.getString(R.string.streamcloud_music_queue_move)
                        val density = resources.displayMetrics.density
                        setPadding(
                            (6 * density).toInt(),
                            (12 * density).toInt(),
                            (6 * density).toInt(),
                            (12 * density).toInt(),
                        )
                    }
                },
                update = { image ->
                    image.alpha = if (gripVisible) 1f else 0f
                    image.setOnTouchListener { _, event ->
                        if (gripVisible && event.actionMasked == MotionEvent.ACTION_DOWN) {
                            onStartDrag?.invoke()
                        }
                        false
                    }
                },
                modifier = Modifier
                    .offset(x = (-8).dp)
                    .width(36.dp)
                    .height(44.dp),
            )
        }

        AndroidView(
            factory = { viewContext ->
                ImageView(viewContext).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setBackgroundColor(0x33FFFFFF)
                    clipToOutline = true
                    outlineProvider = object : android.view.ViewOutlineProvider() {
                        override fun getOutline(view: android.view.View, outline: android.graphics.Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, 8 * view.resources.displayMetrics.density)
                        }
                    }
                }
            },
            update = { image ->
                if (image.tag != artUrl) {
                    image.tag = artUrl
                    if (artUrl.isNullOrEmpty()) Glide.with(context.applicationContext).clear(image)
                    else Glide.with(context.applicationContext).load(artUrl).into(image)
                }
            },
            modifier = Modifier.size(44.dp),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        ) {
            val titleFont = androidx.compose.runtime.remember(context) {
                FontFamily(AppFont.medium(context))
            }
            val artistFont = androidx.compose.runtime.remember(context) {
                FontFamily(AppFont.regular(context))
            }
            androidx.compose.material3.Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                fontFamily = titleFont,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            androidx.compose.material3.Text(
                text = artist,
                modifier = Modifier.padding(top = 1.dp),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 13.sp,
                fontFamily = artistFont,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (nowPlaying) {
            Spacer(Modifier.width(4.dp))
            QueueEqualizer(playing = playing, color = Color(accent))
            Spacer(Modifier.width(2.dp))
        }
        if (removeVisible) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable { onRemove?.invoke() },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_sheet_close),
                    contentDescription = stringResource(R.string.streamcloud_music_queue_remove),
                    modifier = Modifier.size(16.dp),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White.copy(alpha = 0.7f)),
                )
            }
        }
    }
}

@Composable
private fun QueueEqualizer(playing: Boolean, color: Color) {
    val transitionColor by animateColorAsState(
        targetValue = color,
        animationSpec = tween(600, easing = FastOutSlowInEasing),
        label = "queue accent",
    )
    val bars = remember { StreamCloudMusicBars(5) }
    var levels by remember { mutableStateOf(List(5) { 0f }) }
    var motion by remember { mutableFloatStateOf(0f) }
    androidx.compose.runtime.LaunchedEffect(playing) {
        while (playing || motion > 0f) {
            if (playing) {
                bars.update()
                levels = bars.level.toList()
                motion = (motion + 0.08f).coerceAtMost(1f)
            } else {
                motion = (motion - 0.06f).coerceAtLeast(0f)
            }
            withFrameNanos { }
        }
    }
    val rest = listOf(0.3f, 0.55f, 0.8f, 0.55f, 0.3f)
    androidx.compose.foundation.Canvas(
        modifier = Modifier
            .width(30.dp)
            .height(32.dp)
            .padding(6.dp),
    ) {
        val barWidth = size.width / 9f
        val gap = (size.width - 5 * barWidth) / 4f
        for (index in 0 until 5) {
            val dance = 0.15f + 0.85f * levels[index]
            val level = rest[index] + (dance - rest[index]) * motion
            val barHeight = maxOf(barWidth, size.height * 0.8f * level)
            val left = index * (barWidth + gap)
            drawRoundRect(
                color = transitionColor,
                topLeft = androidx.compose.ui.geometry.Offset(left, (size.height - barHeight) / 2f),
                size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f),
            )
        }
    }
}
