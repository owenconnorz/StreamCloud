package com.streamcloud.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.material.icons.Icons as MaterialIcons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.spotify.SpotifyPlaylist
import com.streamcloud.app.data.spotify.SpotifyPlaylistRepository
import com.streamcloud.app.data.spotify.SpotifyTrack
import com.streamcloud.app.data.spotify.SpotifyTrackDownloadMatches
import com.streamcloud.app.data.spotify.SpotifyWebPlayerRepository
import com.streamcloud.app.data.ytmusic.YtMusicSearchRepository
import com.streamcloud.app.data.ytmusic.YtPlayback
import com.streamcloud.app.data.ytmusic.YtmSong
import com.streamcloud.app.ui.theme.rememberBannerPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import com.streamcloud.app.ui.util.verticalScrollbar

// ── Helpers ───────────────────────────────────────────────────────────────────

private fun YtTrack.asYtmSong(spotifyTrackId: String? = null) = YtmSong(
    videoId        = url.substringAfter("v=").substringBefore("&").ifBlank { url.substringAfterLast("/") },
    title          = title,
    artist         = uploader,
    album          = null,
    thumbnail      = thumbnail,
    durationSeconds = durationSec,
    isVideo        = isVideo,
    spotifyTrackId = spotifyTrackId,
)

