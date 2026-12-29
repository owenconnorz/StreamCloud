package com.streamcloud.app.ui

import android.content.Context
import android.content.Intent

internal fun spotifySessionCookie(cookieHeader: String?): String? {
    val pair = cookieHeader
        ?.split(';')
        ?.asSequence()
        ?.map { it.trim() }
        ?.firstOrNull { it.startsWith("sp_dc=") }
        ?: return null
    val value = pair.removePrefix("sp_dc=").trim()
    return value.takeIf { it.isNotEmpty() && '\r' !in it && '\n' !in it }
        ?.let { "sp_dc=$it" }
}

internal fun streamCloudMusicActivityClassName(isTv: Boolean): String =
    if (isTv) {
        "com.nuvio.tv.MainActivity"
    } else {
        "com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicActivity"
    }

internal object StreamCloudMusicRoute {
    private const val EXTRA_SPOTIFY_SESSION_COOKIE =
        "com.streamcloud.app.extra.SPOTIFY_SESSION_COOKIE"

    fun intent(context: Context, isTv: Boolean, spotifyCookie: String? = null): Intent {
        val intent = Intent()
            .setClassName(
                context.packageName,
                streamCloudMusicActivityClassName(isTv),
            )
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (!isTv) {
            spotifySessionCookie(spotifyCookie)?.let { cookie ->
                intent.putExtra(EXTRA_SPOTIFY_SESSION_COOKIE, cookie)
            }
        }
        return intent
    }
}
