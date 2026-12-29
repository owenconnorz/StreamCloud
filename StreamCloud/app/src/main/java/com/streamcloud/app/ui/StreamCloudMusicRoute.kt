package com.streamcloud.app.ui

import android.content.Context
import android.content.Intent

internal fun streamCloudMusicActivityClassName(isTv: Boolean): String =
    if (isTv) {
        "com.nuvio.tv.MainActivity"
    } else {
        "com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicActivity"
    }

internal object StreamCloudMusicRoute {
    fun intent(context: Context, isTv: Boolean): Intent =
        Intent()
            .setClassName(
                context.packageName,
                streamCloudMusicActivityClassName(isTv),
            )
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}
