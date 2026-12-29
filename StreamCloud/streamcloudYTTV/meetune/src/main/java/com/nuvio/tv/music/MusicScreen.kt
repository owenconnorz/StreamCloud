package com.nuvio.tv.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.YtMusicRepository
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.nuvio.tv.youtube.YouTubeAccountViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One density scale for the whole Music section. */
private const val MUSIC_UI_SCALE = 0.88f

private data class MusicVideoRequest(val video: Song, val startPositionMs: Long)

/** A queue item that can open the full-screen video player instead of audio-only. */
private fun Song.hasMusicVideo(): Boolean =
    localUri == null &&
        !videoId.startsWith("local:") &&
        !videoId.startsWith("webdav:") &&
        !videoId.startsWith("navidrome:")

/**
 * The Music section: YouTube Music browsing, search and an audio-first player, in BitChord's
 * Apple-Music-inspired layout.
 *
 * Ported from BitChord (GPL-3.0); see the Credits section of the README.
 */
@Composable
fun MusicScreen(
    accountViewModel: YouTubeAccountViewModel,
    /** Back at the first screen, and the account panel's route back to the YouTube client. */
    onExit: () -> Unit,
    mobileMode: Boolean = false,
    viewModel: MusicViewModel = viewModel()
) {
    val state by viewModel.state.collectAsState()
    val playback by MusicPlayer.stableState.collectAsState()
    val liked by MusicLibrary.liked.collectAsState()
    val recents by MusicLibrary.recents.collectAsState()
    val playlists by MusicLibrary.playlists.collectAsState()
    val spotifySync by MusicSpotifyWebSync.state.collectAsState()
    val party by MusicPartyManager.state.collectAsState()
    val account by accountViewModel.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showNowPlaying by remember { mutableStateOf(false) }
    var musicVideo by remember { mutableStateOf<MusicVideoRequest?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    var showParty by remember { mutableStateOf(false) }
    var showWebDav by remember { mutableStateOf(false) }
    var showIntegrations by remember { mutableStateOf(false) }
    var showSources by remember { mutableStateOf(false) }
    var showNavidrome by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var lastAccountKey by remember { mutableStateOf<String?>(null) }
    var openPlaylistId by remember { mutableStateOf<String?>(null) }
    val topNavFocus = remember { FocusRequester() }
    val openPlaylist = playlists.firstOrNull { it.id == openPlaylistId }
    val view = LocalView.current

    // A TV treats a paused video surface as idle and starts its screensaver. Keep the window
    // awake while music is actually playing (or between tracks), while a party is waiting for
    // guests, and let it sleep again when playback stops or the Music section is left.
    val keepAwake = playback.isPlaying || playback.isBuffering || party.running
    DisposableEffect(keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }

    // Leaving the Music section stops the audio unless "Keep music playing" is on.
    DisposableEffect(Unit) {
        onDispose { MusicPlayer.onLeaveMusicScreen() }
    }

    // Leaving StreamCloud Music for the TV launcher (or another app) must not leave audio running.
    // Pause instead of stop so the queue and position survive for the next visit.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                val current = MusicPlayer.state.value
                if (!MusicSettings.keepPlayingWhileBrowsing.value &&
                    (current.isPlaying || current.isBuffering)
                ) {
                    MusicPlayer.pause()
                }
                MusicPlayer.persistNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        MusicPlayer.init(context)
        MusicLibrary.init(context)
        MusicDownloads.init(context)
    }

    LaunchedEffect(account.checked, account.signedIn, account.accountName, account.accounts) {
        if (!account.checked) return@LaunchedEffect
        val key = buildString {
            append(account.signedIn)
            append(':')
            append(account.accountName)
            account.accounts.firstOrNull { it.selected }?.let {
                append(':')
                append(it.id)
            }
        }
        if (key != lastAccountKey) {
            lastAccountKey = key
            viewModel.reloadForAccount()
        }
    }

    fun play(items: List<Song>, index: Int) {
        if (items.isEmpty()) return
        viewModel.play(items, index.coerceIn(0, items.lastIndex))
        showNowPlaying = true
    }

    fun openShelfItem(shelf: HomeShelf, index: Int) {
        val item = shelf.items.getOrNull(index) ?: return
        // Playlist/mix cards can carry a preview track. Open the playlist itself rather than
        // playing that one preview and leaving the rest of the mix behind.
        val playlistId = item.browseId?.takeIf {
            it.startsWith("account:playlist:") ||
                it.startsWith("VL") || it.startsWith("PL") || it.startsWith("OLAK5uy_") ||
                it.startsWith("RD") || it.startsWith("MPRE")
        }
        if (playlistId != null) {
            val isAlbum = playlistId.startsWith("MPRE")
            val detailId = if (playlistId.startsWith("account:") ||
                playlistId.startsWith("VL") || isAlbum
            ) {
                playlistId
            } else {
                "VL$playlistId"
            }
            viewModel.openDetail(
                browseId = detailId,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
                type = if (isAlbum) BrowseType.ALBUM else BrowseType.PLAYLIST
            )
        } else if (item.videoId != null) {
            viewModel.playShelfItem(shelf, index)
            showNowPlaying = true
        } else {
            item.browseId?.let { id ->
                viewModel.openDetail(
                    browseId = id,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = browseTypeOf(id)
                )
            }
        }
    }

    fun showVideoFor(song: Song, startMs: Long) {
        // A local track has no YouTube video; leave the video screen and let its audio play.
        if (!song.hasMusicVideo()) {
            musicVideo = null
            showNowPlaying = true
            return
        }
        scope.launch {
            val video = if (song.isVideo) song else withContext(Dispatchers.IO) {
                YtMusicRepository.resolveVideo(song) ?: song
            }
            musicVideo = MusicVideoRequest(video, startMs)
        }
    }

    fun skipVideo(direction: Int, auto: Boolean = false) {
        val s = MusicPlayer.state.value
        if (s.queue.isEmpty() || s.index !in s.queue.indices) return
        val target = when {
            direction > 0 && s.index < s.queue.lastIndex -> s.index + 1
            direction < 0 && s.index > 0 -> s.index - 1
            direction > 0 && s.repeatMode == RepeatMode.ALL -> 0
            direction < 0 && s.repeatMode == RepeatMode.ALL -> s.queue.lastIndex
            else -> null
        }
        if (target == null) {
            // End of the queue. Let the audio player do its usual autoplay/stop, then
            // hand back to Now Playing because there is no next video to show.
            if (auto && direction > 0) {
                MusicPlayer.next(auto = true)
                musicVideo = null
                showNowPlaying = true
            }
            return
        }
        val next = s.queue[target]
        // A local track has no video to open: start its audio and let showVideoFor
        // hand the screen back to Now Playing.
        MusicPlayer.jumpTo(target, play = !next.hasMusicVideo())
        MusicPlayer.state.value.song?.let { showVideoFor(it, 0L) }
    }

    fun selectVideoQueue(index: Int) {
        if (index !in MusicPlayer.state.value.queue.indices) return
        MusicPlayer.jumpTo(index, play = false)
        MusicPlayer.state.value.song?.let { showVideoFor(it, 0L) }
    }

    fun closeVideo(videoPositionMs: Long) {
        val request = musicVideo ?: return
        val mapped = MusicPlayer.audioPositionForVideo(request.video.videoId, videoPositionMs)
        musicVideo = null
        showNowPlaying = true
        MusicPlayer.jumpTo(MusicPlayer.state.value.index, mapped, play = true)
    }

    fun selectTab(tab: MusicTab) {
        openPlaylistId = null
        showIntegrations = false
        showWebDav = false
        showSources = false
        showNavidrome = false
        // Leave a mood/genre detail instead of keeping it as a hidden overlay that would
        // swallow the first Back press on the new tab.
        if (state.explore.selected != null) viewModel.closeMood()
        if (state.detail.open) viewModel.closeDetail()
        viewModel.selectTab(tab)
    }

    val musicOverlayOpen = showNowPlaying || state.detail.open ||
        state.explore.selected != null || openPlaylistId != null ||
        showSettings || showDownloads || showParty || showWebDav ||
        showIntegrations || showSources || showNavidrome || showAccount || musicVideo != null

    // Re-anchor focus to the selected top tab whenever the tab changes or an overlay closes.
    // Without this, tapping a tab (which does not move focus) or closing Integrations leaves
    // the remote with no focused control, and the next D-pad press lands somewhere random.
    LaunchedEffect(state.tab, musicOverlayOpen) {
        if (!musicOverlayOpen) {
            kotlinx.coroutines.delay(250)
            runCatching { topNavFocus.requestFocus() }
        }
    }

    BackHandler(
        enabled = showNowPlaying || state.detail.open ||
            state.explore.selected != null || openPlaylistId != null
    ) {
        when {
            showNowPlaying -> showNowPlaying = false
            state.detail.open -> viewModel.closeDetail()
            openPlaylistId != null -> openPlaylistId = null
            else -> viewModel.closeMood()
        }
    }

    // At its root, Back returns to the YouTube host. Overlays keep their own Back handling.
    BackHandler(enabled = !musicOverlayOpen, onBack = onExit)

    // The first lookup after a start also wakes the engine, some seconds of it: done now, for the song kept from last
    // time or the first one Home offers
    LaunchedEffect(state.home.shelves.isNotEmpty()) {
        val song = playback.song
        if (song == null) {
            MusicPlayer.preload(state.home.shelves.firstNotNullOfOrNull { shelf -> shelf.items.firstNotNullOfOrNull { it.videoId } })
        } else if (song.localUri == null) {
            MusicPlayer.preload(song.videoId)
        }
    }

    MusicTintLoader()
    MusicTextTheme {
        Column(
            Modifier
                .fillMaxSize()
                .musicPage()
        ) {
            if (mobileMode) {
                Row(
                    Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MusicBrand(
                        name = account.accountName,
                        picture = account.accounts.firstOrNull { it.selected }?.avatar,
                        onOpenAccount = { showAccount = true },
                        onOpenSettings = { showSettings = true },
                        onExit = onExit,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = stringResource(R.string.music_sidebar_party),
                        color = MusicPalette.accentTeal,
                        fontSize = 11.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { showParty = true }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    )
                    Text(
                        text = stringResource(R.string.music_sidebar_integrations),
                        color = MusicPalette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                showIntegrations = true
                                showWebDav = false
                                showNavidrome = false
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp)
                    )
                }
            } else {
                MusicTopNavigation(
                    selectedTab = state.tab,
                    onTabSelected = ::selectTab,
                    playback = playback,
                    accountName = account.accountName,
                    accountAvatar = account.accounts.firstOrNull { it.selected }?.avatar,
                    partyRunning = party.running,
                    onOpenNowPlaying = { showNowPlaying = true },
                    onOpenAccount = { showAccount = true },
                    onOpenSettings = { showSettings = true },
                    onExit = onExit,
                    onOpenParty = { showParty = true },
                    onOpenIntegrations = {
                        showIntegrations = true
                        showWebDav = false
                        showNavidrome = false
                    },
                    initialFocus = topNavFocus
                )
            }
            if (playback.error != null && playback.song == null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 26.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x33FF6B6B))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = playback.error.orEmpty(),
                        color = MusicPalette.error,
                        fontSize = 13.sp
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    showWebDav -> MusicWebDavScreen(
                        onClose = {
                            showWebDav = false
                            showIntegrations = true
                        },
                        onPlay = { songs, index ->
                            showWebDav = false
                            showIntegrations = false
                            MusicPlayer.playQueue(songs, index)
                            showNowPlaying = true
                        }
                    )
                    showNavidrome -> MusicNavidromeScreen(
                        onClose = {
                            showNavidrome = false
                            showIntegrations = true
                        },
                        onPlay = { songs, index ->
                            showNavidrome = false
                            showIntegrations = false
                            MusicPlayer.playQueue(songs, index)
                            showNowPlaying = true
                        }
                    )
                    showSources -> MusicSourcesScreen(
                        onClose = {
                            showSources = false
                            showIntegrations = true
                        }
                    )
                    showIntegrations -> MusicIntegrationsScreen(
                        onClose = { showIntegrations = false },
                        onOpenWebDav = {
                            showIntegrations = false
                            showWebDav = true
                        },
                        onOpenNavidrome = {
                            showIntegrations = false
                            showNavidrome = true
                        },
                        onOpenSources = {
                            showIntegrations = false
                            showSources = true
                        }
                    )
                    state.detail.open -> MusicDetailScreen(
                        state = state.detail,
                        onBack = viewModel::closeDetail,
                        onPlay = { index ->
                            viewModel.playDetail(index)
                            showNowPlaying = true
                        },
                        onRetry = {
                            val detail = state.detail
                            viewModel.openDetail(
                                browseId = detail.browseId,
                                title = detail.title,
                                subtitle = detail.subtitle,
                                thumbnailUrl = detail.thumbnailUrl,
                                type = detail.type
                            )
                        },
                        onShelfItemClick = ::openShelfItem,
                        onLoadMore = viewModel::loadMoreDetail
                    )
                    state.tab == MusicTab.HOME -> MusicHomeScreen(
                        state = state.home,
                        onShelfItemClick = ::openShelfItem,
                        onHeroDetails = { item ->
                            item.browseId?.let { id ->
                                viewModel.openDetail(
                                    browseId = id,
                                    title = item.title,
                                    subtitle = item.subtitle,
                                    thumbnailUrl = item.thumbnailUrl,
                                    type = browseTypeOf(id)
                                )
                            }
                        },
                        onLoadMore = viewModel::loadMoreHome,
                        onRetry = viewModel::loadHome,
                        recentSongs = recents.map { it.toSong() },
                        localPlaylists = playlists,
                        accountPlaylists = state.accountLibrary.playlists,
                        onPlayCurated = { songs, index -> play(songs, index) },
                        onPlayMix = { mix -> play(mix.tracks, 0) },
                        onOpenLocalPlaylist = { playlist ->
                            openPlaylistId = playlist.id
                            viewModel.selectTab(MusicTab.LIBRARY)
                        },
                        onOpenAccountPlaylist = { playlist ->
                            viewModel.openDetail(
                                browseId = "account:playlist:${playlist.id}",
                                title = playlist.title,
                                subtitle = context.getString(R.string.music_screen_playlist),
                                thumbnailUrl = playlist.thumbnailUrl,
                                type = BrowseType.PLAYLIST
                            )
                        },
                        mobileMode = mobileMode
                    )
                    state.tab == MusicTab.DISCOVER -> MusicDiscoverScreen(
                        curation = state.home.curation,
                        loading = state.home.curationLoading,
                        onPlaySongs = { songs, index -> play(songs, index) },
                        onOpenRelease = { release ->
                            viewModel.openDetail(
                                browseId = release.browseId,
                                title = release.title,
                                subtitle = release.artist,
                                thumbnailUrl = release.thumbnailUrl,
                                type = BrowseType.ALBUM
                            )
                        },
                        onOpenArtist = { artist ->
                            viewModel.openDetail(
                                browseId = artist.browseId,
                                title = artist.name,
                                subtitle = context.getString(R.string.music_p2_artist),
                                thumbnailUrl = artist.thumbnailUrl,
                                type = BrowseType.ARTIST
                            )
                        }
                    )
                    state.tab == MusicTab.EXPLORE -> MusicExploreScreen(
                        state = state.explore,
                        onMoodClick = viewModel::openMood,
                        onMoodBack = viewModel::closeMood,
                        onShelfItemClick = ::openShelfItem,
                        onPlayShelfItem = { shelf, index ->
                            viewModel.playShelfItem(shelf, index)
                            showNowPlaying = true
                        },
                        onRetry = viewModel::loadExplore
                    )
                    state.tab == MusicTab.LIBRARY && openPlaylist != null ->
                        MusicLocalPlaylistScreen(
                            playlist = openPlaylist,
                            onBack = { openPlaylistId = null },
                            onPlay = { index ->
                                play(openPlaylist.songs.map { it.toSong() }, index)
                            },
                            onDelete = {
                                MusicLibrary.deletePlaylist(openPlaylist.id)
                                openPlaylistId = null
                            }
                        )
                    state.tab == MusicTab.LIBRARY -> MusicLibraryScreen(
                        liked = liked.map { it.toSong() },
                        recents = recents.map { it.toSong() },
                        playlists = playlists,
                        accountName = account.accountName,
                        accountLiked = state.accountLibrary.liked,
                        accountPlaylists = state.accountLibrary.playlists,
                        accountLoading = state.accountLibrary.loading,
                        onRefreshAccount = viewModel::refreshAccountLibrary,
                        onSignIn = {
                            showAccount = true
                        },
                        onManageAccount = { showAccount = true },
                        onPlayAccountLiked = { index ->
                            play(state.accountLibrary.liked, index)
                        },
                        onOpenAccountPlaylist = { playlist ->
                            viewModel.openDetail(
                                browseId = "account:playlist:${playlist.id}",
                                title = playlist.title,
                                subtitle = context.getString(R.string.music_screen_youtube_account),
                                thumbnailUrl = playlist.thumbnailUrl,
                                type = BrowseType.PLAYLIST
                            )
                        },
                        onCreatePlaylist = {
                            val created = MusicLibrary.createPlaylist()
                            openPlaylistId = created.id
                        },
                        onPlayLiked = { index ->
                            play(liked.map { it.toSong() }, index)
                        },
                        onPlayRecents = { index ->
                            play(recents.map { it.toSong() }, index)
                        },
                        onOpenPlaylist = { playlist -> openPlaylistId = playlist.id },
                        onOpenDownloads = { showDownloads = true },
                        onPlayDownloaded = { songs, index -> play(songs, index) },
                        mobileMode = mobileMode
                    )
                    state.tab == MusicTab.LOCAL -> MusicLocalScreen(
                        onPlay = { songs, index -> play(songs, index) }
                    )
                    else -> MusicSearchScreen(
                        state = state.search,
                        onQueryChange = viewModel::onSearchQueryChanged,
                        onSubmit = { query ->
                            viewModel.submitSearch(query)
                        },
                        onFilterChange = viewModel::setSearchFilter,
                        onTrackClick = { song ->
                            val songs = state.search.songs
                            val index = songs.indexOfFirst { it.videoId == song.videoId }
                                .coerceAtLeast(0)
                            play(songs, index)
                        },
                        onBrowseClick = { item ->
                            viewModel.openDetail(
                                browseId = item.browseId,
                                title = item.title,
                                subtitle = item.subtitle,
                                thumbnailUrl = item.thumbnailUrl,
                                type = item.type
                            )
                        },
                        onLoadMore = viewModel::loadMoreSearch
                    )
                }
                if (spotifySync.busy) {
                    Row(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(24.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MusicPalette.surfaceRaised)
                            .border(1.dp, MusicPalette.accent, RoundedCornerShape(50))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MusicPalette.accent
                        )
                        Text(
                            text = spotifySync.progress ?: stringResource(R.string.music_spotify_syncing),
                            color = MusicPalette.text,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 380.dp)
                        )
                    }
                }
            }
            if (mobileMode) {
                if (playback.song != null) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MusicPalette.surfaceRaised)
                            .clickable { showNowPlaying = true }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MusicArtwork(
                            url = playback.song?.thumbnailUrl,
                            modifier = Modifier.size(42.dp),
                            cornerRadius = 8.dp,
                            iconSize = 18.dp,
                            artworkPx = 240
                        )
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(
                                playback.song?.title.orEmpty(),
                                color = MusicPalette.text,
                                fontSize = 12.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                playback.song?.artist.orEmpty(),
                                color = MusicPalette.textSecondary,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        androidx.tv.material3.Icon(
                            if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (playback.isPlaying) "Pause" else "Play",
                            tint = MusicPalette.text,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { MusicPlayer.toggle() }
                                .padding(10.dp)
                        )
                    }
                }
                MobileMusicNavigation(
                    selectedTab = state.tab,
                    onTabSelected = ::selectTab
                )
            }
        }
    }

    if (showNowPlaying) {
        MusicOverlayDialog(onDismiss = { showNowPlaying = false }) {
            MusicNowPlayingScreen(
                onClose = { showNowPlaying = false },
                onOpenSettings = { showSettings = true },
                onOpenMusicVideo = { video, startPositionMs ->
                    MusicPlayer.pause()
                    musicVideo = MusicVideoRequest(video, startPositionMs)
                    showNowPlaying = false
                },
                onOpenArtist = { song ->
                    viewModel.openArtist(song) { showNowPlaying = false }
                },
                onOpenAlbum = { song ->
                    viewModel.openAlbum(song) { showNowPlaying = false }
                }
            )
        }
    }

    musicVideo?.let { request ->
        MusicOverlayDialog(dim = false, onDismiss = {
            musicVideo = null
            showNowPlaying = true
            if (!MusicPlayer.state.value.isPlaying) MusicPlayer.toggle()
        }) {
            MusicVideoPlayerScreen(
                video = request.video,
                startPositionMs = request.startPositionMs,
                onClose = ::closeVideo,
                onSkip = { skipVideo(it) },
                onSelectQueue = ::selectVideoQueue,
                onEnded = { skipVideo(1, auto = true) }
            )
        }
    }

    if (showSettings) {
        MusicOverlayDialog(onDismiss = { showSettings = false }) {
            MusicSettingsScreen(onClose = { showSettings = false })
        }
    }

    if (showDownloads) {
        MusicOverlayDialog(onDismiss = { showDownloads = false }) {
            MusicDownloadsScreen(
                onClose = { showDownloads = false },
                onPlay = { songs, index ->
                    showDownloads = false
                    MusicPlayer.playQueue(songs, index)
                    showNowPlaying = true
                }
            )
        }
    }

    if (showParty) {
        MusicOverlayDialog(onDismiss = { showParty = false }) {
            MusicPartyScreen(onClose = { showParty = false })
        }
    }

    if (showAccount) {
        MusicOverlayDialog(onDismiss = { showAccount = false }) {
            MusicAccountScreen(
                onSignedIn = accountViewModel::useLast,
                onSignOut = { accountViewModel.use(null) },
                account = account,
                onClose = { showAccount = false },
                onReturnToYouTube = onExit
            )
        }
    }
}

