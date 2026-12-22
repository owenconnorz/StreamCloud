package com.streamcloud.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import coil.compose.AsyncImage
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.ytmusic.YouTubeFeedBlock
import com.streamcloud.app.data.ytmusic.YouTubeFeedPage
import com.streamcloud.app.data.youtube.YouTubeVideoApi
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.ui.theme.tvFocusBorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun YouTubePlaylistScreen(
    playlistId: String,
    title: String,
    thumbnail: String?,
    onBack: () -> Unit,
    onPlayVideo: (YtTrack) -> Unit,
) {
    val context = LocalContext.current
    val services = remember(context) { ServiceLocator.get(context) }
    val cookie by services.settings.ytMusicCookie.collectAsState(initial = "")
    val scope = rememberCoroutineScope()
    var page by remember(playlistId) { mutableStateOf(YouTubeFeedPage()) }
    var loading by remember(playlistId) { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember(playlistId) { mutableStateOf<String?>(null) }
    val videos = remember(page.blocks) {
        page.blocks.flatMap { block ->
            when (block) {
                is YouTubeFeedBlock.Video -> listOf(block.item)
                is YouTubeFeedBlock.Shelf -> block.items
                else -> emptyList()
            }
        }.distinctBy { it.track.url }
    }

    LaunchedEffect(playlistId, cookie) {
        loading = true
        error = null
        try {
            page = YouTubeVideoApi.playlist(cookie, playlistId)
            error = page.failureReason
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "This playlist could not be loaded."
        } finally {
            loading = false
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F0F)),
    ) {
        Row(
            Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            if (!thumbnail.isNullOrBlank()) {
                AsyncImage(
                    model = thumbnail,
                    contentDescription = null,
                    modifier = Modifier.size(width = 72.dp, height = 46.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${videos.size} videos",
                    color = Color(0xFFBDBDBD),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        when {
            loading && videos.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
            videos.isEmpty() -> Box(
                Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    error ?: "This playlist has no playable videos.",
                    color = Color(0xFFBDBDBD),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(videos, key = { it.track.url }) { video ->
                    YouTubePlaylistVideoRow(video.track, onPlayVideo)
                }
                if (page.continuation != null) {
                    item {
                        Button(
                            onClick = {
                                val token = page.continuation ?: return@Button
                                scope.launch {
                                    loadingMore = true
                                    try {
                                        val next = YouTubeVideoApi.continueFeed(
                                            cookie = cookie,
                                            token = token,
                                            endpoint = page.continuationEndpoint,
                                        )
                                        page = page.copy(
                                            blocks = (page.blocks + next.blocks)
                                                .distinctBy(YouTubeFeedBlock::key),
                                            continuation = next.continuation,
                                            continuationEndpoint = next.continuationEndpoint,
                                        )
                                        error = next.failureReason
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "More playlist videos could not be loaded."
                                    } finally {
                                        loadingMore = false
                                    }
                                }
                            },
                            enabled = !loadingMore,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        ) {
                            if (loadingMore) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Load more videos")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubePlaylistVideoRow(
    track: YtTrack,
    onPlayVideo: (YtTrack) -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF202020))
            .clickable { onPlayVideo(track) }
            .focusable()
            .tvFocusBorder(shape)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = track.thumbnail,
            contentDescription = track.title,
            modifier = Modifier
                .size(
                    width = if (LocalUiFormFactor.current == UiFormFactor.Tv) 210.dp else 132.dp,
                    height = if (LocalUiFormFactor.current == UiFormFactor.Tv) 118.dp else 76.dp,
                )
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF292929)),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                track.title,
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.uploader,
                color = Color(0xFFBDBDBD),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.Filled.PlayArrow, contentDescription = "Play ${track.title}", tint = Color.White)
    }
}
