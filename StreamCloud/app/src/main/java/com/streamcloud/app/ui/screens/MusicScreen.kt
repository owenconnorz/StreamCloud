package com.streamcloud.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.util.UnstableApi
import android.net.Uri
import coil.compose.AsyncImage
import com.streamcloud.app.audio.PlaybackBus
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.audio.DjNarrator
import com.streamcloud.app.audio.DjVoicePreset
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.ytmusic.HomeSection
import com.streamcloud.app.data.ytmusic.MoodChip
import com.streamcloud.app.data.ytmusic.YtmPlaylist
import com.streamcloud.app.data.ytmusic.YtmSong
import com.streamcloud.app.ui.viewmodel.DjSession
import com.streamcloud.app.ui.viewmodel.DjViewModel
import com.streamcloud.app.ui.theme.tvFocusBorder
import com.streamcloud.app.ui.theme.tvFocusGroup
import com.streamcloud.app.ui.components.MusicSectionArrowButton
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.ui.theme.rememberBannerPalette
import com.streamcloud.app.ui.viewmodel.MusicViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlin.random.Random

internal fun musicMediaIdsMatch(first: String?, second: String?): Boolean {
    if (first.isNullOrBlank() || second.isNullOrBlank()) return false
    if (first == second) return true
    return musicVideoId(first) != null && musicVideoId(first) == musicVideoId(second)
}

private fun musicVideoId(value: String): String? {
    val trimmed = value.trim()
    Uri.parse(trimmed).getQueryParameter("v")?.takeIf { it.isNotBlank() }?.let { return it }
    Regex("""(?:[?&]v=|youtu\.be/|/(?:shorts|embed)/)([A-Za-z0-9_-]{11})""")
        .find(trimmed)
        ?.groupValues
        ?.getOrNull(1)
        ?.let { return it }
    return trimmed.takeIf { it.matches(Regex("""[A-Za-z0-9_-]{11}""")) }
}

private val SUGGESTIONS = listOf(
    "Top hits 2026", "Lo-fi beats", "Chill", "Workout",
    "Throwback", "K-pop", "Hip hop", "Jazz", "EDM", "Acoustic"
)

private val DEFAULT_MUSIC_QUICK_CHIPS = listOf(
    "Podcast", "Relax", "Workout", "Focus", "Sleep", "Party", "Chill",
).map { MoodChip(label = it, params = null) }

internal fun buildMusicQuickChips(remoteChips: List<MoodChip>): List<MoodChip> =
    (remoteChips + DEFAULT_MUSIC_QUICK_CHIPS)
        .filter { it.label.isNotBlank() }
        .distinctBy { it.label.trim().lowercase() }
        .take(8)

internal fun buildCombinedMusicSuggestions(quickChips: List<MoodChip>): List<String> =
    (quickChips.map { it.label } + SUGGESTIONS)
        .filter { it.isNotBlank() }
        .distinctBy { it.trim().lowercase() }

private const val DJ_EXTENSION_TRIGGER_COUNT = 6
private const val MUSIC_SPEED_DIAL_PAGE_SIZE = 9
private const val MUSIC_SPEED_DIAL_MAX_ITEMS = MUSIC_SPEED_DIAL_PAGE_SIZE * 3

private data class PendingDjAnnouncement(
    val session: DjSession,
    val announcement: String,
    val pausePlayback: Boolean,
)

internal sealed interface MusicSpeedDialEntry {
    val key: String

    data class Playlist(val value: YtmPlaylist) : MusicSpeedDialEntry {
        override val key: String = "playlist:${value.id}"
    }

    data class Song(val value: YtmSong) : MusicSpeedDialEntry {
        override val key: String = "song:${value.videoId}"
    }

    object Shuffle : MusicSpeedDialEntry {
        override val key: String = "music_speed_dial_shuffle"
    }
}

internal fun buildMusicSpeedDial(
    pinnedSongs: List<YtmSong>,
    sections: List<HomeSection>,
): List<MusicSpeedDialEntry> {
    if (pinnedSongs.isNotEmpty()) {
        return pinnedSongs
            .take(MUSIC_SPEED_DIAL_MAX_ITEMS)
            .map { MusicSpeedDialEntry.Song(it) }
    }

    val playlists = sections
        .filterIsInstance<HomeSection.PlaylistRail>()
        .flatMap { it.items }
        .distinctBy { it.id }
        .take(9)
        .map { MusicSpeedDialEntry.Playlist(it) }
    val songs = sections
        .filterIsInstance<HomeSection.SongRail>()
        .flatMap { it.items }
        .distinctBy { it.videoId }
        .take(18)
        .map { MusicSpeedDialEntry.Song(it) }

    return (playlists + songs).take(MUSIC_SPEED_DIAL_MAX_ITEMS)
}

internal fun buildMusicSpeedDialPages(
    entries: List<MusicSpeedDialEntry>,
    includeShuffle: Boolean = true,
): List<List<MusicSpeedDialEntry?>> {
    if (entries.isEmpty()) return emptyList()
    if (!includeShuffle) {
        return entries.chunked(MUSIC_SPEED_DIAL_PAGE_SIZE).map { page ->
            page.map<MusicSpeedDialEntry, MusicSpeedDialEntry?> { it }
        }
    }

    val firstPage = buildList<MusicSpeedDialEntry?> {
        entries.take(MUSIC_SPEED_DIAL_PAGE_SIZE - 1).forEach { add(it) }
        repeat(MUSIC_SPEED_DIAL_PAGE_SIZE - 1 - size) { add(null) }
        add(MusicSpeedDialEntry.Shuffle)
    }
    val remainingPages = entries
        .drop(MUSIC_SPEED_DIAL_PAGE_SIZE - 1)
        .chunked(MUSIC_SPEED_DIAL_PAGE_SIZE)
        .map { page -> page.map<MusicSpeedDialEntry, MusicSpeedDialEntry?> { it } }
    return listOf(firstPage) + remainingPages
}

internal fun buildRandomSpeedDialQueue(
    songs: List<YtmSong>,
    random: Random = Random.Default,
): List<YtmSong> =
    songs
        .filter { it.videoId.isNotBlank() }
        .distinctBy { it.videoId }
        .shuffled(random)

private fun YtmPlaylist.asStandaloneSong(): YtmSong =
    YtmSong(
        videoId = id,
        title = title,
        artist = subtitle.orEmpty(),
        album = null,
        thumbnail = thumbnail,
        durationSeconds = null,
        isVideo = isVideo,
    )

internal fun buildMusicSpeedDialSongs(entries: List<MusicSpeedDialEntry>): List<YtmSong> =
    entries
        .mapNotNull { entry ->
            when (entry) {
                is MusicSpeedDialEntry.Song -> entry.value
                is MusicSpeedDialEntry.Playlist ->
                    entry.value.takeIf { it.isVideo || it.isTrack }?.asStandaloneSong()
                MusicSpeedDialEntry.Shuffle -> null
            }
        }
        .filter { it.videoId.isNotBlank() }
        .distinctBy { it.videoId }

private fun YtTrack.matchesDjMediaId(mediaId: String): Boolean {
    if (url == mediaId) return true
    val trackVideoId = url.substringAfter("v=", "").substringBefore("&")
    val mediaVideoId = mediaId.substringAfter("v=", "").substringBefore("&")
    return trackVideoId.length == 11 && trackVideoId == mediaVideoId
}

private fun YtTrack.toDjYtmSong(): YtmSong =
    YtmSong(
        videoId = musicVideoId(url) ?: url,
        title = title,
        artist = uploader,
        album = null,
        thumbnail = thumbnail,
        durationSeconds = durationSec,
        isVideo = isVideo,
    )

private fun buildDjFollowUpAnnouncement(
    previousTrack: YtTrack,
    currentTrack: YtTrack,
    announcementNumber: Int,
): String {
    val previous = "${previousTrack.title} by ${previousTrack.uploader}"
    val current = "${currentTrack.title} by ${currentTrack.uploader}"
    return when ((announcementNumber - 1) % 3) {
        0 -> "That was $previous. Coming up next is $current."
        1 -> "You are settling into the mix nicely. Up next, $current."
        else -> "Keeping the mood moving with $current, following $previous."
    }
}

private fun djAnnouncementInterval(announcementNumber: Int): Int =
    if (announcementNumber % 2 == 0) 2 else 3

