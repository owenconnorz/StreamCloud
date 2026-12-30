package com.newtube.mobile.ui.streamcloudmusic

import android.app.Activity
import android.widget.ImageView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.signin.WebSignInSheet

/** Compose row for account and action entries in the Music account popup. */
class MeeTuneAccountRowView(
    activity: Activity,
    name: String,
    photo: String?,
    icon: Int,
    subtitle: String?,
    subtitleColor: Int,
    checked: Boolean,
    onClick: Runnable,
) : ComposeView(activity) {
    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            AccountRow(activity, name, photo, icon, subtitle, subtitleColor, checked) { onClick.run() }
        }
    }
}

@Composable
private fun AccountRow(
    activity: Activity,
    name: String,
    photo: String?,
    icon: Int,
    subtitle: String?,
    subtitleColor: Int,
    checked: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (photo != null) {
            AndroidView(
                factory = { context -> ImageView(context) },
                modifier = Modifier.size(36.dp),
                update = { image ->
                    if (image.getTag(R.id.mobile_account_row_avatar) != photo) {
                        image.setTag(R.id.mobile_account_row_avatar, photo)
                        WebSignInSheet.loadAvatar(activity, image, photo)
                    }
                },
            )
        } else {
            Icon(
                painter = painterResource(if (icon != 0) icon else R.drawable.ic_mobile_account),
                contentDescription = null,
                tint = colorResource(R.color.mobile_color_on_surface),
                modifier = Modifier.size(36.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f).padding(start = 16.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = name,
                color = colorResource(R.color.mobile_color_on_surface),
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = if (subtitleColor != 0) Color(subtitleColor)
                    else colorResource(R.color.mobile_color_on_surface_secondary),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            painter = painterResource(R.drawable.ic_mobile_check),
            contentDescription = null,
            tint = colorResource(R.color.mobile_color_on_surface),
            modifier = Modifier.size(22.dp).alpha(if (checked) 1f else 0f),
        )
    }
}
