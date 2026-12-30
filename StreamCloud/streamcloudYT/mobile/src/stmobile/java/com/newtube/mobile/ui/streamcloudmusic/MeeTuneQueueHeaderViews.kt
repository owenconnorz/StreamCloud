package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.common.AppFont

class MeeTuneQueueLabelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    @get:JvmName("getComposeLabelResource")
    @set:JvmName("setComposeLabelResource")
    private var labelResource by mutableIntStateOf(0)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent { QueueSectionLabel(labelResource) }
    }

    fun setLabelResource(resource: Int) {
        labelResource = resource
    }
}

class MeeTuneQueueAutoPlayHeaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ComposeView(context, attrs) {
    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent { QueueAutoPlayHeader() }
    }
}

@Composable
private fun QueueSectionLabel(labelResource: Int) {
    val context = LocalContext.current
    androidx.compose.material3.Text(
        text = if (labelResource == 0) "" else stringResource(labelResource),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, top = 20.dp, end = 22.dp, bottom = 6.dp),
        color = Color.White.copy(alpha = 0.7f),
        fontSize = 19.sp,
        fontFamily = FontFamily(AppFont.bold(context)),
    )
}

@Composable
private fun QueueAutoPlayHeader() {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, top = 18.dp, end = 22.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_streamcloud_music_autoplay),
            contentDescription = null,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column {
            androidx.compose.material3.Text(
                text = stringResource(R.string.streamcloud_music_queue_autoplay),
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily(AppFont.bold(context)),
            )
            androidx.compose.material3.Text(
                text = stringResource(R.string.streamcloud_music_queue_autoplay_summary),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 14.sp,
                fontFamily = FontFamily(AppFont.regular(context)),
            )
        }
    }
}