@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
fun YouTubeMusicHome(
    onArtistClick: (url: String, thumbnail: String?) -> Unit = { _, _ -> },
    onOpenPlaylist: (id: String, title: String, thumbnail: String?) -> Unit = { _, _, _ -> },
    onProfileClick: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onSearchWithQuery: (String) -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    tvNavFocusRequester: FocusRequester? = null,
    providerPickerContent: (@Composable () -> Unit)? = null,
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
    val nowPlayingMediaId by PlaybackBus.nowPlayingMediaId.collectAsState()
    val playbackIsPlaying by PlaybackBus.isPlaying.collectAsState()
    var query by remember { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }
    var showDj by remember { mutableStateOf(false) }
    var showAccountMenu by remember { mutableStateOf(false) }
    var djRequest by remember { mutableStateOf("") }
    var djStarting by remember { mutableStateOf(false) }
    var djQuickMixLoading by remember { mutableStateOf(false) }
    val dlScope = rememberCoroutineScope()
    val settings = services.settings
    val ytMusicUserName by settings.ytMusicUserName.collectAsState(initial = "")
    val ytMusicUserAvatar by settings.ytMusicUserAvatar.collectAsState(initial = "")
    val ytMusicCookie by settings.ytMusicCookie.collectAsState(initial = "")
    val ytMusicAccounts by settings.ytMusicAccounts.collectAsState(initial = emptyList())
    val activeYtMusicAccountId by settings.activeYtMusicAccountId.collectAsState(initial = null)
    val speedDial by settings.musicSpeedDial.collectAsState(initial = emptyList())
    val speedDialEntries = remember(speedDial, state.ytHome.sections) {
        buildMusicSpeedDial(speedDial, state.ytHome.sections)
    }
    val speedDialSongs = remember(speedDialEntries) {
        buildMusicSpeedDialSongs(speedDialEntries)
    }
    val speedDialPages = remember(speedDialEntries, speedDialSongs) {
        buildMusicSpeedDialPages(
            speedDialEntries,
            includeShuffle = speedDialSongs.isNotEmpty(),
        )
    }
    val speedDialPagerState = rememberPagerState(
        pageCount = { speedDialPages.size.coerceAtLeast(1) },
    )
    val homeListState = rememberLazyListState()
    val homeArrowRequests = remember { mutableStateMapOf<String, Int>() }
    fun requestHomeShelfEnd(key: String) {
        homeArrowRequests[key] = (homeArrowRequests[key] ?: 0) + 1
    }
    fun openPlaylistOrPlay(item: YtmPlaylist) {
        if (item.isVideo || item.isTrack) {
            dlScope.launch {
                runCatching {
                    com.streamcloud.app.data.ytmusic.YtPlayback.playPlaylist(
                        context,
                        listOf(item.asStandaloneSong()),
                        0,
                    )
                }
            }
        } else {
            onOpenPlaylist(item.id, item.title, item.thumbnail)
        }
    }
    val djViewModel: DjViewModel = viewModel(
        key = "dj-$storageScopeKey",
        factory = DjViewModel.factory(context),
    )
    val djState by djViewModel.state.collectAsState()
    val djVoicePresetName by settings.djVoicePreset.collectAsState(initial = DjVoicePreset.BrightHost.name)
    val djVoicePreset = remember(djVoicePresetName) {
        DjVoicePreset.entries.firstOrNull { it.name == djVoicePresetName } ?: DjVoicePreset.BrightHost
    }
    val djNarrator = remember(context) { DjNarrator(context.applicationContext) }
    val quickChips = remember(state.ytHome.sections) {
        buildMusicQuickChips(
            state.ytHome.sections
                .filterIsInstance<HomeSection.MoodChips>()
                .flatMap { it.chips },
        )
    }
    DisposableEffect(djNarrator) {
        onDispose { djNarrator.close() }
    }



    var player by remember { mutableStateOf<androidx.media3.common.Player?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var activeQueueSignature by remember { mutableStateOf<List<String>?>(null) }
    var activeQueueIndex by remember { mutableIntStateOf(-1) }
    var activeDjSession by remember { mutableStateOf<DjSession?>(null) }
    var djSessionGeneration by remember { mutableIntStateOf(0) }
    var djQueueInstalled by remember { mutableStateOf(false) }
    var djExtensionInProgress by remember { mutableStateOf(false) }
    var djTracksSinceAnnouncement by remember { mutableIntStateOf(0) }
    var djAnnouncementNumber by remember { mutableIntStateOf(0) }
    var lastDjTrack by remember { mutableStateOf<YtTrack?>(null) }
    var djAnnouncementInProgress by remember { mutableStateOf(false) }
    var djPauseCommandPending by remember { mutableStateOf(false) }
    var djResumeAfterAnnouncement by remember { mutableStateOf(false) }
    var pendingDjAnnouncement by remember { mutableStateOf<PendingDjAnnouncement?>(null) }
    val currentDjSession = rememberUpdatedState(activeDjSession)
    val currentDjVoicePreset = rememberUpdatedState(djVoicePreset)

    fun cancelDjAnnouncement() {
        // This also cancels an initial introduction. It is safe when nothing is speaking and
        // prevents a stale TTS completion from replacing playback after the user chooses a track.
        djNarrator.cancel()
        djAnnouncementInProgress = false
        djPauseCommandPending = false
        djResumeAfterAnnouncement = false
        pendingDjAnnouncement = null
    }

    fun endDjSession() {
        cancelDjAnnouncement()
        djStarting = false
        djSessionGeneration += 1
        djQueueInstalled = false
        djExtensionInProgress = false
        activeDjSession = null
        djTracksSinceAnnouncement = 0
        lastDjTrack = null
    }

    LaunchedEffect(Unit) {
        try {
            val controller = com.streamcloud.app.audio.MusicController.get(context.applicationContext)
            fun startPendingDjAnnouncement() {
                val pending = pendingDjAnnouncement ?: return
                if (
                    djAnnouncementInProgress ||
                    currentDjSession.value != pending.session
                ) {
                    return
                }
                if (
                    !pending.pausePlayback &&
                    (!controller.playWhenReady || controller.playbackState != Player.STATE_READY)
                ) {
                    return
                }
                if (pending.pausePlayback && !controller.playWhenReady) {
                    pendingDjAnnouncement = null
                    return
                }
                pendingDjAnnouncement = null
                val shouldResume = pending.pausePlayback && controller.playWhenReady
                djAnnouncementInProgress = true
                djPauseCommandPending = pending.pausePlayback
                djResumeAfterAnnouncement = shouldResume
                if (pending.pausePlayback) controller.pause()
                val willSpeak = djNarrator.speak(
                    pending.announcement,
                    currentDjVoicePreset.value,
                ) {
                    val resumePlayback = djAnnouncementInProgress &&
                        djResumeAfterAnnouncement &&
                        currentDjSession.value == pending.session
                    djAnnouncementInProgress = false
                    djPauseCommandPending = false
                    djResumeAfterAnnouncement = false
                    if (resumePlayback) controller.play()
                }
                if (!willSpeak) {
                    djAnnouncementInProgress = false
                    djPauseCommandPending = false
                    djResumeAfterAnnouncement = false
                    if (shouldResume) controller.play()
                }
            }
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                    if (!djAnnouncementInProgress) {
                        if (playing) startPendingDjAnnouncement()
                        return
                    }
                    if (!playing && djPauseCommandPending) {
                        djPauseCommandPending = false
                    } else if (!playing) {
                        // A user pause or external interruption takes precedence over the
                        // between-song announcement and must not be followed by an auto-resume.
                        cancelDjAnnouncement()
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) startPendingDjAnnouncement()
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (!playWhenReady) {
                        if (djAnnouncementInProgress && djPauseCommandPending) {
                            djPauseCommandPending = false
                        } else if (djAnnouncementInProgress) {
                            // A real user or external pause should stop the host and prevent an
                            // automatic resume after the between-song announcement.
                            cancelDjAnnouncement()
                        } else {
                            // Do not defer a queued DJ interruption until after a user pause.
                            pendingDjAnnouncement = null
                        }
                    }
                }

                override fun onTimelineChanged(
                    timeline: androidx.media3.common.Timeline,
                    reason: Int,
                ) {
                    // Read the Compose state directly here. The queue extension updates the
                    // expected session immediately before calling Media3, while
                    // rememberUpdatedState may not have recomposed yet.
                    val session = activeDjSession ?: return
                    if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
                    if (controller.mediaItemCount == 0) {
                        if (djQueueInstalled) endDjSession()
                        return
                    }
                    val isExpectedDjQueue = controller.mediaItemCount == session.tracks.size &&
                        (0 until controller.mediaItemCount).all { index ->
                            session.tracks[index].matchesDjMediaId(
                                controller.getMediaItemAt(index).mediaId,
                            )
                        }
                    if (isExpectedDjQueue) {
                        // Starting a mix is asynchronous. Ignore the outgoing queue until the
                        // controller has actually accepted the DJ media items.
                        djQueueInstalled = true
                    } else if (djQueueInstalled) {
                        endDjSession()
                    }
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    val session = activeDjSession ?: return
                    if (!djQueueInstalled) return
                    val currentTrack = mediaItem?.mediaId
                        ?.let { mediaId -> session.tracks.firstOrNull { it.matchesDjMediaId(mediaId) } }
                        ?: run {
                            endDjSession()
                            return
                        }

                    if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                        cancelDjAnnouncement()
                        djTracksSinceAnnouncement = 0
                        lastDjTrack = currentTrack
                        return
                    }

                    if (
                        !djExtensionInProgress &&
                        controller.mediaItemCount - controller.currentMediaItemIndex <= DJ_EXTENSION_TRIGGER_COUNT
                    ) {
                        djExtensionInProgress = true
                        val extensionGeneration = djSessionGeneration
                        djViewModel.extendPersonalizedMix(session) { extended ->
                            val additions = extended?.tracks?.drop(session.tracks.size).orEmpty()
                            if (
                                additions.isNotEmpty() &&
                                extensionGeneration == djSessionGeneration &&
                                activeDjSession == session
                            ) {
                                // Update the expected session before Media3 receives the appended
                                // items so the queue guard does not treat a DJ chapter as a user
                                // selected queue replacement.
                                activeDjSession = extended
                                dlScope.launch {
                                    runCatching {
                                        com.streamcloud.app.data.ytmusic.YtPlayback.appendToQueue(
                                            context,
                                            additions.map(YtTrack::toDjYtmSong),
                                        )
                                    }.onFailure {
                                        if (activeDjSession == extended) {
                                            activeDjSession = session
                                        }
                                    }
                                }
                            }
                            djExtensionInProgress = false
                        }
                    }

                    djTracksSinceAnnouncement += 1
                    val previousTrack = lastDjTrack
                    lastDjTrack = currentTrack
                    if (
                        djTracksSinceAnnouncement < djAnnouncementInterval(djAnnouncementNumber) ||
                        previousTrack == null ||
                        djAnnouncementInProgress ||
                        pendingDjAnnouncement != null
                    ) {
                        return
                    }

                    djTracksSinceAnnouncement = 0
                    djAnnouncementNumber += 1
                    pendingDjAnnouncement = PendingDjAnnouncement(
                        session = session,
                        announcement = buildDjFollowUpAnnouncement(
                            previousTrack = previousTrack,
                            currentTrack = currentTrack,
                            announcementNumber = djAnnouncementNumber,
                        ),
                        pausePlayback = true,
                    )
                    startPendingDjAnnouncement()
                }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    val msg = "Audio playback failed (${error.errorCodeName}): ${error.message}"
                    com.streamcloud.app.data.AppLogger.e("MusicPlayback", msg, error.cause)
                    playerError = msg
                }
                override fun onRepeatModeChanged(repeatMode: Int) { vm.setRepeatMode(repeatMode) }
                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    vm.setShuffle(shuffleModeEnabled)
                }
            }
            controller.addListener(listener)

            vm.setRepeatMode(controller.repeatMode)
            vm.setShuffle(controller.shuffleModeEnabled)
            player = controller
            isPlaying = controller.isPlaying
            try {
                awaitCancellation()
            } finally {
                controller.removeListener(listener)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (e: Exception) {
            playerError = "Couldn't connect to media service: ${e.message}"
        }
    }



    val nowPlaying = state.nowPlayingTrack
        ?: state.tracks.firstOrNull { it.url == state.nowPlayingUrl }
        ?: state.homeFeed.firstOrNull { it.url == state.nowPlayingUrl }

    fun playFromQueue(track: YtTrack, source: List<YtTrack>, startIndex: Int) {
        val queue = source.ifEmpty { listOf(track) }
        val queueStartIndex = if (source.isEmpty()) 0 else startIndex.coerceIn(queue.indices)
        val queueSignature = queue.map(YtTrack::url)
        val isCurrentQueueItem = state.nowPlayingUrl == track.url &&
            activeQueueSignature == queueSignature &&
            activeQueueIndex == queueStartIndex

        if (isCurrentQueueItem && (player?.isPlaying == true)) {
            player?.pause()
        } else if (isCurrentQueueItem) {
            player?.play()
        } else {
            if (activeDjSession?.tracks?.map(YtTrack::url) != queueSignature) {
                endDjSession()
            }
            activeQueueSignature = queueSignature
            activeQueueIndex = queueStartIndex
            vm.play(queue, queueStartIndex) { audioUrl ->
                player?.let { playTrack(it, track, audioUrl) }
            }
        }
    }

    fun playRandomSpeedDial() {
        val randomQueue = buildRandomSpeedDialQueue(speedDialSongs)
        if (randomQueue.isEmpty()) return
        endDjSession()
        dlScope.launch {
            try {
                com.streamcloud.app.data.ytmusic.YtPlayback.playPlaylist(context, randomQueue)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                playerError = "Couldn't start random Speed dial playback: ${error.message ?: error.javaClass.simpleName}"
            }
        }
    }

    fun startDjMix(session: DjSession) {
        if (djStarting) return
        val firstTrack = session.tracks.firstOrNull() ?: return
        val sessionGeneration = djSessionGeneration + 1
        djSessionGeneration = sessionGeneration
        activeDjSession = session
        djQueueInstalled = false
        djTracksSinceAnnouncement = 0
        djAnnouncementNumber = 0
        lastDjTrack = firstTrack
        cancelDjAnnouncement()
        djStarting = true
        val startPlayback = {
            if (
                djStarting &&
                djSessionGeneration == sessionGeneration &&
                activeDjSession == session
            ) {
                djStarting = false
                playFromQueue(firstTrack, session.tracks, 0)
                showDj = false
            }
        }
        val willSpeak = djNarrator.speak(session.narration, djVoicePreset, startPlayback)
        if (willSpeak) {
            // A DJ introduction should occur before, rather than over, the selected music.
            player?.pause()
        } else {
            startPlayback()
        }
    }

    val isTv = LocalUiFormFactor.current == UiFormFactor.Tv
    val hasYtHomeContent = state.ytHome.sections.any { section ->
        when (section) {
            is HomeSection.PlaylistRail -> section.items.isNotEmpty()
            is HomeSection.SongRail -> section.items.isNotEmpty()
            is HomeSection.MoodChips -> false
        }
    }
    val hasRemoteHomeContent = hasYtHomeContent || state.homeFeed.isNotEmpty()
    val homeFailureSummary = buildMusicHomeFailureSummary(
        ytMusicFailure = state.ytHome.failureReason,
        fallbackFailure = state.homeFeedFailure,
    )
    var isRefreshing by remember { mutableStateOf(false) }
    val pullRefreshState = rememberPullToRefreshState()
    LaunchedEffect(state.ytHomeLoading, state.homeLoading) {
        if (!state.ytHomeLoading && !state.homeLoading) isRefreshing = false
    }

    MusicRefreshBox(
        isTv = isTv,
        isRefreshing = isRefreshing,
        onRefresh = {
            isRefreshing = true
            vm.reloadHome()
        },
        state = pullRefreshState,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        LazyColumn(
            state = homeListState,
            modifier = Modifier
                .fillMaxSize()
                .tvFocusGroup(),
            contentPadding = PaddingValues(bottom = if (nowPlaying != null) 180.dp else 80.dp),
        ) {
            item {
                MusicHeader(
                    onProfileClick = { showAccountMenu = true },
                    profileAvatar = ytMusicUserAvatar,
                    onHistoryClick = { showHistory = true },
                    onTrendingClick = { onSearchWithQuery("Top hits 2026") },
                    djLoading = djQuickMixLoading || djStarting,
                    isTv = isTv,
                    tvNavFocusRequester =
                        if (isTv && query.isNotBlank()) tvNavFocusRequester else null,
                    providerPickerContent = providerPickerContent,
                    onSearchClick = onSearchClick,
                    onDjClick = {
                        if (!djQuickMixLoading && !djStarting) {
                            djQuickMixLoading = true
                            djViewModel.buildPersonalizedMix { session ->
                                djQuickMixLoading = false
                                if (session != null) {
                                    startDjMix(session)
                                } else {
                                    showDj = true
                                }
                            }
                        }
                    },
                    onDjLongClick = {
                        if (!djQuickMixLoading && !djStarting) showDj = true
                    },
                )
            }



            val combinedError = state.error ?: playerError
            if (combinedError != null) {
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Search,
                            null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            combinedError,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                playerError = null
                                vm.clearError()
                                if (query.isBlank()) vm.reloadHome() else vm.search(query)
                            },
                        ) {
                            Text("Retry")
                        }
                    }
                }
            }


            if (query.isBlank()) {
                if (isTv) {
                    item {
                        SuggestionsRow(
                            quickChips = quickChips,
                            onPick = { query = it; vm.search(it) },
                            onBrowse = onSearchClick,
                            focusRequester =
                                if (isTv) tvNavFocusRequester else null,
                        )
                    }
                }

                if (speedDialEntries.isNotEmpty()) {
                    item(key = "music_speed_dial_title") {
                        SectionTitle(
                            text = "Speed dial",
                            onArrowClick = if (!isTv && speedDialPages.size > 1) {
                                {
                                    dlScope.launch {
                                        val nextPage =
                                            (speedDialPagerState.currentPage + 1) % speedDialPages.size
                                        speedDialPagerState.animateScrollToPage(nextPage)
                                    }
                                }
                            } else {
                                null
                            },
                        )
                    }
                    item(key = "music_speed_dial") {
                        if (isTv) {
                            LazyRow(
                                modifier = Modifier.tvFocusGroup(),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(
                                    speedDialEntries,
                                    key = { it.key },
                                ) { entry ->
                                    when (entry) {
                                        is MusicSpeedDialEntry.Playlist -> {
                                            YtHomePlaylistCard(
                                                pl = entry.value,
                                                cookie = if (isTv) "" else ytMusicCookie,
                                                overlayTitle = true,
                                                onClick = {
                                                    openPlaylistOrPlay(entry.value)
                                                },
                                                modifier = Modifier.width(184.dp),
                                            )
                                        }
                                        is MusicSpeedDialEntry.Song -> {
                                            YtHomeSongCard(
                                                song = entry.value,
                                                queue = speedDialSongs,
                                                startIndex = speedDialSongs.indexOfFirst {
                                                    it.videoId == entry.value.videoId
                                                },
                                                modifier = Modifier.width(184.dp),
                                                overlayTitle = true,
                                            )
                                        }
                                        MusicSpeedDialEntry.Shuffle -> {
                                            MusicSpeedDialShuffleCard(
                                                onClick = { playRandomSpeedDial() },
                                                modifier = Modifier.width(184.dp),
                                            )
                                        }
                                    }
                                }
                                if (speedDialSongs.isNotEmpty()) {
                                    item(key = "music_speed_dial_shuffle") {
                                        MusicSpeedDialShuffleCard(
                                            onClick = { playRandomSpeedDial() },
                                            modifier = Modifier.width(184.dp),
                                        )
                                    }
                                }
                            }
                        } else {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val pages = speedDialPages
                                val pagerState = speedDialPagerState

                                Column(Modifier.fillMaxWidth()) {
                                    HorizontalPager(
                                        state = pagerState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .tvFocusGroup(),
                                        pageSpacing = 12.dp,
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                    ) { pageIndex ->
                                        val page = pages[pageIndex]
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            page.chunked(3).forEach { column ->
                                                Column(
                                                    Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    column.forEach { entry ->
                                                        when (entry) {
                                                            is MusicSpeedDialEntry.Playlist -> {
                                                                YtHomePlaylistCard(
                                                                    pl = entry.value,
                                                                    cookie = if (isTv) "" else ytMusicCookie,
                                                                    overlayTitle = true,
                                                                    onClick = {
                                                                        openPlaylistOrPlay(entry.value)
                                                                    },
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                )
                                                            }
                                                            is MusicSpeedDialEntry.Song -> {
                                                                YtHomeSongCard(
                                                                    song = entry.value,
                                                                    queue = speedDialSongs,
                                                                    startIndex = speedDialSongs.indexOfFirst {
                                                                        it.videoId == entry.value.videoId
                                                                    },
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    overlayTitle = true,
                                                                )
                                                            }
                                                            MusicSpeedDialEntry.Shuffle -> {
                                                                MusicSpeedDialShuffleCard(
                                                                    onClick = { playRandomSpeedDial() },
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                )
                                                            }
                                                            null -> {
                                                                Spacer(
                                                                    Modifier
                                                                        .fillMaxWidth()
                                                                        .aspectRatio(1f),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (pages.size > 1) {
                                        Spacer(Modifier.height(10.dp))
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.Center,
                                        ) {
                                            pages.forEachIndexed { index, _ ->
                                                val active = index == pagerState.currentPage
                                                Box(
                                                    Modifier
                                                        .padding(horizontal = 4.dp)
                                                        .height(6.dp)
                                                        .width(if (active) 22.dp else 6.dp)
                                                        .clip(RoundedCornerShape(50))
                                                        .background(
                                                            if (active) {
                                                                MaterialTheme.colorScheme.primary
                                                            } else {
                                                                MaterialTheme.colorScheme.onSurfaceVariant
                                                                    .copy(alpha = 0.4f)
                                                            },
                                                        ),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.liked.isNotEmpty()) {
                    item {
                        SectionTitle("Liked songs", onArrowClick = onOpenLibrary)
                    }
                    itemsIndexed(
                        state.liked.take(5),
                        key = { index, entity -> "lib_liked_${index}_${entity.url}" },
                    ) { index, entity ->
                        LibraryRow(entity, isPlaying = isPlaying && state.nowPlayingUrl == entity.url) {
                            val track = YtTrack(
                                title = entity.title, uploader = entity.artist,
                                durationSec = entity.durationSec,
                                url = entity.url, thumbnail = entity.thumbnail,
                            )
                            playFromQueue(
                                track,
                                state.liked.map {
                                    YtTrack(
                                        title = it.title,
                                        uploader = it.artist,
                                        durationSec = it.durationSec,
                                        url = it.url,
                                        thumbnail = it.thumbnail,
                                    )
                                },
                                index,
                            )
                        }
                    }
                }





                state.ytHome.sections.forEachIndexed { idx, section ->
                    when (section) {
                        is HomeSection.MoodChips -> Unit
                        is HomeSection.PlaylistRail -> {
                            val isListenTogether = section.title.isListenTogetherSection()
                            val isCommunity = section.title.contains("community", ignoreCase = true)
                            val shelfKey = "yt_prail_$idx"
                            item(key = "yt_prail_title_$idx") {
                                val onArrowClick: (() -> Unit)? = if (section.items.size > 1) {
                                    { requestHomeShelfEnd(shelfKey) }
                                } else {
                                    null
                                }
                                if (isListenTogether) {
                                    StationSectionTitle(section.title, onArrowClick)
                                } else {
                                    SectionTitle(section.title, onArrowClick)
                                }
                            }
                            item(key = shelfKey) {
                                val shelfState = rememberLazyListState()
                                val arrowRequest = homeArrowRequests[shelfKey] ?: 0
                                LaunchedEffect(arrowRequest, section.items.size) {
                                    if (arrowRequest > 0 && section.items.isNotEmpty()) {
                                        shelfState.animateScrollToItem(section.items.lastIndex)
                                    }
                                }
                                if (isCommunity) {
                                    LazyRow(
                                        state = shelfState,
                                        modifier = Modifier.tvFocusGroup(),
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        items(
                                            section.items,
                                            key = { "community_${it.id}" },
                                        ) { playlist ->
                                            CommunityPlaylistCard(
                                                playlist = playlist,
                                                cookie = ytMusicCookie,
                                                modifier = Modifier.width(350.dp),
                                                onClick = { openPlaylistOrPlay(playlist) },
                                            )
                                        }
                                    }
                                } else if (isListenTogether) {
                                    BoxWithConstraints {
                                        val cardWidth = (maxWidth * 0.70f).coerceIn(280.dp, 360.dp)
                                        LazyRow(
                                            state = shelfState,
                                            modifier = Modifier.tvFocusGroup(),
                                            contentPadding = PaddingValues(horizontal = 16.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            items(section.items) { pl ->
                                                YtHomePlaylistCard(
                                                    pl = pl,
                                                    cookie = if (isTv) "" else ytMusicCookie,
                                                    modifier = Modifier.width(cardWidth),
                                                    landscape = true,
                                                ) {
                                                    openPlaylistOrPlay(pl)
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    LazyRow(
                                        state = shelfState,
                                        modifier = Modifier.tvFocusGroup(),
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        items(section.items) { pl ->
                                            YtHomePlaylistCard(
                                                pl = pl,
                                                cookie = if (isTv) "" else ytMusicCookie,
                                            ) {
                                                openPlaylistOrPlay(pl)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        is HomeSection.SongRail -> {
                            val isListenTogether = section.title.isListenTogetherSection()
                            val shelfKey = "yt_srail_$idx"
                            item(key = "yt_srail_title_$idx") {
                                val onArrowClick: (() -> Unit)? = if (section.items.size > 1) {
                                    { requestHomeShelfEnd(shelfKey) }
                                } else {
                                    null
                                }
                                if (isListenTogether) {
                                    StationSectionTitle(section.title, onArrowClick)
                                } else {
                                    SectionTitle(section.title, onArrowClick)
                                }
                            }
                            item(key = shelfKey) {
                                val shelfState = rememberLazyListState()
                                val arrowRequest = homeArrowRequests[shelfKey] ?: 0
                                LaunchedEffect(arrowRequest, section.items.size) {
                                    if (arrowRequest > 0 && section.items.isNotEmpty()) {
                                        shelfState.animateScrollToItem(section.items.lastIndex)
                                    }
                                }
                                BoxWithConstraints(Modifier.fillMaxWidth()) {
                                    val cardWidth = if (isListenTogether) {
                                        (maxWidth * 0.70f).coerceIn(280.dp, 360.dp)
                                    } else {
                                        ((maxWidth - 68.dp) / 4).coerceAtLeast(76.dp)
                                    }
                                    LazyRow(
                                        state = shelfState,
                                        modifier = Modifier.tvFocusGroup(),
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        itemsIndexed(
                                            section.items,
                                            key = { index, s -> "yt_srail_${idx}_${index}_${s.videoId}" },
                                        ) { index, song ->
                                            YtHomeSongCard(
                                                song = song,
                                                queue = section.items,
                                                startIndex = index,
                                                modifier = Modifier.width(cardWidth),
                                                landscape = isListenTogether,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }



                if (!hasYtHomeContent && state.homeFeed.isNotEmpty()) {
                    item {
                        SectionTitle(
                            "Trending today",
                            onArrowClick = if (state.homeFeed.size > 1) {
                                { requestHomeShelfEnd("trending_today") }
                            } else {
                                null
                            },
                        )
                    }
                    item {
                        val shelfState = rememberLazyListState()
                        val arrowRequest = homeArrowRequests["trending_today"] ?: 0
                        LaunchedEffect(arrowRequest, state.homeFeed.size) {
                            if (arrowRequest > 0) {
                                shelfState.animateScrollToItem(state.homeFeed.take(10).lastIndex)
                            }
                        }
                        LazyRow(
                            state = shelfState,
                            modifier = Modifier.tvFocusGroup(),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(
                                state.homeFeed.take(10),
                                key = { index, track -> "home_${index}_${track.url}" },
                            ) { index, track ->
                                HeroCard(
                                    track = track,
                                    isPlaying = isPlaying && state.nowPlayingUrl == track.url,
                                    onClick = {
                                        playFromQueue(track, state.homeFeed, index)
                                    }
                                )
                            }
                        }
                    }
                    item {
                        SectionTitle(
                            "More from YouTube",
                            onArrowClick = if (state.homeFeed.size > 10) {
                                {
                                    dlScope.launch {
                                        val lastItem = homeListState.layoutInfo.totalItemsCount - 1
                                        if (lastItem >= 0) {
                                            homeListState.animateScrollToItem(lastItem)
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                        )
                    }
                    itemsIndexed(
                        state.homeFeed.drop(10),
                        key = { index, track -> "homerow_${index}_${track.url}" },
                    ) { index, track ->
                        SongRow(
                            track = track,
                            nowPlayingUrl = state.nowPlayingUrl,
                            isPlaying = isPlaying && state.nowPlayingUrl == track.url,
                            loading = state.resolvingUrl == track.url,
                            onClick = {
                                playFromQueue(track, state.homeFeed, index + 10)
                            }
                        )
                    }
                }
                if (!hasRemoteHomeContent) {
                    item {
                        MusicHomeRecoveryState(
                            loading = state.ytHomeLoading || state.homeLoading,
                            failureSummary = homeFailureSummary,
                            onReload = {
                                isRefreshing = true
                                vm.reloadHome()
                            },
                        )
                    }
                }
            }


            // ── SimpMusic-style: top results + live suggestions ──
            if (query.isNotBlank()) {
                val sections = state.sections
                val topArtist = sections.artists.firstOrNull()
                val topSongs = sections.songs.take(if (topArtist != null) 2 else 3)
                val topVideos = sections.videos.take(if (topSongs.isNotEmpty()) 2 else 3)

                topArtist?.let { artist ->
                    item(key = "sr_artist_${artist.url}") {
                        SearchResultRow(
                            thumbnail = artist.thumbnail,
                            title = artist.name,
                            subtitle = "Artists",
                            isCircle = true,
                            onClick = { onArtistClick(artist.url, artist.thumbnail) },
                        )
                    }
                }

                itemsIndexed(
                    topSongs,
                    key = { index, track -> "sr_song_${index}_${track.url}" },
                ) { index, track ->
                    SearchResultRow(
                        thumbnail = track.thumbnail,
                        title = track.title,
                        subtitle = track.uploader,
                        isCircle = false,
                        isNowPlaying = musicMediaIdsMatch(track.url, nowPlayingMediaId),
                        isPlaying = playbackIsPlaying,
                        onClick = {
                            playFromQueue(track, sections.songs, index)
                        },
                    )
                }

                itemsIndexed(
                    topVideos,
                    key = { index, track -> "sr_video_${index}_${track.url}" },
                ) { index, track ->
                    SearchResultRow(
                        thumbnail = track.thumbnail,
                        title = track.title,
                        subtitle = track.uploader,
                        isCircle = false,
                        isNowPlaying = musicMediaIdsMatch(track.url, nowPlayingMediaId),
                        isPlaying = playbackIsPlaying,
                        onClick = {
                            playFromQueue(track, sections.videos, index)
                        },
                    )
                }

                if (topArtist == null && topSongs.isEmpty()) {
                    sections.albums.firstOrNull()?.let { album ->
                        item(key = "sr_album_${album.url}") {
                            val uri = Uri.parse(album.url)
                            val id = uri.getQueryParameter("list")
                                ?: uri.lastPathSegment?.takeIf { seg -> seg.isNotBlank() }
                                ?: album.url
                            SearchResultRow(
                                thumbnail = album.thumbnail,
                                title = album.title,
                                subtitle = album.artist,
                                isCircle = false,
                                onClick = { onOpenPlaylist(id, album.title, album.thumbnail) },
                            )
                        }
                    }
                }

                items(state.suggestions, key = { "sug_$it" }) { suggestion ->
                    SuggestionListRow(
                        text = suggestion,
                        onClick = { query = suggestion; vm.search(suggestion) },
                    )
                }
            }
            state.error?.let {
                item {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(20.dp),
                    )
                }
            }
        }





        if (showHistory) {
            HistorySheet(
                recent = state.recent,
                nowPlayingUrl = state.nowPlayingUrl,
                isPlaying = isPlaying,
                onPlay = { entity, index ->
                    val track = YtTrack(
                        title = entity.title, uploader = entity.artist,
                        durationSec = entity.durationSec,
                        url = entity.url, thumbnail = entity.thumbnail,
                    )
                    playFromQueue(
                        track,
                        state.recent.map {
                            YtTrack(
                                title = it.title,
                                uploader = it.artist,
                                durationSec = it.durationSec,
                                url = it.url,
                                thumbnail = it.thumbnail,
                            )
                        },
                        index,
                    )
                },
                onDismiss = { showHistory = false },
            )
        }
        if (showDj) {
            DjSheet(
                request = djRequest,
                onRequestChange = { djRequest = it },
                voicePreset = djVoicePreset,
                onVoicePresetChange = { preset ->
                    dlScope.launch { settings.setDjVoicePreset(preset.name) }
                },
                state = djState,
                startingMix = djStarting,
                onBuildMix = { djViewModel.buildMix(djRequest) },
                onPlayMix = ::startDjMix,
                onDismiss = {
                    if (djStarting) {
                        djStarting = false
                        djNarrator.cancel()
                    }
                    showDj = false
                    djViewModel.clearSession()
                },
            )
        }
        if (showAccountMenu) {
            YtMusicAccountSheet(
                userName = ytMusicUserName,
                avatarUrl = ytMusicUserAvatar,
                signedIn = ytMusicCookie.isNotBlank(),
                accounts = ytMusicAccounts,
                activeAccountId = activeYtMusicAccountId,
                onDismiss = { showAccountMenu = false },
                onSignIn = {
                    showAccountMenu = false
                    context.startActivity(
                        android.content.Intent(
                            context,
                            com.streamcloud.app.ui.account.YtMusicLoginActivity::class.java,
                        ),
                    )
                },
                onSwitchAccount = {
                    runCatching {
                        android.webkit.CookieManager.getInstance().removeAllCookies(null)
                    }
                    showAccountMenu = false
                    context.startActivity(
                        android.content.Intent(
                            context,
                            com.streamcloud.app.ui.account.YtMusicLoginActivity::class.java,
                        ),
                    )
                },
                onSelectAccount = { accountId ->
                    dlScope.launch {
                        settings.setActiveYtMusicAccount(accountId)
                        showAccountMenu = false
                    }
                },
                onSignOut = {
                    dlScope.launch {
                        settings.clearYtMusicAccount()
                        com.streamcloud.app.data.newpipe.NewPipeDownloader.instance.ytMusicCookie = ""
                        runCatching {
                            android.webkit.CookieManager.getInstance().removeAllCookies(null)
                        }
                        showAccountMenu = false
                    }
                },
                onOpenSettings = onProfileClick,
            )
        }
    }
}

/** Wraps content in a plain Box on TV (no pull-to-refresh gesture) or PullToRefreshBox on phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicRefreshBox(
    isTv: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    state: PullToRefreshState,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    if (isTv) {
        Box(modifier = modifier, content = content)
    } else {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            state = state,
            modifier = modifier,
            content = content,
        )
    }
}

internal fun buildMusicHomeFailureSummary(
    ytMusicFailure: String?,
    fallbackFailure: String?,
): String? {
    val failures = buildList {
        ytMusicFailure?.takeIf(String::isNotBlank)?.let {
            add("YouTube Music: $it")
        }
        fallbackFailure?.takeIf(String::isNotBlank)?.let {
            add("YouTube fallback: $it")
        }
    }
    return failures.takeIf { it.isNotEmpty() }?.joinToString(separator = "\n")
}

@Composable
private fun MusicHomeRecoveryState(
    loading: Boolean,
    failureSummary: String?,
    onReload: () -> Unit,
) {
    val visibleFailure = failureSummary.takeUnless { loading }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(38.dp),
                )
            } else {
                Icon(
                    Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            if (loading) "Loading music…" else "Music needs a refresh",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            visibleFailure
                ?: "Reload, search, or sign in to YouTube Music on this TV to keep listening.",
            style = MaterialTheme.typography.bodyMedium,
            color = if (visibleFailure != null) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onReload,
            modifier = Modifier.tvFocusBorder(RoundedCornerShape(24.dp)),
        ) {
            Text("Reload music")
        }
        if (visibleFailure != null) {
            Text(
                "If this is a separate TV device, sign in to YouTube Music here and try again.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@OptIn(androidx.media3.common.util.UnstableApi::class)
private fun buildMusicExoPlayer(context: android.content.Context): ExoPlayer {
    val httpFactory = androidx.media3.datasource.DefaultHttpDataSource.Factory()
        .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(30_000)
    val mediaSourceFactory =
        androidx.media3.exoplayer.source.DefaultMediaSourceFactory(httpFactory)
    return ExoPlayer.Builder(context)
        .setMediaSourceFactory(mediaSourceFactory)
        .build()
        .apply { playWhenReady = true }
}

private fun playTrack(player: androidx.media3.common.Player, track: YtTrack, audioUrl: String) {
    player.setMediaItem(
        MediaItem.Builder()
            .setUri(audioUrl)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.uploader)
                    .setArtworkUri(track.thumbnail?.let { android.net.Uri.parse(it) })
                    .build()
            )
            .build()
    )
    player.prepare()
    player.play()
}

@Composable
private fun MusicHeader(
    onProfileClick: () -> Unit,
    profileAvatar: String,
    onHistoryClick: () -> Unit,
    onTrendingClick: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    isTv: Boolean = false,
    djLoading: Boolean = false,
    tvNavFocusRequester: FocusRequester? = null,
    onDjClick: () -> Unit = {},
    onDjLongClick: () -> Unit = {},
    providerPickerContent: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (isTv) 0.dp else if (providerPickerContent != null) 4.dp else 20.dp,
                top = 8.dp,
                end = if (isTv) 0.dp else 4.dp,
                bottom = 4.dp,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = when {
                        isTv -> 16.dp
                        providerPickerContent != null -> 0.dp
                        else -> 12.dp
                    },
                ),
            horizontalArrangement = if (isTv) Arrangement.Center else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!isTv && providerPickerContent == null) {
                Text(
                    "Music",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
            }
            if (!isTv && providerPickerContent != null) {
                providerPickerContent()
                Spacer(Modifier.weight(1f))
            }
            if (!isTv && LocalUiFormFactor.current != UiFormFactor.Mobile) {
                MusicHeaderAction(
                    icon = Icons.Default.Search,
                    contentDescription = "Search music",
                    onClick = onSearchClick,
                )
            }
            MusicHeaderAction(
                icon = Icons.Default.AutoAwesome,
                contentDescription = "Play a personalized StreamCloud DJ mix; hold for DJ options",
                loading = djLoading,
                focusRequester = if (isTv) tvNavFocusRequester else null,
                onClick = onDjClick,
                onLongClick = onDjLongClick,
            )
            MusicHeaderAction(
                icon = Icons.Default.History,
                contentDescription = "Recently played",
                onClick = onHistoryClick,
            )
            MusicHeaderAction(
                icon = Icons.Default.TrendingUp,
                contentDescription = "Trending",
                onClick = onTrendingClick,
            )
        }
    }
}

@Composable
private fun MusicProfileAction(
    avatarUrl: String,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .padding(start = 2.dp)
            .size(44.dp)
            .clip(CircleShape)
            .tvFocusBorder(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (avatarUrl.isNotBlank()) {
            AsyncImage(
                model = coil.request.ImageRequest.Builder(context)
                    .data(avatarUrl)
                    .crossfade(true)
                    .allowHardware(false)
                    .build(),
                contentDescription = "Open YouTube Music account",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape),
            )
        } else {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = "Open YouTube Music account",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(6.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MusicHeaderAction(
    icon: ImageVector,
    contentDescription: String,
    loading: Boolean = false,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    fun Modifier.actionGesture() = if (onLongClick != null) {
        combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
        )
    } else {
        clickable(onClick = onClick)
    }

    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .tvFocusBorder(CircleShape)
            .actionGesture(),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                strokeWidth = 2.dp,
                modifier = Modifier.size(21.dp),
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(23.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistorySheet(
    recent: List<com.streamcloud.app.data.library.TrackEntity>,
    nowPlayingUrl: String?,
    isPlaying: Boolean,
    onPlay: (com.streamcloud.app.data.library.TrackEntity, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Text(
            "Recently played",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        if (recent.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Nothing played yet",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            androidx.compose.foundation.lazy.LazyColumn(
                contentPadding = PaddingValues(bottom = 40.dp),
            ) {
                itemsIndexed(
                    recent,
                    key = { index, entity -> "hist_${index}_${entity.url}" },
                ) { index, entity ->
                    LibraryRow(
                        entity = entity,
                        isPlaying = isPlaying && nowPlayingUrl == entity.url,
                        onClick = { onPlay(entity, index) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicSearchField(query: String, loading: Boolean, onQueryChange: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        placeholder = { Text("Search songs, artists, albums") },
        singleLine = true,
        leadingIcon = { Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingIcon = when {
            loading -> { { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary) } }
            query.isNotEmpty() -> { { IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Default.Close, "Clear") } } }
            else -> null
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun SearchResultRow(
    thumbnail: String?,
    title: String,
    subtitle: String,
    isCircle: Boolean = false,
    isNowPlaying: Boolean = false,
    isPlaying: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(CircleShape)
            .background(
                if (isNowPlaying) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            )
            .tvFocusBorder(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val imgShape = if (isCircle) CircleShape else RoundedCornerShape(8.dp)
        Box {
            com.streamcloud.app.ui.components.MusicThumbnail(
                url = thumbnail,
                size = 54.dp,
                shape = imgShape,
            )
            if (isNowPlaying) {
                com.streamcloud.app.ui.components.PlayingBars(
                    modifier = Modifier.matchParentSize(),
                    paused = !isPlaying,
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = if (isNowPlaying) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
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
}

@Composable
private fun SuggestionListRow(text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp).rotate(-45f),
        )
    }
}

@Composable
private fun SuggestionsRow(
    quickChips: List<MoodChip>,
    onPick: (String) -> Unit,
    onBrowse: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    Column {
        SectionTitle("Trending searches", onArrowClick = onBrowse)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(buildCombinedMusicSuggestions(quickChips)) { index, s ->
                SuggestionChip(
                    label = s,
                    onClick = { onPick(s) },
                    focusRequester = if (index == 0) focusRequester else null,
                )
            }
        }
    }
}

@Composable
private fun SuggestionChip(
    label: String,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .let { base ->
                if (focusRequester != null) base.focusRequester(focusRequester) else base
            }
            .tvFocusBorder(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun SectionTitle(text: String, onArrowClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        onArrowClick?.let { onClick ->
            MusicSectionArrowButton(
                contentDescription = "Show more $text",
                onClick = onClick,
                modifier = Modifier.size(40.dp),
            )
        }
    }
}

@Composable
private fun SearchModeChips(
    active: com.streamcloud.app.ui.viewmodel.SearchMode,
    onPick: (com.streamcloud.app.ui.viewmodel.SearchMode) -> Unit,
) {
    val modes = com.streamcloud.app.ui.viewmodel.SearchMode.values().toList()
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(modes, key = { it.name }) { mode ->
            FilterChip(
                selected = mode == active,
                onClick = { onPick(mode) },
                label = { Text(mode.name) },
                leadingIcon = if (mode == active) {
                    { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }
                } else null,
            )
        }
    }
}

@Composable
private fun TopResultCard(track: YtTrack, isPlaying: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .tvFocusBorder(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = track.thumbnail,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(72.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                track.uploader,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onClick) {
            Icon(
                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
        }
    }
}

@Composable
private fun AlbumCard(album: com.streamcloud.app.data.newpipe.YtAlbum, onClick: () -> Unit = {}) {
    Column(Modifier.width(160.dp).tvFocusBorder(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        AsyncImage(
            model = album.thumbnail,
            contentDescription = album.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(160.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            album.title,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            album.artist,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ArtistCard(
    artist: com.streamcloud.app.data.newpipe.YtArtist,
    onClick: () -> Unit = {},
) {
    Column(
        Modifier.width(140.dp).tvFocusBorder(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AsyncImage(
            model = artist.thumbnail,
            contentDescription = artist.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(120.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            artist.name,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        artist.subscriberLabel?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun HeroCard(track: YtTrack, isPlaying: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .width(160.dp)
            .clip(RoundedCornerShape(14.dp))
            .tvFocusBorder(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            Modifier
                .size(160.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = track.thumbnail,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            Box(
                Modifier
                    .padding(8.dp)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .align(Alignment.BottomEnd),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            track.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            track.uploader,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SongRow(
    track: YtTrack,
    nowPlayingUrl: String?,
    isPlaying: Boolean,
    loading: Boolean,
    onClick: () -> Unit,
) {
    val highlighted = nowPlayingUrl == track.url
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .tvFocusBorder(RoundedCornerShape(12.dp))
            .background(if (highlighted) MaterialTheme.colorScheme.surface else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (track.thumbnail != null) {
                AsyncImage(
                    model = track.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Default.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.uploader,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Icon(
                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                null,
                tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LibraryRow(
    entity: com.streamcloud.app.data.library.TrackEntity,
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .tvFocusBorder(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(8.dp),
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
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entity.title, color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                entity.artist, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            null,
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun MusicSpeedDialShuffleCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF322044),
                        Color(0xFF15111B),
                        Color(0xFF241733),
                    ),
                ),
            )
            .tvFocusBorder(shape)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = "Play random Speed dial songs"
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension * 0.055f
            val lavender = Color(0xFFD7B7FF)
            listOf(
                Offset(size.width * 0.36f, size.height * 0.36f),
                Offset(size.width * 0.5f, size.height * 0.5f),
                Offset(size.width * 0.64f, size.height * 0.64f),
            ).forEach { point ->
                drawCircle(color = lavender, radius = radius, center = point)
            }
        }
    }
}

@Composable
private fun YtHomePlaylistCard(
    pl: YtmPlaylist,
    cookie: String = "",
    modifier: Modifier = Modifier.width(150.dp),
    landscape: Boolean = false,
    overlayTitle: Boolean = false,
    onClick: () -> Unit = {},
) {
    val hasArtworkSource = !pl.thumbnail.isNullOrBlank() ||
        pl.thumbnailCandidates.isNotEmpty() ||
        (pl.isVideo && pl.id.length == 11)
    var needsTrackArtwork by remember(
        pl.id,
        pl.thumbnail,
        pl.thumbnailCandidates,
    ) {
        mutableStateOf(!hasArtworkSource)
    }
    var previewTracks by remember(pl.id, cookie) { mutableStateOf<List<YtmSong>?>(null) }
    LaunchedEffect(pl.id, cookie, needsTrackArtwork) {
        if (!needsTrackArtwork) return@LaunchedEffect
        previewTracks = if (cookie.isBlank()) {
            emptyList()
        } else {
            try {
                com.streamcloud.app.data.ytmusic.YtMusicLibraryRepository
                    .playlistPreviewTracks(cookie, pl.id)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }

    Column(
        modifier
            .tvFocusBorder(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(if (landscape) 16f / 9f else 1f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            when {
                !needsTrackArtwork -> {
                    HomeThumbnail(
                        primary = pl.thumbnail,
                        fallback = if (pl.isVideo && pl.id.length == 11) {
                            "https://i.ytimg.com/vi/${pl.id}/hqdefault.jpg"
                        } else {
                            null
                        },
                        candidates = pl.thumbnailCandidates,
                        contentDescription = pl.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        onAllModelsFailed = { needsTrackArtwork = true },
                    )
                }
                previewTracks == null && cookie.isNotBlank() -> {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(24.dp)
                            .align(Alignment.Center),
                        strokeWidth = 2.dp,
                    )
                }
                !previewTracks.isNullOrEmpty() -> {
                    MixArtworkMosaic(
                        tracks = previewTracks.orEmpty(),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    Icon(
                        Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .size(34.dp)
                            .align(Alignment.Center),
                    )
                }
            }
            if (overlayTitle) {
                SpeedDialTextOverlay(
                    title = pl.title,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
        if (!overlayTitle) {
            Spacer(Modifier.height(6.dp))
            Text(
                pl.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            val displaySubtitle = if (pl.cachedTrackCount != null) {
                pl.subtitle
                    ?.replace(Regex("\\d+\\s+songs?", RegexOption.IGNORE_CASE), "${pl.cachedTrackCount} songs")
                    ?: "${pl.cachedTrackCount} songs"
            } else pl.subtitle
            displaySubtitle?.let {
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

@Composable
private fun MixArtworkMosaic(
    tracks: List<YtmSong>,
    modifier: Modifier = Modifier,
) {
    val selected = tracks.take(4)
    when (selected.size) {
        0 -> Unit
        1 -> MixArtworkTile(selected[0], modifier)
        2 -> Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            MixArtworkTile(selected[0], Modifier.weight(1f).fillMaxHeight())
            MixArtworkTile(selected[1], Modifier.weight(1f).fillMaxHeight())
        }
        3 -> Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            MixArtworkTile(selected[0], Modifier.weight(1f).fillMaxHeight())
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                MixArtworkTile(selected[1], Modifier.weight(1f).fillMaxWidth())
                MixArtworkTile(selected[2], Modifier.weight(1f).fillMaxWidth())
            }
        }
        else -> Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            selected.chunked(2).forEach { row ->
                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    row.forEach { track ->
                        MixArtworkTile(track, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
private fun MixArtworkTile(
    track: YtmSong,
    modifier: Modifier = Modifier,
) {
    HomeThumbnail(
        primary = track.thumbnail,
        fallback = "https://i.ytimg.com/vi/${track.videoId}/hqdefault.jpg",
        candidates = track.thumbnailCandidates,
        contentDescription = track.title,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

@Composable
private fun CommunityPlaylistCard(
    playlist: YtmPlaylist,
    cookie: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = rememberBannerPalette(
        imageUrl = playlist.thumbnail,
        fallbackAccent = MaterialTheme.colorScheme.primary,
        fallbackOnAccent = MaterialTheme.colorScheme.onPrimary,
        fallbackBackground = Color(0xFF241812),
        fallbackSurface = Color(0xFF35251D),
    )
    var previewTracks by remember(playlist.id, cookie) { mutableStateOf<List<YtmSong>?>(null) }
    var playingPlaylist by remember(playlist.id, cookie) { mutableStateOf(false) }
    var savingPlaylist by remember(playlist.id, cookie) { mutableStateOf(false) }
    var savedToLibrary by remember(playlist.id, cookie) { mutableStateOf(false) }
    LaunchedEffect(playlist.id, cookie) {
        previewTracks = if (cookie.isBlank()) {
            emptyList()
        } else {
            try {
                com.streamcloud.app.data.ytmusic.YtMusicLibraryRepository
                    .playlistPreviewTracks(cookie, playlist.id, externalThumb = playlist.thumbnail)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }

    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(palette.surfaceTint)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HomeThumbnail(
                primary = playlist.thumbnail,
                fallback = null,
                contentDescription = playlist.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(82.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    playlist.title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                playlist.subtitle?.takeIf(String::isNotBlank)?.let { subtitle ->
                    Text(
                        subtitle,
                        color = Color.White.copy(alpha = 0.76f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        previewTracks.orEmpty().forEach { song ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HomeThumbnail(
                    primary = song.thumbnail,
                    fallback = null,
                    contentDescription = song.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(5.dp)),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        song.artist,
                        color = Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FilledIconButton(
                enabled = !playingPlaylist,
                onClick = {
                    if (playingPlaylist) return@FilledIconButton
                    playingPlaylist = true
                    scope.launch {
                        try {
                            val tracks = com.streamcloud.app.data.ytmusic.YtMusicLibraryRepository
                                .playlistTracks(cookie, playlist.id, externalThumb = playlist.thumbnail)
                            if (tracks.isNotEmpty()) {
                                com.streamcloud.app.data.ytmusic.YtPlayback.playPlaylist(context, tracks)
                            } else {
                                android.widget.Toast.makeText(
                                    context,
                                    "Couldn't load this playlist",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Throwable) {
                            android.widget.Toast.makeText(
                                context,
                                "Couldn't load this playlist",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        } finally {
                            playingPlaylist = false
                        }
                    }
                },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = palette.accent.copy(alpha = 0.22f),
                    contentColor = Color.White,
                ),
            ) {
                if (playingPlaylist) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Play playlist")
                }
            }
            OutlinedIconButton(
                enabled = !playingPlaylist && previewTracks?.isNotEmpty() != false,
                onClick = {
                    scope.launch {
                        val seed = previewTracks?.firstOrNull() ?: try {
                            com.streamcloud.app.data.ytmusic.YtMusicLibraryRepository
                                .playlistPreviewTracks(cookie, playlist.id, playlist.thumbnail)
                                .firstOrNull()
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Throwable) {
                            null
                        }
                        if (seed != null) {
                            com.streamcloud.app.data.ytmusic.YtPlayback.startRadioFromCurrent(
                                context,
                                "https://music.youtube.com/watch?v=${seed.videoId}",
                            )
                        }
                    }
                },
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.58f)),
                colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = palette.accent),
            ) {
                Icon(Icons.Default.Radio, contentDescription = "Start playlist radio")
            }
            OutlinedIconButton(
                enabled = cookie.isNotBlank() && !savingPlaylist,
                onClick = {
                    if (savingPlaylist || cookie.isBlank()) return@OutlinedIconButton
                    savingPlaylist = true
                    scope.launch {
                        try {
                            savedToLibrary = com.streamcloud.app.data.ytmusic.YtMusicPlaylistRepository
                                .addPlaylistToLibrary(cookie, playlist.id)
                            android.widget.Toast.makeText(
                                context,
                                if (savedToLibrary) "Added to your library" else "Couldn't save playlist",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        } finally {
                            savingPlaylist = false
                        }
                    }
                },
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.58f)),
                colors = IconButtonDefaults.outlinedIconButtonColors(
                    contentColor = if (savedToLibrary) palette.accent else Color.White,
                ),
            ) {
                if (savingPlaylist) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = palette.accent,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        if (savedToLibrary) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        contentDescription = if (savedToLibrary) "Saved to library" else "Save playlist",
                    )
                }
            }
        }
    }
}

@Composable
private fun StationSectionTitle(text: String, onArrowClick: (() -> Unit)? = null) {
    Column(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(
            "STATION",
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
            )
            onArrowClick?.let { onClick ->
                MusicSectionArrowButton(
                    contentDescription = "Show more $text",
                    onClick = onClick,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
    }
}

private fun String.isListenTogetherSection(): Boolean {
    val normalized = filter(Char::isLetterOrDigit).lowercase()
    return normalized.contains("listentogether") || normalized.contains("station")
}

@Composable
private fun SpeedDialTextOverlay(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.82f),
                    ),
                ),
            )
            .padding(horizontal = 8.dp, vertical = 7.dp),
    ) {
        Column {
            Text(
                title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            subtitle?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun YtHomeSongCard(
    song: YtmSong,
    queue: List<YtmSong>,
    startIndex: Int,
    modifier: Modifier = Modifier,
    overlayTitle: Boolean = false,
    landscape: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val onPlay = {
        scope.launch {
            runCatching {
                com.streamcloud.app.data.ytmusic.YtPlayback.playPlaylist(
                    context,
                    queue,
                    startIndex,
                )
            }
        }
        Unit
    }
    Column(
        modifier = Modifier
            .then(modifier)
            .tvFocusBorder(RoundedCornerShape(10.dp))
            .clickable { onPlay() }
            .padding(bottom = if (overlayTitle) 0.dp else 10.dp),
    ) {
        Box {
            HomeThumbnail(
                primary = song.thumbnail,
                fallback = "https://i.ytimg.com/vi/${song.videoId}/hqdefault.jpg",
                candidates = song.thumbnailCandidates,
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (landscape) 16f / 9f else 1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            if (overlayTitle) {
                SpeedDialTextOverlay(
                    title = song.title,
                    subtitle = song.artist,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            com.streamcloud.app.ui.components.SongRowMenu(
                song = song,
                onPlay = { onPlay() },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(36.dp),
            )
        }
        if (!overlayTitle) {
            Spacer(Modifier.height(6.dp))
            Column(Modifier.fillMaxWidth()) {
                Text(
                    song.title,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HomeThumbnail(
    primary: String?,
    fallback: String?,
    candidates: List<String> = emptyList(),
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier,
    onAllModelsFailed: (() -> Unit)? = null,
) {
    val models = remember(primary, fallback, candidates) {
        listOfNotNull(
            primary?.takeIf { it.isNotBlank() },
            *candidates.filter(String::isNotBlank).toTypedArray(),
            fallback?.takeIf { it.isNotBlank() },
        ).distinct()
    }
    var modelIndex by remember(primary, fallback, candidates) { mutableIntStateOf(0) }
    AsyncImage(
        model = models.getOrNull(modelIndex),
        contentDescription = contentDescription,
        contentScale = contentScale,
        onError = {
            if (modelIndex < models.lastIndex) {
                modelIndex += 1
            } else {
                onAllModelsFailed?.invoke()
            }
        },
        modifier = modifier,
    )
}

