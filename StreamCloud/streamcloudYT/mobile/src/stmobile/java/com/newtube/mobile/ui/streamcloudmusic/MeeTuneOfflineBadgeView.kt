package com.newtube.mobile.ui.streamcloudmusic

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newtube.mobile.ui.common.AppFont
import com.liskovsoft.smartyoutubetv2.tv.R

/** Compose version of the red Offline badge in the Music brand pill. */
class MeeTuneOfflineBadgeView(context: Context) : ComposeView(context) {
    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            Text(
                text = stringResource(R.string.mobile_offline_mode),
                modifier = Modifier
                    .background(Color(0xFFE53935), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                color = Color.White,
                fontFamily = FontFamily(AppFont.medium(context)),
                fontSize = 12.sp,
            )
        }
    }
}