private fun Long.toMinSec(): String {
    val s = this / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

// ── Screen ────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SpotifyPlaylistScreen(
    playlistId: String,
    playlistTitle: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val sl = remember { ServiceLocator.get(context) }
    val spotifyCookieFlow = remember(sl) {
        sl.settings.spotifyCookie.map { cookie -> cookie as String? }
    }
    val spotifyCookieState by spotifyCookieFlow.collectAsState(initial = null)
    val spDc = spotifyCookieState.orEmpty()
    val albumId = remember(playlistId) {
        playlistId.takeIf { it.startsWith("album:") }?.removePrefix("album:")
    }
    val artistId = remember(playlistId) {
        playlistId.takeIf { it.startsWith("artist:") }?.removePrefix("artist:")
    }
    val collectionId = albumId ?: artistId ?: playlistId
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var tracks by remember { mutableStateOf<List<SpotifyTrack>>(emptyList()) }
    var playlistDetails by remember(playlistId) { mutableStateOf<SpotifyPlaylist?>(null) }
    var loading by remember { mutableStateOf(true) }
    var syncing by remember { mutableStateOf(false) }
    var loadingMore by remember(playlistId) { mutableStateOf(false) }
    var nextTrackOffset by remember(playlistId) { mutableStateOf<Int?>(null) }
    var totalTrackCount by remember(playlistId) { mutableStateOf(0) }
    var loadMoreError by remember(playlistId) { mutableStateOf<String?>(null) }
    var autoLoadAttemptedOffset by remember(playlistId) { mutableStateOf<Int?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var playingIndex by remember { mutableStateOf<Int?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<SpotifyTrack>>(emptyList()) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var removeTarget by remember { mutableStateOf<Pair<Int, SpotifyTrack>?>(null) }
    var menuTrack by remember { mutableStateOf<SpotifyTrack?>(null) }
    var menuTrackLiked by remember { mutableStateOf<Boolean?>(null) }
    var menuTrackLikeLoading by remember { mutableStateOf(false) }
    var addToPlaylistTrack by remember { mutableStateOf<SpotifyTrack?>(null) }
    var playlistChoices by remember { mutableStateOf<List<SpotifyPlaylist>>(emptyList()) }
    var playlistChoicesLoading by remember { mutableStateOf(false) }
    var loadingMorePlaylistChoices by remember { mutableStateOf(false) }
    var nextPlaylistChoiceOffset by remember { mutableStateOf<Int?>(null) }
    var playlistChoicesError by remember { mutableStateOf<String?>(null) }
    var recommendedTracks by remember(playlistId) { mutableStateOf<List<SpotifyTrack>>(emptyList()) }
    var recommendationsLoading by remember(playlistId) { mutableStateOf(false) }
    var recommendationsError by remember(playlistId) { mutableStateOf<String?>(null) }
    var recommendationRetryGeneration by remember(playlistId) { mutableIntStateOf(0) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var sortOrder by rememberSaveable(playlistId) { mutableStateOf("playlist") }
    var editingTracks by rememberSaveable(playlistId) { mutableStateOf(false) }
    var selectedTrackKeys by remember(playlistId) { mutableStateOf<Set<String>>(emptySet()) }
    var showRemoveSelectedDialog by remember { mutableStateOf(false) }
    var showDetailsDialog by remember { mutableStateOf(false) }
    var showDownloadConfirmation by remember { mutableStateOf(false) }
    var playlistNameInput by rememberSaveable(playlistId) { mutableStateOf("") }
    var playlistDescriptionInput by rememberSaveable(playlistId) { mutableStateOf("") }
    var savingPlaylistDetails by remember { mutableStateOf(false) }
    var downloadingPlaylist by remember { mutableStateOf(false) }
    var playlistDownloadProgress by remember { mutableIntStateOf(0) }
    var playlistDownloadTotal by remember { mutableIntStateOf(0) }

    val isPlaylist = albumId == null && artistId == null
    val listState = rememberLazyListState()
    val playlistCollapsed = isPlaylist && listState.firstVisibleItemIndex > 0
    val playlistImageUrl = playlistDetails?.imageUrl
        ?.takeIf(String::isNotBlank)
        ?: tracks.firstOrNull()?.imageUrl
    val playlistPalette = rememberBannerPalette(
        imageUrl = playlistImageUrl.takeIf { isPlaylist },
        fallbackAccent = MaterialTheme.colorScheme.primary,
        fallbackOnAccent = MaterialTheme.colorScheme.onPrimary,
        fallbackBackground = MaterialTheme.colorScheme.background,
        fallbackSurface = MaterialTheme.colorScheme.surfaceContainer,
    )
    val visibleTracks = remember(tracks, sortOrder) {
        when (sortOrder) {
            "title" -> tracks.sortedBy { it.title.lowercase() }
            "artist" -> tracks.sortedBy { it.artists.lowercase() }
            "album" -> tracks.sortedWith(
                compareBy<SpotifyTrack> { it.album.lowercase() }
                    .thenBy { it.title.lowercase() },
            )
            "recent" -> tracks.asReversed()
            else -> tracks
        }
    }
    val playlistTrackUris = remember(tracks) { tracks.mapTo(mutableSetOf()) { it.uri } }
    val availableRecommendedTracks = remember(recommendedTracks, playlistTrackUris) {
        recommendedTracks.filterNot { it.uri in playlistTrackUris }
    }

    suspend fun syncTracks(forceRefresh: Boolean = false) {
        // DataStore starts with no value until it emits. Do not mistake that initial
        // loading window for a signed-out account; the saved cookie arrives shortly after.
        if (spotifyCookieState == null) return
        if (spDc.isBlank()) {
            loading = false
            loadError = "Sign in to Spotify in Settings to view this collection."
            return
        }
        if (tracks.isEmpty()) loading = true
        loadError = null
        try {
            val page = withContext(Dispatchers.IO) {
                when {
                    albumId != null -> SpotifyWebPlayerRepository.getAlbumTracksPage(
                        spDc,
                        collectionId,
                        forceRefresh = forceRefresh,
                    )
                    artistId != null -> SpotifyWebPlayerRepository.getArtistTopTracks(
                        spDc,
                        collectionId,
                        forceRefresh = forceRefresh,
                    )
                    else -> SpotifyWebPlayerRepository.getPlaylistTracksPage(
                        spDc,
                        collectionId,
                        forceRefresh = forceRefresh,
                    )
                }
            }
            if (isPlaylist) playlistDetails = page.collection
            tracks = page.items
            nextTrackOffset = page.nextOffset
            totalTrackCount = page.totalCount.coerceAtLeast(page.items.size)
            loadMoreError = null
            loadError = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            loadError = failure.message ?: "Spotify collection could not be loaded."
        } finally {
            loading = false
            syncing = false
        }
    }

    fun loadMoreTracks() {
        val offset = nextTrackOffset ?: return
        if (loadingMore) return
        loadingMore = true
        loadMoreError = null
        scope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    when {
                        albumId != null -> SpotifyWebPlayerRepository.getAlbumTracksPage(
                            spDc,
                            collectionId,
                            offset = offset,
                        )
                        artistId != null -> SpotifyWebPlayerRepository.getArtistTopTracks(spDc, collectionId)
                        else -> SpotifyWebPlayerRepository.getPlaylistTracksPage(
                            spDc,
                            collectionId,
                            offset = offset,
                        )
                    }
                }
                tracks = (tracks + page.items).distinctBy { it.uri }
                nextTrackOffset = page.nextOffset
                totalTrackCount = maxOf(totalTrackCount, page.totalCount, tracks.size)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                loadMoreError = failure.message ?: "More Spotify tracks could not be loaded."
            } finally {
                loadingMore = false
            }
        }
    }

    LaunchedEffect(listState, visibleTracks.size, nextTrackOffset, loading, loadMoreError, isPlaylist) {
        if (loading || nextTrackOffset == null || loadMoreError != null) return@LaunchedEffect
        val firstTrackItemIndex = if (isPlaylist) 2 else 1
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .distinctUntilChanged()
            .collectLatest { lastVisibleIndex ->
                val offset = nextTrackOffset ?: return@collectLatest
                val lastTrackItemIndex = firstTrackItemIndex + visibleTracks.lastIndex
                val prefetchFromIndex = (lastTrackItemIndex - 4).coerceAtLeast(firstTrackItemIndex)
                if (
                    lastVisibleIndex != null &&
                    lastVisibleIndex >= prefetchFromIndex &&
                    !loadingMore &&
                    autoLoadAttemptedOffset != offset
                ) {
                    autoLoadAttemptedOffset = offset
                    loadMoreTracks()
                }
            }
    }

    fun queueTrack(track: SpotifyTrack, playNext: Boolean = false, startRadio: Boolean = false) {
        menuTrack = null
        scope.launch {
            try {
                val match = withContext(Dispatchers.IO) {
                    YtMusicSearchRepository.songs("${track.title} ${track.artists}").firstOrNull()
                }
                if (match == null) {
                    snackbarHostState.showSnackbar("\"${track.title}\" was not found on YouTube Music.")
                    return@launch
                }
                val song = match.asYtmSong(track.id)
                when {
                    startRadio -> {
                        YtPlayback.startRadioFromCurrent(
                            context,
                            "https://music.youtube.com/watch?v=${song.videoId}",
                        )
                        YtPlayback.playSong(context, song)
                        snackbarHostState.showSnackbar("Started radio from ${track.title}")
                    }
                    playNext -> {
                        YtPlayback.playNext(context, song)
                        snackbarHostState.showSnackbar("Playing next: ${track.title}")
                    }
                    else -> {
                        YtPlayback.addToQueue(context, song)
                        snackbarHostState.showSnackbar("Added to queue: ${track.title}")
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbarHostState.showSnackbar("Could not add this track to playback.")
            }
        }
    }

    fun playPlaylistTrack(track: SpotifyTrack, index: Int) {
        if (playingIndex != null) return
        scope.launch {
            playingIndex = index
            try {
                val match = withContext(Dispatchers.IO) {
                    YtMusicSearchRepository.songs("${track.title} ${track.artists}").firstOrNull()
                }
                if (match == null) {
                    snackbarHostState.showSnackbar("\"${track.title}\" was not found on YouTube Music.")
                } else {
                    YtPlayback.playSong(context, match.asYtmSong(track.id))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbarHostState.showSnackbar("Could not play this track.")
            } finally {
                playingIndex = null
            }
        }
    }

    fun playPlaylist(shuffle: Boolean = false) {
        val selected = if (shuffle) {
            visibleTracks.indices.randomOrNull()
        } else {
            visibleTracks.indices.firstOrNull()
        } ?: return
        playPlaylistTrack(visibleTracks[selected], selected)
    }

    fun sharePlaylist(inviteCollaborators: Boolean = false) {
        val name = playlistDetails?.name?.takeIf(String::isNotBlank) ?: playlistTitle
        val url = "https://open.spotify.com/playlist/$collectionId"
        val text = if (inviteCollaborators) {
            "Open \"$name\" in Spotify and choose Invite collaborators:\n$url"
        } else {
            "$name\n$url"
        }
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, name)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(Intent.createChooser(share, if (inviteCollaborators) "Invite collaborators" else "Share playlist"))
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("Could not open the share menu.") }
        }
    }

    fun savePlaylistDetails() {
        val name = playlistNameInput.trim()
        val description = playlistDescriptionInput.trim()
        if (name.isBlank()) {
            scope.launch { snackbarHostState.showSnackbar("Enter a playlist name.") }
            return
        }
        if (name.length > 100 || description.length > 300) {
            scope.launch {
                snackbarHostState.showSnackbar("Name limit is 100 characters; description limit is 300.")
            }
            return
        }
        if (savingPlaylistDetails) return
        savingPlaylistDetails = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    SpotifyPlaylistRepository.updatePlaylistDetails(
                        spDc,
                        collectionId,
                        name,
                        description,
                    )
                }
                val current = playlistDetails
                playlistDetails = (current ?: SpotifyPlaylist(collectionId, name)).copy(
                    name = name,
                    description = description,
                )
                showDetailsDialog = false
                snackbarHostState.showSnackbar("Playlist details updated.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                snackbarHostState.showSnackbar(
                    failure.message ?: "Spotify couldn't update this playlist.",
                )
            } finally {
                savingPlaylistDetails = false
            }
        }
    }

    fun removeSelectedTracks() {
        val positions = tracks.mapIndexedNotNull { index, track ->
            if ("${track.uri}-$index" in selectedTrackKeys) track.uri to index else null
        }.sortedByDescending { it.second }
        if (positions.isEmpty()) {
            editingTracks = false
            selectedTrackKeys = emptySet()
            return
        }
        showRemoveSelectedDialog = false
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    SpotifyPlaylistRepository.removeTracks(spDc, collectionId, positions)
                }
                val removedCount = positions.size
                selectedTrackKeys = emptySet()
                editingTracks = false
                totalTrackCount = (totalTrackCount - removedCount).coerceAtLeast(0)
                syncTracks(forceRefresh = true)
                snackbarHostState.showSnackbar(
                    if (removedCount == 1) "Removed 1 song." else "Removed $removedCount songs.",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                snackbarHostState.showSnackbar(
                    failure.message ?: "Spotify couldn't remove the selected songs.",
                )
            }
        }
    }

    fun downloadPlaylistMatches() {
        if (downloadingPlaylist) return
        downloadingPlaylist = true
        playlistDownloadProgress = 0
        playlistDownloadTotal = tracks.size
        scope.launch {
            try {
                val allTracks = tracks.toMutableList()
                var offset = nextTrackOffset
                while (offset != null) {
                    val page = withContext(Dispatchers.IO) {
                        SpotifyWebPlayerRepository.getPlaylistTracksPage(
                            spDc,
                            collectionId,
                            offset = offset,
                        )
                    }
                    allTracks += page.items
                    offset = page.nextOffset
                    totalTrackCount = maxOf(totalTrackCount, page.totalCount, allTracks.size)
                }
                tracks = allTracks
                nextTrackOffset = null
                val candidates = allTracks.distinctBy { it.uri }
                playlistDownloadTotal = candidates.size
                if (candidates.isEmpty()) {
                    snackbarHostState.showSnackbar("This playlist has no songs to download.")
                    return@launch
                }

                var queued = 0
                var alreadyDownloaded = 0
                var unavailable = 0
                val downloadSlots = Semaphore(3)
                coroutineScope {
                    candidates.map { spotifyTrack ->
                        async {
                            downloadSlots.withPermit {
                                try {
                                    val match = withContext(Dispatchers.IO) {
                                        YtMusicSearchRepository.songs(
                                            "${spotifyTrack.title} ${spotifyTrack.artists}",
                                        ).firstOrNull()
                                    }
                                    if (match == null) {
                                        unavailable++
                                    } else {
                                        val song = match.asYtmSong(spotifyTrack.id)
                                        SpotifyTrackDownloadMatches.remember(
                                            context,
                                            spotifyTrack.id,
                                            song.videoId,
                                        )
                                        if (YtPlayback.isDownloaded(context, song)) {
                                            alreadyDownloaded++
                                        } else {
                                            YtPlayback.enqueuePlaylistDownload(context, song)
                                            queued++
                                        }
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    unavailable++
                                } finally {
                                    playlistDownloadProgress++
                                }
                            }
                        }
                    }.awaitAll()
                }
                snackbarHostState.showSnackbar(
                    "Queued $queued YouTube Music matches; $alreadyDownloaded already downloaded; " +
                        "$unavailable could not be matched.",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                snackbarHostState.showSnackbar(
                    failure.message ?: "The playlist could not be prepared for download.",
                )
            } finally {
                downloadingPlaylist = false
            }
        }
    }

    fun loadMorePlaylistChoices() {
        val offset = nextPlaylistChoiceOffset ?: return
        if (loadingMorePlaylistChoices) return
        loadingMorePlaylistChoices = true
        scope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    SpotifyWebPlayerRepository.getPlaylistsPage(spDc, offset)
                }
                playlistChoices = (playlistChoices + page.items)
                    .filter { it.id != collectionId }
                    .distinctBy { it.id }
                nextPlaylistChoiceOffset = page.nextOffset
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                snackbarHostState.showSnackbar(
                    failure.message ?: "More Spotify playlists could not be loaded.",
                )
            } finally {
                loadingMorePlaylistChoices = false
            }
        }
    }

    LaunchedEffect(spotifyCookieState, playlistId) { syncTracks() }

    LaunchedEffect(spDc, playlistId, tracks.isNotEmpty(), recommendationRetryGeneration) {
        if (!isPlaylist || spDc.isBlank() || tracks.isEmpty()) {
            recommendedTracks = emptyList()
            recommendationsError = null
            recommendationsLoading = false
            return@LaunchedEffect
        }

        val seedArtistIds = tracks.asSequence()
            .flatMap { it.artistIds.asSequence() }
            .filter(String::isNotBlank)
            .distinct()
            .take(2)
            .toList()
        if (seedArtistIds.isEmpty()) {
            recommendationsLoading = false
            recommendedTracks = emptyList()
            return@LaunchedEffect
        }

        recommendationsLoading = true
        recommendationsError = null
        try {
            val existingUris = tracks.mapTo(mutableSetOf()) { it.uri }
            val candidates = buildList {
                seedArtistIds.forEach { artistId ->
                    val page = withContext(Dispatchers.IO) {
                        SpotifyWebPlayerRepository.getArtistTopTracks(spDc, artistId)
                    }
                    addAll(page.items)
                }
            }
            recommendedTracks = candidates
                .filterNot { it.uri in existingUris }
                .distinctBy { it.uri }
                .take(6)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            recommendationsError = failure.message ?: "Spotify recommendations could not be loaded."
        } finally {
            recommendationsLoading = false
        }
    }

    // Debounced, account-authenticated Spotify catalogue search for the "Add songs" sheet.
    LaunchedEffect(searchQuery, spDc) {
        val cleanQuery = searchQuery.trim()
        if (cleanQuery.length < 2) {
            searchResults = emptyList()
            searchError = null
            searchLoading = false
            return@LaunchedEffect
        }
        delay(400L)
        searchLoading = true
        searchError = null
        try {
            val found = withContext(Dispatchers.IO) {
                SpotifyPlaylistRepository.searchTracks(spDc, cleanQuery)
            }
            if (searchQuery.trim() == cleanQuery) searchResults = found
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (searchQuery.trim() == cleanQuery) {
                searchResults = emptyList()
                searchError = failure.message ?: "Spotify search could not be loaded."
            }
        } finally {
            if (searchQuery.trim() == cleanQuery) searchLoading = false
        }
    }

    LaunchedEffect(menuTrack?.id, spDc) {
        val track = menuTrack ?: return@LaunchedEffect
        menuTrackLiked = null
        menuTrackLikeLoading = true
        try {
            menuTrackLiked = withContext(Dispatchers.IO) {
                SpotifyPlaylistRepository.isTrackSaved(spDc, track.id)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            menuTrackLiked = null
        } finally {
            if (menuTrack?.id == track.id) menuTrackLikeLoading = false
        }
    }

    LaunchedEffect(addToPlaylistTrack?.id, spDc) {
        if (addToPlaylistTrack == null) return@LaunchedEffect
        playlistChoicesLoading = true
        playlistChoicesError = null
        try {
            val page = withContext(Dispatchers.IO) {
                SpotifyWebPlayerRepository.getPlaylistsPage(spDc)
            }
            playlistChoices = page.items.filter { it.id != collectionId }
            nextPlaylistChoiceOffset = page.nextOffset
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            playlistChoicesError = failure.message ?: "Your Spotify playlists could not be loaded."
        } finally {
            playlistChoicesLoading = false
        }
    }

    // ── Remove dialog ─────────────────────────────────────────────────────────
    removeTarget?.let { (idx, track) ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("Remove from playlist?") },
            text  = { Text("\"${track.title}\" by ${track.artists} will be removed from this Spotify playlist.") },
            confirmButton = {
                TextButton(onClick = {
                    val target = removeTarget
                    removeTarget = null
                    if (target != null) scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                SpotifyPlaylistRepository.removeTrack(
                                    spDc,
                                    collectionId,
                                    target.second.uri,
                                    position = target.first,
                                )
                            }
                            tracks = tracks.toMutableList().also { it.removeAt(target.first) }
                            totalTrackCount = (totalTrackCount - 1).coerceAtLeast(0)
                            syncTracks(forceRefresh = true)
                            snackbarHostState.showSnackbar("Removed from playlist")
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            snackbarHostState.showSnackbar(
                                failure.message ?: "Spotify couldn't remove this track.",
                            )
                        }
                    }
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { removeTarget = null }) { Text("Cancel") } },
        )
    }

    if (showRemoveSelectedDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveSelectedDialog = false },
            title = { Text("Remove selected songs?") },
            text = {
                Text(
                    "${selectedTrackKeys.size} selected song(s) will be removed from this Spotify playlist.",
                )
            },
            confirmButton = {
                TextButton(onClick = ::removeSelectedTracks) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveSelectedDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showDetailsDialog) {
        AlertDialog(
            onDismissRequest = { if (!savingPlaylistDetails) showDetailsDialog = false },
            title = { Text("Name and details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = playlistNameInput,
                        onValueChange = { playlistNameInput = it.take(100) },
                        label = { Text("Playlist name") },
                        singleLine = true,
                        enabled = !savingPlaylistDetails,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = playlistDescriptionInput,
                        onValueChange = { playlistDescriptionInput = it.take(300) },
                        label = { Text("Description") },
                        minLines = 3,
                        maxLines = 4,
                        enabled = !savingPlaylistDetails,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = ::savePlaylistDetails,
                    enabled = !savingPlaylistDetails,
                ) {
                    if (savingPlaylistDetails) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDetailsDialog = false },
                    enabled = !savingPlaylistDetails,
                ) { Text("Cancel") }
            },
        )
    }

    if (showDownloadConfirmation) {
        AlertDialog(
            onDismissRequest = { showDownloadConfirmation = false },
            title = { Text("Download playlist?") },
            text = {
                Text(
                    "Spotify doesn’t provide downloadable audio to StreamCloud. " +
                        "StreamCloud will match these songs to YouTube Music and queue those versions for offline playback.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDownloadConfirmation = false
                    downloadPlaylistMatches()
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { showDownloadConfirmation = false }) { Text("Cancel") }
            },
        )
    }

    if (sortMenuExpanded) {
        ModalBottomSheet(
            onDismissRequest = { sortMenuExpanded = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            scrimColor = Color.Black.copy(alpha = 0.62f),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(bottom = 24.dp),
            ) {
                Text(
                    "Sort by",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
                listOf(
                    "playlist" to "Custom order",
                    "title" to "Title",
                    "artist" to "Artist",
                    "album" to "Album",
                    "recent" to "Recently added",
                ).forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                sortOrder = value
                                playingIndex = null
                                editingTracks = false
                                selectedTrackKeys = emptySet()
                                sortMenuExpanded = false
                            }
                            .padding(horizontal = 16.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label,
                            modifier = Modifier.weight(1f),
                            color = if (sortOrder == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (sortOrder == value) {
                            Icon(
                                MaterialIcons.Filled.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }

    menuTrack?.let { track ->
        ModalBottomSheet(
            onDismissRequest = { menuTrack = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            scrimColor = Color.Black.copy(alpha = 0.62f),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = track.imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(54.dp).clip(RoundedCornerShape(7.dp)),
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(
                            track.title,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            buildString {
                                append(track.artists)
                                if (track.album.isNotBlank()) append(" · ${track.album}")
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SpotifyTrackMenuAction(MaterialIcons.Filled.Share, "Share") {
                    menuTrack = null
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, track.title)
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "${track.title} — ${track.artists}\nhttps://open.spotify.com/track/${track.id}",
                        )
                    }
                    context.startActivity(Intent.createChooser(share, "Share track"))
                }
                SpotifyTrackMenuAction(
                    MaterialIcons.Filled.FavoriteBorder,
                    when {
                        menuTrackLikeLoading -> "Checking Liked Songs…"
                        menuTrackLiked == true -> "Remove from Liked Songs"
                        else -> "Add to Liked Songs"
                    },
                ) {
                    if (menuTrackLikeLoading || menuTrackLiked == null) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                "Couldn't check Spotify Liked Songs. Close the menu and try again.",
                            )
                        }
                    } else {
                        val shouldSave = menuTrackLiked != true
                        menuTrack = null
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    SpotifyPlaylistRepository.saveTrack(spDc, track.id, saved = shouldSave)
                                }
                                menuTrackLiked = shouldSave
                                snackbarHostState.showSnackbar(
                                    if (shouldSave) "Added to Spotify Liked Songs"
                                    else "Removed from Spotify Liked Songs",
                                )
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                snackbarHostState.showSnackbar(
                                    failure.message ?: "Spotify couldn't update Liked Songs.",
                                )
                            }
                        }
                    }
                }
                SpotifyTrackMenuAction(
                    MaterialIcons.Filled.PlaylistAdd,
                    "Add to playlist",
                ) {
                    menuTrack = null
                    playlistChoices = emptyList()
                    addToPlaylistTrack = track
                }
                SpotifyTrackMenuAction(MaterialIcons.Filled.QueueMusic, "Play next") {
                    queueTrack(track, playNext = true)
                }
                SpotifyTrackMenuAction(
                    MaterialIcons.Filled.PlaylistAdd,
                    "Add to queue",
                ) {
                    queueTrack(track)
                }
                if (track.album.isNotBlank()) {
                    SpotifyTrackMenuAction(MaterialIcons.Filled.Album, "Go to album") {
                        menuTrack = null
                        val url = "https://open.spotify.com/search/${Uri.encode(track.album)}"
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.onFailure {
                            scope.launch { snackbarHostState.showSnackbar("Could not open Spotify.") }
                        }
                    }
                }
                if (track.artists.isNotBlank()) {
                    SpotifyTrackMenuAction(MaterialIcons.Filled.Person, "Go to artists") {
                        menuTrack = null
                        val artistId = track.artistIds.firstOrNull()
                        val url = artistId?.let { "https://open.spotify.com/artist/$it" }
                            ?: "https://open.spotify.com/search/${Uri.encode(track.artists)}"
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.onFailure {
                            scope.launch { snackbarHostState.showSnackbar("Could not open Spotify.") }
                        }
                    }
                }
                SpotifyTrackMenuAction(MaterialIcons.Filled.Podcasts, "Go to song radio") {
                    queueTrack(track, startRadio = true)
                }
                if (albumId == null && artistId == null) {
                    SpotifyTrackMenuAction(MaterialIcons.Filled.Delete, "Remove from this playlist") {
                        menuTrack = null
                        val index = tracks.indexOfFirst { it.uri == track.uri }
                        if (index >= 0) removeTarget = index to track
                    }
                }
            }
        }
    }

    addToPlaylistTrack?.let { track ->
        ModalBottomSheet(
            onDismissRequest = {
                addToPlaylistTrack = null
                playlistChoicesError = null
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            scrimColor = Color.Black.copy(alpha = 0.62f),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
            ) {
                Text(
                    "Add to playlist",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Text(
                    track.title,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(12.dp))
                when {
                    playlistChoicesLoading -> Box(
                        Modifier.fillMaxWidth().height(112.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
                    playlistChoicesError != null -> Column(
                        Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(playlistChoicesError!!, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = {
                            playlistChoicesError = null
                            playlistChoicesLoading = true
                            scope.launch {
                                try {
                                            val page = withContext(Dispatchers.IO) {
                                                SpotifyWebPlayerRepository.getPlaylistsPage(spDc)
                                            }
                                            playlistChoices = page.items.filter { it.id != collectionId }
                                            nextPlaylistChoiceOffset = page.nextOffset
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    playlistChoicesError =
                                        failure.message ?: "Your Spotify playlists could not be loaded."
                                } finally {
                                    playlistChoicesLoading = false
                                }
                            }
                        }) { Text("Try again", color = MaterialTheme.colorScheme.primary) }
                    }
                    playlistChoices.isEmpty() -> Box(
                        Modifier.fillMaxWidth().height(112.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "No other Spotify playlists were found.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 460.dp),
                    ) {
                        items(playlistChoices, key = { it.id }) { playlist ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        scope.launch {
                                            try {
                                                withContext(Dispatchers.IO) {
                                                    SpotifyPlaylistRepository.addTrack(
                                                        spDc,
                                                        playlist.id,
                                                        track.uri,
                                                    )
                                                }
                                                addToPlaylistTrack = null
                                                snackbarHostState.showSnackbar(
                                                    "Added to ${playlist.name}",
                                                )
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (failure: Exception) {
                                                snackbarHostState.showSnackbar(
                                                    failure.message
                                                        ?: "Couldn't add this track to ${playlist.name}.",
                                                )
                                            }
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AsyncImage(
                                    model = playlist.imageUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(46.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                )
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(
                                        playlist.name,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        playlist.trackCount?.let { "$it songs" } ?: "Spotify playlist",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = "Add to ${playlist.name}",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        if (nextPlaylistChoiceOffset != null) {
                            item(key = "spotify-playlist-picker-more") {
                                TextButton(
                                    onClick = ::loadMorePlaylistChoices,
                                    enabled = !loadingMorePlaylistChoices,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                ) {
                                    if (loadingMorePlaylistChoices) {
                                        CircularProgressIndicator(
                                            Modifier.size(18.dp),
                                            color = MaterialTheme.colorScheme.primary,
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(
                                        if (loadingMorePlaylistChoices) "Loading…" else "Load more playlists",
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ── Add songs sheet ───────────────────────────────────────────────────────
    if (showAddSheet) {
        ModalBottomSheet(onDismissRequest = {
            showAddSheet = false
            searchQuery = ""
            searchResults = emptyList()
        }) {
            Column(
                Modifier
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
            ) {
                Text(
                    "Add songs",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search Spotify") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (searchLoading) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else if (searchQuery.isNotBlank()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, "Clear")
                                }
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                if (searchError != null) {
                    Text(
                        searchError.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else if (searchQuery.trim().length >= 2 && !searchLoading && searchResults.isEmpty()) {
                    Text(
                        "No matching Spotify tracks.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    itemsIndexed(searchResults, key = { _, t -> t.uri }) { _, track ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        try {
                                            withContext(Dispatchers.IO) {
                                                SpotifyPlaylistRepository.addTrack(spDc, collectionId, track.uri)
                                            }
                                            snackbarHostState.showSnackbar("\"${track.title}\" added")
                                            showAddSheet = false
                                            syncTracks(forceRefresh = true)
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            snackbarHostState.showSnackbar(
                                                failure.message ?: "Spotify couldn't add this track.",
                                            )
                                        }
                                    }
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AsyncImage(
                                model = track.imageUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    track.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    track.artists,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                Icons.Default.Add, "Add",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                        )
                    }
                }
            }
        }
    }

    // ── Main Scaffold ─────────────────────────────────────────────────────────
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    if (!isPlaylist || playlistCollapsed) {
                        Text(
                            playlistDetails?.name?.takeIf(String::isNotBlank) ?: playlistTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = {
                    if (spDc.isNotBlank()) {
                        if (syncing) {
                            Box(
                                Modifier.size(48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                        } else {
                            IconButton(onClick = {
                                scope.launch { syncing = true; syncTracks(forceRefresh = true) }
                            }) {
                                Icon(Icons.Default.Refresh, "Sync playlist")
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (isPlaylist && !playlistCollapsed) {
                        playlistPalette.backgroundTint
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    scrolledContainerColor = MaterialTheme.colorScheme.surface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        if (spotifyCookieState == null) {
            Box(
                Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            return@Scaffold
        }
        if (spDc.isBlank()) {
            Box(
                Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Sign in to Spotify in Settings to view your playlists.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .verticalScrollbar(
                    state = listState,
                    width = 8.dp,
                    dragGestureWidth = 24.dp,
                    minThumbHeight = 72.dp,
                    fixedThumbHeight = 72.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    activeColor = MaterialTheme.colorScheme.primary,
                    alwaysVisible = true,
                    minItemCountForScroll = 15,
                    headerItems = if (isPlaylist) 2 else 1,
                ),
            contentPadding = PaddingValues(
                top    = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding() + 100.dp,
            ),
        ) {
            if (isPlaylist) {
                item(key = "spotify-playlist-hero") {
                    SpotifyPlaylistHero(
                        title = playlistDetails?.name?.takeIf(String::isNotBlank) ?: playlistTitle,
                        description = playlistDetails?.description.orEmpty(),
                        ownerName = playlistDetails?.ownerName.orEmpty(),
                        imageUrl = playlistImageUrl,
                        tracks = tracks,
                        totalTrackCount = totalTrackCount,
                        durationLabel = if (nextTrackOffset == null && tracks.isNotEmpty()) {
                            formatSpotifyPlaylistDuration(tracks.sumOf { it.durationMs })
                        } else {
                            null
                        },
                        artworkColor = playlistPalette.artworkColor,
                        accentColor = playlistPalette.accent,
                        accentContainerColor = playlistPalette.accentContainer,
                        isDownloading = downloadingPlaylist,
                        downloadProgressText = "$playlistDownloadProgress / $playlistDownloadTotal",
                        onInvite = { sharePlaylist(inviteCollaborators = true) },
                        onDownload = { showDownloadConfirmation = true },
                        onShare = { sharePlaylist() },
                        onShuffle = { playPlaylist(shuffle = true) },
                        onPlay = { playPlaylist() },
                    )
                }
                stickyHeader(key = "spotify-playlist-actions") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlaylistActionPill(
                            label = "Add",
                            icon = MaterialIcons.Filled.Add,
                            onClick = { showAddSheet = true },
                        )
                        PlaylistActionPill(
                            label = if (editingTracks) "Done" else "Edit",
                            icon = if (editingTracks) MaterialIcons.Filled.Check else MaterialIcons.Filled.Edit,
                            onClick = {
                                editingTracks = !editingTracks
                                selectedTrackKeys = emptySet()
                                if (editingTracks) sortOrder = "playlist"
                            },
                        )
                        if (editingTracks) {
                            PlaylistActionPill(
                                label = "Remove ${selectedTrackKeys.size}",
                                icon = MaterialIcons.Filled.Delete,
                                onClick = {
                                    if (selectedTrackKeys.isEmpty()) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Select songs to remove.")
                                        }
                                    } else {
                                        showRemoveSelectedDialog = true
                                    }
                                },
                            )
                        }
                        PlaylistActionPill(
                            label = "Name and details",
                            icon = MaterialIcons.Filled.Edit,
                            onClick = {
                                playlistNameInput = playlistDetails?.name?.takeIf(String::isNotBlank)
                                    ?: playlistTitle
                                playlistDescriptionInput = playlistDetails?.description.orEmpty()
                                showDetailsDialog = true
                            },
                        )
                        Surface(
                            modifier = Modifier.size(48.dp).clip(CircleShape)
                                .clickable { sortMenuExpanded = true },
                            shape = CircleShape,
                            color = Color(0xFF292929),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    MaterialIcons.Filled.SwapVert,
                                    contentDescription = "Sort playlist",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { playPlaylist() },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    MaterialIcons.Filled.PlayArrow,
                                    contentDescription = "Play playlist",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                item(key = "count") {
                    Text(
                        if (totalTrackCount > tracks.size) {
                            "${tracks.size} of $totalTrackCount songs"
                        } else {
                            "${tracks.size} songs"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 18.dp, bottom = 8.dp),
                    )
                }
            }

            if (loading) {
                item(key = "loading") {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
                }
            } else if (loadError != null) {
                item(key = "error") {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(loadError!!, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = {
                            scope.launch { loading = true; syncTracks(forceRefresh = true) }
                        }) { Text("Retry") }
                    }
                }
            } else if (tracks.isEmpty()) {
                item(key = "empty") {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (albumId != null) "This album has no available tracks."
                            else if (artistId != null) "No top tracks for this artist were returned by Spotify."
                            else "This playlist is empty. Tap + to add songs.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                itemsIndexed(visibleTracks, key = { index, t -> "${t.uri}-$index" }) { index, track ->
                    SpotifyTrackRow(
                        track     = track,
                        isLoading = playingIndex == index,
                        allowRemove = albumId == null && artistId == null,
                        isEditing = editingTracks,
                        isSelected = "${track.uri}-$index" in selectedTrackKeys,
                        onClick = {
                            if (editingTracks) {
                                val trackKey = "${track.uri}-$index"
                                selectedTrackKeys = if (trackKey in selectedTrackKeys) {
                                    selectedTrackKeys - trackKey
                                } else {
                                    selectedTrackKeys + trackKey
                                }
                            } else {
                                playPlaylistTrack(track, index)
                            }
                        },
                        onToggleSelection = {
                            val trackKey = "${track.uri}-$index"
                            selectedTrackKeys = if (trackKey in selectedTrackKeys) {
                                selectedTrackKeys - trackKey
                            } else {
                                selectedTrackKeys + trackKey
                            }
                        },
                        onMore = { menuTrack = track },
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                        modifier = Modifier.padding(start = 68.dp),
                    )
                }
            }
            if (!loading && nextTrackOffset != null) {
                item(key = "spotify-collection-load-more") {
                    if (loadingMore) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Loading more songs…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            loadMoreError?.let { message ->
                item(key = "spotify-collection-load-more-error") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
                        Text(message, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = ::loadMoreTracks) { Text("Try again") }
                    }
                }
            }

            if (isPlaylist && !loading && tracks.isNotEmpty()) {
                item(key = "spotify-recommended-songs-title") {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "Recommended Songs",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "Popular songs from artists in this playlist",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                when {
                    recommendationsLoading -> item(key = "spotify-recommendations-loading") {
                        Box(
                            Modifier.fillMaxWidth().padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    recommendationsError != null -> item(key = "spotify-recommendations-error") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                            Text(
                                recommendationsError.orEmpty(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { recommendationRetryGeneration++ }) {
                                Text("Try again", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    availableRecommendedTracks.isEmpty() -> item(key = "spotify-recommendations-empty") {
                        Text(
                            "No additional songs were found for the artists in this playlist.",
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    else -> itemsIndexed(
                        availableRecommendedTracks,
                        key = { _, track -> "recommended-${track.uri}" },
                    ) { index, track ->
                        SpotifyRecommendedTrackRow(
                            track = track,
                            onClick = { playPlaylistTrack(track, visibleTracks.size + index) },
                            onAdd = {
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) {
                                            SpotifyPlaylistRepository.addTrack(spDc, collectionId, track.uri)
                                        }
                                        snackbarHostState.showSnackbar("\"${track.title}\" added")
                                        syncTracks(forceRefresh = true)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        snackbarHostState.showSnackbar(
                                            failure.message ?: "Couldn't add this song to the playlist.",
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

// ── Track row ─────────────────────────────────────────────────────────────────

@Composable
private fun SpotifyTrackRow(
    track: SpotifyTrack,
    isLoading: Boolean,
    allowRemove: Boolean,
    isEditing: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onToggleSelection: () -> Unit,
    onMore: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = !isLoading, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                AsyncImage(
                    model = track.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    track.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SpotifyDownloadedBadge(track.id, Modifier.padding(start = 5.dp))
            }
            Text(
                if (track.album.isNotBlank()) "${track.artists} · ${track.album}" else track.artists,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            track.durationMs.toMinSec(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isEditing) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelection() },
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary,
                    checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        } else if (allowRemove) {
            IconButton(onClick = onMore, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = "More track options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SpotifyTrackMenuAction(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(18.dp))
        Text(
            title,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}
