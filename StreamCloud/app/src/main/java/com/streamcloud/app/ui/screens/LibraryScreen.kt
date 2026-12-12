@file:OptIn(
    androidx.media3.common.util.UnstableApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)
package com.streamcloud.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.rememberLazyListState
import com.streamcloud.app.ui.util.verticalScrollbar
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import com.streamcloud.app.ui.theme.AlbumArtThemeBus
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Share
import com.streamcloud.app.data.downloads.MovieDownloader
import com.streamcloud.app.data.library.LibraryDb
import com.streamcloud.app.data.library.MovieDownloadEntity
import com.streamcloud.app.data.library.MovieWatchlistEntity
import com.streamcloud.app.data.library.MovieWatchlistItemEntity
import com.streamcloud.app.data.library.TrackEntity
import com.streamcloud.app.data.library.WatchedMovieEntity
import com.streamcloud.app.data.library.WatchlistEntity
import com.streamcloud.app.data.library.moveMovieWatchlistItems
import com.streamcloud.app.data.library.toWatchlistEntity
import com.streamcloud.app.audio.PlaybackBus
import com.streamcloud.app.data.music.MusicProvider
import com.streamcloud.app.data.ytmusic.YtMusicLibrary
import com.streamcloud.app.data.ytmusic.YtmLibraryArtist
import com.streamcloud.app.data.ytmusic.YtmPlaylist
import com.streamcloud.app.data.ytmusic.YtmSong
import com.streamcloud.app.data.ytmusic.isLikedMusicPlaylist
import com.streamcloud.app.data.ytmusic.prioritizeLikedMusicPlaylist
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.ui.theme.tvFocusBorder
import com.streamcloud.app.ui.theme.tvFocusGroup

