package com.streamcloud.app.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.ytmusic.HomeSection
import com.streamcloud.app.data.ytmusic.YtmPlaylist
import com.streamcloud.app.data.ytmusic.YtmSong
import com.streamcloud.app.data.ytmusic.YtPlayback
import com.streamcloud.app.ui.icons.AppIcons as AppIcons
import com.streamcloud.app.ui.viewmodel.MusicViewModel
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

@Composable
fun MusicHomeSectionScreen(
    sectionKey: String,
    onBack: () -> Unit,
    onOpenPlaylist: (id: String, title: String, thumbnail: String?) -> Unit,
) {
    val context = LocalContext.current
    val services = remember(context) { ServiceLocator.get(context) }
    val nuvioUserId by services.settings.nuvioUserId.collectAsState(initial = "")
    val activeProfileId by services.profiles.activeProfileId.collectAsState(
        initial = services.profiles.currentActiveId(),
    )
    val storageScopeKey = "$nuvioUserId:${activeProfileId ?: "default"}"
    val vm: MusicViewModel = viewModel(
        key = "music-$storageScopeKey",
        factory = MusicViewModel.factory(context),
    )
    val state by vm.state.collectAsState()
    val speedDial by services.settings.musicSpeedDial.collectAsState(initial = emptyList())
    val section = state.ytHome.sections.firstOrNull {
        it.title.equals(sectionKey, ignoreCase = true)
    }
    val scope = rememberCoroutineScope()
    val hasContent = when (sectionKey) {
        "speed-dial" -> buildMusicSpeedDial(speedDial, state.ytHome.sections).isNotEmpty()
        "trending_today" -> state.homeFeed.isNotEmpty()
        "more-from-youtube" -> state.homeFeed.size > 10
        else -> when (section) {
            is HomeSection.PlaylistRail -> section.items.isNotEmpty()
            is HomeSection.SongRail -> section.items.isNotEmpty()
            else -> false
        }
    }
    val title = when (sectionKey) {
        "speed-dial" -> "Speed dial"
        "trending_today" -> "Trending today"
        "more-from-youtube" -> "More from YouTube"
        else -> sectionKey
    }

    Column(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    AppIcons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                title,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        when {
            state.ytHomeLoading && !hasContent -> {
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                }
            }
            !hasContent -> {
                Text(
                    "No items are available in this section.",
                    modifier = Modifier.padding(24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                when {
                    sectionKey == "speed-dial" -> {
                        val entries = buildMusicSpeedDial(speedDial, state.ytHome.sections)
                        itemsIndexed(entries, key = { _, entry -> entry.key }) { _, entry ->
                            when (entry) {
                                is MusicSpeedDialEntry.Song -> HomeSongRow(
                                    song = entry.value,
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                YtPlayback.playPlaylist(context, listOf(entry.value), 0)
                                            }
                                        }
                                    },
                                )
                                is MusicSpeedDialEntry.Playlist -> HomePlaylistRow(
                                    playlist = entry.value,
                                    onOpenPlaylist = onOpenPlaylist,
                                    onPlay = { song ->
                                        scope.launch {
                                            runCatching { YtPlayback.playPlaylist(context, listOf(song), 0) }
                                        }
                                    },
                                )
                                MusicSpeedDialEntry.Shuffle -> Unit
                            }
                        }
                    }
                    sectionKey == "trending_today" || sectionKey == "more-from-youtube" -> {
                        val tracks = if (sectionKey == "trending_today") {
                            state.homeFeed.take(10)
                        } else {
                            state.homeFeed.drop(10)
                        }
                        itemsIndexed(tracks, key = { index, track -> "$index:${track.url}" }) { _, track ->
                            HomeYtTrackRow(track) {
                                scope.launch {
                                    runCatching {
                                        YtPlayback.playPlaylist(context, listOf(track.toYtmSong()), 0)
                                    }
                                }
                            }
                        }
                    }
                    section is HomeSection.SongRail -> {
                        itemsIndexed(section.items, key = { _, song -> song.videoId }) { index, song ->
                            HomeSongRow(song) {
                                scope.launch {
                                    runCatching {
                                        YtPlayback.playPlaylist(context, section.items, index)
                                    }
                                }
                            }
                        }
                    }
                    section is HomeSection.PlaylistRail -> {
                        itemsIndexed(section.items, key = { _, playlist -> playlist.id }) { _, playlist ->
                            HomePlaylistRow(
                                playlist = playlist,
                                onOpenPlaylist = onOpenPlaylist,
                                onPlay = { song ->
                                    scope.launch {
                                        runCatching { YtPlayback.playPlaylist(context, listOf(song), 0) }
                                    }
                                },
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
private fun HomeSongRow(song: YtmSong, onClick: () -> Unit) {
    HomeSectionRow(
        title = song.title,
        subtitle = song.artist,
        thumbnail = song.thumbnail ?: "https://i.ytimg.com/vi/${song.videoId}/hqdefault.jpg",
        onClick = onClick,
    )
}

@Composable
private fun HomeYtTrackRow(track: YtTrack, onClick: () -> Unit) {
    HomeSectionRow(
        title = track.title,
        subtitle = track.uploader,
        thumbnail = track.thumbnail,
        onClick = onClick,
    )
}

@Composable
private fun HomePlaylistRow(
    playlist: YtmPlaylist,
    onOpenPlaylist: (String, String, String?) -> Unit,
    onPlay: (YtmSong) -> Unit,
) {
    val song = playlist.toStandaloneSongOrNull()
    HomeSectionRow(
        title = playlist.title,
        subtitle = playlist.subtitle.orEmpty(),
        thumbnail = playlist.thumbnail,
        onClick = {
            if (song != null) onPlay(song)
            else onOpenPlaylist(playlist.id, playlist.title, playlist.thumbnail)
        },
    )
}

@Composable
private fun HomeSectionRow(
    title: String,
    subtitle: String,
    thumbnail: String?,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = thumbnail,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun YtmPlaylist.toStandaloneSongOrNull(): YtmSong? {
    if (!isVideo && !isTrack) return null
    return YtmSong(
        videoId = id,
        title = title,
        artist = subtitle.orEmpty(),
        album = null,
        thumbnail = thumbnail,
        durationSeconds = null,
        isVideo = isVideo,
    )
}

private fun YtTrack.toYtmSong(): YtmSong {
    val videoId = Uri.parse(url).getQueryParameter("v")
        ?: url.substringAfterLast('/').takeIf { it.length == 11 }
        ?: url
    return YtmSong(
        videoId = videoId,
        title = title,
        artist = uploader,
        album = null,
        thumbnail = thumbnail,
        durationSeconds = durationSec,
        isVideo = isVideo,
    )
}
