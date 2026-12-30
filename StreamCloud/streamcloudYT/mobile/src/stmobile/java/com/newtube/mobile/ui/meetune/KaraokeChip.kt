package com.newtube.mobile.ui.streamcloudmusic

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.AttributeSet
import android.view.View
import android.widget.TextView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont
import com.newtube.mobile.ui.common.MobileSnackbar

/** Compact playback-status chip, composed in Compose and still attached to playback state changes. */
class KaraokeChip @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    internal data class ChipState(
        val visible: Boolean = false,
        val preparing: Boolean = false,
        val slowed: Boolean = false,
        val label: String = "",
    )

    private var chipState by mutableStateOf(ChipState())
    private var stateChanged: (() -> Unit)? = null
    private val listener = Runnable { refresh() }

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        isClickable = true
        isFocusable = true
        setContent {
            KaraokeChipContent(chipState, ::handleClick)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        StreamCloudMusicKaraoke.addStateListener(listener)
        StreamCloudMusicSlowed.addListener(listener)
        refresh()
    }

    override fun onDetachedFromWindow() {
        StreamCloudMusicKaraoke.removeStateListener(listener)
        StreamCloudMusicSlowed.removeListener(listener)
        super.onDetachedFromWindow()
    }

    private fun refresh() {
        val karaoke = StreamCloudMusicKaraoke.isOn()
        val slowed = !karaoke && StreamCloudMusicSlowed.isActive(context)
        val preparing = karaoke && StreamCloudMusicKaraoke.isPreparing()
        val label = when {
            karaoke && preparing -> context.getString(R.string.streamcloud_music_karaoke_preparing)
            karaoke -> context.getString(R.string.streamcloud_music_karaoke)
            slowed -> StreamCloudMusicSlowed.label(context)
            else -> ""
        }
        chipState = ChipState(karaoke || slowed, preparing, slowed, label)
        visibility = if (chipState.visible) View.VISIBLE else View.GONE
        stateChanged?.invoke()
    }

    fun setOnChipStateChangedListener(action: Runnable?) {
        stateChanged = action?.let { callback -> { callback.run() } }
        stateChanged?.invoke()
    }

    private fun handleClick() {
        val activity = activity() ?: return
        if (StreamCloudMusicKaraoke.isOn()) {
            StreamCloudMusicSongMenu.glassConfirm(
                activity,
                activity.getString(R.string.streamcloud_music_karaoke_off_title),
                activity.getString(R.string.streamcloud_music_karaoke_off_message),
                android.R.string.cancel,
                R.string.streamcloud_music_karaoke_off_action,
            ) {
                StreamCloudMusicKaraoke.setOn(false)
                MobileSnackbar.show(activity, R.string.streamcloud_music_karaoke_off_snack)
            }
        } else if (StreamCloudMusicSlowed.isActive(activity)) {
            StreamCloudMusicSongMenu.slowedSheet(activity)
        }
    }

    private fun activity(): Activity? {
        var current: Context = context
        while (current is ContextWrapper && current !is Activity) {
            current = current.baseContext
        }
        return current as? Activity
    }

    /** Preserve the folded-pill fit check used by the dock's layout animation. */
    fun contentWidth(): Int {
        if (!chipState.visible) return 0
        val density = resources.displayMetrics.density
        val label = TextView(context)
        label.typeface = AppFont.medium(context)
        label.textSize = 12f
        label.text = chipState.label
        val iconWidth = (if (chipState.preparing) 12f else 14f) * density
        val horizontalPadding = 16f * density
        val textGap = 4f * density
        return (horizontalPadding + iconWidth + textGap + label.paint.measureText(chipState.label)).toInt()
    }
}

@Composable
private fun KaraokeChipContent(
    state: KaraokeChip.ChipState,
    onClick: () -> Unit,
) {
    if (!state.visible) return
    val context = LocalContext.current
    val ink = colorResource(R.color.mobile_color_on_surface)
    val shape = RoundedCornerShape(22.dp)
    val font = FontFamily(AppFont.medium(context))
    val fill = ink.copy(alpha = 46f / 255f)
    val outline = ink.copy(alpha = 89f / 255f)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(fill, shape)
            .border(BorderStroke(0.5.dp, outline), shape)
            .clickable(onClick = onClick)
            .height(22.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.preparing) {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                color = ink,
                strokeWidth = 2.dp,
                strokeCap = StrokeCap.Round,
            )
        } else {
            androidx.compose.foundation.Image(
                painter = painterResource(
                    if (state.slowed) R.drawable.ic_mobile_tune else R.drawable.ic_mobile_mic,
                ),
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(ink),
            )
        }
        Text(
            text = state.label,
            modifier = Modifier.padding(start = 4.dp),
            color = ink,
            fontSize = 12.sp,
            fontFamily = font,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
