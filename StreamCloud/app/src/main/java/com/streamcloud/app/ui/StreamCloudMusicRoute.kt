package com.streamcloud.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import com.nuvio.tv.music.MusicDim
import com.nuvio.tv.music.MusicPalette
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.music.MusicScreen
import com.nuvio.tv.music.MusicViewModel
import com.nuvio.tv.youtube.YouTubeAccountViewModel
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

data class StreamCloudMusicLaunchRequest(
    val videoId: String?,
    val positionMs: Long,
    val browseId: String?,
    val browseType: String?,
    val title: String?,
    val subtitle: String?,
    val thumbnailUrl: String?,
)

object StreamCloudMusicLaunchExtras {
    const val VIDEO_ID = "com.streamcloud.app.EXTRA_MUSIC_VIDEO_ID"
    const val POSITION_MS = "com.streamcloud.app.EXTRA_MUSIC_POSITION_MS"
    const val BROWSE_ID = "com.streamcloud.app.EXTRA_MUSIC_BROWSE_ID"
    const val BROWSE_TYPE = "com.streamcloud.app.EXTRA_MUSIC_BROWSE_TYPE"
    const val TITLE = "com.streamcloud.app.EXTRA_MUSIC_TITLE"
    const val SUBTITLE = "com.streamcloud.app.EXTRA_MUSIC_SUBTITLE"
    const val THUMBNAIL = "com.streamcloud.app.EXTRA_MUSIC_THUMBNAIL"
    const val OPEN_AS_PAGE = "com.streamcloud.app.EXTRA_MUSIC_OPEN_AS_PAGE"
}

@Composable
internal fun StreamCloudMusicRoute(
    onExit: () -> Unit,
    launchRequest: StreamCloudMusicLaunchRequest?,
    onLaunchRequestConsumed: (StreamCloudMusicLaunchRequest) -> Unit,
) {
    if (LocalUiFormFactor.current == UiFormFactor.Tv) {
        StreamCloudTvMusicRoute(
            onExit = onExit,
            launchRequest = launchRequest,
            onLaunchRequestConsumed = onLaunchRequestConsumed,
        )
    } else {
        StreamCloudPhoneMusicLauncher(
            onExit = onExit,
            launchRequest = launchRequest,
            onLaunchRequestConsumed = onLaunchRequestConsumed,
        )
    }
}

@Composable
private fun StreamCloudPhoneMusicLauncher(
    onExit: () -> Unit,
    launchRequest: StreamCloudMusicLaunchRequest?,
    onLaunchRequestConsumed: (StreamCloudMusicLaunchRequest) -> Unit,
) {
    val context = LocalContext.current
    var launchFailed by remember { mutableStateOf(false) }
    LaunchedEffect(context, launchRequest) {
        val intent = Intent().setClassName(
            context,
            "com.newtube.mobile.ui.streamcloudmusic.StreamCloudMusicActivity",
        ).putExtra(StreamCloudMusicLaunchExtras.OPEN_AS_PAGE, true)
        launchRequest?.let { request ->
            intent.putExtra(StreamCloudMusicLaunchExtras.VIDEO_ID, request.videoId)
            intent.putExtra(StreamCloudMusicLaunchExtras.POSITION_MS, request.positionMs)
            intent.putExtra(StreamCloudMusicLaunchExtras.BROWSE_ID, request.browseId)
            intent.putExtra(StreamCloudMusicLaunchExtras.BROWSE_TYPE, request.browseType)
            intent.putExtra(StreamCloudMusicLaunchExtras.TITLE, request.title)
            intent.putExtra(StreamCloudMusicLaunchExtras.SUBTITLE, request.subtitle)
            intent.putExtra(StreamCloudMusicLaunchExtras.THUMBNAIL, request.thumbnailUrl)
        }
        try {
            context.startActivity(intent)
            launchRequest?.let(onLaunchRequestConsumed)
            onExit()
        } catch (_: Exception) {
            launchFailed = true
        }
    }

    if (launchFailed) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Could not open the phone Music page.")
                Button(onClick = onExit, modifier = Modifier.padding(top = 12.dp)) {
                    Text("Back")
                }
            }
        }
    }
}

@Composable
private fun StreamCloudTvMusicRoute(
    onExit: () -> Unit,
    launchRequest: StreamCloudMusicLaunchRequest?,
    onLaunchRequestConsumed: (StreamCloudMusicLaunchRequest) -> Unit,
) {
    val context = LocalContext.current
    val accountViewModel: YouTubeAccountViewModel = viewModel()
    val musicViewModel: MusicViewModel = viewModel()
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(context, accountViewModel) {
        GlobalPreferences.instance(context.applicationContext)
        MusicPalette.use(context, null)
        MusicDim.use(context, null)
        if (!accountViewModel.state.value.checked) accountViewModel.useLast()
    }

    LaunchedEffect(launchRequest) {
        val request = launchRequest ?: return@LaunchedEffect
        val browseId = request.browseId?.takeIf(String::isNotBlank)
        val videoId = request.videoId?.takeIf(String::isNotBlank)
        val type = request.browseType
            ?.let { runCatching { BrowseType.valueOf(it) }.getOrNull() }
            ?: if (browseId?.startsWith("UC") == true) BrowseType.ARTIST else BrowseType.PLAYLIST

        if (browseId != null) {
            musicViewModel.openDetail(
                browseId = browseId,
                title = request.title.orEmpty(),
                subtitle = request.subtitle.orEmpty(),
                thumbnailUrl = request.thumbnailUrl,
                type = type,
            )
        }

        if (videoId != null) {
            val pageSongs = if (browseId != null) {
                withTimeoutOrNull(20_000L) {
                    musicViewModel.state.first {
                        it.detail.browseId == browseId && !it.detail.loading
                    }.detail.songs
                }.orEmpty()
            } else {
                emptyList()
            }
            val songIndex = pageSongs.indexOfFirst { it.videoId == videoId }
            val songs = if (songIndex >= 0) {
                pageSongs
            } else {
                listOf(
                    Song(
                        videoId = videoId,
                        title = request.title.orEmpty(),
                        artist = request.subtitle.orEmpty(),
                        thumbnailUrl = request.thumbnailUrl,
                    ),
                )
            }
            MusicPlayer.playQueue(
                songs = songs,
                startIndex = songIndex.coerceAtLeast(0),
                startPositionMs = request.positionMs,
            )
        }
        onLaunchRequestConsumed(request)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) MusicDim.press()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) MusicDim.press()
                false
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                        MusicDim.press()
                    }
                }
            },
    ) {
        MusicScreen(
            accountViewModel = accountViewModel,
            viewModel = musicViewModel,
            onExit = onExit,
        )
        MusicDim.Watch()
        MusicDim.Veil()
    }
}