private enum class LibTab(val label: String) {
    Playlists("Playlists"),
    Songs("Songs"),
    Albums("Albums"),
    Artists("Artists"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenPlaylist: (id: String, title: String) -> Unit = { _, _ -> },
    onOpenSpotifyPlaylist: (id: String, title: String) -> Unit = { _, _ -> },
    onOpenArtist: (channelUrl: String) -> Unit = {},
    onProfileClick: () -> Unit = {},
    onMovieClick: (Long) -> Unit = {},
    onPlayLocalFile: (filePath: String, title: String, tmdbId: Long, mediaType: String) -> Unit = { _, _, _, _ -> },
    onTvClick: (Long) -> Unit = {},
    onCsClick: (plugin: String, url: String, title: String, poster: String?) -> Unit = { _, _, _, _ -> },
    onStremioClick: (addonId: String, type: String, metaId: String, title: String, poster: String?) -> Unit =
        { _, _, _, _, _ -> },
    onDirectMediaClick: (url: String, title: String) -> Unit = { _, _ -> },
    onAdultProviderClick: (provider: String, url: String, title: String) -> Unit = { _, _, _ -> },
    tvNavFocusRequester: FocusRequester? = null,
    onMoviePaletteModeChanged: (Boolean) -> Unit = {},
    selectedSectionMode: String? = null,
    onSectionModeChange: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val nowPlayingMediaId by PlaybackBus.nowPlayingMediaId.collectAsState(initial = null)
    val isTv = LocalUiFormFactor.current == UiFormFactor.Tv
    val gridColumns = if (isTv) 4 else 3
    val sl = remember(context) { com.streamcloud.app.data.ServiceLocator.get(context) }
    val activeProfile by sl.profiles.activeProfile.collectAsState(initial = null)
    val nuvioUserId by sl.settings.nuvioUserId.collectAsState(initial = "")
    val profileKey = activeProfile?.id ?: "default"
    val storageScopeKey = "$nuvioUserId:$profileKey"
    val db = remember(profileKey, nuvioUserId) {
        LibraryDb.getForProfile(
            context = context.applicationContext,
            profileId = profileKey,
            userId = nuvioUserId,
        )
    }
    val dao = remember(db) { db.tracks() }
    val ytCookie by sl.settings.ytMusicCookie.collectAsState(initial = "")
    val spotifyCookie by sl.settings.spotifyCookie.collectAsState(initial = "")
    val activeMusicProvider by sl.settings.musicHomeProvider.collectAsState(initial = MusicProvider.YouTubeMusic)
    val playlistThumbsJson by sl.settings.playlistThumbsJson.collectAsState(initial = "{}")
    val playlistThumbs = remember(playlistThumbsJson) {
        playlistThumbsJson
            .removePrefix("{").removeSuffix("}")
            .split(",").filter { it.isNotBlank() }
            .mapNotNull {
                val parts = it.split(":", limit = 2)
                if (parts.size != 2) null
                else parts[0].trim().trim('"') to parts[1].trim().trim('"')
            }.toMap()
    }
    val scope = rememberCoroutineScope()
    fun playTrackQueue(tracks: List<TrackEntity>, startIndex: Int) {
        if (startIndex !in tracks.indices) return
        scope.launch {
            runCatching {
                com.streamcloud.app.data.ytmusic.YtPlayback.playPlaylist(
                    context,
                    tracks.map(TrackEntity::toYtmSong),
                    startIndex,
                )
            }
        }
    }
    var menuEntry by remember { mutableStateOf<MovieDownloadEntity?>(null) }



    var ytLibrary by remember { mutableStateOf(com.streamcloud.app.data.ytmusic.YtMusicLibrary()) }
    var ytLoading by remember { mutableStateOf(false) }
    LaunchedEffect(ytCookie) {
        if (ytCookie.isBlank()) {
            ytLibrary = com.streamcloud.app.data.ytmusic.YtMusicLibrary(
                failureReason = "Not signed in.",
            )
            return@LaunchedEffect
        }


        val cached = withContext(Dispatchers.IO) {
            com.streamcloud.app.data.ytmusic.LibraryCache.read(context)
        }
        if (cached != null) {
            ytLibrary = cached
        } else {
            ytLoading = true
        }


        val fresh = com.streamcloud.app.data.ytmusic.YtMusicLibraryRepository.sync(ytCookie)
        ytLoading = false

        val freshHasContent = fresh.playlists.isNotEmpty() || fresh.albums.isNotEmpty() ||
            fresh.likedSongs.isNotEmpty() || fresh.artists.isNotEmpty()
        val cachedHasContent = cached != null &&
            (cached.playlists.isNotEmpty() || cached.albums.isNotEmpty())

        if (fresh.failureReason == null && freshHasContent) {
            ytLibrary = fresh
            withContext(Dispatchers.IO) {
                com.streamcloud.app.data.ytmusic.LibraryCache.write(context, fresh)
            }
        } else if (fresh.failureReason == null && !freshHasContent && cachedHasContent) {
            // Sync succeeded but returned nothing — likely a transient API hiccup.
            // Keep the cached version on screen rather than blanking everything out.
            // (ytLibrary is already showing cached from above, so no reassignment needed.)
        } else {
            ytLibrary = fresh
            // If the sync returned an auth error, clear the stale empty cache so the
            // next successful sign-in will be able to populate it fresh.
            if (fresh.failureReason != null) {
                withContext(Dispatchers.IO) {
                    com.streamcloud.app.data.ytmusic.LibraryCache.clear(context)
                }
            }
        }
    }

    val orderedYtPlaylists = remember(ytLibrary.playlists) {
        ytLibrary.playlists.prioritizeLikedMusicPlaylist()
    }
    val ytLikedPlaylist = orderedYtPlaylists.firstOrNull()
        ?.takeIf { it.isLikedMusicPlaylist() }
    val remainingYtPlaylists = if (ytLikedPlaylist == null) {
        orderedYtPlaylists
    } else {
        orderedYtPlaylists.drop(1)
    }

    val combined by remember(dao) {
        combine(dao.liked(), dao.recent(), dao.downloaded(), dao.mostPlayed()) { l, r, d, mp ->
            arrayOf(l, r, d, mp)
        }
    }.collectAsState(initial = arrayOf<List<TrackEntity>>(emptyList(), emptyList(), emptyList(), emptyList()))

    val liked = combined[0]; val recent = combined[1]; val downloaded = combined[2]; val mostPlayed = combined[3]

    LaunchedEffect(ytLibrary.likedSongs) {
        com.streamcloud.app.data.ytmusic.YtMusicStreamResolver.prime(
            ytLibrary.likedSongs.map(YtmSong::videoId),
        )
    }

    LaunchedEffect(liked, recent, downloaded, mostPlayed) {
        val visibleLibrarySongs = (liked + recent + downloaded + mostPlayed)
            .asSequence()
            .map(TrackEntity::toYtmSong)
            .filter { it.videoId.length == 11 }
            .toList()
        com.streamcloud.app.data.ytmusic.YtMusicStreamResolver.prime(
            visibleLibrarySongs.map(YtmSong::videoId),
        )
    }

    var tab by remember { mutableStateOf(LibTab.Playlists) }
    var openTile by remember { mutableStateOf<String?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showSpotifyCreateMenu by remember { mutableStateOf(false) }
    var spotifyCreateAction by remember { mutableStateOf<SpotifyLibraryCreateAction?>(null) }
    var spotifyCreateBusy by remember { mutableStateOf(false) }
    var spotifyCreateError by remember { mutableStateOf<String?>(null) }
    var spotifyCreateCooldownSeconds by remember { mutableLongStateOf(0L) }
    var spotifyLibraryRefreshGeneration by remember { mutableIntStateOf(0) }
    val sectionMode = selectedSectionMode ?: if (isTv) "Movies" else "Music"
    LaunchedEffect(sectionMode) {
        onMoviePaletteModeChanged(sectionMode == "Movies")
    }
    val watchlistItems by db.watchlist().all().collectAsState(initial = emptyList())
    val downloadedMovies by db.movieDownloads().all().collectAsState(initial = emptyList())
    var movieSubTab by remember { mutableStateOf("Watchlist") }
    var movieSectionFocused by remember { mutableStateOf(false) }

    val localPlaylists by remember(storageScopeKey) {
        db.localPlaylists().allPlaylists()
    }.collectAsState(initial = emptyList())

    if (showCreatePlaylistDialog) {
        CreateLocalPlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            onCreate = { name ->
                showCreatePlaylistDialog = false
                scope.launch {
                    db.localPlaylists().createPlaylist(
                        com.streamcloud.app.data.library.LocalPlaylistEntity(name = name),
                    )
                }
            },
        )
    }

    val isSpotifyMusicLibrary =
        sectionMode == "Music" && activeMusicProvider == MusicProvider.Spotify
    LaunchedEffect(spotifyCreateAction, spotifyCreateError, isSpotifyMusicLibrary) {
        val action = spotifyCreateAction
        val usesPlaylistCreation =
            action == SpotifyLibraryCreateAction.Playlist ||
                action == SpotifyLibraryCreateAction.CollaborativePlaylist
        if (!isSpotifyMusicLibrary || !usesPlaylistCreation) {
            spotifyCreateCooldownSeconds = 0L
            return@LaunchedEffect
        }

        while (true) {
            val retryAtMs = com.streamcloud.app.data.spotify.SpotifyPlaylistRepository
                .playlistCreateCooldownUntilMs(
                    collaborative = action == SpotifyLibraryCreateAction.CollaborativePlaylist,
                )
            val secondsRemaining = ((retryAtMs - System.currentTimeMillis() + 999L) / 1000L)
                .coerceAtLeast(0L)
            spotifyCreateCooldownSeconds = secondsRemaining
            if (
                secondsRemaining == 0L &&
                spotifyCreateError?.contains("rate-limiting requests", ignoreCase = true) == true
            ) {
                spotifyCreateError = null
            }
            delay(1_000L)
        }
    }
    if (isSpotifyMusicLibrary && showSpotifyCreateMenu) {
        SpotifyLibraryCreateActionSheet(
            onDismiss = { showSpotifyCreateMenu = false },
            onChoose = { action ->
                showSpotifyCreateMenu = false
                spotifyCreateError = null
                if (
                    action == SpotifyLibraryCreateAction.Playlist ||
                    action == SpotifyLibraryCreateAction.CollaborativePlaylist
                ) {
                    val retryAtMs = com.streamcloud.app.data.spotify.SpotifyPlaylistRepository
                        .playlistCreateCooldownUntilMs(
                            collaborative = action ==
                                SpotifyLibraryCreateAction.CollaborativePlaylist,
                        )
                    spotifyCreateCooldownSeconds =
                        ((retryAtMs - System.currentTimeMillis() + 999L) / 1000L)
                            .coerceAtLeast(0L)
                } else {
                    spotifyCreateCooldownSeconds = 0L
                }
                if (action == SpotifyLibraryCreateAction.Blend) {
                    if (spotifyCookie.isBlank()) {
                        Toast.makeText(
                            context,
                            "Sign in to Spotify in Settings to create a Blend.",
                            Toast.LENGTH_LONG,
                        ).show()
                    } else {
                        scope.launch {
                            spotifyCreateBusy = true
                            try {
                                val invite = withContext(Dispatchers.IO) {
                                    com.streamcloud.app.data.spotify.SpotifyPlaylistRepository
                                        .createBlendInvitation(spotifyCookie)
                                }
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Join my Spotify Blend")
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Join my Spotify Blend: $invite",
                                    )
                                }
                                context.startActivity(
                                    Intent.createChooser(shareIntent, "Share Blend invitation"),
                                )
                                Toast.makeText(
                                    context,
                                    "Share the invitation with someone. The Blend appears after they join.",
                                    Toast.LENGTH_LONG,
                                ).show()
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (exception: Exception) {
                                Toast.makeText(
                                    context,
                                    exception.message ?: "Spotify could not create a Blend invitation.",
                                    Toast.LENGTH_LONG,
                                ).show()
                            } finally {
                                spotifyCreateBusy = false
                            }
                        }
                    }
                } else {
                    spotifyCreateAction = action
                }
            },
        )
    }
    if (isSpotifyMusicLibrary) {
        spotifyCreateAction?.let { action ->
            SpotifyLibraryCreateNameDialog(
            action = action,
            isSaving = spotifyCreateBusy,
            error = spotifyCreateError,
                cooldownRemainingSeconds = spotifyCreateCooldownSeconds,
            onDismiss = {
                if (!spotifyCreateBusy) {
                    spotifyCreateAction = null
                    spotifyCreateError = null
                }
            },
            onCreate = { name ->
                if (!spotifyCreateBusy && spotifyCreateCooldownSeconds == 0L) {
                    scope.launch {
                        spotifyCreateBusy = true
                        spotifyCreateError = null
                        try {
                            withContext(Dispatchers.IO) {
                                when (action) {
                                    SpotifyLibraryCreateAction.Playlist ->
                                        com.streamcloud.app.data.spotify.SpotifyPlaylistRepository
                                            .createPlaylist(spotifyCookie, name)
                                    SpotifyLibraryCreateAction.CollaborativePlaylist ->
                                        com.streamcloud.app.data.spotify.SpotifyPlaylistRepository
                                            .createPlaylist(
                                                spotifyCookie,
                                                name,
                                                collaborative = true,
                                            )
                                    SpotifyLibraryCreateAction.Folder ->
                                        com.streamcloud.app.data.spotify.SpotifyPlaylistRepository
                                            .createPlaylistFolder(spotifyCookie, name)
                                    SpotifyLibraryCreateAction.Blend ->
                                        throw IllegalArgumentException("Blend does not use a name.")
                                }
                            }
                            spotifyCreateAction = null
                            spotifyLibraryRefreshGeneration++
                            val createdLabel = when (action) {
                                SpotifyLibraryCreateAction.Playlist -> "Spotify playlist created."
                                SpotifyLibraryCreateAction.CollaborativePlaylist ->
                                    "Collaborative Spotify playlist created."
                                SpotifyLibraryCreateAction.Folder -> "Spotify folder created."
                                SpotifyLibraryCreateAction.Blend -> "Blend created."
                            }
                            Toast.makeText(context, createdLabel, Toast.LENGTH_SHORT).show()
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (exception: Exception) {
                            spotifyCreateError =
                                exception.message ?: "Spotify could not complete this action."
                        } finally {
                            spotifyCreateBusy = false
                        }
                    }
                }
            },
            )
        }
    }
    val libraryBackgroundTarget = MaterialTheme.colorScheme.background
    val animatedLibraryBackground by animateColorAsState(
        libraryBackgroundTarget,
        animationSpec = tween(700),
        label = "libraryBackground",
    )
    val libraryBackground = animatedLibraryBackground
    val vibrantRaw by AlbumArtThemeBus.vibrant.collectAsState()
    val animVibrant by animateColorAsState(vibrantRaw, animationSpec = tween(700), label = "libVibrant")
    Column(
        Modifier
            .fillMaxSize()
            .background(libraryBackground)
            .then(if (isTv) Modifier else Modifier.padding(bottom = 60.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 20.dp, top = 8.dp, end = 14.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!isTv) {
                Text(
                    "Library",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (isSpotifyMusicLibrary) {
                Box(
                    Modifier
                        .padding(end = 4.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .tvFocusBorder(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(enabled = !spotifyCreateBusy) {
                            showSpotifyCreateMenu = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (spotifyCreateBusy) {
                        CircularProgressIndicator(
                            Modifier.size(20.dp),
                            color = Color.Black,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "Create Spotify playlist",
                            tint = Color.Black,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            if (isTv) {
                Row(
                    modifier = Modifier.tvFocusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf("Music" to Icons.Default.MusicNote, "Movies" to Icons.Default.Movie).forEachIndexed { idx, (label, icon) ->
                        val selected = sectionMode == label
                        val defaultTvSectionIndex = 1
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                // Focus the default section when moving down from the TV navigation bar.
                                .then(
                                    if (tvNavFocusRequester != null && idx == defaultTvSectionIndex) {
                                        Modifier
                                            .focusRequester(tvNavFocusRequester)
                                            .onFocusChanged { movieSectionFocused = it.isFocused }
                                    } else {
                                        Modifier
                                    },
                                )
                                .tvFocusBorder(CircleShape)
                                .background(
                                    if (selected && isSpotifyMusicLibrary) MaterialTheme.colorScheme.primary
                                    else if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .clickable { onSectionModeChange(label) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                icon, label,
                                tint = if (selected && isSpotifyMusicLibrary) Color.Black
                                       else if (selected) MaterialTheme.colorScheme.onPrimary
                                       else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        if (sectionMode == "Movies") {
            // ── Sub-tab: Watchlist / Downloaded ───────────────────────────────
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .tvFocusGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("Watchlist", "Downloaded").forEach { label ->
                    val selected = movieSubTab == label
                    FilterChip(
                        selected = selected,
                        onClick = { movieSubTab = label },
                        label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = if (label == "Downloaded") {
                            { Icon(Icons.Default.DownloadDone, null, modifier = Modifier.size(16.dp)) }
                        } else null,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            if (movieSubTab == "Downloaded") {
                if (downloadedMovies.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.DownloadDone, null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                modifier = Modifier.size(64.dp))
                            Spacer(Modifier.height(14.dp))
                            Text("No downloaded movies",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text("Tap the ··· menu on a movie to download it",
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(if (isTv) 5 else 3),
                        modifier = Modifier.fillMaxSize().tvFocusGroup(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(downloadedMovies, key = { "dl_${it.tmdbId}" }) { entry ->
                            Column(
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .tvFocusBorder(RoundedCornerShape(10.dp))
                                    .combinedClickable(
                                        onClick = {
                                            if (entry.status == "done" && !entry.filePath.isNullOrBlank()) {
                                                onPlayLocalFile(entry.filePath, entry.title, entry.tmdbId, entry.mediaType)
                                            } else {
                                                when (entry.mediaType) {
                                                    "tv" -> onTvClick(entry.tmdbId)
                                                    else -> onMovieClick(entry.tmdbId)
                                                }
                                            }
                                        },
                                        onLongClick = { menuEntry = entry },
                                    )
                            ) {
                                Box {
                                    AsyncImage(
                                        model = entry.posterUrl,
                                        contentDescription = entry.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(2f / 3f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                    )
                                    if (entry.status == "downloading") {
                                        Box(
                                            Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .background(Color.Black.copy(alpha = 0.55f))
                                                .padding(4.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            LinearProgressIndicator(
                                                progress = { entry.progress },
                                                modifier = Modifier.fillMaxWidth(),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    } else if (entry.status == "done") {
                                        Box(
                                            Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Icons.Default.DownloadDone, null,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    entry.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            } else {
                MovieWatchlistsLibrarySection(
                    defaultItems = watchlistItems,
                    isTv = isTv,
                    profileId = profileKey,
                    userId = nuvioUserId,
                    tvStableFocusRequester = tvNavFocusRequester,
                    tvStableFocus = movieSectionFocused,
                    onOpen = { entry ->
                        when (entry.mediaType) {
                            "tv" -> onTvClick(entry.tmdbId)
                            "cloudstream" -> onCsClick(entry.csPlugin, entry.csUrl, entry.title, entry.posterUrl)
                            "stremio" -> {
                                val parts = entry.csUrl.split("|||", limit = 2)
                                if (parts.size == 2) {
                                    onStremioClick(
                                        entry.csPlugin,
                                        parts[0],
                                        parts[1],
                                        entry.title,
                                        entry.posterUrl,
                                    )
                                }
                            }
                            "reddit", "redgifs" -> onDirectMediaClick(entry.csUrl, entry.title)
                            "eporner", "pornhub", "xhamster", "xfree", "pornmz", "beeg", "xnxx",
                            "porn4days", "pornhd3x" ->
                                onAdultProviderClick(entry.mediaType, entry.csUrl, entry.title)
                            else -> onMovieClick(entry.tmdbId)
                        }
                    },
                )
            }
        } else {
            if (activeMusicProvider == MusicProvider.Spotify) {
                SpotifyTheme {
                    SpotifyLibraryContent(
                        spotifyCookie = spotifyCookie,
                        onOpenCollection = onOpenSpotifyPlaylist,
                        refreshGeneration = spotifyLibraryRefreshGeneration,
                        isTv = isTv,
                        modifier = Modifier.weight(1f).background(MaterialTheme.colorScheme.background),
                    )
                }
            } else {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LibTab.values().forEach { t ->
                LibFilterChip(
                    label = t.label,
                    selected = tab == t,
                    accentColor = animVibrant,
                    onClick = { tab = t },
                )
            }
        }
        Spacer(Modifier.height(16.dp))


        LibrarySubHeader(
            tab = tab,
            localTileCount = 3,
            ytLibrary = ytLibrary,
            ytLoading = ytLoading,
            onRefresh = {
                scope.launch {
                    ytLoading = true
                    ytLibrary = com.streamcloud.app.data.ytmusic.YtMusicLibraryRepository.sync(ytCookie)
                    ytLoading = false
                }
            },
        )

        if (openTile != null) {
            val tileName = when (openTile) {
                "downloaded" -> "Downloaded"
                "top50" -> "My top 50"
                "cached" -> "Cached"
                else -> openTile.orEmpty()
            }
            val list = when (openTile) {
                "liked" -> liked
                "downloaded" -> downloaded
                "top50" -> mostPlayed
                "cached" -> recent
                else -> emptyList()
            }
            val openTileListState = rememberLazyListState()
            LazyColumn(
                state = openTileListState,
                modifier = Modifier.fillMaxSize().verticalScrollbar(openTileListState),
            ) {
                item {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    0f to animVibrant.copy(alpha = 0.40f),
                                    1f to Color.Transparent,
                                )
                            )
                            .padding(bottom = 20.dp),
                    ) {
                        Column {
                            BackButton(label = tileName) { openTile = null }
                            Text(
                                "${list.size} songs",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                                modifier = Modifier.padding(start = 52.dp),
                            )
                        }
                    }
                }
                itemsIndexed(
                    list,
                    key = { index, entry -> "library_${index}_${entry.url}" },
                ) { index, e ->
                    LibTrackRow(
                        e,
                        accentColor = animVibrant,
                        isNowPlaying = musicMediaIdsMatch(e.url, nowPlayingMediaId),
                        onClick = { playTrackQueue(list, index) },
                    )
                }
            }
        } else {



            Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                modifier = Modifier.fillMaxSize().tvFocusGroup(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 16.dp),
            ) {
                when (tab) {
                    LibTab.Playlists -> {
                        ytLikedPlaylist?.let { pl ->
                            item(key = "yp_${pl.id}") {
                                YtPlaylistTile(pl, customThumb = playlistThumbs[pl.id]) {
                                    onOpenPlaylist(pl.id, pl.title)
                                }
                            }
                        }
                        item { LocalSystemTile("Downloaded", Icons.Default.DownloadDone,
                            downloaded.size, downloaded.mapNotNull { it.thumbnail }) { openTile = "downloaded" } }
                        item { LocalSystemTile("My top 50", Icons.Default.TrendingUp,
                            mostPlayed.size, mostPlayed.mapNotNull { it.thumbnail }) { openTile = "top50" } }
                        item { LocalSystemTile("Cached", Icons.Default.History,
                            recent.size, recent.mapNotNull { it.thumbnail }) { openTile = "cached" } }
                        items(localPlaylists, key = { "lp_${it.id}" }) { pl ->
                            LocalPlaylistGridTile(
                                name = pl.name,
                                customThumb = playlistThumbs[pl.id.toString()],
                                onDelete = {
                                    scope.launch {
                                        val dao = LibraryDb.get(context).localPlaylists()
                                        dao.clearPlaylistTracks(pl.id)
                                        dao.deletePlaylist(pl.id)
                                    }
                                },
                            )
                        }
                        if (ytLibrary.failureReason != null && !ytLoading) {
                            item(span = { GridItemSpan(gridColumns) }) {
                                EmptyStateRow(
                                    message = ytLibrary.failureReason!!,
                                    notSignedIn = ytCookie.isBlank(),
                                )
                            }
                        }
                        items(remainingYtPlaylists, key = { "yp_${it.id}" }) { pl ->
                            YtPlaylistTile(pl, customThumb = playlistThumbs[pl.id]) { onOpenPlaylist(pl.id, pl.title) }
                        }
                    }
                    LibTab.Albums -> {
                        if (ytLibrary.albums.isEmpty() && !ytLoading) {
                            item(span = { GridItemSpan(gridColumns) }) {
                                EmptyStateRow(
                                    "No albums in your YouTube Music library.",
                                    ytCookie.isBlank(),
                                )
                            }
                        }
                        items(ytLibrary.albums, key = { "ya_${it.id}" }) { alb ->
                            YtPlaylistTile(alb) { onOpenPlaylist(alb.id, alb.title) }
                        }
                    }
                    LibTab.Artists -> {
                        if (ytLibrary.artists.isEmpty() && !ytLoading) {
                            item(span = { GridItemSpan(gridColumns) }) {
                                EmptyStateRow(
                                    "You haven't subscribed to any artists.",
                                    ytCookie.isBlank(),
                                )
                            }
                        }
                        items(ytLibrary.artists, key = { "yar_${it.channelId}" }) { ar ->
                            YtArtistTile(ar) {
                                onOpenArtist("https://music.youtube.com/channel/${ar.channelId}")
                            }
                        }
                    }
                    LibTab.Songs -> {

                        if (ytLibrary.likedSongs.isEmpty() && liked.isEmpty()) {
                            item(span = { GridItemSpan(gridColumns) }) {
                                EmptyStateRow(
                                    "Like a song to see it here.",
                                    ytCookie.isBlank(),
                                )
                            }
                        }
                        itemsIndexed(
                            ytLibrary.likedSongs,
                            span = { _, _ -> GridItemSpan(gridColumns) },
                        ) { index, s ->
                            YtSongRow(
                                s = s,
                                isNowPlaying = musicMediaIdsMatch(s.videoId, nowPlayingMediaId),
                            ) {
                                scope.launch {
                                    runCatching {
                                        com.streamcloud.app.data.ytmusic.YtPlayback.playPlaylist(
                                            context,
                                            ytLibrary.likedSongs,
                                            index,
                                        )
                                    }
                                }
                            }
                        }
                        itemsIndexed(
                            liked,
                            span = { _, _ -> GridItemSpan(gridColumns) },
                        ) { index, e ->
                            LibTrackRow(
                                e,
                                isNowPlaying = musicMediaIdsMatch(e.url, nowPlayingMediaId),
                                onClick = { playTrackQueue(liked, index) },
                            )
                        }
                    }
                }
            }
            if (tab == LibTab.Playlists) {
                FloatingActionButton(
                    onClick = { showCreatePlaylistDialog = true },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 88.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(Icons.Default.Add, contentDescription = "New playlist")
                }
            }
            }
        }
            } // end provider-specific music content
        } // end Music else
    }

    // ── Download options bottom sheet ─────────────────────────────────────────
    if (menuEntry != null) {
        val dlEntry = menuEntry!!
        ModalBottomSheet(
            onDismissRequest = { menuEntry = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AsyncImage(
                    model = dlEntry.posterUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 52.dp, height = 74.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        dlEntry.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (dlEntry.mediaType == "tv") "TV Show" else "Movie",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider()
            if (!dlEntry.filePath.isNullOrBlank()) {
                val samsungInstalled = remember {
                    try { context.packageManager.getPackageInfo("com.sec.android.app.myfiles", 0); true }
                    catch (_: Exception) { false }
                }
                if (samsungInstalled) {
                    DlMenuItem(
                        icon = Icons.Default.FolderOpen,
                        title = "Open in Samsung My Files",
                        subtitle = "Browse the StreamCloud folder",
                        onClick = {
                            menuEntry = null
                            openInSamsungMyFiles(context, dlEntry.filePath)
                        },
                    )
                }
                DlMenuItem(
                    icon = Icons.Default.Share,
                    title = "Open with...",
                    subtitle = "Send or open with another app",
                    onClick = {
                        menuEntry = null
                        openWithChooser(context, dlEntry.filePath)
                    },
                )
            }
            HorizontalDivider()
            DlMenuItem(
                icon = Icons.Default.Delete,
                title = "Delete Movie",
                subtitle = "Remove from downloads permanently",
                isDestructive = true,
                onClick = {
                    menuEntry = null
                    scope.launch { MovieDownloader.remove(context, dlEntry.tmdbId) }
                },
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MovieWatchlistsLibrarySection(
    defaultItems: List<WatchlistEntity>,
    isTv: Boolean,
    profileId: String,
    userId: String,
    tvStableFocusRequester: FocusRequester?,
    tvStableFocus: Boolean,
    onOpen: (WatchlistEntity) -> Unit,
) {
    val context = LocalContext.current
    val db = remember(profileId, userId) {
        LibraryDb.getForProfile(
            context = context.applicationContext,
            profileId = profileId,
            userId = userId,
        )
    }
    val dao = db.movieWatchlists()
    val scope = rememberCoroutineScope()
    val customLists by dao.all().collectAsState(initial = emptyList())
    var activeListId by remember { mutableStateOf<Long?>(null) }
    var customItems by remember { mutableStateOf<List<MovieWatchlistItemEntity>>(emptyList()) }
    var actionEntry by remember { mutableStateOf<WatchlistEntity?>(null) }
    var moveEntry by remember { mutableStateOf<WatchlistEntity?>(null) }
    var pendingTvMutation by remember { mutableStateOf<MovieWatchlistMutation?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var deleteList by remember { mutableStateOf<MovieWatchlistEntity?>(null) }

    LaunchedEffect(activeListId) {
        val id = activeListId
        actionEntry = null
        moveEntry = null
        showMoveDialog = false
        if (id == null) {
            customItems = emptyList()
        } else {
            dao.items(id).collect { customItems = it }
        }
    }

    val entries = if (activeListId == null) defaultItems else customItems.map { it.toWatchlistEntity() }
    val activeName = customLists.firstOrNull { it.id == activeListId }?.name ?: "Watchlist"
    val hasMoveDestination = if (activeListId == null) customLists.isNotEmpty() else true

    LaunchedEffect(pendingTvMutation, tvStableFocus) {
        val mutation = pendingTvMutation ?: return@LaunchedEffect
        if (!isTv) {
            runCatching {
                applyMovieWatchlistMutation(context, db, mutation, userId, profileId)
            }
                .onFailure {
                    Toast.makeText(context, "Could not update the library item.", Toast.LENGTH_SHORT).show()
                }
            pendingTvMutation = null
            return@LaunchedEffect
        }

        var focusConfirmed = tvStableFocus
        if (!focusConfirmed) {
            val requester = tvStableFocusRequester
            if (requester != null) {
                for (attempt in 0 until 10) {
                    delay(120)
                    if (!tvStableFocus) runCatching { requester.requestFocus() }
                    if (tvStableFocus) {
                        focusConfirmed = true
                        break
                    }
                }
            }
        }
        if (!focusConfirmed || !tvStableFocus) {
            Toast.makeText(
                context,
                "The item was kept. Move focus to the Movies selector to finish.",
                Toast.LENGTH_LONG,
            ).show()
            return@LaunchedEffect
        }

        delay(100)
        if (!tvStableFocus) return@LaunchedEffect
        runCatching {
            applyMovieWatchlistMutation(context, db, mutation, userId, profileId)
        }
            .onSuccess { pendingTvMutation = null }
            .onFailure {
                pendingTvMutation = null
                Toast.makeText(context, "Could not update the library item.", Toast.LENGTH_SHORT).show()
            }
    }

    Column(Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).tvFocusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item {
                FilterChip(
                    selected = activeListId == null,
                    onClick = { activeListId = null },
                    label = { Text("Watchlist") },
                )
            }
            items(customLists, key = { "movie_list_${it.id}" }) { list ->
                FilterChip(
                    selected = activeListId == list.id,
                    onClick = { activeListId = list.id },
                    label = { Text(list.name, maxLines = 1) },
                )
            }
            item {
                IconButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.tvFocusBorder(CircleShape),
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Create movie watchlist")
                }
            }
            if (activeListId != null) {
                item {
                    IconButton(
                        onClick = {
                            deleteList = customLists.firstOrNull { it.id == activeListId }
                        },
                        modifier = Modifier.tvFocusBorder(CircleShape),
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete $activeName",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        if (entries.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    activeName,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "${entries.size} items",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (pendingTvMutation != null && isTv) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Move focus to the Movies selector to finish the action.",
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = { pendingTvMutation = null }) { Text("Cancel") }
            }
        }

        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.Movie,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(64.dp),
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (activeListId == null) "No saved movies yet" else "$activeName is empty",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (activeListId == null) "Bookmark a movie or show to see it here"
                        else "Move movies here or choose this list when saving",
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (isTv) 5 else 3),
                modifier = Modifier.fillMaxSize().tvFocusGroup(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(entries, key = { "movie_wl_${activeListId ?: 0}_${it.tmdbId}" }) { entry ->
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .tvFocusBorder(RoundedCornerShape(10.dp))
                            .tvOkPress(
                                onClick = { onOpen(entry) },
                                onLongPress = { actionEntry = entry },
                            )
                            .combinedClickable(
                                onClick = { onOpen(entry) },
                                onLongClick = { actionEntry = entry },
                            ),
                    ) {
                        AsyncImage(
                            model = entry.posterUrl,
                            contentDescription = entry.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            entry.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    actionEntry?.let { entry ->
        MovieWatchlistActionDialog(
            entry = entry,
            isTv = isTv,
            canMarkWatched = entry.tmdbId > 0L && entry.mediaType in setOf("movie", "tv", "series"),
            removeLabel = if (activeListId == null) "Remove from library" else "Remove from list",
            canMove = hasMoveDestination,
            onDismiss = { actionEntry = null },
            onRemove = {
                actionEntry = null
                pendingTvMutation = MovieWatchlistMutation.Remove(entry, activeListId)
            },
            onMarkWatched = {
                actionEntry = null
                scope.launch {
                    runCatching { markMovieWatchlistEntryAsWatched(context, db, entry) }
                        .onFailure {
                            Toast.makeText(context, "Could not mark this item as watched.", Toast.LENGTH_SHORT).show()
                        }
                }
            },
            onMove = {
                actionEntry = null
                moveEntry = entry
                showMoveDialog = true
            },
        )
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create movie watchlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Watchlist name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        val trimmed = name.trim()
                        scope.launch {
                            activeListId = dao.create(MovieWatchlistEntity(name = trimmed))
                            showCreateDialog = false
                        }
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showMoveDialog) {
        AlertDialog(
            onDismissRequest = {
                showMoveDialog = false
                moveEntry = null
            },
            title = { Text("Move to watchlist") },
            text = {
                Column {
                    if (activeListId != null) {
                        ListItem(
                            headlineContent = { Text("Watchlist") },
                            modifier = Modifier
                                .tvFocusBorder(RoundedCornerShape(8.dp))
                                .clickable {
                                    moveEntry?.let { entry ->
                                        pendingTvMutation = MovieWatchlistMutation.Move(entry, activeListId, null)
                                    }
                                    moveEntry = null
                                    showMoveDialog = false
                                },
                        )
                    }
                    customLists.filter { it.id != activeListId }.forEach { list ->
                        ListItem(
                            headlineContent = { Text(list.name) },
                            modifier = Modifier
                                .tvFocusBorder(RoundedCornerShape(8.dp))
                                .clickable {
                                    moveEntry?.let { entry ->
                                        pendingTvMutation = MovieWatchlistMutation.Move(entry, activeListId, list.id)
                                    }
                                    moveEntry = null
                                    showMoveDialog = false
                                },
                        )
                    }
                    if (customLists.none { it.id != activeListId } && activeListId == null) {
                        Text("Create another watchlist before moving these movies.")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = {
                        showMoveDialog = false
                        moveEntry = null
                    },
                ) { Text("Cancel") }
            },
        )
    }

    deleteList?.let { list ->
        AlertDialog(
            onDismissRequest = { deleteList = null },
            title = { Text("Delete ${list.name}?") },
            text = { Text("Movies in this watchlist will not be removed from other watchlists.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            dao.delete(list.id)
                            activeListId = null
                            deleteList = null
                        }
                    },
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteList = null }) { Text("Cancel") }
            },
        )
    }
}

private sealed interface MovieWatchlistMutation {
    data class Remove(
        val entry: WatchlistEntity,
        val listId: Long?,
    ) : MovieWatchlistMutation

    data class Move(
        val entry: WatchlistEntity,
        val sourceListId: Long?,
        val destinationListId: Long?,
    ) : MovieWatchlistMutation
}

private suspend fun applyMovieWatchlistMutation(
    context: android.content.Context,
    db: LibraryDb,
    mutation: MovieWatchlistMutation,
    userId: String,
    profileId: String,
) {
    when (mutation) {
        is MovieWatchlistMutation.Remove -> {
            if (mutation.listId == null) {
                val result = com.streamcloud.app.data.nuvio.NuvioAutoSync
                    .deleteLibraryItemAndSyncNow(
                        context = context.applicationContext,
                        db = db,
                        tmdbId = mutation.entry.tmdbId,
                        mediaType = mutation.entry.mediaType,
                        userId = userId,
                        localProfileId = profileId,
                    )
                if (result.isFailure && userId.isNotBlank()) {
                    android.widget.Toast.makeText(
                        context,
                        "Removed locally; Nuvio sync will retry when available.",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            } else {
                db.movieWatchlists().removeItem(mutation.listId, mutation.entry.tmdbId)
                com.streamcloud.app.data.nuvio.NuvioAutoSync.request(context.applicationContext)
            }
        }

        is MovieWatchlistMutation.Move -> {
            val isNuvioLibraryItem = mutation.entry.mediaType.lowercase() in
                setOf("movie", "tv", "series")
            if (
                mutation.sourceListId == null &&
                mutation.destinationListId != null &&
                isNuvioLibraryItem
            ) {
                val result = com.streamcloud.app.data.nuvio.NuvioAutoSync
                    .deleteLibraryItemAndSyncNow(
                        context = context.applicationContext,
                        db = db,
                        tmdbId = mutation.entry.tmdbId,
                        mediaType = mutation.entry.mediaType,
                        userId = userId,
                        localProfileId = profileId,
                        localMutation = {
                            db.moveMovieWatchlistItems(
                                entries = listOf(mutation.entry),
                                sourceListId = mutation.sourceListId,
                                destinationListId = mutation.destinationListId,
                            )
                        },
                    )
                if (result.isFailure && userId.isNotBlank()) {
                    android.widget.Toast.makeText(
                        context,
                        "Moved locally; Nuvio sync will retry when available.",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            } else {
                db.moveMovieWatchlistItems(
                    entries = listOf(mutation.entry),
                    sourceListId = mutation.sourceListId,
                    destinationListId = mutation.destinationListId,
                )
                com.streamcloud.app.data.nuvio.NuvioAutoSync.request(context.applicationContext)
            }
        }
    }
}

private suspend fun markMovieWatchlistEntryAsWatched(
    context: android.content.Context,
    db: LibraryDb,
    entry: WatchlistEntity,
) {
    if (entry.tmdbId <= 0L || entry.mediaType !in setOf("movie", "tv", "series")) return
    val mediaType = if (entry.mediaType == "series") "tv" else entry.mediaType
    db.watchedMovies().mark(
        WatchedMovieEntity(
            tmdbId = entry.tmdbId,
            title = entry.title,
            posterUrl = entry.posterUrl,
            mediaType = mediaType,
        ),
    )
    val progressDao = db.watchProgress()
    progressDao.getAllEntries()
        .filter { it.tmdbId == entry.tmdbId }
        .forEach { progress ->
            com.streamcloud.app.data.nuvio.NuvioAutoSync.recordWatchProgressDelete(
                context.applicationContext,
                progress.tmdbId,
                progress.mediaType,
                progress.seasonNumber,
                progress.episodeNumber,
            )
        }
    progressDao.remove(entry.tmdbId)
    com.streamcloud.app.data.nuvio.NuvioAutoSync.request(context.applicationContext)
}

@Composable
private fun MovieWatchlistActionDialog(
    entry: WatchlistEntity,
    isTv: Boolean,
    canMarkWatched: Boolean,
    removeLabel: String,
    canMove: Boolean,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
    onMarkWatched: () -> Unit,
    onMove: () -> Unit,
) {
    val firstActionRequester = remember { FocusRequester() }
    var firstActionFocused by remember { mutableStateOf(false) }
    val latestFirstActionFocused by rememberUpdatedState(firstActionFocused)

    LaunchedEffect(entry.tmdbId, isTv) {
        if (!isTv) return@LaunchedEffect
        for (attempt in 0 until 10) {
            if (latestFirstActionFocused) return@LaunchedEffect
            delay(120)
            runCatching { firstActionRequester.requestFocus() }
            if (latestFirstActionFocused) return@LaunchedEffect
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) {
            if (!entry.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = entry.posterUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(42.dp),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .clickable(onClick = onDismiss),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth(if (isTv) 0.56f else 0.82f)
                    .widthIn(max = if (isTv) 520.dp else 360.dp)
                    .padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!entry.posterUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = entry.posterUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = 1.12f
                                    scaleY = 1.12f
                                },
                        )
                    } else {
                        Icon(
                            Icons.Default.Movie,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        entry.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        when (entry.mediaType) {
                            "tv", "series" -> "TV series"
                            "movie" -> "Movie"
                            else -> entry.mediaType.replaceFirstChar(Char::uppercase)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(if (isTv) 0.92f else 0.86f),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        MovieWatchlistActionRow(
                            label = removeLabel,
                            icon = Icons.Default.Delete,
                            isDestructive = true,
                            isTv = isTv,
                            focusRequester = firstActionRequester,
                            onFocused = { firstActionFocused = it },
                            onClick = onRemove,
                        )
                        if (canMarkWatched) {
                            HorizontalDivider(Modifier.padding(horizontal = 8.dp))
                            MovieWatchlistActionRow(
                                label = "Mark as watched",
                                icon = Icons.Default.CheckCircle,
                                isDestructive = false,
                                isTv = isTv,
                                onClick = onMarkWatched,
                            )
                        }
                        if (canMove) {
                            HorizontalDivider(Modifier.padding(horizontal = 8.dp))
                            MovieWatchlistActionRow(
                                label = "Move to list",
                                icon = Icons.Default.PlaylistPlay,
                                isDestructive = false,
                                isTv = isTv,
                                onClick = onMove,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieWatchlistActionRow(
    label: String,
    icon: ImageVector,
    isDestructive: Boolean,
    isTv: Boolean,
    focusRequester: FocusRequester? = null,
    onFocused: (Boolean) -> Unit = {},
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { onFocused(it.isFocused) }
            .then(
                if (isTv && focusRequester != null) Modifier.focusRequester(focusRequester)
                else Modifier,
            )
            .clip(shape)
            .then(if (isTv) Modifier.tvFocusBorder(shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = if (isDestructive) Color(0xFFE77993)
            else MaterialTheme.colorScheme.onSurface,
        )
        Icon(
            icon,
            contentDescription = null,
            tint = if (isDestructive) Color(0xFFE77993)
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

private fun openInSamsungMyFiles(context: android.content.Context, filePath: String) {
    val samsungPkg = "com.sec.android.app.myfiles"
    val moviesDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES)
    val streamCloudDir = java.io.File(moviesDir, "StreamCloud")
    val folderUri = android.net.Uri.fromFile(streamCloudDir)
    try {
        context.startActivity(
            android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setPackage(samsungPkg)
                setDataAndType(folderUri, "resource/folder")
            }
        )
        return
    } catch (_: Exception) { }
    try {
        val launch = context.packageManager.getLaunchIntentForPackage(samsungPkg)
        if (launch != null) { context.startActivity(launch); return }
    } catch (_: Exception) { }
    openWithChooser(context, filePath)
}

private fun openWithChooser(context: android.content.Context, filePath: String) {
    val uri: android.net.Uri = if (filePath.startsWith("content://")) {
        android.net.Uri.parse(filePath)
    } else {
        try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(filePath))
        } catch (_: Exception) { return }
    }
    try {
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "video/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Open with",
            )
        )
    } catch (_: Exception) { }
}

@Composable
private fun DlMenuItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val contentColor = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = contentColor)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (isDestructive) MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LibFilterChip(
    label: String,
    selected: Boolean,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) accentColor.copy(alpha = 0.22f)
                else MaterialTheme.colorScheme.surface
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            color = if (selected) accentColor else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun LibTile(
    title: String,
    icon: ImageVector,
    count: Int,
    thumbs: List<String>,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .tvFocusBorder(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbs.isEmpty()) {
                Icon(
                    icon, title,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(72.dp),
                )
            } else {

                Column {
                    Row(Modifier.weight(1f)) {
                        ThumbCell(thumbs.getOrNull(0), Modifier.weight(1f))
                        ThumbCell(thumbs.getOrNull(1), Modifier.weight(1f))
                    }
                    Row(Modifier.weight(1f)) {
                        ThumbCell(thumbs.getOrNull(2), Modifier.weight(1f))
                        ThumbCell(thumbs.getOrNull(3), Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            "$count " + if (count == 1) "track" else "tracks",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ThumbCell(url: String?, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxHeight().background(MaterialTheme.colorScheme.surfaceVariant)) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun BackButton(label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .clickable(onClick = onClick),
    ) {
        Icon(
            Icons.AutoMirrored.Filled.ArrowBack,
            "Back",
            tint = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun LibTrackRow(
    entity: TrackEntity,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    isNowPlaying: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(CircleShape)
            .background(
                if (isNowPlaying) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = entity.thumbnail,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entity.title,
                color = if (isNowPlaying) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                entity.artist,
                color = if (isNowPlaying) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (entity.localPath != null) {
            Icon(
                Icons.Default.DownloadDone, "Downloaded",
                tint = accentColor,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun TrackEntity.toYtmSong(): YtmSong {
    val videoId = url
        .substringAfter("v=", missingDelimiterValue = "")
        .substringBefore("&")
        .ifBlank { url.substringAfterLast("/") }
    return YtmSong(
        videoId = videoId,
        title = title,
        artist = artist,
        album = null,
        thumbnail = thumbnail,
        durationSeconds = durationSec,
    )
}

@Composable
private fun LibrarySubHeader(
    tab: LibTab,
    localTileCount: Int,
    ytLibrary: YtMusicLibrary,
    ytLoading: Boolean,
    onRefresh: () -> Unit,
) {

    val count = when (tab) {
        LibTab.Playlists -> localTileCount + ytLibrary.playlists.size
        LibTab.Albums -> ytLibrary.albums.size
        LibTab.Artists -> ytLibrary.artists.size
        LibTab.Songs -> ytLibrary.likedSongs.size
    }
    val label = when (tab) {
        LibTab.Playlists -> "playlists"
        LibTab.Albums -> "albums"
        LibTab.Artists -> "artists"
        LibTab.Songs -> "songs"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {

        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Date added",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Default.ArrowDropDown, null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            "$count $label",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onRefresh, enabled = !ytLoading) {
            if (ytLoading) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = "Sync YouTube Music",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun LocalSystemTile(
    title: String,
    icon: ImageVector,
    count: Int,
    thumbs: List<String>,
    onClick: () -> Unit,
) {
    val topThumbs = thumbs.take(4)
    Column(Modifier.clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            if (topThumbs.size >= 4) {

                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f)) {
                        MosaicCell(topThumbs[0], Modifier.weight(1f).fillMaxHeight())
                        MosaicCell(topThumbs[1], Modifier.weight(1f).fillMaxHeight())
                    }
                    Row(Modifier.weight(1f)) {
                        MosaicCell(topThumbs[2], Modifier.weight(1f).fillMaxHeight())
                        MosaicCell(topThumbs[3], Modifier.weight(1f).fillMaxHeight())
                    }
                }
            } else if (topThumbs.isNotEmpty()) {
                AsyncImage(
                    model = topThumbs.first(),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "$count songs",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LocalPlaylistGridTile(
    name: String,
    customThumb: String?,
    onDelete: () -> Unit,
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete playlist") },
            text = { Text("Delete \"$name\"? This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { showDeleteConfirm = false; onDelete() }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            },
        )
    }
    Column(
        modifier = Modifier.clickable { },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (!customThumb.isNullOrBlank()) {
                AsyncImage(
                    model = android.net.Uri.parse(customThumb),
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Default.PlaylistPlay,
                    contentDescription = name,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp),
                )
            }
            IconButton(
                onClick = { showDeleteConfirm = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)),
            ) {
                Icon(
                    Icons.Default.Close, "Delete",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            name,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "Local playlist",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MosaicCell(url: String, modifier: Modifier = Modifier) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
private fun YtPlaylistTile(pl: YtmPlaylist, customThumb: String? = null, onClick: () -> Unit) {
    val thumbModel: Any? = when {
        !customThumb.isNullOrBlank() -> android.net.Uri.parse(customThumb)
        !pl.thumbnail.isNullOrBlank() -> pl.thumbnail
        else -> null
    }
    Column(Modifier.clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbModel != null) {
                AsyncImage(
                    model = thumbModel,
                    contentDescription = pl.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Default.PlaylistPlay,
                    contentDescription = pl.title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            pl.title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        pl.subtitle?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun YtArtistTile(a: YtmLibraryArtist, onClick: () -> Unit) {
    Column(
        Modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AsyncImage(
            model = a.thumbnail,
            contentDescription = a.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            a.name,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun YtSongRow(
    s: YtmSong,
    isNowPlaying: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    var downloaded by remember(s.videoId) {
        mutableStateOf(com.streamcloud.app.data.ytmusic.YtPlayback.isDownloaded(context, s))
    }




    LaunchedEffect(s.videoId) {
        val url = com.streamcloud.app.data.ytmusic.YtPlayback.watchUrl(s.videoId)
        com.streamcloud.app.data.downloads.YtMusicDownloadUtil.downloads.collect {
            downloaded = com.streamcloud.app.data.downloads.YtMusicDownloadUtil
                .isDownloaded(s.videoId)
                || com.streamcloud.app.data.downloads.MusicDownloader.isDownloaded(context, url)
        }
    }


    val downloadProgressMap by com.streamcloud.app.data.downloads.MusicDownloader.progressFlow
        .collectAsState(initial = emptyMap())
    LaunchedEffect(s.videoId, downloadProgressMap) {
        if (downloadProgressMap[com.streamcloud.app.data.ytmusic.YtPlayback.watchUrl(s.videoId)] == null) {
            downloaded = com.streamcloud.app.data.ytmusic.YtPlayback.isDownloaded(context, s)
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(CircleShape)
            .background(
                if (isNowPlaying) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            )
            .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = s.thumbnail,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onClick),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).clickable(onClick = onClick)) {
            Text(
                s.title,
                color = if (isNowPlaying) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (downloaded) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = "Downloaded",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    s.artist,
                    color = if (isNowPlaying) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        com.streamcloud.app.ui.components.SongRowMenu(song = s, onPlay = onClick)
    }
}

@Composable
private fun EmptyStateRow(message: String, notSignedIn: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            if (notSignedIn) Icons.Default.AutoAwesome else Icons.Default.CloudDone,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (notSignedIn) "Sign in to YouTube Music to sync your library." else message,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
}

@Composable
private fun YtMusicSyncHeader(
    signedIn: Boolean,
    loading: Boolean,
    library: YtMusicLibrary,
    onRefresh: () -> Unit,
) {
    if (!signedIn) return
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.CloudDone, null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "YouTube Music · Synced",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            val subtitle = when {
                loading -> "Refreshing…"
                library.failureReason != null -> library.failureReason.orEmpty()
                library.likedSongs.isEmpty() && library.playlists.isEmpty() &&
                    library.albums.isEmpty() && library.artists.isEmpty() ->
                    "Nothing in your YouTube Music library yet."
                else -> "${library.playlists.size} playlists · " +
                    "${library.albums.size} albums · " +
                    "${library.artists.size} artists · " +
                    "${library.likedSongs.size} liked"
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRefresh, enabled = !loading) {
            if (loading) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.Refresh, "Refresh")
            }
        }
    }
}

@Composable
private fun YtPlaylistSection(
    title: String,
    playlists: List<YtmPlaylist>,
    onClick: (YtmPlaylist) -> Unit,
) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(playlists, key = { "yp_${it.id}" }) { pl ->
            Column(
                Modifier
                    .width(150.dp)
                    .clickable { onClick(pl) },
            ) {
                AsyncImage(
                    model = pl.thumbnail,
                    contentDescription = pl.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(150.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    pl.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                pl.subtitle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun YtArtistsSection(
    artists: List<YtmLibraryArtist>,
    onClick: (YtmLibraryArtist) -> Unit,
) {
    Text(
        "Subscribed artists",
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(artists, key = { "ya_${it.channelId}" }) { a ->
            Column(
                Modifier
                    .width(120.dp)
                    .clickable { onClick(a) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AsyncImage(
                    model = a.thumbnail,
                    contentDescription = a.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(100.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    a.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun YtSongsSection(
    title: String,
    songs: List<YtmSong>,
    onSongClick: (YtmSong) -> Unit,
) {
    var showAll by remember { mutableStateOf(false) }
    val displayed = if (showAll) songs else songs.take(5)

    Text(
        title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )

    Column {
        displayed.forEach { s ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = s.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onSongClick(s) },
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).clickable { onSongClick(s) }) {
                    Text(
                        s.title,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        s.artist,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                com.streamcloud.app.ui.components.SongRowMenu(song = s, onPlay = { onSongClick(s) })
            }
        }
        if (songs.size > 5) {
            TextButton(
                onClick = { showAll = !showAll },
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                Text(if (showAll) "Show less" else "View all ${songs.size} liked songs")
            }
        }
    }
}

@Composable
private fun CreatePlaylistTile(onClick: () -> Unit) {
    Column(
        modifier = Modifier.clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.Add,
                contentDescription = "Create new playlist",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp),
            )
        }
        Text(
            "New playlist",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "Add songs from anywhere",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SpotifyPlaylistTile(
    pl: com.streamcloud.app.data.spotify.SpotifyPlaylist,
    onClick: () -> Unit,
) {
    Column(Modifier.clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (!pl.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = pl.imageUrl,
                    contentDescription = pl.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Default.PlaylistPlay,
                    contentDescription = pl.name,
                    tint = androidx.compose.ui.graphics.Color(0xFF1DB954),
                    modifier = Modifier.size(48.dp),
                )
            }
            // Spotify green badge in top-right corner
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(androidx.compose.ui.graphics.Color(0xFF1DB954)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            pl.name,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "${pl.trackCount} songs",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun CreateLocalPlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create playlist") },
        text = {
            Column {
                Text(
                    "Give your playlist a name. You can add songs later from any track's 3-dot menu.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Playlist name") },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onCreate(name.trim()) },
                enabled = name.isNotBlank(),
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

