package com.streamcloud.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.ytmusic.YouTubeFeedBlock
import com.streamcloud.app.data.ytmusic.YouTubeVideoPlaylist
import com.streamcloud.app.data.youtube.YouTubeVideoApi
import com.streamcloud.app.ui.theme.tvFocusBorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun YouTubeChannelScreen(
    channelId: String,
    channelTitle: String,
    avatarUrl: String?,
    onBack: () -> Unit,
    onPlayVideo: (YtTrack) -> Unit,
    onOpenPlaylist: (String, String, String?) -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val services = remember(context) { ServiceLocator.get(context) }
    val cookie by services.settings.ytMusicCookie.collectAsState(initial = "")
    val scope = rememberCoroutineScope()
    var page by remember(channelId) { mutableStateOf<com.streamcloud.app.data.ytmusic.YouTubeFeedPage?>(null) }
    var selectedTab by remember(channelId) { mutableStateOf("Videos") }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(channelId, cookie) {
        loading = true
        error = null
        try {
            page = YouTubeVideoApi.channel(cookie, channelId)
            error = page?.failureReason
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            page = null
            error = failure.message ?: "This YouTube channel could not be loaded."
        } finally {
            loading = false
        }
    }

    val videos = remember(page) {
        page?.blocks.orEmpty().flatMap { block ->
            when (block) {
                is YouTubeFeedBlock.Video -> listOf(block.item.track)
                is YouTubeFeedBlock.Shelf -> block.items.map { it.track }
                else -> emptyList()
            }
        }.distinctBy(YtTrack::url)
    }
    val playlists = remember(page) {
        page?.blocks.orEmpty()
            .filterIsInstance<YouTubeFeedBlock.Playlist>()
            .map(YouTubeFeedBlock.Playlist::playlist)
            .distinctBy(YouTubeVideoPlaylist::playlistId)
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        TextButton(
            onClick = onBack,
            modifier = Modifier.padding(start = 8.dp, top = 6.dp),
        ) {
            Text("← Back")
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (avatarUrl.isNullOrBlank()) {
                Box(
                    Modifier.size(72.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        channelTitle.firstOrNull()?.uppercase() ?: "Y",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = channelTitle,
                    modifier = Modifier.size(72.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
            }
            Column(Modifier.padding(start = 14.dp)) {
                Text(
                    channelTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    channelId,
                    modifier = Modifier.padding(top = 3.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Videos", "Playlists").forEach { tab ->
                val selected = selectedTab == tab
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { selectedTab = tab }
                        .focusable()
                        .tvFocusBorder(RoundedCornerShape(22.dp)),
                    shape = RoundedCornerShape(22.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        tab,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        color = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        when {
            loading && page == null -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            page == null -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(error ?: "This channel could not be loaded.")
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    scope.launch {
                        loading = true
                        error = null
                        try {
                            page = YouTubeVideoApi.channel(cookie, channelId)
                            error = page?.failureReason
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message ?: "This channel could not be loaded."
                        } finally {
                            loading = false
                        }
                    }
                }) {
                    Text("Retry")
                }
            }
            selectedTab == "Playlists" && playlists.isEmpty() -> Box(
                Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    error ?: "This channel has no public playlists.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            selectedTab == "Playlists" -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(playlists, key = YouTubeVideoPlaylist::playlistId) { playlist ->
                    YouTubeChannelPlaylistRow(playlist) {
                        onOpenPlaylist(playlist.playlistId, playlist.title, playlist.thumbnail)
                    }
                }
            }
            videos.isEmpty() -> Box(
                Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    error ?: "No public videos were found for this channel.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(videos, key = YtTrack::url) { track ->
                    YouTubeChannelVideoRow(track) { onPlayVideo(track) }
                }
                if (page?.continuation != null) {
                    item {
                        Button(
                            onClick = {
                                val token = page?.continuation ?: return@Button
                                scope.launch {
                                    loadingMore = true
                                    try {
                                        val next = YouTubeVideoApi.continueFeed(
                                            cookie,
                                            token,
                                            page?.continuationEndpoint ?: "browse",
                                        )
                                        page = page?.copy(
                                            blocks = (page?.blocks.orEmpty() + next.blocks)
                                                .distinctBy(YouTubeFeedBlock::key),
                                            continuation = next.continuation,
                                            continuationEndpoint = next.continuationEndpoint,
                                        )
                                        error = next.failureReason
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "More videos could not be loaded."
                                    } finally {
                                        loadingMore = false
                                    }
                                }
                            },
                            enabled = !loadingMore,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        ) {
                            if (loadingMore) CircularProgressIndicator(Modifier.size(18.dp))
                            else Text("Load more videos")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeChannelVideoRow(track: YtTrack, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).clickable(onClick = onClick).focusable().tvFocusBorder(shape).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = track.thumbnail,
            contentDescription = track.title,
            modifier = Modifier.width(148.dp).height(84.dp).clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.uploader,
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun YouTubeChannelPlaylistRow(
    playlist: YouTubeVideoPlaylist,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).clickable(onClick = onClick).focusable().tvFocusBorder(shape).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = playlist.thumbnail,
            contentDescription = playlist.title,
            modifier = Modifier.width(148.dp).height(84.dp).clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                playlist.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (playlist.videoCountLabel.isNotBlank()) {
                Text(
                    playlist.videoCountLabel,
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