@Composable
internal fun MusicTextTheme(content: @Composable () -> Unit) {
    val base = LocalTextStyle.current
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalTextStyle provides base.copy(fontFamily = MusicSans),
        // Music is a dense, editorial section; the TV UI reads better slightly tighter than
        // the host shell. One scale here keeps every screen, row and overlay consistent.
        LocalDensity provides Density(
            density = density.density * MUSIC_UI_SCALE,
            fontScale = density.fontScale
        )
    ) {
        content()
    }
}

@Composable
private fun MusicOverlayDialog(
    /** False for a video: a running picture is never dimmed. */
    dim: Boolean = true,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        MusicTextTheme {
            // (a panel is a window of its own: its presses, touches and veil are its own too)
            Box(Modifier.fillMaxSize().onPreviewKeyEvent { MusicDim.press(); false }.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        MusicDim.press()
                    }
                }
            }) {
                content()
                if (dim) MusicDim.Veil()
            }
        }
    }
}

@Composable
private fun MusicTopNavigation(
    selectedTab: MusicTab,
    onTabSelected: (MusicTab) -> Unit,
    playback: MusicPlayer.State,
    accountName: String?,
    accountAvatar: String?,
    partyRunning: Boolean,
    onOpenNowPlaying: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onExit: () -> Unit,
    onOpenParty: () -> Unit,
    onOpenIntegrations: () -> Unit,
    initialFocus: FocusRequester
) {
    // One line of pills as high as each other: the tabs beside the logo, the time in the corner and the
    // playing song beside it, in the room left
    Row(
        Modifier
            .fillMaxWidth()
            .height(76.dp)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MusicBrand(
            name = accountName,
            picture = accountAvatar,
            onOpenAccount = onOpenAccount,
            onOpenSettings = onOpenSettings,
            onExit = onExit
        )
        Spacer(Modifier.width(22.dp))
        MusicNavigationPill(
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            partyRunning = partyRunning,
            onOpenParty = onOpenParty,
            onOpenIntegrations = onOpenIntegrations,
            initialFocus = initialFocus
        )
        Box(Modifier.weight(1f).padding(start = 12.dp, end = 10.dp), contentAlignment = Alignment.CenterEnd) {
            if (playback.song != null) {
                NowPlayingChip(
                    playback = playback,
                    onClick = onOpenNowPlaying
                )
            }
        }
        MusicClock()
    }
}

