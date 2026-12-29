package com.streamcloud.app.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.streamcloud.app.ui.account.SpotifyLoginActivity
import com.streamcloud.app.ui.player.GlobalMiniPlayer
import com.streamcloud.app.ui.player.GlobalNowPlayingSheet
import com.streamcloud.app.ui.player.rememberPlayerSurfaceState
import com.streamcloud.app.ui.screens.MusicScreen
import com.streamcloud.app.ui.screens.SpotifyPlaylistScreen

@Composable
internal fun StreamCloudPhoneMusicRoute() {
    val context = LocalContext.current
    val playerSurfaceState = rememberPlayerSurfaceState()
    var playlistId by rememberSaveable { mutableStateOf<String?>(null) }
    var playlistTitle by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler(enabled = playlistId != null) {
        playlistId = null
        playlistTitle = null
    }

    Box(Modifier.fillMaxSize()) {
        if (playlistId == null) {
            MusicScreen(
                openSourcePickerRequest = 1,
                onSpotifyPlaylistClick = { id, title ->
                    playlistId = id
                    playlistTitle = title
                },
                onSpotifySignInClick = {
                    context.startActivity(Intent(context, SpotifyLoginActivity::class.java))
                },
            )
        } else {
            SpotifyPlaylistScreen(
                playlistId = playlistId.orEmpty(),
                playlistTitle = playlistTitle.orEmpty(),
                onBack = {
                    playlistId = null
                    playlistTitle = null
                },
            )
        }

        GlobalMiniPlayer(
            modifier = Modifier.align(Alignment.BottomCenter),
            playerSurfaceState = playerSurfaceState,
        )
        GlobalNowPlayingSheet(playerSurfaceState = playerSurfaceState)
    }
}
