package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import android.graphics.Outline
import android.util.AttributeSet
import android.util.TypedValue
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.liskovsoft.smartyoutubetv2.tv.R
import kotlin.math.roundToInt

/** Compose layout for the music mini-player's cover, metadata, and playback actions. */
class MeeTuneMiniPillContentView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    private var fold by mutableFloatStateOf(0f)
    @get:JvmName("getComposeTextAlpha")
    @set:JvmName("setComposeTextAlpha")
    private var textAlpha by mutableFloatStateOf(1f)
    @get:JvmName("getComposeLikeEnabled")
    @set:JvmName("setComposeLikeEnabled")
    private var likeEnabled by mutableStateOf(true)
    private var karaokeWidthPx by mutableIntStateOf(0)

    private val art = MeeTuneMiniArtView(context).apply {
        id = R.id.streamcloud_music_mini_art
        contentDescription = null
        val radius = 8 * resources.displayMetrics.density
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        clipToOutline = true
    }
    private val artHolder = FrameLayout(context).apply {
        outlineProvider = art.outlineProvider
        clipToOutline = true
        addView(art, FrameLayout.LayoutParams(-1, -1))
    }
    private val video = TextureView(context).apply {
        id = View.generateViewId()
        visibility = View.GONE
    }
    private val title = MeeTuneMiniTitleView(context).apply {
        id = R.id.streamcloud_music_mini_title
    }
    private val artist = MeeTuneMiniArtistView(context).apply {
        id = R.id.streamcloud_music_mini_artist
    }
    private val karaoke = KaraokeChip(context).apply {
        id = R.id.streamcloud_music_mini_karaoke
        setOnChipStateChangedListener { karaokeWidthPx = contentWidth() }
    }
    private val play = MeeTuneMiniPlayButtonView(context).apply {
        id = R.id.streamcloud_music_mini_play
        contentDescription = context.getString(R.string.streamcloud_music_play_pause)
        setBorderlessBackground(context)
    }
    private val like = MeeTuneMiniLikeButtonView(context).apply {
        id = R.id.streamcloud_music_mini_next
        contentDescription = context.getString(R.string.streamcloud_music_like)
        setBorderlessBackground(context)
    }

    init {
        artHolder.addView(video, FrameLayout.LayoutParams(-1, -1))
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            MiniPillRow(
                artHolder = artHolder,
                title = title,
                artist = artist,
                karaoke = karaoke,
                play = play,
                like = like,
                fold = fold,
                textAlpha = textAlpha,
                likeEnabled = likeEnabled,
                karaokeWidthPx = karaokeWidthPx,
            )
        }
    }

    fun artView(): MeeTuneMiniArtView = art
    fun videoView(): TextureView = video
    fun titleView(): MeeTuneMiniTitleView = title
    fun artistView(): MeeTuneMiniArtistView = artist
    fun karaokeView(): KaraokeChip = karaoke
    fun playView(): MeeTuneMiniPlayButtonView = play
    fun likeView(): MeeTuneMiniLikeButtonView = like
    fun isLikeEnabled(): Boolean = likeEnabled

    fun setFoldProgress(value: Float) {
        fold = value.coerceIn(0f, 1f)
    }

    fun setTextAlpha(value: Float) {
        textAlpha = value.coerceIn(0f, 1f)
    }

    fun setLikeEnabled(value: Boolean) {
        likeEnabled = value
    }

    private fun View.setBorderlessBackground(context: Context) {
        val value = TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, value, true)
            && value.resourceId != 0
        ) {
            background = ContextCompat.getDrawable(context, value.resourceId)
        }
    }
}

@Composable
private fun MiniPillRow(
    artHolder: FrameLayout,
    title: MeeTuneMiniTitleView,
    artist: MeeTuneMiniArtistView,
    karaoke: KaraokeChip,
    play: MeeTuneMiniPlayButtonView,
    like: MeeTuneMiniLikeButtonView,
    fold: Float,
    textAlpha: Float,
    likeEnabled: Boolean,
    karaokeWidthPx: Int,
) {
    val density = LocalDensity.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(start = 8.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AndroidView(factory = { artHolder }, modifier = Modifier.size(40.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp)
                .graphicsLayer { alpha = textAlpha },
            verticalArrangement = Arrangement.Center,
        ) {
            AndroidView(factory = { title }, modifier = Modifier.fillMaxWidth())
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AndroidView(
                    factory = { karaoke },
                    modifier = Modifier
                        .width(with(density) { karaokeWidthPx.toDp() })
                        .height(22.dp),
                )
                if (karaokeWidthPx > 0) Spacer(Modifier.width(4.dp))
                AndroidView(
                    factory = { artist },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
        }

        AndroidView(factory = { play }, modifier = Modifier.size(44.dp))

        if (likeEnabled) {
            val buttonWidthPx = with(density) { 44.dp.roundToPx() }
            val slotWidthPx = (buttonWidthPx * (1f - fold)).roundToInt().coerceIn(0, buttonWidthPx)
            AndroidView(
                factory = { like },
                modifier = Modifier
                    .layout { measurable, _ ->
                        val placeable = measurable.measure(Constraints.fixed(buttonWidthPx, buttonWidthPx))
                        layout(slotWidthPx, buttonWidthPx) {
                            placeable.placeRelative(slotWidthPx - buttonWidthPx, 0)
                        }
                    }
                    .clipToBounds(),
            )
        }
    }
}