@Composable
private fun MusicNavigationPill(
    selectedTab: MusicTab,
    onTabSelected: (MusicTab) -> Unit,
    partyRunning: Boolean,
    onOpenParty: () -> Unit,
    onOpenIntegrations: () -> Unit,
    initialFocus: FocusRequester,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .height(40.dp)
            .musicPill()
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        MusicTopNavItem(
            label = stringResource(R.string.music_tab_home),
            selected = selectedTab == MusicTab.HOME,
            modifier = if (selectedTab == MusicTab.HOME) {
                Modifier.focusRequester(initialFocus)
            } else {
                Modifier
            },
            onClick = { onTabSelected(MusicTab.HOME) }
        )
        MusicTopNavItem(
            label = stringResource(R.string.music_tab_discover),
            selected = selectedTab == MusicTab.DISCOVER,
            modifier = if (selectedTab == MusicTab.DISCOVER) {
                Modifier.focusRequester(initialFocus)
            } else {
                Modifier
            },
            onClick = { onTabSelected(MusicTab.DISCOVER) }
        )
        MusicTopNavItem(
            label = stringResource(R.string.music_tab_explore),
            selected = selectedTab == MusicTab.EXPLORE,
            modifier = if (selectedTab == MusicTab.EXPLORE) {
                Modifier.focusRequester(initialFocus)
            } else {
                Modifier
            },
            onClick = { onTabSelected(MusicTab.EXPLORE) }
        )
        MusicTopNavItem(
            label = stringResource(R.string.music_tab_library),
            selected = selectedTab == MusicTab.LIBRARY,
            modifier = if (selectedTab == MusicTab.LIBRARY) {
                Modifier.focusRequester(initialFocus)
            } else {
                Modifier
            },
            onClick = { onTabSelected(MusicTab.LIBRARY) }
        )
        MusicTopNavItem(
            label = stringResource(R.string.music_tab_local),
            selected = selectedTab == MusicTab.LOCAL,
            modifier = if (selectedTab == MusicTab.LOCAL) {
                Modifier.focusRequester(initialFocus)
            } else {
                Modifier
            },
            onClick = { onTabSelected(MusicTab.LOCAL) }
        )
        MusicTopNavItem(
            label = stringResource(R.string.music_tab_search),
            selected = selectedTab == MusicTab.SEARCH,
            modifier = if (selectedTab == MusicTab.SEARCH) {
                Modifier.focusRequester(initialFocus)
            } else {
                Modifier
            },
            onClick = { onTabSelected(MusicTab.SEARCH) }
        )
        MusicTopNavItem(
            label = stringResource(R.string.music_sidebar_party),
            selected = false,
            live = partyRunning,
            onClick = onOpenParty
        )
        MusicTopNavItem(
            label = stringResource(R.string.music_sidebar_integrations),
            selected = false,
            onClick = onOpenIntegrations
        )
    }
}

