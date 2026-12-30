package com.newtube.mobile.ui.streamcloudmusic

import kotlin.jvm.JvmName
import android.app.Activity
import android.widget.ImageView
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.newtube.mobile.ui.common.MobileComposeView as ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import com.liskovsoft.smartyoutubetv2.tv.R
import com.newtube.mobile.ui.signin.WebSignInSheet

/** Compose-hosted account avatar, retaining the app's Glide loading and placeholder behavior. */
class MeeTuneAvatarView(private val activity: Activity) : ComposeView(activity) {
    @get:JvmName("getComposePhoto")
    @set:JvmName("setComposePhoto")
    private var photo by mutableStateOf<String?>(null)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            AndroidView(
                factory = { context -> ImageView(context) },
                modifier = Modifier.size(34.dp),
                update = { image ->
                    val key = photo ?: ""
                    if (image.getTag(R.id.streamcloud_music_account_avatar) != key) {
                        image.setTag(R.id.streamcloud_music_account_avatar, key)
                        WebSignInSheet.loadAvatar(activity, image, photo)
                    }
                },
            )
        }
    }

    fun setPhoto(value: String?) {
        photo = value
    }
}
