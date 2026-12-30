package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

/** Balance labels and slider, rendered by Compose. */
class MeeTuneBalanceControlView(
    context: Context,
    initialProgress: Int,
) : ComposeView(context) {
    fun interface OnProgressChanged {
        fun changed(progress: Int)
    }

    private var progress by mutableIntStateOf(initialProgress.coerceIn(0, 200))
    private var listener: OnProgressChanged? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            BalanceControl(progress) {
                progress = it
                listener?.changed(it)
            }
        }
    }

    fun setOnProgressChanged(onProgressChanged: OnProgressChanged?) {
        listener = onProgressChanged
    }
}

@Composable
private fun BalanceControl(progress: Int, onProgressChanged: (Int) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val font = remember(context) { FontFamily(AppFont.regular(context)) }
    val value = String.format(java.util.Locale.US, "%.2f", (progress - 100) / 100f)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.streamcloud_music_eq_left),
                color = colorResource(R.color.mobile_color_on_surface),
                fontSize = 17.sp,
                fontFamily = font,
            )
            Text(
                text = value,
                modifier = Modifier.weight(1f),
                color = colorResource(R.color.mobile_color_on_surface_secondary),
                fontSize = 17.sp,
                fontFamily = font,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.streamcloud_music_eq_right),
                color = colorResource(R.color.mobile_color_on_surface),
                fontSize = 17.sp,
                fontFamily = font,
            )
        }
        Box(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
            MeeTuneGlassSlider(
                hostView = LocalView.current,
                progress = progress,
                max = 200,
                description = context.getString(R.string.streamcloud_music_eq_balance),
                snapTo = 100,
                hapticOnProgressChange = false,
                onProgressChanged = onProgressChanged,
                onDraggingChanged = {},
            )
        }
    }
}