@Composable
private fun MobileMusicNavigation(
    selectedTab: MusicTab,
    onTabSelected: (MusicTab) -> Unit
) {
    val tabs = listOf(
        MusicTab.HOME to R.string.music_tab_home,
        MusicTab.DISCOVER to R.string.music_tab_discover,
        MusicTab.EXPLORE to R.string.music_tab_explore,
        MusicTab.LIBRARY to R.string.music_tab_library,
        MusicTab.LOCAL to R.string.music_tab_local,
        MusicTab.SEARCH to R.string.music_tab_search
    )
    Row(
        Modifier
            .fillMaxWidth()
            .background(MusicPalette.surface)
            .padding(horizontal = 3.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { (tab, label) ->
            val selected = tab == selectedTab
            Box(
                Modifier
                    .weight(1f)
                    .height(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) MusicPalette.surfaceRaised else Color.Transparent)
                    .clickable { onTabSelected(tab) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(label),
                    color = if (selected) MusicPalette.accent else MusicPalette.textMuted,
                    fontSize = 9.sp,
                    fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.Bold
                    else androidx.compose.ui.text.font.FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MusicTopNavItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    live: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .height(32.dp)
            .clip(shape)
            .background(
                when {
                    selected -> MusicPalette.ink
                    focused -> MusicPalette.surfaceFocused
                    else -> Color.Transparent
                }
            )
            .border(
                width = 2.dp,
                color = when {
                    focused && selected -> MusicPalette.accent
                    focused -> MusicPalette.ink
                    else -> Color.Transparent
                },
                shape = shape
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (live) {
            Box(
                Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(MusicPalette.accentTeal)
            )
        }
        Text(
            text = label,
            color = when {
                selected -> MusicPalette.background
                focused -> MusicPalette.text
                else -> MusicPalette.textSecondary
            },
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun NowPlayingChip(
    playback: MusicPlayer.State,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .widthIn(max = 185.dp)
            .fillMaxWidth()
            .height(40.dp)
            .musicPill()
            .then(if (focused) Modifier.border(2.dp, MusicPalette.ink, RoundedCornerShape(50)) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(start = 6.dp, end = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MusicArtwork(
            url = playback.song?.thumbnailUrl,
            modifier = Modifier.size(28.dp),
            cornerRadius = 14.dp,
            iconSize = 10.dp,
            artworkPx = 180
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = playback.song?.title.orEmpty(),
                color = MusicPalette.text,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = playback.song?.artist.orEmpty(),
                color = MusicPalette.textSecondary,
                fontSize = 9.sp,
                lineHeight = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (playback.isBuffering) {
            CircularProgressIndicator(Modifier.size(13.dp), color = MusicPalette.accent, strokeWidth = 2.dp)
        } else {
            MusicPlayingIndicator(
                playing = playback.isPlaying,
                modifier = Modifier.width(13.dp)
            )
        }
    }
}

/** The browse id prefixes YouTube Music uses, for cards that don't carry a type. */
private fun browseTypeOf(browseId: String): BrowseType = when {
    browseId.startsWith("MPREb") -> BrowseType.ALBUM
    browseId.startsWith("UC") -> BrowseType.ARTIST
    browseId.startsWith("VL") || browseId.startsWith("PL") ||
        browseId.startsWith("OLAK5uy_") -> BrowseType.PLAYLIST
    else -> BrowseType.OTHER
}
