package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.liskovsoft.smartyoutubetv2.tv.R

/** Compose icon used inside the existing glass top-bar button shells. */
class MeeTuneIconView(
    context: Context,
    private val iconResource: Int,
    private val boxSizeDp: Int,
    private val iconSizeDp: Int,
    description: String?,
) : ComposeView(context) {
    init {
        contentDescription = description
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent { HeaderIcon(iconResource, boxSizeDp, iconSizeDp) }
    }
}

@Composable
private fun HeaderIcon(iconResource: Int, boxSizeDp: Int, iconSizeDp: Int) {
    Box(
        modifier = Modifier.size(boxSizeDp.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconResource),
            contentDescription = null,
            tint = colorResource(R.color.mobile_color_on_surface),
            modifier = Modifier.size(iconSizeDp.dp),
        )
    }
}
