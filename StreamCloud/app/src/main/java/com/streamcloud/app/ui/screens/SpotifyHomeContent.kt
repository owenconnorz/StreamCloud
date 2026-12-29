package com.streamcloud.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import coil.compose.AsyncImage
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.spotify.SpotifyArtist
import com.streamcloud.app.data.spotify.SpotifyHomeFeed
import com.streamcloud.app.data.spotify.SpotifyHomeSection
import com.streamcloud.app.data.spotify.SpotifyPlaylistRepository
import com.streamcloud.app.data.spotify.SpotifyTrack
import com.streamcloud.app.data.spotify.SpotifyWebPlayerRepository
import com.streamcloud.app.data.ytmusic.YtMusicSearchRepository
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.data.ytmusic.YtPlayback
import com.streamcloud.app.data.ytmusic.YtmSong
import com.streamcloud.app.ui.components.MusicSectionArrowButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun YtTrack.asSpotifyHomeSong(spotifyTrackId: String) = YtmSong(
    videoId = url.substringAfter("v=").substringBefore("&")
        .ifBlank { url.substringAfterLast("/") },
    title = title,
    artist = uploader,
    album = null,
    thumbnail = thumbnail,
    durationSeconds = durationSec,
    isVideo = isVideo,
    spotifyTrackId = spotifyTrackId,
)

private enum class SpotifyHomeCategory(val label: String) {
    All("All"),
    Music("Music"),
    Podcasts("Podcasts"),
    Audiobooks("Audiobooks"),
}

private fun String.spotifyDisplayText(): String? =
    trim().takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }

private val SpotifyHomeCardSize = 184.dp

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun SpotifyHomeContent(
    spotifyCookie: String,
    onOpenCollection: (id: String, title: String) -> Unit,
    onSearchClick: () -> Unit,
    onSignInClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isMobile = LocalUiFormFactor.current == UiFormFactor.Mobile
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var feed by remember { mutableStateOf<SpotifyHomeFeed?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshGeneration by remember { mutableIntStateOf(0) }
    var playingTrackId by remember { mutableStateOf<String?>(null) }
    var selectedCategory by rememberSaveable { mutableStateOf(SpotifyHomeCategory.All) }
    var showHistory by remember { mutableStateOf(false) }
    var historyLoading by remember { mutableStateOf(false) }
    var historyError by remember { mutableStateOf<String?>(null) }
    var recentlyPlayed by remember { mutableStateOf<List<SpotifyTrack>>(emptyList()) }

    LaunchedEffect(spotifyCookie, refreshGeneration) {
        if (spotifyCookie.isBlank()) {
            feed = null
            error = "Sign in to Spotify to see your personalized Home."
            loading = false
            return@LaunchedEffect
        }

        loading = true
        error = null
        try {
            feed = withContext(Dispatchers.IO) {
                SpotifyWebPlayerRepository.getHomeFeed(
                    spotifyCookie,
                    forceRefresh = refreshGeneration > 0,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            feed = null
            error = failure.message ?: "Spotify Home could not be loaded."
        } finally {
            loading = false
        }
    }

    fun playTrack(track: SpotifyTrack) {
        if (playingTrackId != null) return
        scope.launch {
            playingTrackId = track.id
            try {
                val match = withContext(Dispatchers.IO) {
                    YtMusicSearchRepository.songs("${track.title} ${track.artists}").firstOrNull()
                }
                if (match == null) {
                    Toast.makeText(
                        context,
                        "\"${track.title}\" was not found on YouTube Music.",
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    YtPlayback.playSong(context, match.asSpotifyHomeSong(track.id))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(context, "Could not play this song.", Toast.LENGTH_SHORT).show()
            } finally {
                playingTrackId = null
            }
        }
    }

    fun openHistory() {
        showHistory = true
        if (spotifyCookie.isBlank()) {
            historyError = "Sign in to Spotify to see your listening history."
            return
        }
        if (historyLoading) return
        historyLoading = true
        historyError = null
        scope.launch {
            try {
                recentlyPlayed = withContext(Dispatchers.IO) {
                    SpotifyPlaylistRepository.getRecentlyPlayedTracks(spotifyCookie)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                historyError = failure.message ?: "Spotify listening history could not be loaded."
            } finally {
                historyLoading = false
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Spotify",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (spotifyCookie.isBlank()) {
                TextButton(onClick = onSignInClick) { Text("Sign in") }
            }
            if (!isMobile) IconButton(
                onClick = onSearchClick,
                modifier = Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            ) {
                Icon(
                    Icons.Default.Search,
                    contentDescription = "Search Spotify",
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
            }
            IconButton(
                onClick = ::openHistory,
                modifier = Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            ) {
                Icon(
                    Icons.Default.History,
                    contentDescription = "Recently played on Spotify",
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpotifyHomeCategory.entries.forEach { category ->
                val selected = selectedCategory == category
                FilterChip(
                    selected = selected,
                    onClick = { selectedCategory = category },
                    label = {
                        Text(
                            category.label,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }
        }

        if (selectedCategory == SpotifyHomeCategory.Podcasts ||
            selectedCategory == SpotifyHomeCategory.Audiobooks
        ) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    selectedCategory.label,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "This category isn’t available through the current Spotify integration.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (loading && feed == null) {
            Row(
                Modifier.fillMaxWidth().padding(28.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text("Loading your Spotify Home…", color = MaterialTheme.colorScheme.onBackground)
            }
        } else if (error != null && feed == null) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(error!!, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { refreshGeneration++ }) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Try again")
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 0.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                val home = feed
                if (home != null) {
                    itemsIndexed(
                        items = home.sections,
                        key = { index, section -> "${section.id}-$index" },
                    ) { _, section ->
                        SpotifyWebPlayerShelf(
                            section = section,
                            playingTrackId = playingTrackId,
                            onPlay = ::playTrack,
                            onOpenCollection = onOpenCollection,
                        )
                    }
                    if (home.sections.isEmpty()) {
                        item(key = "home-empty") {
                            Column(Modifier.fillMaxWidth().padding(vertical = 20.dp)) {
                                Text(
                                    "Spotify did not return any Home recommendations.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = { refreshGeneration++ }) { Text("Refresh") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHistory) {
        ModalBottomSheet(
            onDismissRequest = { showHistory = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Text(
                "Recently played",
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            when {
                historyLoading -> Box(
                    Modifier.fillMaxWidth().height(160.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
                historyError != null -> Column(
                    Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(historyError.orEmpty(), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = ::openHistory) { Text("Try again") }
                }
                recentlyPlayed.isEmpty() -> Box(
                    Modifier.fillMaxWidth().height(160.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "No recent Spotify listening history was found.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 560.dp),
                    contentPadding = PaddingValues(bottom = 28.dp),
                ) {
                    itemsIndexed(recentlyPlayed, key = { index, track -> "${track.id}-$index" }) { _, track ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    showHistory = false
                                    playTrack(track)
                                }
                                .padding(horizontal = 18.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AsyncImage(
                                model = track.imageUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(48.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            )
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(
                                    track.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    track.artists,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = "Play ${track.title}",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotifyWebPlayerShelf(
    section: SpotifyHomeSection,
    playingTrackId: String?,
    onPlay: (SpotifyTrack) -> Unit,
    onOpenCollection: (String, String) -> Unit,
) {
    val shelfState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Column {
        SpotifyShelfTitle(
            title = section.title,
            subtitle = section.subtitle,
            onViewAll = if (section.items.size > 1) {
                {
                    scope.launch {
                        shelfState.animateScrollToItem(section.items.lastIndex)
                    }
                }
            } else {
                null
            },
        )
        LazyRow(
            state = shelfState,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(section.items, key = { it.id }) { card ->
                val isTrack = card.track != null
                val canOpen = isTrack || card.collectionId != null
                Column(
                    Modifier.width(SpotifyHomeCardSize)
                        .clickable(enabled = canOpen) {
                            val track = card.track
                            if (track != null) onPlay(track)
                            else card.collectionId?.let { onOpenCollection(it, card.title) }
                        },
                ) {
                    Box(
                        Modifier.size(SpotifyHomeCardSize)
                            .clip(
                                if (card.collectionId?.startsWith("artist:") == true) {
                                    CircleShape
                                } else {
                                    RoundedCornerShape(12.dp)
                                },
                            )
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!card.imageUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = card.imageUrl,
                                contentDescription = card.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                Icons.Default.Person,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        card.track?.let { track ->
                            if (playingTrackId == track.id) {
                                CircularProgressIndicator(Modifier.size(30.dp))
                            } else {
                                Surface(
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    shape = CircleShape,
                                ) {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = "Play ${card.title}",
                                        modifier = Modifier.padding(8.dp).size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            card.title,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        card.track?.let { track ->
                            SpotifyDownloadedBadge(track.id, Modifier.padding(start = 5.dp))
                        }
                    }
                    Text(
                        card.subtitle.spotifyDisplayText() ?: "Spotify",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotifyArtistShelf(
    title: String,
    subtitle: String,
    artists: List<SpotifyArtist>,
    onOpenArtist: (String, String) -> Unit,
) {
    val shelfState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Column {
        SpotifyShelfTitle(
            title = title,
            subtitle = subtitle,
            onViewAll = if (artists.size > 1) {
                {
                    scope.launch {
                        shelfState.animateScrollToItem(artists.lastIndex)
                    }
                }
            } else {
                null
            },
        )
        LazyRow(
            state = shelfState,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(artists, key = { it.id }) { artist ->
                Column(
                    Modifier.width(SpotifyHomeCardSize).clickable { onOpenArtist(artist.id, artist.name) },
                ) {
                    Box(
                        Modifier.size(SpotifyHomeCardSize)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!artist.imageUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = artist.imageUrl,
                                contentDescription = artist.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                Icons.Default.Person,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Surface(
                            modifier = Modifier.align(Alignment.BottomStart),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(topEnd = 8.dp),
                        ) {
                            Text(
                                "MIX",
                                Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(
                        "${artist.name} Mix",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        "Spotify · personal mix",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotifyTrackShelf(
    title: String,
    subtitle: String,
    tracks: List<SpotifyTrack>,
    playingTrackId: String?,
    onPlay: (SpotifyTrack) -> Unit,
) {
    val shelfState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Column {
        SpotifyShelfTitle(
            title = title,
            subtitle = subtitle,
            onViewAll = if (tracks.size > 1) {
                {
                    scope.launch {
                        shelfState.animateScrollToItem(tracks.lastIndex)
                    }
                }
            } else {
                null
            },
        )
        LazyRow(
            state = shelfState,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(tracks, key = { "recommended-${it.id}" }) { track ->
                Column(
                    Modifier.width(SpotifyHomeCardSize)
                        .clickable(enabled = playingTrackId == null) { onPlay(track) },
                ) {
                    Box(
                        Modifier.size(SpotifyHomeCardSize)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(
                            model = track.imageUrl,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (playingTrackId == track.id) {
                            CircularProgressIndicator(Modifier.size(32.dp))
                        } else {
                            Surface(
                                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                                color = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                shape = CircleShape,
                            ) {
                                Icon(
                                    Icons.Default.PlayArrow,
                                    contentDescription = "Play ${track.title}",
                                    modifier = Modifier.padding(9.dp).size(22.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            track.title,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        SpotifyDownloadedBadge(track.id, Modifier.padding(start = 5.dp))
                    }
                    Text(
                        track.artists,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotifyRecentTrackRow(
    track: SpotifyTrack,
    loading: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = !loading, onClick = onClick)
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = track.imageUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    track.title,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                SpotifyDownloadedBadge(track.id, Modifier.padding(start = 5.dp))
            }
            Text(
                track.artists,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        else Icon(
            Icons.Default.PlayArrow,
            contentDescription = "Play ${track.title}",
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SpotifyShelfTitle(
    title: String,
    subtitle: String,
    onViewAll: (() -> Unit)? = null,
) {
    Column(Modifier.padding(bottom = 10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title.spotifyDisplayText().orEmpty(),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            if (onViewAll != null) {
                MusicSectionArrowButton(
                    contentDescription = "Show more ${title.spotifyDisplayText().orEmpty()}",
                    onClick = onViewAll,
                )
            }
        }
        subtitle.spotifyDisplayText()?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
