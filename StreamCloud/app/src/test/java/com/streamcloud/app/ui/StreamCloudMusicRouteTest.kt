package com.streamcloud.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamCloudMusicRouteTest {
    @Test
    fun phoneMusicUsesTheMobileMeeTuneActivity() {
        assertEquals(
            "com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicActivity",
            streamCloudMusicActivityClassName(isTv = false),
        )
    }

    @Test
    fun tvMusicKeepsTheBundledTvActivity() {
        assertEquals(
            "com.nuvio.tv.MainActivity",
            streamCloudMusicActivityClassName(isTv = true),
        )
    }

    @Test
    fun spotifyHandoffOnlyIncludesTheSessionCookie() {
        assertEquals(
            "sp_dc=session=value",
            spotifySessionCookie("sp_t=other; sp_dc=session=value; sp_key=csrf"),
        )
    }

    @Test
    fun spotifyHandoffIsOmittedWithoutSessionCookie() {
        assertEquals(null, spotifySessionCookie("sp_key=csrf"))
    }
}
