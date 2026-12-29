package com.streamcloud.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.streamcloud.app.ui.account.SpotifyLoginActivity
import com.streamcloud.app.ui.player.GlobalMiniPlayer
import com.streamcloud.app.ui.player.GlobalNowPlayingSheet
import com.streamcloud.app.ui.player.rememberPlayerSurfaceState
import com.streamcloud.app.ui.screens.MusicScreen
import com.streamcloud.app.ui.screens.SpotifyPlaylistScreen
import com.streamcloud.app.ui.theme.StreamCloudTheme

/**
 * Opens the existing in-app music providers when the user taps the StreamCloud
 * brand pill. MusicScreen opens its provider sheet on first display.
 */
class MusicSourcePickerActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            StreamCloudTheme {
                val playerSurfaceState = rememberPlayerSurfaceState()
                var collectionId by rememberSaveable { mutableStateOf<String?>(null) }
                var collectionTitle by rememberSaveable { mutableStateOf<String?>(null) }
                BackHandler(enabled = collectionId != null) {
                    collectionId = null
                    collectionTitle = null
                }
                Box(Modifier.fillMaxSize()) {
                    if (collectionId == null) {
                        MusicScreen(
                            openSourcePickerRequest = 1,
                            transparentBackground = true,
                            onSpotifyPlaylistClick = { id, title ->
                                collectionId = id
                                collectionTitle = title
                            },
                            onSpotifySignInClick = {
                                startActivity(Intent(this@MusicSourcePickerActivity, SpotifyLoginActivity::class.java))
                            },
                        )
                    } else {
                        SpotifyPlaylistScreen(
                            playlistId = collectionId.orEmpty(),
                            playlistTitle = collectionTitle.orEmpty(),
                            onBack = {
                                collectionId = null
                                collectionTitle = null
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
        }
    }
}
