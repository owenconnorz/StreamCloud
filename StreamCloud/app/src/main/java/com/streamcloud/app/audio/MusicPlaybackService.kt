package com.streamcloud.app.audio

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONArray
import org.json.JSONObject
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import android.support.v4.media.session.MediaSessionCompat
import com.streamcloud.app.MainActivity
import com.streamcloud.app.BuildConfig
import com.streamcloud.app.data.AppLogger
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.AndroidAutoPinnedPlaylist
import com.streamcloud.app.data.AndroidAutoPlaylistSource
import com.streamcloud.app.data.AndroidAutoPlaylistPlaybackMode
import com.streamcloud.app.data.AndroidAutoSongPlaybackMode
import com.streamcloud.app.data.AndroidAutoVoiceSearchConflict
import com.streamcloud.app.data.androidAutoSongPlaybackQueue
import com.streamcloud.app.data.downloads.DownloadCaches
import com.streamcloud.app.data.library.LibraryDb
import com.streamcloud.app.data.library.TrackDao
import com.streamcloud.app.data.library.TrackEntity
import com.streamcloud.app.data.local.LocalAudioItem
import com.streamcloud.app.data.local.LocalMediaRepository
import com.streamcloud.app.data.music.MusicProvider
import com.streamcloud.app.data.spotify.SpotifyAlbum
import com.streamcloud.app.data.spotify.SpotifyArtist
import com.streamcloud.app.data.spotify.SpotifyLibraryPage
import com.streamcloud.app.data.spotify.SpotifyPlaylist
import com.streamcloud.app.data.spotify.SpotifyPlaylistRepository
import com.streamcloud.app.data.spotify.SpotifyTrack
import com.streamcloud.app.data.spotify.SpotifyWebPlayerRepository
import com.streamcloud.app.widget.MusicWidgetProvider
import com.streamcloud.app.data.newpipe.NewPipeRepository
import com.streamcloud.app.data.ytmusic.YtPlayerUtils
import com.streamcloud.app.data.ytmusic.StreamUrlCache
import com.streamcloud.app.data.ytmusic.HomeSection
import com.streamcloud.app.data.ytmusic.YtMusicArtistRepository
import com.streamcloud.app.data.ytmusic.YtMusicHomeFeed
import com.streamcloud.app.data.ytmusic.YtMusicHomeRepository
import com.streamcloud.app.data.ytmusic.YtMusicLibrary
import com.streamcloud.app.data.ytmusic.YtMusicLibraryRepository
import com.streamcloud.app.data.ytmusic.YtMusicSearchRepository
import com.streamcloud.app.data.ytmusic.EndlessPlayback
import com.streamcloud.app.data.ytmusic.YtMusicStreamResolver
import com.streamcloud.app.data.ytmusic.YtStreamIdentity
import com.streamcloud.app.data.ytmusic.PlaybackLatencyTrace
import com.streamcloud.app.data.ytmusic.YtmPlaylist
import com.streamcloud.app.data.ytmusic.YtmSong
import com.streamcloud.app.data.ytmusic.YtPlayback
import com.streamcloud.app.wear.WearMusicProtocol
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

internal fun resolvedStreamDataLength(
    position: Long,
    requestedLength: Long,
    contentLength: Long?,
    requiresByteRange: Boolean,
): Long {
    if (
        !requiresByteRange ||
        requestedLength != androidx.media3.common.C.LENGTH_UNSET.toLong()
    ) {
        return requestedLength
    }
    return contentLength
        ?.minus(position)
        ?.takeIf { it > 0L }
        ?: requestedLength
}

internal fun shouldRestoreSavedMusicQueue(
    isMobileBuild: Boolean,
    persistentQueueEnabled: Boolean,
    currentItemCount: Int,
): Boolean = isMobileBuild && persistentQueueEnabled && currentItemCount == 0

private fun equalPowerFadeIn(fraction: Float): Float =
    kotlin.math.sin((fraction.coerceIn(0f, 1f) * Math.PI / 2.0)).toFloat()

private fun equalPowerFadeOut(fraction: Float): Float =
    kotlin.math.cos((fraction.coerceIn(0f, 1f) * Math.PI / 2.0)).toFloat()

@OptIn(UnstableApi::class)
class MusicPlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private var audioFx: AudioFx? = null
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private lateinit var playerCache: SimpleCache
    private lateinit var downloadCache: SimpleCache
    private lateinit var dataSourceFactory: ResolvingDataSource.Factory
    private lateinit var bufferedCacheDataSourceFactory: CacheDataSource.Factory
    private val bufferedPrefetchJobs = ConcurrentHashMap<String, Job>()
    private val bufferedPrefetchWriters = ConcurrentHashMap<String, CacheWriter>()
    private val bufferedPrefetchPermit = Semaphore(1)
    private val widgetUpdateGeneration = AtomicLong(0)
    private var widgetUpdateJob: Job? = null
    @Volatile private var widgetRecentArtworkUrls: List<String> = emptyList()
    private var lastWatchAutoOpenAtMs = 0L

    // ── Crossfade engine ──────────────────────────────────────────────────────
    // True crossfade uses TWO ExoPlayer instances.
    //
    //  exoPlayer  — primary (owns the MediaSession / notification).
    //  xfPlayer   — secondary, spun up `crossfadeDurationMs` before the end of
    //               the current track and immediately starts playing the next
    //               track at volume 0.  Both fade in opposite directions so the
    //               listener hears a smooth overlap.
    //
    // After the primary player advances to the next track (onMediaItemTransition)
    // the primary is seeked to match xfPlayer's current position and both do a
    // final silent hand-off: xfPlayer stays audible until the primary has
    // buffered, then the primary unmutes and xfPlayer is released.
    @Volatile private var crossfadeDurationMs: Long = 0L
    private var xfPlayer: ExoPlayer? = null          // secondary cross-fade player
    private var xfCrossfading: Boolean = false        // cross-fade in progress
    private var xfStartMs: Long = 0L                 // wall-clock when xf began
    private var xfNextMediaItem: MediaItem? = null   // guard against double-init
    private var xfHandoffPending: Boolean = false    // waiting for primary to buffer
    private var xfHandoffXfPlayer: ExoPlayer? = null // secondary ref during handoff
    private var xfHandoffStartMs: Long = 0L          // wall-clock when the final handoff fade began
    private var xfHandoffTargetPositionMs: Long = -1L
    private lateinit var exoPlayer: ExoPlayer
    private var sonosVolumePlayer: SonosVolumePlayer? = null

    private fun stopSecondaryMusicPlayers() {
        val crossfade = xfPlayer
        val handoff = xfHandoffXfPlayer
        xfPlayer = null
        xfHandoffXfPlayer = null
        xfCrossfading = false
        xfHandoffPending = false
        xfNextMediaItem = null
        xfStartMs = 0L
        xfHandoffStartMs = 0L
        xfHandoffTargetPositionMs = -1L
        runCatching { crossfade?.stop() }
        runCatching { crossfade?.release() }
        if (handoff !== crossfade) {
            runCatching { handoff?.stop() }
            runCatching { handoff?.release() }
        }
        if (::exoPlayer.isInitialized) exoPlayer.volume = 1f
    }

    @Volatile private var ytLibrary: YtMusicLibrary = YtMusicLibrary()
    @Volatile private var ytHomeFeed: YtMusicHomeFeed = YtMusicHomeFeed()

    @Volatile private var isCurrentLiked: Boolean = false
    /**
     * A GVS URL can be invalidated by YouTube even though its `expire=` value is hours away, or
     * answer the first Media3 range read with an out-of-range source error. Retrying that exact
     * cached URL just repeats the failure. Track one automatic refresh per song and remember the
     * rejecting Innertube client so the resolver selects the next client.
     */
    private val youtubeStreamRecoveryAttempts = ConcurrentHashMap<String, Int>()
    private val rejectedYouTubeClientsByVideoId =
        ConcurrentHashMap<String, MutableSet<String>>()
    private val rejectedStreamFingerprintsByVideoId =
        ConcurrentHashMap<String, MutableSet<String>>()
    private val loggedCdn403Fingerprints = ConcurrentHashMap.newKeySet<String>()
    /**
     * A 403 means an Innertube URL was accepted by the player API but rejected by the CDN. On the
     * automatic recovery path, use an independent maintained extractor before trying more URLs from
     * the same client family.
     */
    private val preferMaintainedExtractorVideoIds = ConcurrentHashMap.newKeySet<String>()
    private val carSearchResults =
        ConcurrentHashMap<String, CachedCarSearchOutcome>()
    private val localMedia by lazy { LocalMediaRepository(applicationContext) }
    private var localAudioObserver: android.database.ContentObserver? = null
    @Volatile private var androidAutoQuickAddDestination: String = ""
    @Volatile private var androidAutoPinnedPlaylists: List<AndroidAutoPinnedPlaylist> = emptyList()
    @Volatile private var queuePersistenceEnabled: Boolean = true
    private var lastQueueSnapshotAtMs: Long = 0L
    private val queuePrefs by lazy {
        applicationContext.getSharedPreferences(QUEUE_STATE_PREFS, android.content.Context.MODE_PRIVATE)
    }

    private data class ResolvedStream(
        val url: String,
        val userAgent: String,
        val requiresWebSessionHeaders: Boolean,
        val sessionFingerprint: String? = null,
        val webSessionHeaders: Map<String, String> = emptyMap(),
        val contentLength: Long? = null,
        val requiresByteRange: Boolean = true,
        val generation: Long = 0L,
    )

    private data class PersistedQueueSnapshot(
        val items: List<MediaItem>,
        val currentIndex: Int,
        val positionMs: Long,
        val repeatMode: Int,
        val shuffleModeEnabled: Boolean,
    )

    private data class AndroidAutoLocalTrackState(
        val recent: List<TrackEntity>,
        val liked: List<TrackEntity>,
        val mostPlayed: List<TrackEntity>,
        val downloaded: List<TrackEntity>,
    )

    private data class CachedCarSearchOutcome(
        val outcome: AndroidAutoSearchOutcome<MediaItem>,
        val expiresAtMs: Long,
    )




    private val sl by lazy { ServiceLocator.get(applicationContext) }

    override fun onCreate() {
        super.onCreate()

        playerCache = DownloadCaches.playerCache(this)
        downloadCache = DownloadCaches.downloadCache(this)

        dataSourceFactory = buildDataSourceFactory()
        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(dataSourceFactory)

        val musicAudioAttrs = androidx.media3.common.AudioAttributes.Builder()
            .setUsage(androidx.media3.common.C.USAGE_MEDIA)
            .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            // Start as soon as enough audio is available for a smooth first beat. Keep Media3's
            // generous steady-state buffer and rebuffer thresholds so this only improves the
            // initial tap-to-audio delay rather than trading playback stability for speed.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        50_000,
                        50_000,
                        750,
                        2_000,
                    )
                    .build(),
            )
            .setAudioAttributes(musicAudioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                playWhenReady = false
                addListener(object : androidx.media3.common.Player.Listener {
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        val traceVideoId = currentMediaItem?.mediaMetadata?.extras
                            ?.getString(YtPlayback.EXTRA_VIDEO_ID)
                            ?: youtubeVideoId(currentMediaItem?.mediaId)
                        val traceAttemptId = currentMediaItem?.mediaMetadata?.extras
                            ?.takeIf { it.containsKey(YtPlayback.EXTRA_PLAYBACK_ATTEMPT_ID) }
                            ?.getLong(YtPlayback.EXTRA_PLAYBACK_ATTEMPT_ID)
                        if (retryWithFreshYoutubeStream(error)) {
                            if (traceVideoId != null) {
                                PlaybackLatencyTrace.mark(traceVideoId, "player-error-retrying-${error.errorCode}")
                            }
                            return
                        }
                        if (traceVideoId != null && traceAttemptId != null) {
                            PlaybackLatencyTrace.abort(
                                traceVideoId,
                                traceAttemptId,
                                "player-error-${error.errorCode}",
                            )
                        }
                        AppLogger.e(TAG, "ExoPlayer error code=${error.errorCode} msg=${error.message}", error.cause)
                    }
                    override fun onAudioSessionIdChanged(audioSessionId: Int) {
                        audioFx?.updateAudioSessionId(audioSessionId)
                    }
                    override fun onPlaybackStateChanged(state: Int) {
                        val label = when (state) {
                            androidx.media3.common.Player.STATE_IDLE -> "IDLE"
                            androidx.media3.common.Player.STATE_BUFFERING -> "BUFFERING"
                            androidx.media3.common.Player.STATE_READY -> "READY"
                            androidx.media3.common.Player.STATE_ENDED -> "ENDED"
                            else -> "UNKNOWN($state)"
                        }
                        AppLogger.i(TAG, "playback state → $label")
                        val traceVideoId = currentMediaItem?.mediaMetadata?.extras
                            ?.getString(YtPlayback.EXTRA_VIDEO_ID)
                            ?: youtubeVideoId(currentMediaItem?.mediaId)
                        if (traceVideoId != null) {
                            when (state) {
                                androidx.media3.common.Player.STATE_BUFFERING ->
                                    PlaybackLatencyTrace.mark(traceVideoId, "media3-buffering")
                                androidx.media3.common.Player.STATE_READY ->
                                    PlaybackLatencyTrace.mark(traceVideoId, "media3-ready")
                            }
                        }
                        if (state == androidx.media3.common.Player.STATE_READY) {
                            persistQueueSnapshot(exoPlayer, force = true)
                            // Timeline/transition callbacks can fire while the selected item is
                            // still resolving. Only let queue URL and byte warming begin after the
                            // foreground item has enough buffered audio to start.
                            prefetchUpcomingStreams()
                        } else if (state == androidx.media3.common.Player.STATE_BUFFERING) {
                            cancelObsoleteBufferedPrefetches(emptySet())
                        }
                    }
                    override fun onIsPlayingChanged(playing: Boolean) {
                        if (!playing) persistQueueSnapshot(exoPlayer, force = true)
                        if (playing) {
                            val traceVideoId = currentMediaItem?.mediaMetadata?.extras
                                ?.getString(YtPlayback.EXTRA_VIDEO_ID)
                                ?: youtubeVideoId(currentMediaItem?.mediaId)
                            val traceAttemptId = currentMediaItem?.mediaMetadata?.extras
                                ?.takeIf { it.containsKey(YtPlayback.EXTRA_PLAYBACK_ATTEMPT_ID) }
                                ?.getLong(YtPlayback.EXTRA_PLAYBACK_ATTEMPT_ID)
                            if (traceVideoId != null && traceAttemptId != null) {
                                PlaybackLatencyTrace.finish(
                                    traceVideoId,
                                    traceAttemptId,
                                    "first-audio",
                                )
                            }
                        }
                        val sonosOwnsPlayback =
                            com.streamcloud.app.data.sonos.SonosRepository.castState.value is
                                com.streamcloud.app.data.sonos.SonosRepository.CastState.Casting
                        if (sonosOwnsPlayback && (playing || playWhenReady)) {
                            // A queue skip, crossfade hand-off, or external media control can
                            // briefly re-arm the phone player while Sonos owns the queue.
                            exoPlayer.playWhenReady = false
                            exoPlayer.pause()
                        }
                        val nowMs = SystemClock.elapsedRealtime()
                        if (
                            shouldAutoOpenWearNowPlaying(
                                isPlaying = playing,
                                sonosOwnsPlayback = sonosOwnsPlayback,
                                nowMs = nowMs,
                                lastOpenedAtMs = lastWatchAutoOpenAtMs,
                            )
                        ) {
                            lastWatchAutoOpenAtMs = nowMs
                            autoOpenWatchNowPlaying()
                        }
                        // The cast flow pauses the primary session player before replacing a
                        // Sonos URI. A secondary crossfade player is not session-owned, so it
                        // must be stopped explicitly or the upcoming song can leak from the phone.
                        if (sonosOwnsPlayback || (!playing && !playWhenReady)) {
                            stopSecondaryMusicPlayers()
                        }
                    }
                    override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                        persistQueueSnapshot(exoPlayer, force = true)
                        val sonosOwnsPlayback =
                            com.streamcloud.app.data.sonos.SonosRepository.castState.value is
                                com.streamcloud.app.data.sonos.SonosRepository.CastState.Casting
                        if (sonosOwnsPlayback) {
                            exoPlayer.playWhenReady = false
                            exoPlayer.pause()
                            stopSecondaryMusicPlayers()
                        }
                        mediaItem?.let { item ->
                            youtubeVideoId(item.mediaId)?.let { videoId ->
                                // A newly started track gets its own one-shot 403 recovery budget.
                                youtubeStreamRecoveryAttempts.remove(videoId)
                                rejectedYouTubeClientsByVideoId.remove(videoId)
                                rejectedStreamFingerprintsByVideoId.remove(videoId)
                                preferMaintainedExtractorVideoIds.remove(videoId)
                            }
                        }
                        // Keep the next few queue entries warm after every transition, including
                        // queues created by Android Auto or another MediaSession client.
                        prefetchUpcomingStreams()
                        refreshLikedState()
                        if (!sonosOwnsPlayback && xfCrossfading) {
                            // Primary advanced to the next track while xfPlayer was fading in.
                            // Hand off: keep xfPlayer audible, seek primary to match, then swap.
                            val xf = xfPlayer
                            xfCrossfading = false
                            xfPlayer = null
                            xfNextMediaItem = null
                            if (xf != null && xf.playbackState != Player.STATE_IDLE) {
                                val syncPos = xf.currentPosition.coerceAtLeast(0L)
                                exoPlayer.volume = 0f
                                xfHandoffTargetPositionMs = syncPos
                                if (syncPos > 0L) exoPlayer.seekTo(syncPos)
                                xfHandoffPending = true
                                xfHandoffXfPlayer = xf
                                xfHandoffStartMs = 0L
                            } else {
                                xf?.release()
                                xfHandoffTargetPositionMs = -1L
                                exoPlayer.volume = 1f
                            }
                        } else if (!sonosOwnsPlayback) {
                            // No active crossfade — restore full volume (e.g. very short track
                            // that ended before the fade-out window even started).
                            exoPlayer.volume = 1f
                        }
                        refreshMusicWidget()
                    }
                    override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                        refreshMusicWidget()
                    }
                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int,
                    ) {
                        persistQueueSnapshot(exoPlayer, force = true)
                    }
                    override fun onTimelineChanged(
                        timeline: androidx.media3.common.Timeline,
                        reason: Int,
                    ) {
                        persistQueueSnapshot(exoPlayer, force = true)
                        // Queue edits do not always produce a transition immediately (for example,
                        // when a user adds several songs while the current item is playing).
                        prefetchUpcomingStreams()
                    }
                    override fun onRepeatModeChanged(repeatMode: Int) {
                        if (::exoPlayer.isInitialized) persistQueueSnapshot(exoPlayer, force = true)
                        session?.setCustomLayout(buildCustomLayout())
                    }
                    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                        if (::exoPlayer.isInitialized) persistQueueSnapshot(exoPlayer, force = true)
                    }
                })
            }

        val sessionActivityIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(sessionActivityIntent)
            .build()
        session?.let { mediaSession ->
            runCatching {
                @Suppress("DEPRECATION")
                val token = MediaSessionCompat.Token.fromToken(mediaSession.platformToken)
                androidAutoCompatSessionToken.value = token
            }.onFailure {
                AppLogger.w(TAG, "Couldn't create the Android Auto playback token: ${it.message}")
            }
        }
        session?.setCustomLayout(buildCustomLayout())
        sonosVolumePlayer = SonosVolumePlayer(player)
        ioScope.launch(Dispatchers.Main) {
            var volumeRoutedToSonos = false
            combine(
                com.streamcloud.app.data.sonos.SonosRepository.castState,
                com.streamcloud.app.data.sonos.SonosRepository.sonosVolume,
            ) { state, volume ->
                (state is com.streamcloud.app.data.sonos.SonosRepository.CastState.Casting) to volume
            }.collect { (routeToSonos, volume) ->
                if (routeToSonos != volumeRoutedToSonos) {
                    session?.setPlayer(if (routeToSonos) sonosVolumePlayer ?: player else player)
                    volumeRoutedToSonos = routeToSonos
                }
                if (routeToSonos) sonosVolumePlayer?.notifyDeviceVolumeChanged(volume)
            }
        }

        audioFx = AudioFx(applicationContext, player.audioSessionId).also { it.start() }
        exoPlayer = player
        restoreSavedQueueOnMobile(player)
        refreshMusicWidget()
        localAudioObserver = object : android.database.ContentObserver(
            android.os.Handler(android.os.Looper.getMainLooper()),
        ) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                notifyAndroidAutoBrowseChanged(setOf(SONGS_ID))
            }
        }.also { observer ->
            contentResolver.registerContentObserver(
                android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
        }
        ioScope.launch {
            val tracks = LibraryDb.get(applicationContext).tracks()
            combine(
                tracks.recent(),
                tracks.liked(),
                tracks.mostPlayed(),
                tracks.downloaded(),
            ) { recent, liked, mostPlayed, downloaded ->
                AndroidAutoLocalTrackState(recent, liked, mostPlayed, downloaded)
            }
                .distinctUntilChanged()
                .collectLatest { state ->
                widgetRecentArtworkUrls = state.recent
                    .mapNotNull { it.thumbnail?.takeIf(String::isNotBlank) }
                    .take(5)
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    refreshMusicWidget()
                }
                notifyAndroidAutoBrowseChanged(AndroidAutoBrowsePolicy.localTrackParents)
            }
        }
        ioScope.launch {
            val playlistsDao = LibraryDb.get(applicationContext).localPlaylists()
            playlistsDao.allPlaylists()
                .distinctUntilChanged()
                .collectLatest { playlists ->
                    val affectedParents = AndroidAutoBrowsePolicy.localPlaylistParents +
                        playlists.map { "$LOCAL_PLAYLIST_PREFIX${it.id}" }
                    notifyAndroidAutoBrowseChanged(affectedParents)
                    val playlistTrackFlows = playlists.map { playlistsDao.tracksForPlaylist(it.id) }
                    if (playlistTrackFlows.isNotEmpty()) {
                        combine(playlistTrackFlows) { it.toList() }
                            .collectLatest {
                                notifyAndroidAutoBrowseChanged(
                                    playlists.map { "$LOCAL_PLAYLIST_PREFIX${it.id}" }.toSet(),
                                )
                            }
                    }
                }
        }

        // Keep crossfadeDurationMs in sync with the DataStore setting.
        ioScope.launch {
            sl.settings.crossfadeDuration.collect { raw ->
                val secs = raw.toLongOrNull() ?: 0L
                crossfadeDurationMs = secs * 1_000L
                if (crossfadeDurationMs <= 0L) {
                    // Crossfade turned off — abort any in-progress xfPlayer on main thread.
                    ioScope.launch(Dispatchers.Main) {
                        if (::exoPlayer.isInitialized) {
                            xfPlayer?.let { xf -> xf.stop(); xf.release() }
                            xfPlayer = null
                            xfCrossfading = false
                            xfNextMediaItem = null
                            xfHandoffXfPlayer?.let { xf -> xf.stop(); xf.release() }
                            xfHandoffXfPlayer = null
                            xfHandoffPending = false
                            xfHandoffStartMs = 0L
                            xfHandoffTargetPositionMs = -1L
                            exoPlayer.volume = 1f
                        }
                    }
                }
            }
        }

        // ── Crossfade monitor (50 ms poll, main thread) ──────────────────────────
        // Three phases:
        //
        //  HANDOFF   — xfPlayer finished the fade-in; primary is seeking to sync pos.
        //               Keep xfPlayer audible until primary is buffered, then swap.
        //
        //  CROSSFADE — both players running; ramp exoPlayer 1→0, xfPlayer 0→1.
        //
        //  IDLE      — normal playback.  When `remaining ≤ cfMs`, spin up xfPlayer
        //               with the next track and enter CROSSFADE.
        ioScope.launch(Dispatchers.Main) {
            while (true) {
                delay(50L)
                if (!::exoPlayer.isInitialized) continue
                if (exoPlayer.isPlaying) persistQueueSnapshot(exoPlayer)
                val cfMs = crossfadeDurationMs

                // ── HANDOFF phase ──────────────────────────────────────────────
                if (xfHandoffPending) {
                    val hf = xfHandoffXfPlayer
                    when {
                        exoPlayer.playbackState == Player.STATE_READY &&
                            exoPlayer.isPlaying &&
                            kotlin.math.abs(
                                exoPlayer.currentPosition - xfHandoffTargetPositionMs,
                            ) <= 500L -> {
                            // Primary has buffered at the sync position. Blend it back in
                            // instead of switching players at full volume in one frame; the
                            // abrupt switch was audible as a click or wobble at track start.
                            if (xfHandoffStartMs == 0L) {
                                xfHandoffStartMs = System.currentTimeMillis()
                            }
                            val handoffFraction = (
                                (System.currentTimeMillis() - xfHandoffStartMs).toFloat() /
                                    CROSSFADE_HANDOFF_DURATION_MS.toFloat()
                                ).coerceIn(0f, 1f)
                            exoPlayer.volume = equalPowerFadeIn(handoffFraction)
                            hf?.volume = equalPowerFadeOut(handoffFraction)
                            if (handoffFraction >= 1f) {
                                hf?.stop(); hf?.release()
                                xfHandoffXfPlayer = null
                                xfHandoffPending = false
                                xfHandoffStartMs = 0L
                                xfHandoffTargetPositionMs = -1L
                            }
                        }
                        hf != null && hf.isPlaying -> {
                            // Primary still buffering — keep secondary audible so there's no gap.
                            if (hf.volume < 1f) hf.volume = 1f
                        }
                        else -> {
                            // Secondary gone or stalled — just restore primary.
                            exoPlayer.volume = 1f
                            xfHandoffXfPlayer = null
                            xfHandoffPending = false
                            xfHandoffStartMs = 0L
                            xfHandoffTargetPositionMs = -1L
                        }
                    }
                    continue
                }

                // ── Crossfade disabled ─────────────────────────────────────────
                if (cfMs <= 0L) {
                    // Abort any lingering secondary player (safety net for the settings change).
                    xfPlayer?.let { xf -> xf.stop(); xf.release(); xfPlayer = null }
                    xfCrossfading = false; xfNextMediaItem = null
                    if (exoPlayer.volume < 1f) exoPlayer.volume = 1f
                    continue
                }

                // ── CROSSFADE phase ────────────────────────────────────────────
                if (xfCrossfading) {
                    val xf = xfPlayer
                    val elapsed = System.currentTimeMillis() - xfStartMs
                    val fraction = (elapsed.toFloat() / cfMs.toFloat()).coerceIn(0f, 1f)
                    exoPlayer.volume = equalPowerFadeOut(fraction)
                    xf?.volume = equalPowerFadeIn(fraction)
                    continue
                }

                // ── IDLE: watch for the fade-out window ────────────────────────
                if (exoPlayer.playbackState != Player.STATE_READY || !exoPlayer.isPlaying) {
                    if (exoPlayer.volume < 1f) exoPlayer.volume = 1f
                    continue
                }
                val duration = exoPlayer.duration
                val position = exoPlayer.currentPosition
                if (duration <= 0L || position < 0L) continue

                val remaining = duration - position
                if (remaining > cfMs) {
                    // Outside the fade-out window — full volume.
                    if (exoPlayer.volume < 1f) exoPlayer.volume = 1f
                    continue
                }
                if (remaining <= 0L) continue  // already ended; transition handles it

                // Inside the fade-out window: determine the next track.
                val currentIdx = exoPlayer.currentMediaItemIndex
                val nextIdx = when (exoPlayer.repeatMode) {
                    Player.REPEAT_MODE_ONE -> currentIdx          // same track repeats
                    Player.REPEAT_MODE_ALL ->
                        if (exoPlayer.mediaItemCount > 0)
                            (currentIdx + 1) % exoPlayer.mediaItemCount
                        else -1
                    else ->
                        if (currentIdx < exoPlayer.mediaItemCount - 1) currentIdx + 1 else -1
                }
                if (nextIdx < 0) {
                    // No next track — just let the track end naturally.
                    exoPlayer.volume = equalPowerFadeOut(
                        1f - (remaining.toFloat() / cfMs.toFloat()).coerceIn(0f, 1f),
                    )
                    continue
                }

                if (xfPlayer == null) {
                    // Spin up the secondary player for the upcoming track.
                    val nextItem = runCatching { exoPlayer.getMediaItemAt(nextIdx) }.getOrNull()
                    if (nextItem != null && nextItem.mediaId != xfNextMediaItem?.mediaId) {
                        xfNextMediaItem = nextItem
                        // Align xfStartMs so that elapsed = cfMs - remaining at this instant.
                        xfStartMs = System.currentTimeMillis() - (cfMs - remaining)
                        xfCrossfading = true

                        val xf = ExoPlayer.Builder(this@MusicPlaybackService)
                            .setMediaSourceFactory(
                                DefaultMediaSourceFactory(this@MusicPlaybackService)
                                    .setDataSourceFactory(dataSourceFactory)
                            )
                            .setAudioAttributes(musicAudioAttrs, false)
                            .build()
                        // Initial volume mirrors how far into the crossfade window we already are.
                        xf.volume = equalPowerFadeIn(
                            (1f - remaining.toFloat() / cfMs.toFloat()).coerceIn(0f, 1f),
                        )
                        xf.setMediaItem(attachUri(nextItem))
                        xf.prepare()
                        xf.playWhenReady = true
                        xfPlayer = xf
                    }
                }
                // Fade out primary while crossfade is underway.
                exoPlayer.volume = equalPowerFadeOut(
                    (1f - remaining.toFloat() / cfMs.toFloat()).coerceIn(0f, 1f),
                )
            }
        }

        YtPlayerUtils.appContext = applicationContext
        ioScope.launch { YtPlayerUtils.warmUp() }




        ioScope.launch {
            sl.settings.ytMusicCookie.collectLatest { cookie ->
                YtPlayerUtils.ytMusicCookie = cookie
                if (cookie.isNotBlank()) {
                    // Keep account/library hydration away from the cold player startup window.
                    delay(AUTHENTICATED_LIBRARY_SYNC_DELAY_MS)
                    ytLibrary = YtMusicLibraryRepository.sync(cookie)
                    ytHomeFeed = YtMusicHomeRepository.load(cookie)
                    notifyAndroidAutoBrowseChanged(AndroidAutoBrowsePolicy.remoteLibraryParents)
                    refreshLikedState()
                } else {
                    ytLibrary = YtMusicLibrary()
                    ytHomeFeed = YtMusicHomeFeed()
                    notifyAndroidAutoBrowseChanged(AndroidAutoBrowsePolicy.remoteLibraryParents)
                    refreshLikedState()
                }
            }
        }




        ioScope.launch {
            sl.settings.contentLanguage.collect { YtPlayerUtils.contentLanguage = it }
        }
        ioScope.launch {
            sl.settings.contentCountry.collect { YtPlayerUtils.contentCountry = it }
        }
        ioScope.launch {
            sl.settings.androidAutoQuickAddDestination.collect {
                androidAutoQuickAddDestination = it
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    session?.setCustomLayout(buildCustomLayout())
                }
            }
        }
        ioScope.launch {
            sl.settings.androidAutoPinnedPlaylists.collect { playlists ->
                androidAutoPinnedPlaylists = playlists
                notifyAndroidAutoBrowseChanged(setOf(ROOT_ID, PINNED_PLAYLISTS_ID))
            }
        }
        ioScope.launch {
            sl.settings.persistentQueue.collect { enabled ->
                queuePersistenceEnabled = enabled
                if (!enabled) queuePrefs.edit().remove(QUEUE_STATE_KEY).apply()
            }
        }
        ioScope.launch {
            combine(
                sl.settings.androidAutoVisibleSections,
                sl.settings.androidAutoSectionOrder,
            ) { visible, order -> visible to order }
                .distinctUntilChanged()
                .collect {
                    notifyAndroidAutoBrowseChanged(AndroidAutoBrowsePolicy.sectionSettingsParents)
                }
        }
        ioScope.launch {
            sl.settings.androidAutoShowYoutubeSuggestions
                .distinctUntilChanged()
                .collect {
                    notifyAndroidAutoBrowseChanged(AndroidAutoBrowsePolicy.suggestionSettingsParents)
                }
        }
        ioScope.launch {
            sl.settings.musicHomeProvider
                .distinctUntilChanged()
                .collect {
                    carSearchResults.clear()
                    notifyAndroidAutoBrowseChanged(ANDROID_AUTO_SOURCE_PARENTS)
                }
        }
        ioScope.launch {
            sl.settings.spotifyCookie
                .distinctUntilChanged()
                .collect {
                    if (sl.settings.musicHomeProvider.first() == MusicProvider.Spotify) {
                        carSearchResults.clear()
                        notifyAndroidAutoBrowseChanged(ANDROID_AUTO_SOURCE_PARENTS)
                    }
                }
        }
    }



    private fun buildDataSourceFactory(): ResolvingDataSource.Factory {









        // Force IPv4-only DNS for CDN requests.
        //
        // YouTube's player API embeds the source IP of the player request into the CDN URL
        // as `ip=<address>`.  If the player API goes via IPv4 (e.g. 82.132.x.x) but the
        // ExoPlayer OkHttp client connects to googlevideo.com via IPv6 (OkHttp's default
        // "Happy Eyeballs" prefers IPv6 when available), the CDN sees a different source IP
        // and returns HTTP 403 with an *empty body* — the exact symptom we observed.
        //
        // Fix: filter DNS results to IPv4 addresses only so the CDN request IP always
        // matches the `ip=` embedded in the URL.  Fall back to any address if no IPv4
        // record is available (shouldn't happen for googlevideo.com, but safe fallback).
        val ipv4OnlyDns = object : okhttp3.Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> =
                okhttp3.Dns.SYSTEM.lookup(hostname)
                    .filter { it is java.net.Inet4Address }
                    .ifEmpty { okhttp3.Dns.SYSTEM.lookup(hostname) }
        }

        val streamOkHttp = OkHttpClient.Builder()
            .dns(ipv4OnlyDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                val host = req.url.host
                val builder = req.newBuilder()
                val streamSessionMarker = req.header(STREAM_WEB_SESSION_HEADER)
                val traceVideoId = req.header(STREAM_VIDEO_ID_HEADER)
                val useWebSessionHeaders = when (streamSessionMarker) {
                    // The resolving data source explicitly marks every music stream. This must win
                    // over its user agent: a maintained extractor can resolve via a web page but
                    // deliberately play anonymously, and adding a logged-in browser session to
                    // that URL causes the CDN 403 this fallback is designed to avoid.
                    STREAM_WEB_SESSION_VALUE -> true
                    "0" -> false
                    // Redirects no longer carry the internal marker because it is stripped before
                    // the first network request. Only genuine browser streams use the web profile.
                    else -> req.header("User-Agent").orEmpty().startsWith("Mozilla/")
                }

                // This header tells the in-app interceptor which profile to apply. It must never
                // reach YouTube's CDN as an actual HTTP header.
                builder.removeHeader(STREAM_WEB_SESSION_HEADER)
                builder.removeHeader(STREAM_VIDEO_ID_HEADER)

                val response = chain.proceed(builder.build())
                traceVideoId?.let { videoId ->
                    PlaybackLatencyTrace.markOnce(
                        videoId = videoId,
                        key = "first-cdn-response",
                        stage = "first-cdn-${response.code}",
                    )
                }

                // Log 403 CDN response bodies — the body often contains the exact failure reason
                // (e.g. "Video unavailable", IP mismatch, missing auth) which is invisible from
                // the ExoPlayer error alone.
                if (response.code == 403 && host.contains("googlevideo.com")) {
                    val fingerprint = YtStreamIdentity.fingerprint(req.url.toString())
                    if (loggedCdn403Fingerprints.add(fingerprint)) {
                        val body = response.peekBody(400).string().take(300)
                        val sessionProfile = if (useWebSessionHeaders) "web" else "anonymous"
                        AppLogger.e(
                            TAG,
                            "CDN 403 ($sessionProfile client) fingerprint=$fingerprint body: $body",
                        )
                        AppLogger.e(TAG, "CDN 403 fingerprint=$fingerprint host=${req.url.host}")
                    }
                }

                response
            }
            .build()

        val httpFactory = OkHttpDataSource.Factory(streamOkHttp)

        val playerCacheFactory = CacheDataSource.Factory()
            .setCache(playerCache)
            .setUpstreamDataSourceFactory(httpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        // CacheWriter requires a CacheDataSource. This dedicated path checks playerCache first,
        // resolves the watch URL only on a miss, then writes the byte range back under the same
        // watch URL cache key used by the foreground player's custom cache key.
        bufferedCacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(playerCache)
            .setUpstreamDataSourceFactory(
                ResolvingDataSource.Factory(httpFactory) { dataSpec ->
                    resolveMusicDataSpec(dataSpec)
                },
            )
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val chainedCacheFactory = CacheDataSource.Factory()
            .setCache(downloadCache)
            .setUpstreamDataSourceFactory(playerCacheFactory)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        return ResolvingDataSource.Factory(chainedCacheFactory) { dataSpec ->
            resolveMusicDataSpec(dataSpec)
        }
    }

    private fun resolveMusicDataSpec(dataSpec: DataSpec): DataSpec {
        val cacheKey = dataSpec.key ?: dataSpec.uri.toString()
        val watchUrl = if (cacheKey.startsWith("http")) cacheKey
        else "https://music.youtube.com/watch?v=$cacheKey"

        // Completed downloads are stored under their DownloadRequest cache key (new requests use
        // the stable video ID; older requests may still use the watch URL). Playback media items
        // use the watch URL as their normal custom key, so rewrite it to the actual offline key.
        // Returning the original key misses the downloaded bytes and sends the YouTube HTML watch
        // page to Media3, which fails as UnrecognizedInputFormatException.
        com.streamcloud.app.data.downloads.YtMusicDownloadUtil
            .completedDownloadCacheKey(watchUrl)
            ?.let { downloadedCacheKey ->
                val requestedLength = if (dataSpec.length >= 0L) dataSpec.length else 1L
                if (downloadCache.isCached(downloadedCacheKey, dataSpec.position, requestedLength)) {
                    return dataSpec.buildUpon()
                        .setKey(downloadedCacheKey)
                        .build()
                }
                AppLogger.w(
                    TAG,
                    "Completed download index for $watchUrl has no bytes at ${dataSpec.position}; " +
                        "falling back to a fresh stream",
                )
            }

        // Legacy library items carry their file URI directly. Never query Room from Media3's
        // resolver thread; selected-track bookkeeping must not delay the first network read.
        if (dataSpec.uri.scheme == "file") return dataSpec

        // Always resolve to the real stream URL for everything else.
        // CacheDataSource handles player-cache hits transparently — there is no need
        // for an early-return here, and doing so would leave the raw watch URL as the
        // HTTP fallback, causing ExoPlayer to receive an HTML page when it seeks to an
        // uncached range (e.g. the moov atom at the end of a mp4 stream).
        val videoId = watchUrl.substringAfter("v=", "").substringBefore("&")
        val stream = resolveStreamUrl(videoId, watchUrl)

        val streamHeaders = buildMap {
            put("User-Agent", stream.userAgent)
            put(
                STREAM_WEB_SESSION_HEADER,
                if (stream.requiresWebSessionHeaders) STREAM_WEB_SESSION_VALUE else "0",
            )
            put(STREAM_VIDEO_ID_HEADER, videoId)
            putAll(stream.webSessionHeaders)
        }
        val resolvedLength = resolvedStreamDataLength(
            position = dataSpec.position,
            requestedLength = dataSpec.length,
            contentLength = stream.contentLength,
            requiresByteRange = stream.requiresByteRange,
        )
        return dataSpec.buildUpon()
            .setUri(stream.url.toUri())
            .setLength(resolvedLength)
            .setHttpRequestHeaders(
                dataSpec.httpRequestHeaders + streamHeaders
            )
            .build()
    }


    private fun resolveStreamUrl(videoId: String, watchUrl: String): ResolvedStream {
        val now = System.currentTimeMillis()

        val rejectedClients = rejectedYouTubeClientsByVideoId[videoId]?.toSet().orEmpty()
        val rejectedFingerprints =
            rejectedStreamFingerprintsByVideoId[videoId]?.toSet().orEmpty()
        val preferMaintainedExtractor = videoId in preferMaintainedExtractorVideoIds
        StreamUrlCache.getEntry(
            videoId,
            expectedSessionFingerprint = YtPlayerUtils.currentWebSessionFingerprint(),
            expectedAudioQuality = YtPlayerUtils.effectiveAudioQuality(),
        )?.takeIf { entry ->
            // Never resurrect the exact client that just returned a CDN 403.
            entry.clientLabel !in rejectedClients &&
                YtStreamIdentity.fingerprint(entry.url) !in rejectedFingerprints
        }?.let { entry ->
            val ttl = ((entry.expiryMs - now) / 1_000L).coerceAtLeast(0L)
            Log.d(TAG, "StreamUrlCache hit for $videoId (ttl=${ttl}s)")
            val webHeaders = webSessionHeadersFor(entry)
            if (webHeaders == null) {
                StreamUrlCache.remove(videoId)
                AppLogger.w(TAG, "Discarded $videoId because its web session changed before playback")
                return resolveStreamUrl(videoId, watchUrl)
            }
            return ResolvedStream(
                url = entry.url,
                userAgent = entry.userAgent,
                requiresWebSessionHeaders = entry.requiresWebSessionHeaders,
                sessionFingerprint = entry.sessionFingerprint,
                webSessionHeaders = webHeaders,
                contentLength = entry.contentLength,
                requiresByteRange = entry.requiresByteRange,
                generation = entry.generation,
            )
        }

        if (preferMaintainedExtractor) {
            resolveMaintainedExtractorStream(videoId, now, rejectedFingerprints)?.let { stream ->
                preferMaintainedExtractorVideoIds.remove(videoId)
                return stream
            }
            AppLogger.w(TAG, "Maintained extractor recovery failed for $videoId; trying Innertube fallback")
        }

        // Innertube is the primary resolver (matches Metrolist's YTPlayerUtils.playerResponseForPlayback).
        // Our client chain now includes ANDROID_VR_1_43 / ANDROID_VR_1_61 which return plain CDN
        // URLs that never need n-parameter descrambling — fast and reliable.
        // The maintained extractor chain remains a last resort for normal playback, but is
        // deliberately preferred after a CDN 403 above.
        val innertubeResult = runBlocking(Dispatchers.IO) {
            runCatching {
                YtMusicStreamResolver.resolveInnertube(
                    videoId = videoId,
                    excludedClientLabels = rejectedClients,
                )
            }
        }
        val entry = innertubeResult.getOrNull()
        if (entry != null) {
            val fingerprint = YtStreamIdentity.fingerprint(entry.url)
            if (fingerprint in rejectedFingerprints) {
                StreamUrlCache.remove(videoId)
                entry.clientLabel?.takeIf(String::isNotBlank)?.let { client ->
                    rejectedYouTubeClientsByVideoId
                        .computeIfAbsent(videoId) { ConcurrentHashMap.newKeySet() }
                        .add(client)
                    YtPlayerUtils.recordCdnFailure(client)
                }
                AppLogger.w(
                    TAG,
                    "Rejected duplicate refreshed stream for $videoId fingerprint=$fingerprint",
                )
                return resolveStreamUrl(videoId, watchUrl)
            }
            AppLogger.i(
                TAG,
                "Innertube resolved $videoId via ${entry.clientLabel} " +
                    "(cached ${(entry.expiryMs - now) / 1000}s, fingerprint=$fingerprint)",
            )
            val webHeaders = webSessionHeadersFor(entry)
            if (webHeaders == null) {
                StreamUrlCache.remove(videoId)
                AppLogger.w(TAG, "Discarded fresh $videoId URL because its web session changed")
                return resolveStreamUrl(videoId, watchUrl)
            }
            return ResolvedStream(
                url = entry.url,
                userAgent = entry.userAgent,
                requiresWebSessionHeaders = entry.requiresWebSessionHeaders,
                sessionFingerprint = entry.sessionFingerprint,
                webSessionHeaders = webHeaders,
                contentLength = entry.contentLength,
                requiresByteRange = entry.requiresByteRange,
                generation = entry.generation,
            )
        }
        AppLogger.w(TAG, "Innertube failed for $videoId: ${innertubeResult.exceptionOrNull()?.message}")

        resolveMaintainedExtractorStream(videoId, now, rejectedFingerprints)?.let { return it }

        val err = "Innertube, PipePipe, and BravePipe all failed to resolve stream for $videoId"
        AppLogger.e(TAG, err, innertubeResult.exceptionOrNull())
        error(err)
    }

    private fun resolveMaintainedExtractorStream(
        videoId: String,
        now: Long,
        rejectedFingerprints: Set<String> = emptySet(),
    ): ResolvedStream? {
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        val extracted = runBlocking(Dispatchers.IO) {
            runCatching { NewPipeRepository.resolveVerifiedAudioStream(watchUrl) }
        }.getOrElse { error ->
            AppLogger.w(TAG, "Maintained extractor failed for $videoId: ${error.message}")
            return null
        } ?: return null
        val fingerprint = YtStreamIdentity.fingerprint(extracted.url)
        if (fingerprint in rejectedFingerprints) {
            AppLogger.w(
                TAG,
                "${extracted.resolverLabel} returned rejected duplicate for $videoId " +
                    "fingerprint=$fingerprint",
            )
            return null
        }

        StreamUrlCache.put(
            videoId = videoId,
            url = extracted.url,
            userAgent = extracted.userAgent,
            expiryMs = now + 3_600_000L,
            clientLabel = extracted.resolverLabel,
            contentLength = null,
            requiresByteRange = true,
            generation = 0L,
        )
        AppLogger.i(
            TAG,
            "${extracted.resolverLabel} fallback resolved $videoId after range validation " +
                "fingerprint=$fingerprint",
        )
        return ResolvedStream(
            url = extracted.url,
            userAgent = extracted.userAgent,
            requiresWebSessionHeaders = false,
            sessionFingerprint = null,
            contentLength = null,
            requiresByteRange = true,
            generation = 0L,
        )
    }

    private fun webSessionHeadersFor(entry: StreamUrlCache.Entry): Map<String, String>? {
        if (!entry.requiresWebSessionHeaders) return emptyMap()
        val snapshot = YtPlayerUtils.currentWebSessionSnapshot()
        if (snapshot == null || snapshot.fingerprint != entry.sessionFingerprint) return null
        return snapshot.cdnHeaders(hasPoToken = entry.url.contains("pot="))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player ?: return
        persistQueueSnapshot(p, force = true)
        val sonosOwnsPlayback =
            com.streamcloud.app.data.sonos.SonosRepository.castState.value is
                com.streamcloud.app.data.sonos.SonosRepository.CastState.Casting
        // Sonos streams from the app's local proxy; keep its host service alive when the task is removed.
        if ((!p.playWhenReady || p.mediaItemCount == 0) && !sonosOwnsPlayback) stopSelf()
    }

    override fun onDestroy() {
        session?.player?.let { persistQueueSnapshot(it, force = true) }
        androidAutoCompatSessionToken.value = null
        localAudioObserver?.let(contentResolver::unregisterContentObserver)
        localAudioObserver = null
        bufferedPrefetchWriters.values.forEach { it.cancel() }
        bufferedPrefetchJobs.values.forEach { it.cancel() }
        bufferedPrefetchWriters.clear()
        bufferedPrefetchJobs.clear()
        ioScope.cancel()
        audioFx?.release(); audioFx = null
        xfPlayer?.stop(); xfPlayer?.release(); xfPlayer = null
        xfHandoffXfPlayer?.stop(); xfHandoffXfPlayer?.release(); xfHandoffXfPlayer = null
        session?.run { player.release(); release(); session = null }
        super.onDestroy()
    }

    /**
     * Playback resumption is requested by external MediaSession clients, but the mobile app's own
     * controller does not request it just by connecting. Restore the saved queue into the idle
     * session so the last track and position are visible immediately after a cold app start.
     */
    private fun restoreSavedQueueOnMobile(player: ExoPlayer) {
        if (BuildConfig.TV_BUILD) return
        ioScope.launch {
            val enabled = runCatching { sl.settings.persistentQueue.first() }
                .getOrDefault(false)
            queuePersistenceEnabled = enabled
            if (!enabled) return@launch
            val restored = restoredQueueSnapshot() ?: return@launch
            withContext(Dispatchers.Main) {
                if (
                    !shouldRestoreSavedMusicQueue(
                        isMobileBuild = !BuildConfig.TV_BUILD,
                        persistentQueueEnabled = queuePersistenceEnabled,
                        currentItemCount = player.mediaItemCount,
                    )
                ) {
                    return@withContext
                }
                player.playWhenReady = false
                player.repeatMode = restored.repeatMode
                player.shuffleModeEnabled = restored.shuffleModeEnabled
                player.setMediaItems(
                    restored.items,
                    restored.currentIndex,
                    restored.positionMs,
                )
                // Prepare silently so pressing Play resumes at the saved position without
                // requiring a second queue restoration round-trip.
                player.prepare()
                AppLogger.i(
                    TAG,
                    "Restored saved mobile music queue at index=${restored.currentIndex} " +
                        "positionMs=${restored.positionMs}",
                )
            }
        }
    }



    private fun buildCustomLayout(): List<CommandButton> {
        val repeatMode = session?.player?.repeatMode ?: Player.REPEAT_MODE_OFF
        val likeIcon = if (isCurrentLiked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED
        val repeatIcon = when (repeatMode) {
            Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE
            Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL
            else                   -> CommandButton.ICON_REPEAT_OFF
        }
        val likeBtn = CommandButton.Builder(likeIcon)
            .setSessionCommand(LIKE_COMMAND)
            .setDisplayName(if (isCurrentLiked) "Unlike" else "Like")
            .build()
        val repeatBtn = CommandButton.Builder(repeatIcon)
            .setSessionCommand(REPEAT_COMMAND)
            .setDisplayName("Repeat")
            .build()
        val quickAddBtn = androidAutoQuickAddDestination
            .takeIf { it.startsWith(LOCAL_DESTINATION_PREFIX) }?.let {
            CommandButton.Builder(CommandButton.ICON_PLAYLIST_ADD)
                .setSessionCommand(QUICK_ADD_COMMAND)
                .setDisplayName("Add to playlist")
                .build()
        }
        return listOfNotNull(likeBtn, repeatBtn, quickAddBtn)
    }

    private fun refreshLikedState() {
        ioScope.launch {
            // ExoPlayer is created on the main looper. The settings collector also calls
            // this method from Dispatchers.IO, so snapshot the current item on the player thread.
            val item = withContext(Dispatchers.Main.immediate) {
                session?.player?.currentMediaItem
            } ?: return@launch
            val url = item.mediaId
            val videoId = item.mediaMetadata.extras?.getString(YtPlayback.EXTRA_VIDEO_ID)
                ?.takeIf { it.isNotBlank() }
                ?: youtubeVideoId(url)
            val identity = AndroidAutoLikedContent.identity(url, videoId)
            val dao = LibraryDb.get(this@MusicPlaybackService).tracks()
            val locallyLiked = dao.isLiked(url).first() ?: false
            val remotelyLiked = ytLibrary.likedSongs.any { song ->
                AndroidAutoLikedContent.identity(
                    mediaId = "https://music.youtube.com/watch?v=${song.videoId}",
                    videoId = song.videoId,
                ) == identity
            }
            withContext(Dispatchers.Main.immediate) {
                // A track transition may finish while the local library query is running.
                // Never apply the old track's liked state to the new session item.
                if (session?.player?.currentMediaItem?.mediaId == url) {
                    isCurrentLiked = locallyLiked || remotelyLiked
                    session?.setCustomLayout(buildCustomLayout())
                }
            }
        }
    }

    /** Captures the latest Media3 metadata and coalesces duplicate transition/metadata callbacks. */
    private fun refreshMusicWidget() {
        if (!::exoPlayer.isInitialized) return
        val item = exoPlayer.currentMediaItem ?: return
        val metadata = item.mediaMetadata
        val generation = widgetUpdateGeneration.incrementAndGet()
        val title = metadata.title?.toString().orEmpty().ifBlank { "StreamCloud" }
        val artist = (metadata.artist ?: metadata.albumArtist)?.toString().orEmpty()
            .ifBlank { "Unknown artist" }
        val artworkUrl = metadata.artworkUri?.toString().orEmpty()
        val recentArtworkUrls = widgetRecentArtworkUrls
        val appContext = applicationContext

        widgetUpdateJob?.cancel()
        widgetUpdateJob = ioScope.launch {
            // A transition often emits both item and metadata callbacks. Coalesce them so the
            // widget performs one artwork render for the latest item only.
            delay(150)
            if (generation == widgetUpdateGeneration.get()) {
                MusicWidgetProvider.updateNowPlaying(
                    appContext,
                    title,
                    artist,
                    artworkUrl,
                    recentArtworkUrls,
                )
            }
        }
    }

    private fun autoOpenWatchNowPlaying() {
        val appContext = applicationContext
        ioScope.launch {
            runCatching {
                val nodes = Tasks.await(Wearable.getNodeClient(appContext).connectedNodes)
                val watch = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
                    ?: return@launch
                val intent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(WearMusicProtocol.AUTO_OPEN_NOW_PLAYING_URI),
                ).addCategory(Intent.CATEGORY_BROWSABLE)
                val helper = RemoteActivityHelper(
                    appContext,
                    ContextCompat.getMainExecutor(appContext),
                )
                Futures.getUnchecked(helper.startRemoteActivity(intent, watch.id))
            }.onFailure { error ->
                AppLogger.w(TAG, "Could not open StreamCloud on the connected watch", error)
            }
        }
    }

    /**
     * Warm the active queue item and a short runway of following tracks. Signed URLs are resolved
     * for the full runway, while the immediate following tracks also receive cached audio bytes.
     */
    private fun prefetchUpcomingStreams() {
        if (!::exoPlayer.isInitialized) return
        if (exoPlayer.playbackState != Player.STATE_READY) return
        var itemIndex = exoPlayer.currentMediaItemIndex
        if (itemIndex < 0 || exoPlayer.mediaItemCount == 0) return

        // Let Media3 choose the next index so shuffled queues, repeat-all wrapping, and repeat-one
        // use the exact same navigation order as the player itself.
        val visitedIndices = mutableSetOf<Int>()
        val timeline = exoPlayer.currentTimeline
        val videoIds = buildList {
            while (
                size < YtMusicStreamResolver.PLAYBACK_LOOKAHEAD_COUNT &&
                itemIndex >= 0 &&
                visitedIndices.add(itemIndex)
            ) {
                videoIdFor(exoPlayer.getMediaItemAt(itemIndex))?.let(::add)
                itemIndex = timeline.getNextWindowIndex(
                    itemIndex,
                    exoPlayer.repeatMode,
                    exoPlayer.shuffleModeEnabled,
                )
            }
        }
        YtMusicStreamResolver.primeQueue(videoIds, currentIndex = 0)
        prefetchBufferedQueueItems()
    }

    private fun prefetchMediaItems(items: Iterable<MediaItem>) {
        YtMusicStreamResolver.prime(items.mapNotNull(::videoIdFor))
    }

    private fun videoIdFor(item: MediaItem): String? =
        item.mediaMetadata.extras
            ?.getString(YtPlayback.EXTRA_VIDEO_ID)
            ?.takeIf { it.isNotBlank() }
            ?: youtubeVideoId(item.mediaId)

    /**
     * Resolve and cache the first bytes of a rolling set of upcoming tracks, not just their
     * signed URLs.
     * CacheWriter uses the same resolving/cache data source as the foreground player, so the
     * cached range is immediately reusable when Media3 transitions to that item.
     */
    private fun prefetchBufferedQueueItems() {
        if (!::dataSourceFactory.isInitialized || !::exoPlayer.isInitialized) return
        var itemIndex = exoPlayer.currentMediaItemIndex
        if (itemIndex < 0 || exoPlayer.mediaItemCount < 2) return

        val timeline = exoPlayer.currentTimeline
        val visitedIndices = mutableSetOf<Int>()
        val items = buildList {
            while (
                size < BUFFERED_PREFETCH_TRACK_COUNT + 1 &&
                itemIndex >= 0 &&
                visitedIndices.add(itemIndex)
            ) {
                add(exoPlayer.getMediaItemAt(itemIndex))
                itemIndex = timeline.getNextWindowIndex(
                    itemIndex,
                    exoPlayer.repeatMode,
                    exoPlayer.shuffleModeEnabled,
                )
            }
        }

        val upcomingItems = items.drop(1).take(BUFFERED_PREFETCH_TRACK_COUNT)
        val wantedVideoIds = upcomingItems.mapNotNull(::videoIdFor).toSet()
        cancelObsoleteBufferedPrefetches(wantedVideoIds)
        upcomingItems.forEach(::prefetchBufferedItem)
    }

    private fun prefetchBufferedItem(item: MediaItem) {
        val videoId = videoIdFor(item) ?: return
        val watchUrl = item.mediaId.takeIf { it.startsWith("http") } ?: return
        // Completed downloads are already served by downloadCache. Sending their watch URL to the
        // byte warmer would fetch HTML through the HTTP upstream instead of the downloaded audio.
        if (com.streamcloud.app.data.downloads.YtMusicDownloadUtil.isDownloaded(watchUrl)) return
        val job = ioScope.launch(start = CoroutineStart.LAZY) {
            try {
                bufferedPrefetchPermit.withPermit {
                    cacheBufferedPrefetch(videoId, watchUrl)
                }
                AppLogger.i(TAG, "Buffered next-track audio for $videoId")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                // Speculative buffering is best effort. The foreground player still resolves and
                // streams this item normally if the CDN, cache, or resolver rejects the warm-up.
                AppLogger.w(TAG, "Buffered prefetch failed for $videoId: ${error.message}")
            } finally {
                bufferedPrefetchJobs.remove(videoId)
            }
        }
        if (bufferedPrefetchJobs.putIfAbsent(videoId, job) == null) {
            job.start()
        } else {
            job.cancel()
        }
    }

    /**
     * Adapted from Metrolist's bounded PlaybackPreCache retry policy. Keep the Media3 cache key
     * and resolver used by foreground playback, but renew rejected signed URLs and retry transient
     * range failures instead of abandoning the warm-up on its first network error.
     *
     * Source: https://github.com/MetrolistGroup/Metrolist/blob/main/shared/src/jvmSharedMain/kotlin/com/metrolist/shared/playback/PlaybackPreCache.kt
     * License: GPL-3.0, compatible with StreamCloud's GPL-3.0-or-later license.
     */
    private suspend fun cacheBufferedPrefetch(videoId: String, watchUrl: String) {
        var urlRenewals = 0
        var transientRetries = 0
        while (true) {
            val dataSpec = DataSpec.Builder()
                .setUri(watchUrl)
                .setKey(watchUrl)
                .setPosition(0L)
                .setLength(BUFFERED_PREFETCH_BYTES)
                .build()
            val writer = CacheWriter(
                bufferedCacheDataSourceFactory.createDataSource(),
                dataSpec,
                ByteArray(BUFFERED_PREFETCH_BUFFER_BYTES),
                null,
            )
            bufferedPrefetchWriters[videoId] = writer
            try {
                writer.cache()
                return
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                when {
                    isYoutubeCdn403(error) && urlRenewals < BUFFERED_PREFETCH_MAX_URL_RENEWALS -> {
                        val rejected = rejectCachedYoutubeStream(
                            videoId = videoId,
                            preferMaintainedExtractor = true,
                        )
                        val preservesCompletedDownload =
                            evictRejectedYoutubeCache(videoId, watchUrl)
                        urlRenewals++
                        AppLogger.w(
                            TAG,
                            "Buffered prefetch got CDN 403 for $videoId; discarded " +
                                "${rejected?.clientLabel ?: "uncached"} URL and partial cache, " +
                                "renewal $urlRenewals/$BUFFERED_PREFETCH_MAX_URL_RENEWALS" +
                                if (preservesCompletedDownload) " (completed download preserved)" else "",
                        )
                    }
                    isTransientBufferedPrefetchFailure(error) &&
                        transientRetries < BUFFERED_PREFETCH_MAX_TRANSIENT_RETRIES -> {
                        val backoffMs = (BUFFERED_PREFETCH_RETRY_BASE_DELAY_MS shl transientRetries)
                            .coerceAtMost(BUFFERED_PREFETCH_RETRY_MAX_DELAY_MS)
                        transientRetries++
                        delay(backoffMs)
                    }
                    else -> throw error
                }
            } finally {
                bufferedPrefetchWriters.remove(videoId, writer)
            }
        }
    }

    private fun cancelObsoleteBufferedPrefetches(wantedVideoIds: Set<String>) {
        bufferedPrefetchWriters
            .filterKeys { it !in wantedVideoIds }
            .values
            .forEach { it.cancel() }
        bufferedPrefetchJobs
            .filterKeys { it !in wantedVideoIds }
            .values
            .forEach { it.cancel() }
    }

    private suspend fun toggleLike(): SessionResult {
        val activeSession = session
            ?: return likeCommandResult(SessionResult.RESULT_ERROR_UNKNOWN, "Playback is not available.")
        val item = withContext(Dispatchers.Main) {
            activeSession.player.currentMediaItem
        } ?: return likeCommandResult(SessionResult.RESULT_ERROR_BAD_VALUE, "Nothing is playing.")
        val url = item.mediaId.takeIf { it.isNotBlank() }
            ?: return likeCommandResult(SessionResult.RESULT_ERROR_BAD_VALUE, "This track cannot be liked.")
        val metadata = item.mediaMetadata
        val spotifyTrackId = metadata.extras
            ?.getString(YtPlayback.EXTRA_SPOTIFY_TRACK_ID)
            ?.takeIf(String::isNotBlank)
        if (spotifyTrackId != null) {
            val spotifyCookie = sl.settings.spotifyCookie.first()
            if (spotifyCookie.isBlank()) {
                return likeCommandResult(
                    SessionResult.RESULT_ERROR_UNKNOWN,
                    "Sign in to Spotify to change Liked Songs.",
                )
            }
            val currentlySaved = try {
                com.streamcloud.app.data.spotify.SpotifyPlaylistRepository
                    .isTrackSaved(spotifyCookie, spotifyTrackId)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return likeCommandResult(
                    SessionResult.RESULT_ERROR_UNKNOWN,
                    failure.message ?: "Spotify couldn't check Liked Songs.",
                )
            }
            val shouldSave = !currentlySaved
            try {
                com.streamcloud.app.data.spotify.SpotifyPlaylistRepository
                    .saveTrack(spotifyCookie, spotifyTrackId, saved = shouldSave)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return likeCommandResult(
                    SessionResult.RESULT_ERROR_UNKNOWN,
                    failure.message ?: "Spotify couldn't update Liked Songs.",
                )
            }
            withContext(Dispatchers.IO) {
                LibraryDb.get(this@MusicPlaybackService).tracks().setLikedAt(
                    url,
                    if (shouldSave) System.currentTimeMillis() else null,
                )
            }
            return likeCommandResult(
                SessionResult.RESULT_SUCCESS,
                if (shouldSave) "Added to Spotify Liked Songs." else "Removed from Spotify Liked Songs.",
            )
        }
        val videoId = metadata.extras?.getString(YtPlayback.EXTRA_VIDEO_ID)
            ?.takeIf { it.isNotBlank() }
            ?: youtubeVideoId(url)
        val dao = LibraryDb.get(this@MusicPlaybackService).tracks()
        val locallyLiked = dao.isLiked(url).first() ?: false
        val remotelyLiked = videoId != null && ytLibrary.likedSongs.any { it.videoId == videoId }
        val shouldLike = !(locallyLiked || remotelyLiked)
        val cookie = if (videoId != null) sl.settings.ytMusicCookie.first() else ""
        if (remotelyLiked && cookie.isBlank()) {
            return likeCommandResult(
                SessionResult.RESULT_ERROR_UNKNOWN,
                "Sign in to YouTube Music to remove this account Like.",
            )
        }

        val updateRemote = videoId != null && cookie.isNotBlank() && (shouldLike || remotelyLiked)
        if (updateRemote) {
            val stableVideoId = requireNotNull(videoId)
            val succeeded = if (shouldLike) {
                YtMusicLibraryRepository.likeSong(cookie, stableVideoId)
            } else {
                YtMusicLibraryRepository.unlikeSong(cookie, stableVideoId)
            }
            if (!succeeded) {
                return likeCommandResult(
                    SessionResult.RESULT_ERROR_UNKNOWN,
                    "YouTube Music couldn't update this Like. Check your connection and retry.",
                )
            }
            val updatedSong = YtmSong(
                videoId = stableVideoId,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                album = metadata.albumTitle?.toString(),
                thumbnail = metadata.artworkUri?.toString(),
                durationSeconds = null,
                isVideo = metadata.extras?.getBoolean(YtPlayback.EXTRA_IS_MUSIC_VIDEO, false) ?: false,
            )
            ytLibrary = ytLibrary.copy(
                likedSongs = if (shouldLike) {
                    listOf(updatedSong) + ytLibrary.likedSongs.filterNot { it.videoId == stableVideoId }
                } else {
                    ytLibrary.likedSongs.filterNot { it.videoId == stableVideoId }
                },
            )
        }

        runCatching {
            if (!shouldLike) {
                dao.setLikedAt(url, null)
            } else {
                val timestamp = System.currentTimeMillis()
                if (dao.byUrl(url) != null) {
                    dao.setLikedAt(url, timestamp)
                } else {
                    dao.upsert(
                        TrackEntity(
                            url = url,
                            title = metadata.title?.toString().orEmpty(),
                            artist = metadata.artist?.toString().orEmpty(),
                            durationSec = 0L,
                            thumbnail = metadata.artworkUri?.toString(),
                            likedAt = timestamp,
                        ),
                    )
                }
            }
        }.onFailure {
            AppLogger.w(TAG, "Couldn't mirror Android Auto Like locally: ${it.message}")
        }
        isCurrentLiked = shouldLike
        withContext(Dispatchers.Main) {
            activeSession.setCustomLayout(buildCustomLayout())
        }
        notifyAndroidAutoBrowseChanged(AndroidAutoBrowsePolicy.localTrackParents)
        if (updateRemote) {
            notifyAndroidAutoBrowseChanged(AndroidAutoBrowsePolicy.remoteLibraryParents)
        }
        val message = when {
            updateRemote && shouldLike -> "Liked on YouTube Music."
            updateRemote -> "Removed from YouTube Music Liked Songs."
            shouldLike -> "Added to Liked Songs on this device."
            else -> "Removed from Liked Songs on this device."
        }
        return likeCommandResult(SessionResult.RESULT_SUCCESS, message)
    }

    private fun likeCommandResult(code: Int, message: String): SessionResult =
        SessionResult(code, Bundle().apply { putString(EXTRA_COMMAND_MESSAGE, message) })

    /**
     * Called only from the player's application looper. Serialize a bounded, presentation-only
     * description rather than Media3's internal state so stale signed URLs are never persisted.
     */
    private fun persistQueueSnapshot(player: Player, force: Boolean = false) {
        if (!queuePersistenceEnabled) return
        if (player.mediaItemCount == 0) {
            queuePrefs.edit().remove(QUEUE_STATE_KEY).apply()
            return
        }
        val now = System.currentTimeMillis()
        if (!force && now - lastQueueSnapshotAtMs < QUEUE_SNAPSHOT_INTERVAL_MS) return
        lastQueueSnapshotAtMs = now
        fun createSnapshot(itemLimit: Int): String {
            val window = androidAutoQueueWindow(
                itemCount = player.mediaItemCount,
                currentIndex = player.currentMediaItemIndex,
                maxItems = itemLimit,
            ) ?: return ""
            return JSONObject().apply {
                put("index", window.currentIndex)
                put("position", player.currentPosition.coerceAtLeast(0L))
                put("repeatMode", player.repeatMode)
                put("shuffleModeEnabled", player.shuffleModeEnabled)
                put("items", JSONArray().apply {
                    for (index in window.startIndex until window.endExclusive) {
                        val item = player.getMediaItemAt(index)
                        val metadata = item.mediaMetadata
                        put(JSONObject().apply {
                            put("id", item.mediaId)
                            item.localConfiguration?.uri?.toString()
                                ?.takeIf(::canPersistLocalPlaybackUri)
                                ?.let { put("uri", it) }
                            put("title", metadata.title?.toString().orEmpty())
                            put("artist", metadata.artist?.toString().orEmpty())
                            put("album", metadata.albumTitle?.toString().orEmpty())
                            put("artwork", metadata.artworkUri?.toString().orEmpty())
                            put("videoId", metadata.extras?.getString(YtPlayback.EXTRA_VIDEO_ID).orEmpty())
                            put("watchUrl", metadata.extras?.getString(YtPlayback.EXTRA_WATCH_URL).orEmpty())
                            put("musicVideo", metadata.extras?.getBoolean(YtPlayback.EXTRA_IS_MUSIC_VIDEO, false) ?: false)
                        })
                    }
                })
            }.toString()
        }

        var itemLimit = minOf(player.mediaItemCount, MAX_PERSISTED_QUEUE_ITEMS)
        while (itemLimit > 0) {
            val snapshot = createSnapshot(itemLimit)
            if (snapshot.length <= MAX_QUEUE_SNAPSHOT_BYTES) {
                // apply() updates the in-memory preference immediately and writes to disk
                // asynchronously, preserving callback order without blocking the player looper.
                queuePrefs.edit().putString(QUEUE_STATE_KEY, snapshot).apply()
                return
            }
            if (itemLimit == 1) break
            itemLimit = maxOf(1, itemLimit / 2)
        }
        // Never leave an older, potentially wrong snapshot available when current metadata cannot
        // fit within the storage limit, even after reducing the saved window to the active item.
        queuePrefs.edit().remove(QUEUE_STATE_KEY).apply()
    }

    private fun restoredQueueSnapshot(): PersistedQueueSnapshot? = runCatching {
        val raw = queuePrefs.getString(QUEUE_STATE_KEY, null) ?: return null
        require(raw.length <= MAX_QUEUE_SNAPSHOT_BYTES) { "Queue snapshot is too large" }
        val root = JSONObject(raw)
        val stored = root.getJSONArray("items")
        val storedCount = minOf(stored.length(), MAX_PERSISTED_QUEUE_ITEMS)
        val savedIndex = root.optInt("index", -1)
        require(savedIndex in 0 until storedCount) { "Queue snapshot has an invalid active index" }
        val items = buildList {
            for (index in 0 until storedCount) {
                val entry = stored.getJSONObject(index)
                val id = requireNotNull(entry.optString("id").takeIf { it.isNotBlank() }) {
                    "Queue snapshot contains an item without an ID"
                }
                // Older snapshots stored the resolved HTTP stream URI. Ignore it and re-resolve
                // from the stable media ID; only local file/content URIs survive process death.
                val uri = entry.optString("uri")
                    .takeIf(::canPersistLocalPlaybackUri)
                    ?: id
                val extras = Bundle().apply {
                    entry.optString("videoId").takeIf { it.isNotBlank() }?.let {
                        putString(YtPlayback.EXTRA_VIDEO_ID, it)
                    }
                    entry.optString("watchUrl").takeIf { it.isNotBlank() }?.let {
                        putString(YtPlayback.EXTRA_WATCH_URL, it)
                    }
                    putBoolean(YtPlayback.EXTRA_IS_MUSIC_VIDEO, entry.optBoolean("musicVideo"))
                }
                add(MediaItem.Builder().setMediaId(id).setUri(uri).setCustomCacheKey(id)
                    .setMediaMetadata(MediaMetadata.Builder()
                        .setTitle(entry.optString("title"))
                        .setArtist(entry.optString("artist"))
                        .setAlbumTitle(entry.optString("album"))
                        .setArtworkUri(entry.optString("artwork").takeIf { it.isNotBlank() }?.let(Uri::parse))
                        .setExtras(extras).setIsPlayable(true).build()).build())
            }
        }
        items.takeIf { it.isNotEmpty() }?.let {
            PersistedQueueSnapshot(
                items = it,
                currentIndex = savedIndex,
                positionMs = root.optLong("position").coerceAtLeast(0L),
                repeatMode = normalizedRepeatMode(root.optInt("repeatMode", Player.REPEAT_MODE_OFF)),
                shuffleModeEnabled = root.optBoolean("shuffleModeEnabled", false),
            )
        }
    }.getOrElse {
        queuePrefs.edit().remove(QUEUE_STATE_KEY).apply()
        null
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(buildRoot(), params))

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val item = staticBrowsable(mediaId) ?: pinnedPlaylistItem(mediaId)
                ?: return Futures.immediateFuture(
                    LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE),
                )
            return Futures.immediateFuture(LibraryResult.ofItem(item, null))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val fut = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            ioScope.launch {
                val providerPage = try {
                    spotifyBrowsePage(parentId, page, pageSize)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    AppLogger.w(TAG, "Android Auto provider page failed for $parentId: ${error.message}")
                    null
                }
                val children: List<MediaItem> = providerPage?.items ?: runCatching { when {
                    parentId == ROOT_ID      -> rootChildren()
                    parentId == HOME_ID      -> homeChildren()
                    parentId == LIBRARY_ID   -> libraryChildren()
                    parentId == AndroidAutoHomeContent.SPEED_DIAL_ID -> roomTracks {
                        AndroidAutoHomeContent.speedDialTracks(
                            recent = it.recent().first(),
                            liked = it.liked().first(),
                            mostPlayed = it.mostPlayed().first(),
                        )
                    }
                    parentId == AndroidAutoHomeContent.QUICK_PICKS_ID -> roomTracks {
                        AndroidAutoHomeContent.quickPickTracks(
                            mostPlayed = it.mostPlayed().first(),
                            recent = it.recent().first(),
                            liked = it.liked().first(),
                        )
                    }
                    parentId == RECENT_ID    -> roomTracks { it.recent().first() }
                    parentId == ON_REPEAT_ID -> roomTracks {
                        it.mostPlayed().first().filter { track -> track.playCount > 0 }
                    }
                    parentId == LIKED_ID     -> likedChildren()
                    parentId == DOWNLOADED_ID -> roomTracks { it.downloaded().first() }
                    parentId == PLAYLISTS_ID  -> playlistsFolderChildren()
                    parentId == ALBUMS_ID     -> albumsFolderChildren()
                    parentId == ARTISTS_ID    -> artistsFolderChildren()
                    parentId == SONGS_ID      -> localSongChildren(page, pageSize)
                    parentId == PINNED_PLAYLISTS_ID -> pinnedPlaylistChildren()
                    parentId.startsWith(LOCAL_PLAYLIST_PREFIX) -> localPlaylistTracks(
                        parentId.removePrefix(LOCAL_PLAYLIST_PREFIX),
                    )
                    parentId == HOME_FEED_ID  -> homeFeedChildren()
                    parentId.startsWith(YT_PLAYLIST_PREFIX) -> ytPlaylistTracks(
                        parentId.removePrefix(YT_PLAYLIST_PREFIX),
                    )
                    parentId.startsWith(YT_ALBUM_PREFIX) -> ytPlaylistTracks(
                        parentId.removePrefix(YT_ALBUM_PREFIX),
                    )
                    parentId.startsWith(YT_ARTIST_PREFIX) -> ytArtistTopSongs(
                        parentId.removePrefix(YT_ARTIST_PREFIX),
                    )
                    parentId.startsWith(YT_HOME_SECTION_PREFIX) -> homeSectionItems(parentId)
                    parentId.startsWith(YT_HOME_BROWSE_PREFIX) -> ytPlaylistTracks(
                        parentId.removePrefix(YT_HOME_BROWSE_PREFIX),
                    )
                    else -> listOf(errorItem(parentId, "This item is no longer available."))
                } }.getOrElse { error ->
                    AppLogger.w(TAG, "Android Auto children failed for $parentId: ${error.message}")
                    listOf(errorItem(parentId, "Couldn't load: ${error.message ?: "try again"}"))
                }
                val browseItems = if (isBrowseQueueParent(parentId)) {
                    children.mapIndexed { index, item ->
                        withBrowseQueueContext(
                            item,
                            parentId,
                            (providerPage?.startIndex ?: 0) + index,
                        )
                    }
                } else {
                    children
                }
                prefetchMediaItems(browseItems)
                val paged = if (providerPage != null || parentId == SONGS_ID) {
                    browseItems
                } else {
                    pageItems(browseItems, page, pageSize)
                }
                fut.set(LibraryResult.ofItemList(ImmutableList.copyOf(paged), params))
            }
            return fut
        }


        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val requestedItem = mediaItems.singleOrNull()
            val voiceQuery = requestedItem?.let(::requestedSearchQuery)
            if (voiceQuery == null) {
                val pinnedPlaylist = requestedItem?.let {
                    pinnedPlaylistConfig(it.mediaId)
                }
                if (pinnedPlaylist != null) {
                    val future = SettableFuture.create<MutableList<MediaItem>>()
                    ioScope.launch {
                        runCatching {
                            loadPinnedPlaylist(pinnedPlaylist)
                                .also(::prefetchMediaItems)
                                .toMutableList()
                        }.onSuccess(future::set)
                            .onFailure(future::setException)
                    }
                    return future
                }
                val queueRequest = requestedItem?.let(::browseQueueRequest)
                if (queueRequest != null) {
                    val future = SettableFuture.create<MutableList<MediaItem>>()
                    ioScope.launch {
                        runCatching {
                            val queue = loadBrowseQueue(queueRequest.parentId)
                                .filterNot { it.mediaId.startsWith(ERROR_PREFIX) }
                            require(queue.isNotEmpty()) {
                                "This playlist has no playable tracks."
                            }
                            val selectedIndex = requireNotNull(
                                browseQueueStartIndex(queue, queueRequest),
                            ) { "The selected track is no longer in this playlist." }
                            val resolved = resolveSpotifyQueue(queue).map(::attachUri)
                            val startingQueue = if (
                                queueRequest.parentId.startsWith(SEARCH_QUEUE_PREFIX)
                            ) {
                                androidAutoSearchPlaybackQueue(resolved, selectedIndex)
                            } else {
                                androidAutoQueueStartingAt(resolved, selectedIndex)
                            }
                            startingQueue.also(::prefetchMediaItems).toMutableList()
                        }.onSuccess { future.set(it) }
                            .onFailure { future.setException(it) }
                    }
                    return future
                }
                if (mediaItems.none {
                        it.mediaMetadata.extras
                            ?.getString(YtPlayback.EXTRA_SPOTIFY_TRACK_ID)
                            .isNullOrBlank()
                    }
                ) {
                    return Futures.immediateFuture(
                        mediaItems.map(::attachUri).also(::prefetchMediaItems).toMutableList(),
                    )
                }
                val future = SettableFuture.create<MutableList<MediaItem>>()
                ioScope.launch {
                    runCatching {
                        resolveSpotifyQueue(mediaItems)
                            .map(::attachUri)
                            .also(::prefetchMediaItems)
                            .toMutableList()
                    }.onSuccess(future::set)
                        .onFailure(future::setException)
                }
                return future
            }
            val future = SettableFuture.create<MutableList<MediaItem>>()
            ioScope.launch {
                val outcome = searchCarMusicSafely(voiceQuery)
                val voiceItems = androidAutoVoiceSearchItems(voiceQuery, outcome)
                when {
                    voiceItems.isNotEmpty() -> {
                        val resolved = resolveSpotifyQueue(voiceItems).map(::attachUri)
                        val queue = androidAutoSearchPlaybackQueue(resolved, 0)
                        AppLogger.i(
                            TAG,
                            "Android Auto voice search matched \"$voiceQuery\" to " +
                                queue.firstOrNull()?.mediaMetadata?.title,
                        )
                        prefetchMediaItems(queue)
                        future.set(queue.toMutableList())
                    }
                    outcome.state == AndroidAutoSearchState.NO_MATCHES -> {
                        AppLogger.i(TAG, "Android Auto voice search found no songs for \"$voiceQuery\"")
                        future.set(mutableListOf())
                    }
                    else -> {
                        val message = androidAutoSearchMessage(outcome.state, voiceQuery)
                        AppLogger.w(TAG, "Android Auto voice search unavailable for \"$voiceQuery\"")
                        future.setException(IllegalStateException(message))
                    }
                }
            }
            return future
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            val fut = SettableFuture.create<LibraryResult<Void>>()
            ioScope.launch {
                val outcome = searchCarMusicSafely(query)
                session.notifySearchResultChanged(browser, query, outcome.browserResultCount, params)
                fut.set(LibraryResult.ofVoid())
            }
            return fut
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val fut = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            ioScope.launch {
                val outcome = searchCarMusicSafely(query)
                val allItems = when (outcome.state) {
                    AndroidAutoSearchState.PROVIDERS_UNAVAILABLE -> listOf(
                        errorItem(
                            source = "search_${query.hashCode()}",
                            message = androidAutoSearchMessage(outcome.state, query),
                            title = "Search unavailable",
                        ),
                    )
                    AndroidAutoSearchState.NO_MATCHES -> emptyList()
                    AndroidAutoSearchState.RESULTS -> outcome.items
                }
                if (outcome.state == AndroidAutoSearchState.RESULTS) prefetchMediaItems(allItems)
                val pageOffset = if (pageSize > 0) {
                    (page.coerceAtLeast(0).toLong() * pageSize.toLong())
                        .coerceAtMost(Int.MAX_VALUE.toLong())
                        .toInt()
                } else {
                    0
                }
                val items = ImmutableList.copyOf(
                    pageItems(allItems, page, pageSize).mapIndexed { index, item ->
                        withBrowseQueueContext(item, searchQueueParentId(query), pageOffset + index)
                    },
                )
                fut.set(LibraryResult.ofItemList(items, params))
            }
            return fut
        }


        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val selectedItem = mediaItems.singleOrNull()
            val queueRequest = selectedItem?.let(::browseQueueRequest)
                ?: return Futures.transform(
                    onAddMediaItems(mediaSession, controller, mediaItems.toMutableList()),
                    { resolved ->
                        val resolvedStartIndex = startIndex.takeIf { it in resolved.indices }
                            ?: androidx.media3.common.C.INDEX_UNSET
                        MediaSession.MediaItemsWithStartPosition(
                            resolved,
                            resolvedStartIndex,
                            startPositionMs,
                        )
                    },
                    MoreExecutors.directExecutor(),
                )

            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            ioScope.launch {
                runCatching {
                    val queue = loadBrowseQueue(queueRequest.parentId)
                        .filterNot { it.mediaId.startsWith(ERROR_PREFIX) }
                    val resolvedQueue = resolveSpotifyQueue(queue).map(::attachUri)
                    require(resolvedQueue.isNotEmpty()) {
                        "This playlist has no playable tracks."
                    }
                    val selectedIndex = requireNotNull(
                        browseQueueStartIndex(queue, queueRequest),
                    ) { "The selected track is no longer in this playlist." }
                    val searchPlayback = queueRequest.parentId.startsWith(SEARCH_QUEUE_PREFIX)
                    val startItems = if (searchPlayback) {
                        androidAutoSearchPlaybackQueue(resolvedQueue, selectedIndex)
                    } else {
                        resolvedQueue
                    }
                    prefetchMediaItems(startItems)
                    MediaSession.MediaItemsWithStartPosition(
                        startItems,
                        if (searchPlayback) 0 else selectedIndex,
                        startPositionMs,
                    )
                }.onSuccess { future.set(it) }
                    .onFailure { future.setException(it) }
            }
            return future
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val fut = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            ioScope.launch {
                if (!sl.settings.resumePlayback.first()) {
                    fut.set(MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0))
                    return@launch
                }
                val activeQueue = kotlinx.coroutines.withContext(Dispatchers.Main) {
                    mediaSession.player.let { player ->
                        Triple(
                            List(player.mediaItemCount) { player.getMediaItemAt(it) },
                            player.currentMediaItemIndex.coerceAtLeast(0),
                            player.currentPosition.coerceAtLeast(0L),
                        )
                    }
                }
                if (activeQueue.first.isNotEmpty()) {
                    fut.set(MediaSession.MediaItemsWithStartPosition(
                        activeQueue.first, activeQueue.second, activeQueue.third,
                    ))
                } else {
                    if (sl.settings.persistentQueue.first()) {
                        restoredQueueSnapshot()?.let { restored ->
                            kotlinx.coroutines.withContext(Dispatchers.Main) {
                                mediaSession.player.repeatMode = restored.repeatMode
                                mediaSession.player.shuffleModeEnabled = restored.shuffleModeEnabled
                            }
                            fut.set(
                                MediaSession.MediaItemsWithStartPosition(
                                    restored.items,
                                    restored.currentIndex,
                                    restored.positionMs,
                                ),
                            )
                            return@launch
                        }
                    }
                    val dao = LibraryDb.get(this@MusicPlaybackService).tracks()
                    val recent = runCatching { dao.recent().first() }.getOrElse { emptyList() }
                    fut.set(MediaSession.MediaItemsWithStartPosition(recent.map(::trackEntityItem), 0, 0))
                }
            }
            return fut
        }

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val defaultResult = MediaSession.ConnectionResult.AcceptedResultBuilder(session).build()
            val sessionCommands = defaultResult.availableSessionCommands.buildUpon()
                .add(LIKE_COMMAND)
                .add(REPEAT_COMMAND)
                .add(QUICK_ADD_COMMAND)
                .add(RESOLVE_WEAR_STREAM_COMMAND)
                .add(REJECT_WEAR_STREAM_COMMAND)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                WearMusicProtocol.ACTION_RESOLVE_STREAM -> {
                    if (controller.packageName != packageName) {
                        return Futures.immediateFuture(
                            SessionResult(
                                SessionResult.RESULT_ERROR_NOT_SUPPORTED,
                                Bundle().apply {
                                    putString(
                                        WearMusicProtocol.RESULT_ERROR,
                                        "Watch stream requests are only supported by StreamCloud.",
                                    )
                                },
                            ),
                        )
                    }
                    val future = SettableFuture.create<SessionResult>()
                    ioScope.launch {
                        runCatching {
                            val mediaId = args.getString(WearMusicProtocol.ARG_MEDIA_ID).orEmpty()
                            val videoId = mediaId.substringAfter("v=", "").substringBefore("&")
                            require(videoId.matches(Regex("[A-Za-z0-9_-]{11}"))) {
                                "This item doesn't have a supported watch stream."
                            }
                            val stream = resolveStreamUrl(videoId, mediaId)
                            require(!stream.requiresWebSessionHeaders) {
                                "This track needs phone playback because it uses a private web session."
                            }
                            SessionResult(
                                SessionResult.RESULT_SUCCESS,
                                Bundle().apply {
                                    putString(WearMusicProtocol.RESULT_STREAM_URL, stream.url)
                                    putString(WearMusicProtocol.RESULT_USER_AGENT, stream.userAgent)
                                },
                            )
                        }.onSuccess(future::set)
                            .onFailure { error ->
                                future.set(
                                    SessionResult(
                                        SessionResult.RESULT_ERROR_BAD_VALUE,
                                        Bundle().apply {
                                            putString(
                                                WearMusicProtocol.RESULT_ERROR,
                                                error.message ?: "The phone couldn't prepare that track.",
                                            )
                                        },
                                    ),
                                )
                            }
                    }
                    return future
                }
                WearMusicProtocol.ACTION_REJECT_STREAM -> {
                    if (controller.packageName != packageName) {
                        return Futures.immediateFuture(
                            SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED),
                        )
                    }
                    val videoId = args.getString(WearMusicProtocol.ARG_VIDEO_ID).orEmpty()
                    val failedUrl = args.getString(WearMusicProtocol.ARG_FAILED_URL).orEmpty()
                    if (videoId.matches(Regex("[A-Za-z0-9_-]{11}")) && failedUrl.isNotBlank()) {
                        val current = StreamUrlCache.getEntry(
                            videoId,
                            expectedSessionFingerprint = YtPlayerUtils.currentWebSessionFingerprint(),
                            expectedAudioQuality = YtPlayerUtils.effectiveAudioQuality(),
                        )
                        if (current?.url == failedUrl) {
                            StreamUrlCache.remove(videoId)
                            rejectedStreamFingerprintsByVideoId
                                .computeIfAbsent(videoId) { ConcurrentHashMap.newKeySet() }
                                .add(YtStreamIdentity.fingerprint(failedUrl))
                            current.clientLabel?.takeIf(String::isNotBlank)?.let { client ->
                                rejectedYouTubeClientsByVideoId
                                    .computeIfAbsent(videoId) { ConcurrentHashMap.newKeySet() }
                                    .add(client)
                                YtPlayerUtils.recordCdnFailure(client)
                            }
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                ACTION_LIKE -> {
                    val future = SettableFuture.create<SessionResult>()
                    ioScope.launch {
                        val result = runCatching { toggleLike() }.getOrElse { error ->
                            AppLogger.w(TAG, "Android Auto Like command failed: ${error.message}")
                            likeCommandResult(
                                SessionResult.RESULT_ERROR_UNKNOWN,
                                "Couldn't update Like. Check your connection and retry.",
                            )
                        }
                        future.set(result)
                    }
                    return future
                }
                ACTION_QUICK_ADD -> {
                    val future = SettableFuture.create<SessionResult>()
                    ioScope.launch {
                        future.set(quickAddCurrentItem())
                    }
                    return future
                }
                ACTION_REPEAT -> {
                    val player = session.player
                    player.repeatMode = when (player.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    session.setCustomLayout(buildCustomLayout())
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }



    private fun buildRoot(): MediaItem = folder(ROOT_ID, "StreamCloud")

    private suspend fun rootChildren(): List<MediaItem> {
        val visible = sl.settings.androidAutoVisibleSections.first().toSet()
        val sectionOrder = sl.settings.androidAutoSectionOrder.first()
        val pinned = sl.settings.androidAutoPinnedPlaylists.first()
        androidAutoPinnedPlaylists = pinned
        val provider = sl.settings.musicHomeProvider.first()
        val providerName = when (provider) {
            MusicProvider.Spotify -> "Spotify"
            MusicProvider.Offline -> "Offline"
            MusicProvider.YouTubeMusic -> "YouTube Music"
        }
        // SettingsRepository preserves the legacy order IDs; retain any additional enabled
        // service sections after that ordered list so they remain reachable during upgrades.
        return buildList {
            if (pinned.isNotEmpty()) {
                add(folder(PINNED_PLAYLISTS_ID, "Pinned driving playlists"))
            }
            addAll(
                (sectionOrder + AUTO_SECTION_IDS.filterNot { it in sectionOrder })
                    .filter { it in visible }
                    .mapNotNull { section ->
                        when (section) {
                            "playlists" -> folder(PLAYLISTS_ID, "$providerName Playlists")
                            "artists" -> folder(ARTISTS_ID, "$providerName Artists")
                            "albums" -> folder(ALBUMS_ID, "$providerName Albums")
                            "liked_songs" -> playlist(LIKED_ID, "$providerName Liked Songs")
                            "songs" -> folder(SONGS_ID, "Device Songs")
                            "home" -> folder(HOME_ID, "$providerName Home")
                            "recently_played" -> playlist(RECENT_ID, "Recently Played")
                            "on_repeat" -> playlist(ON_REPEAT_ID, "On Repeat")
                            "downloads" -> playlist(DOWNLOADED_ID, "Downloads")
                            else -> null
                        }
                    },
            )
        }
    }

    private suspend fun pinnedPlaylistChildren(): List<MediaItem> {
        val pinned = sl.settings.androidAutoPinnedPlaylists.first()
        androidAutoPinnedPlaylists = pinned
        return pinned.map(::pinnedPlaylistMediaItem)
    }

    private fun pinnedPlaylistConfig(mediaId: String): AndroidAutoPinnedPlaylist? =
        androidAutoPinnedPlaylists.firstOrNull { pinnedPlaylistMediaId(it) == mediaId }

    private fun pinnedPlaylistItem(mediaId: String): MediaItem? =
        pinnedPlaylistConfig(mediaId)?.let(::pinnedPlaylistMediaItem)

    private fun pinnedPlaylistMediaItem(pin: AndroidAutoPinnedPlaylist): MediaItem {
        val mediaId = pinnedPlaylistMediaId(pin)
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(pin.title)
                    .setArtist(
                        when (pin.source) {
                            AndroidAutoPlaylistSource.LOCAL -> "Local playlist"
                            AndroidAutoPlaylistSource.YOUTUBE -> "YouTube Music"
                            AndroidAutoPlaylistSource.SMART -> "StreamCloud"
                        },
                    )
                    .setArtworkUri(pin.artworkUrl?.let(Uri::parse))
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                    .build(),
            )
            .build()
    }

    private fun pinnedPlaylistMediaId(pin: AndroidAutoPinnedPlaylist): String =
        "$PINNED_PLAYLIST_PREFIX${pin.source.name.lowercase()}:${Uri.encode(pin.id)}"

    private suspend fun loadPinnedPlaylist(pin: AndroidAutoPinnedPlaylist): List<MediaItem> {
        val tracks = when (pin.source) {
            AndroidAutoPlaylistSource.LOCAL -> localPlaylistTracks(pin.id)
            AndroidAutoPlaylistSource.YOUTUBE -> ytPlaylistTracks(pin.id)
            AndroidAutoPlaylistSource.SMART -> when (pin.id) {
                "liked" -> likedChildren()
                "downloads" -> roomTracks { it.downloaded().first() }
                "recent" -> roomTracks { it.recent().first() }
                "top" -> roomTracks { it.mostPlayed().first() }
                else -> emptyList()
            }
        }.filterNot { it.mediaId.startsWith(ERROR_PREFIX) }
        require(tracks.isNotEmpty()) { "This pinned playlist has no playable tracks." }
        val resolved = resolveSpotifyQueue(tracks).map(::attachUri)
        return if (sl.settings.androidAutoPlaylistPlaybackMode.first() ==
            AndroidAutoPlaylistPlaybackMode.SHUFFLE
        ) {
            resolved.shuffled()
        } else {
            resolved
        }
    }

    private suspend fun homeChildren(): List<MediaItem> {
        val provider = sl.settings.musicHomeProvider.first()
        if (provider == MusicProvider.Spotify) return libraryChildren()
        val (recent, liked, mostPlayed) = runCatching {
            val dao = LibraryDb.get(this).tracks()
            Triple(dao.recent().first(), dao.liked().first(), dao.mostPlayed().first())
        }.getOrElse { error ->
            AppLogger.w(TAG, "Couldn't load local Android Auto Home recommendations: ${error.message}")
            Triple(emptyList(), emptyList(), emptyList())
        }
        val feedEnabled = provider == MusicProvider.YouTubeMusic &&
            sl.settings.androidAutoShowYoutubeSuggestions.first()
        val feedShelves = if (feedEnabled) AndroidAutoHomeContent.feedShelves(ytHomeFeed) else emptyList()
        val groups = mutableListOf<Pair<String, List<MediaItem>>>()

        fun addSection(title: String, items: List<MediaItem>) {
            val visibleItems = items.take(AndroidAutoHomeContent.FLAT_SHELF_ITEM_LIMIT)
            if (visibleItems.isNotEmpty()) groups += title to visibleItems
        }

        val speedDialTracks = AndroidAutoHomeContent.speedDialTracks(recent, liked, mostPlayed)
        addSection("Speed dial", speedDialTracks.map(::trackEntityItem))

        if (!AndroidAutoHomeContent.hasQuickPicksShelf(feedShelves)) {
            val quickPicks = AndroidAutoHomeContent.quickPickTracks(mostPlayed, recent, liked)
            addSection("Quick picks", quickPicks.map(::trackEntityItem))
        }

        feedShelves.forEach { shelf ->
            addSection(shelf.title, homeSectionItems(shelf.mediaId))
        }

        val repeatedTracks = mostPlayed.filter { it.playCount > 0 }
        addSection("Recently Played", recent.take(AndroidAutoHomeContent.FLAT_SHELF_ITEM_LIMIT).map(::trackEntityItem))
        addSection("On Repeat", repeatedTracks.take(AndroidAutoHomeContent.FLAT_SHELF_ITEM_LIMIT).map(::trackEntityItem))
        addSection("Liked Songs", likedChildren())

        // Keep each phone-style shelf's items directly in one car-safe list. Section labels
        // are carried as subtitles instead of requiring an extra browse-folder tap.
        return AndroidAutoHomeContent.flattenSections(groups)
    }

    private suspend fun androidAutoBrowseChildCount(parentId: String): Int? {
        val tracks = LibraryDb.get(applicationContext).tracks()
        spotifyBrowsePage(
            parentId = parentId,
            page = 0,
            pageSize = DEFAULT_LIBRARY_PAGE_SIZE,
        )?.let { return it.totalCount }
        return when (parentId) {
            ROOT_ID -> rootChildren().size
            PINNED_PLAYLISTS_ID -> pinnedPlaylistChildren().size
            HOME_ID -> homeChildren().size
            HOME_FEED_ID -> homeFeedChildren().size
            LIBRARY_ID -> libraryChildren().size
            PLAYLISTS_ID -> playlistsFolderChildren().size
            ALBUMS_ID -> albumsFolderChildren().size
            ARTISTS_ID -> artistsFolderChildren().size
            AndroidAutoHomeContent.SPEED_DIAL_ID -> AndroidAutoHomeContent.speedDialTracks(
                recent = tracks.recent().first(),
                liked = tracks.liked().first(),
                mostPlayed = tracks.mostPlayed().first(),
            ).size
            AndroidAutoHomeContent.QUICK_PICKS_ID -> AndroidAutoHomeContent.quickPickTracks(
                mostPlayed = tracks.mostPlayed().first(),
                recent = tracks.recent().first(),
                liked = tracks.liked().first(),
            ).size
            RECENT_ID -> tracks.recent().first().size
            ON_REPEAT_ID -> tracks.mostPlayed().first().count { it.playCount > 0 }
            LIKED_ID -> likedChildren().size
            DOWNLOADED_ID -> tracks.downloaded().first().size
            SONGS_ID -> localMedia.countAudioItems()
            else -> {
                val localPlaylistId = parentId.removePrefix(LOCAL_PLAYLIST_PREFIX).toLongOrNull()
                if (parentId.startsWith(LOCAL_PLAYLIST_PREFIX) && localPlaylistId != null) {
                    LibraryDb.get(applicationContext).localPlaylists()
                        .tracksForPlaylist(localPlaylistId).first().size
                } else {
                    null
                }
            }
        }
    }

    private fun notifyAndroidAutoBrowseChanged(parentIds: Set<String>) {
        if (parentIds.isEmpty()) return
        ioScope.launch {
            val updates = parentIds.distinct().mapNotNull { parentId ->
                runCatching { androidAutoBrowseChildCount(parentId) }
                    .onFailure {
                        AppLogger.w(TAG, "Couldn't count Android Auto children for $parentId: ${it.message}")
                    }
                    .getOrNull()
                    ?.let { count -> parentId to count }
            }
            withContext(Dispatchers.Main) {
                val activeSession = session ?: return@withContext
                updates.forEach { (parentId, count) ->
                    activeSession.notifyChildrenChanged(parentId, count, null)
                }
            }
        }
    }

    private suspend fun libraryChildren(): List<MediaItem> {
        when (sl.settings.musicHomeProvider.first()) {
            MusicProvider.Spotify -> return listOf(
                playlist(LIKED_ID, "Liked Songs"),
                folder(PLAYLISTS_ID, "Playlists"),
                folder(ALBUMS_ID, "Albums"),
                folder(ARTISTS_ID, "Artists"),
            )
            MusicProvider.Offline -> {
                val localPlaylists = LibraryDb.get(this).localPlaylists().allPlaylistsOnce()
                return buildList {
                    add(playlist(LIKED_ID, "Liked Songs"))
                    add(playlist(DOWNLOADED_ID, "Downloads"))
                    add(folder(SONGS_ID, "Device Songs"))
                    if (localPlaylists.isNotEmpty()) add(folder(PLAYLISTS_ID, "Offline Playlists"))
                }
            }
            MusicProvider.YouTubeMusic -> Unit
        }
        val items = mutableListOf(
            playlist(LIKED_ID,      "Liked Songs"),
            playlist(DOWNLOADED_ID, "Downloads"),
        )
        if (ytLibrary.playlists.isNotEmpty()) items += folder(PLAYLISTS_ID, "My Playlists")
        if (ytLibrary.albums.isNotEmpty())    items += folder(ALBUMS_ID,    "Albums")
        if (ytLibrary.artists.isNotEmpty())   items += folder(ARTISTS_ID,   "Artists")
        return items
    }

    private suspend fun playlistsFolderChildren(): List<MediaItem> {
        val local = LibraryDb.get(this).localPlaylists().allPlaylistsOnce().map { pl ->
            playlist("$LOCAL_PLAYLIST_PREFIX${pl.id}", pl.name)
        }
        if (sl.settings.musicHomeProvider.first() == MusicProvider.Offline) return local
        val youtube = ytLibrary.playlists.filter { !it.isAlbum }.map { pl ->
            MediaItem.Builder()
                .setMediaId("$YT_PLAYLIST_PREFIX${pl.id}")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(pl.title)
                        .setSubtitle(pl.subtitle)
                        .setArtworkUri(pl.thumbnail?.let(Uri::parse))
                        .setIsBrowsable(true)
                        .setIsPlayable(true)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                        .build(),
                )
                .build()
        }
        val suggested = if (sl.settings.androidAutoShowYoutubeSuggestions.first()) {
            ytHomeFeed.sections.filterIsInstance<HomeSection.PlaylistRail>()
                .flatMap { it.items }
                .filter { it.id.isNotBlank() }
                .map { pl -> playlist("$YT_HOME_BROWSE_PREFIX${pl.id}", pl.title, pl.thumbnail) }
        } else emptyList()
        return (local + youtube + suggested).distinctBy(MediaItem::mediaId)
    }

    private suspend fun albumsFolderChildren(): List<MediaItem> {
        if (sl.settings.musicHomeProvider.first() != MusicProvider.YouTubeMusic) return emptyList()
        return ytLibrary.albums.map { al ->
            MediaItem.Builder()
                .setMediaId("$YT_ALBUM_PREFIX${al.id}")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(al.title)
                        .setSubtitle(al.subtitle)
                        .setArtworkUri(al.thumbnail?.let(Uri::parse))
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_ALBUM)
                        .build(),
                )
                .build()
        }
    }

    private suspend fun artistsFolderChildren(): List<MediaItem> {
        if (sl.settings.musicHomeProvider.first() != MusicProvider.YouTubeMusic) return emptyList()
        return ytLibrary.artists.map { ar ->
            MediaItem.Builder()
                .setMediaId("$YT_ARTIST_PREFIX${ar.channelId}")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(ar.name)
                        .setSubtitle(ar.subtitle)
                        .setArtworkUri(ar.thumbnail?.let(Uri::parse))
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_ARTIST)
                        .build(),
                )
                .build()
        }
    }

    private fun homeFeedChildren(): List<MediaItem> =
            AndroidAutoHomeContent.flattenSections(
                AndroidAutoHomeContent.feedShelves(ytHomeFeed).map { shelf ->
                    shelf.title to homeSectionItems(shelf.mediaId)
                        .take(AndroidAutoHomeContent.FLAT_SHELF_ITEM_LIMIT)
                },
            )

    private fun homeSectionItems(sectionId: String): List<MediaItem> {
        val idx = sectionId.removePrefix(YT_HOME_SECTION_PREFIX).toIntOrNull() ?: return emptyList()
        return when (val section = ytHomeFeed.sections.getOrNull(idx) ?: return emptyList()) {
            is HomeSection.SongRail -> section.items.map(::ytmSongItem)
            is HomeSection.PlaylistRail -> section.items.mapNotNull { pl ->
                val isVideoId = pl.isVideo || (!pl.isTrack && pl.id.length == 11 && pl.id.matches(Regex("[a-zA-Z0-9_-]+"))
                    && !pl.id.startsWith("VL") && !pl.id.startsWith("MPREb_") && !pl.id.startsWith("PL")
                )
                if (pl.isTrack || isVideoId) {
                    val url = "https://music.youtube.com/watch?v=${pl.id}"
                    ytmSong(pl.id, pl.title, pl.subtitle ?: "", null, pl.thumbnail, url, pl.isVideo)
                } else {
                    MediaItem.Builder()
                        .setMediaId("$YT_HOME_BROWSE_PREFIX${pl.id}")
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(pl.title)
                                .setSubtitle(pl.subtitle)
                                .setArtworkUri(pl.thumbnail?.let(Uri::parse))
                                .setIsBrowsable(true)
                                .setIsPlayable(false)
                                .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                                .build(),
                        )
                        .build()
                }
            }
            is HomeSection.MoodChips -> emptyList()
        }
    }


    private suspend fun likedChildren(): List<MediaItem> {
        if (sl.settings.musicHomeProvider.first() == MusicProvider.Offline) {
            return runCatching {
                LibraryDb.get(this@MusicPlaybackService).tracks().liked().first().map(::trackEntityItem)
            }.getOrDefault(emptyList())
        }
        val remoteItems = ytLibrary.likedSongs.map(::ytmSongItem)
        val local = runCatching {
            LibraryDb.get(this@MusicPlaybackService).tracks().liked().first()
        }.getOrElse { emptyList() }
        val localItems = local.map(::trackEntityItem)
        return AndroidAutoLikedContent.mergePreferFirst(
            preferred = remoteItems,
            fallback = localItems,
            identity = { item ->
                AndroidAutoLikedContent.identity(
                    mediaId = item.mediaId,
                    videoId = item.mediaMetadata.extras?.getString(YtPlayback.EXTRA_VIDEO_ID),
                )
            },
        )
    }

    private suspend fun spotifyBrowsePage(
        parentId: String,
        page: Int,
        pageSize: Int,
    ): ProviderBrowsePage? {
        if (sl.settings.musicHomeProvider.first() != MusicProvider.Spotify) return null
        val isSpotifyParent = parentId in setOf(PLAYLISTS_ID, ALBUMS_ID, ARTISTS_ID, LIKED_ID) ||
            parentId.startsWith(SPOTIFY_PLAYLIST_PREFIX) ||
            parentId.startsWith(SPOTIFY_ALBUM_PREFIX) ||
            parentId.startsWith(SPOTIFY_ARTIST_PREFIX)
        if (!isSpotifyParent) return null

        val cookie = sl.settings.spotifyCookie.first()
        if (cookie.isBlank()) {
            return ProviderBrowsePage(
                items = listOf(errorItem(parentId, "Sign in to Spotify in Settings, then retry.")),
                totalCount = 1,
            )
        }

        val safePageSize = pageSize.coerceIn(1, DEFAULT_LIBRARY_PAGE_SIZE)
        val offset = page.coerceAtLeast(0) * safePageSize
        return try {
            when (parentId) {
                PLAYLISTS_ID -> SpotifyWebPlayerRepository.getPlaylistsPage(cookie, offset)
                    .let { result ->
                        ProviderBrowsePage(
                            result.items.take(safePageSize).map(::spotifyPlaylistItem),
                            result.totalCount,
                            startIndex = offset,
                        )
                    }
                ALBUMS_ID -> SpotifyWebPlayerRepository.getAlbumsPage(cookie, offset)
                    .let { result ->
                        ProviderBrowsePage(
                            result.items.take(safePageSize).map(::spotifyAlbumItem),
                            result.totalCount,
                            startIndex = offset,
                        )
                    }
                ARTISTS_ID -> SpotifyWebPlayerRepository.getArtistsPage(cookie, offset)
                    .let { result ->
                        ProviderBrowsePage(
                            result.items.take(safePageSize).map(::spotifyArtistItem),
                            result.totalCount,
                            startIndex = offset,
                        )
                    }
                LIKED_ID -> SpotifyWebPlayerRepository.getSavedTracksPage(cookie, offset)
                    .let { result ->
                        ProviderBrowsePage(
                            result.items.take(safePageSize).map(::spotifyTrackMediaItem),
                            result.totalCount,
                            startIndex = offset,
                        )
                    }
                else -> spotifyCollectionPage(cookie, parentId, offset, safePageSize)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppLogger.w(TAG, "Spotify Android Auto browse failed for $parentId: ${error.message}")
            ProviderBrowsePage(
                items = listOf(errorItem(parentId, "Couldn't load Spotify items: ${error.message ?: "try again"}")),
                totalCount = 1,
            )
        }
    }

    private suspend fun spotifyCollectionPage(
        cookie: String,
        parentId: String,
        offset: Int,
        pageSize: Int,
    ): ProviderBrowsePage {
        val page = when {
            parentId.startsWith(SPOTIFY_PLAYLIST_PREFIX) ->
                SpotifyWebPlayerRepository.getPlaylistTracksPage(
                    cookie,
                    parentId.removePrefix(SPOTIFY_PLAYLIST_PREFIX),
                    offset,
                )
            parentId.startsWith(SPOTIFY_ALBUM_PREFIX) ->
                SpotifyWebPlayerRepository.getAlbumTracksPage(
                    cookie,
                    parentId.removePrefix(SPOTIFY_ALBUM_PREFIX),
                    offset,
                )
            parentId.startsWith(SPOTIFY_ARTIST_PREFIX) -> {
                val result = SpotifyWebPlayerRepository.getArtistTopTracks(
                    cookie,
                    parentId.removePrefix(SPOTIFY_ARTIST_PREFIX),
                )
                result.copy(
                    items = result.items.drop(offset).take(pageSize),
                    nextOffset = if (offset + pageSize < result.totalCount) {
                        offset + pageSize
                    } else null,
                )
            }
            else -> SpotifyLibraryPage(emptyList(), 0, null)
        }
        return ProviderBrowsePage(
            items = page.items.take(pageSize).map(::spotifyTrackMediaItem),
            totalCount = page.totalCount,
            startIndex = offset,
        )
    }

    private fun spotifyPlaylistItem(item: SpotifyPlaylist): MediaItem =
        playlist("$SPOTIFY_PLAYLIST_PREFIX${item.id}", item.name, item.imageUrl)

    private fun spotifyAlbumItem(item: SpotifyAlbum): MediaItem = MediaItem.Builder()
        .setMediaId("$SPOTIFY_ALBUM_PREFIX${item.id}")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(item.name)
                .setArtist(item.artists)
                .setArtworkUri(item.imageUrl?.let(Uri::parse))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_ALBUM)
                .build(),
        )
        .build()

    private fun spotifyArtistItem(item: SpotifyArtist): MediaItem = MediaItem.Builder()
        .setMediaId("$SPOTIFY_ARTIST_PREFIX${item.id}")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(item.name)
                .setArtworkUri(item.imageUrl?.let(Uri::parse))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_ARTIST)
                .build(),
        )
        .build()

    private fun spotifyTrackMediaItem(track: SpotifyTrack): MediaItem = MediaItem.Builder()
        .setMediaId("$SPOTIFY_TRACK_PREFIX${track.id}")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artists)
                .setAlbumTitle(track.album)
                .setArtworkUri(track.imageUrl?.let(Uri::parse))
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(Bundle().apply {
                    putString(YtPlayback.EXTRA_SPOTIFY_TRACK_ID, track.id)
                })
                .build(),
        )
        .build()

    private suspend fun spotifyTracksForBrowseQueue(parentId: String): List<MediaItem> {
        val cookie = sl.settings.spotifyCookie.first()
        if (cookie.isBlank()) {
            return listOf(errorItem(parentId, "Sign in to Spotify in Settings, then retry."))
        }
        val tracks = when {
            parentId == LIKED_ID -> collectSpotifyTracks { offset ->
                SpotifyWebPlayerRepository.getSavedTracksPage(cookie, offset)
            }
            parentId.startsWith(SPOTIFY_PLAYLIST_PREFIX) -> collectSpotifyTracks { offset ->
                SpotifyWebPlayerRepository.getPlaylistTracksPage(
                    cookie,
                    parentId.removePrefix(SPOTIFY_PLAYLIST_PREFIX),
                    offset,
                )
            }
            parentId.startsWith(SPOTIFY_ALBUM_PREFIX) -> collectSpotifyTracks { offset ->
                SpotifyWebPlayerRepository.getAlbumTracksPage(
                    cookie,
                    parentId.removePrefix(SPOTIFY_ALBUM_PREFIX),
                    offset,
                )
            }
            parentId.startsWith(SPOTIFY_ARTIST_PREFIX) ->
                SpotifyWebPlayerRepository.getArtistTopTracks(
                    cookie,
                    parentId.removePrefix(SPOTIFY_ARTIST_PREFIX),
                ).items
            else -> emptyList()
        }
        return tracks.map(::spotifyTrackMediaItem)
    }

    private suspend fun collectSpotifyTracks(
        fetchPage: suspend (Int) -> SpotifyLibraryPage<SpotifyTrack>,
    ): List<SpotifyTrack> {
        val tracks = mutableListOf<SpotifyTrack>()
        var offset = 0
        while (true) {
            val page = fetchPage(offset)
            tracks += page.items
            val nextOffset = page.nextOffset ?: break
            if (nextOffset <= offset || tracks.size >= page.totalCount) break
            offset = nextOffset
        }
        return tracks
    }

    private suspend fun resolveSpotifyQueue(items: List<MediaItem>): List<MediaItem> =
        coroutineScope {
            val semaphore = Semaphore(4)
            items.map { item ->
                async(Dispatchers.IO) {
                    semaphore.withPermit { resolveSpotifyTrackForPlayback(item) }
                }
            }.awaitAll()
        }

    private suspend fun resolveSpotifyTrackForPlayback(item: MediaItem): MediaItem {
        val spotifyTrackId = item.mediaMetadata.extras
            ?.getString(YtPlayback.EXTRA_SPOTIFY_TRACK_ID)
            ?.takeIf(String::isNotBlank)
            ?: return item
        val title = item.mediaMetadata.title?.toString().orEmpty()
        val artist = item.mediaMetadata.artist?.toString().orEmpty()
        val match = YtMusicSearchRepository.songs("$title $artist").firstOrNull()
            ?: throw IllegalStateException("Couldn't find \"$title\" on YouTube Music for playback.")
        val watchUrl = match.url
        val videoId = watchUrl.substringAfter("v=", missingDelimiterValue = "").substringBefore("&")
            .takeIf(String::isNotBlank)
            ?: throw IllegalStateException("Couldn't resolve \"$title\" to a playable track.")
        return ytmSong(
            videoId = videoId,
            title = match.title,
            artist = match.uploader,
            album = item.mediaMetadata.albumTitle?.toString(),
            thumbnail = match.thumbnail,
            watchUrl = watchUrl,
            isMusicVideo = false,
            spotifyTrackId = spotifyTrackId,
        )
    }


    private suspend fun ytPlaylistTracks(playlistId: String): List<MediaItem> {
        return try {
            val cookie = sl.settings.ytMusicCookie.first()
            if (cookie.isBlank()) return listOf(errorItem(playlistId, "Sign in to YouTube Music, then retry."))
            val tracks = YtMusicLibraryRepository.playlistTracks(cookie, playlistId)
            tracks.map(::ytmSongItem).ifEmpty {
                listOf(errorItem(playlistId, "No tracks loaded. Retry after checking your connection."))
            }
        } catch (e: Throwable) {
            listOf(errorItem(playlistId, "Couldn't load YouTube Music playlist: ${e.message ?: "try again"}"))
        }
    }

    private suspend fun ytArtistTopSongs(channelId: String): List<MediaItem> {
        return try {
            val page = YtMusicArtistRepository.load(channelId)
                ?: return listOf(errorItem(channelId, "Couldn't load artist. Try again."))
            page.topTracks.map { t ->
                val videoId = t.url.substringAfter("v=").substringBefore("&")
                ytmSong(videoId, t.title, t.uploader, null, t.thumbnail, t.url, t.isVideo)
            }
        } catch (e: Throwable) {
            listOf(errorItem(channelId, "Couldn't load artist: ${e.message ?: "try again"}"))
        }
    }

    private suspend fun roomTracks(query: suspend (dao: com.streamcloud.app.data.library.TrackDao) -> List<TrackEntity>): List<MediaItem> =
        runCatching {
            val dao = LibraryDb.get(this).tracks()
            query(dao).map(::trackEntityItem)
        }.getOrElse { error ->
            listOf(errorItem("library", "Couldn't load library: ${error.message ?: "try again"}"))
        }

    private suspend fun localPlaylistTracks(rawId: String): List<MediaItem> {
        val id = rawId.toLongOrNull()
            ?: return listOf(errorItem(rawId, "Playlist is no longer available."))
        return runCatching {
            LibraryDb.get(this).localPlaylists().tracksForPlaylist(id).first().map(::trackEntityItem)
        }.getOrElse { error ->
            listOf(errorItem(rawId, "Couldn't load playlist: ${error.message ?: "try again"}"))
        }
    }

    private suspend fun localSongChildren(page: Int, pageSize: Int): List<MediaItem> =
        runCatching {
            val safePage = page.coerceAtLeast(0)
            val size = pageSize.takeIf { it > 0 } ?: DEFAULT_LIBRARY_PAGE_SIZE
            localMedia.loadAudioPage(safePage * size, size).items.map(::localAudioItem)
        }.getOrElse { error ->
            listOf(errorItem(SONGS_ID, "Couldn't load device songs: ${error.message ?: "grant media access and retry"}"))
        }

    private fun localAudioItem(item: LocalAudioItem): MediaItem = MediaItem.Builder()
        .setMediaId(item.uri.toString())
        .setUri(item.uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(item.title)
                .setArtist(item.artist)
                .setAlbumTitle(item.album)
                .setArtworkUri(item.artworkUri)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build(),
        )
        .build()

    private fun pageItems(items: List<MediaItem>, page: Int, pageSize: Int): List<MediaItem> {
        if (pageSize <= 0) return items
        val start = page.coerceAtLeast(0).toLong() * pageSize.toLong()
        return if (start >= items.size) emptyList() else items.drop(start.toInt()).take(pageSize)
    }

    private fun errorItem(
        source: String,
        message: String,
        title: String = "Couldn't load",
    ): MediaItem = MediaItem.Builder()
        .setMediaId("$ERROR_PREFIX$source")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(message)
                .setIsBrowsable(false)
                .setIsPlayable(false)
                .setExtras(Bundle().apply { putBoolean(EXTRA_RETRYABLE, true) })
                .build(),
        )
        .build()

    private suspend fun quickAddCurrentItem(): SessionResult {
        val destination = androidAutoQuickAddDestination
        val playlistId = destination.removePrefix(LOCAL_DESTINATION_PREFIX).toLongOrNull()
            ?: return quickAddResult(SessionResult.RESULT_ERROR_BAD_VALUE, "Choose a playlist in Android Auto settings.")
        val item = kotlinx.coroutines.withContext(Dispatchers.Main) {
            session?.player?.currentMediaItem
        } ?: return quickAddResult(SessionResult.RESULT_ERROR_BAD_VALUE, "Nothing is playing.")
        return runCatching {
            val db = LibraryDb.get(this)
            val playlists = db.localPlaylists()
            val metadata = item.mediaMetadata
            val url = item.mediaId.takeIf { it.isNotBlank() }
                ?: return@runCatching quickAddResult(SessionResult.RESULT_ERROR_BAD_VALUE, "This item cannot be added.")
            if (db.tracks().byUrl(url) == null) {
                db.tracks().upsert(TrackEntity(
                    url = url,
                    title = metadata.title?.toString().orEmpty().ifBlank { "Unknown title" },
                    artist = metadata.artist?.toString().orEmpty().ifBlank { "Unknown artist" },
                    durationSec = 0L,
                    thumbnail = metadata.artworkUri?.toString(),
                ))
            }
            when (playlists.appendTrackIfPlaylistExists(playlistId, url)) {
                1 -> quickAddResult(SessionResult.RESULT_SUCCESS, "Added to playlist.")
                0 -> quickAddResult(SessionResult.RESULT_SUCCESS, "Already in playlist.")
                else -> {
                    androidAutoQuickAddDestination = ""
                    sl.settings.setAndroidAutoQuickAddDestination("")
                    quickAddResult(SessionResult.RESULT_ERROR_BAD_VALUE, "Playlist was deleted. Choose another playlist.")
                }
            }
        }.getOrElse {
            AppLogger.w(TAG, "Android Auto quick-add failed: ${it.message}")
            quickAddResult(SessionResult.RESULT_ERROR_UNKNOWN, "Couldn't add to playlist. Try again.")
        }
    }

    private fun quickAddResult(code: Int, message: String): SessionResult =
        SessionResult(code, Bundle().apply { putString(EXTRA_COMMAND_MESSAGE, message) })



    private fun trackEntityItem(t: TrackEntity): MediaItem {
        val localFileUri = t.localPath
            ?.takeUnless { it.startsWith("cache:") }
            ?.let { java.io.File(it) }
            ?.takeIf(java.io.File::exists)
            ?.toUri()
        return MediaItem.Builder()
        .setMediaId(t.url)
        .setUri(localFileUri ?: t.url.toUri())
        .setCustomCacheKey(t.url)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(t.title)
                .setArtist(t.artist)
                .setArtworkUri(t.thumbnail?.let(Uri::parse))
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build(),
        )
        .build()
    }

    private fun ytmSongItem(s: YtmSong): MediaItem {
        val url = "https://music.youtube.com/watch?v=${s.videoId}"
        return ytmSong(s.videoId, s.title, s.artist, s.album, s.thumbnail, url, s.isVideo)
    }

    private fun ytmSong(
        videoId: String,
        title: String,
        artist: String,
        album: String?,
        thumbnail: String?,
        watchUrl: String,
        isMusicVideo: Boolean = false,
        spotifyTrackId: String? = null,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(watchUrl)
        .setUri(watchUrl)
        .setCustomCacheKey(watchUrl)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(thumbnail?.let(Uri::parse))
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(Bundle().apply {
                    putString(YtPlayback.EXTRA_VIDEO_ID, videoId)
                    putString(YtPlayback.EXTRA_WATCH_URL, watchUrl)
                    putBoolean(YtPlayback.EXTRA_IS_MUSIC_VIDEO, isMusicVideo)
                    spotifyTrackId?.takeIf(String::isNotBlank)
                        ?.let { putString(YtPlayback.EXTRA_SPOTIFY_TRACK_ID, it) }
                })
                .build(),
        )
        .build()

    private fun folder(id: String, title: String, artworkUrl: String? = null): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtworkUri(artworkUrl?.let(Uri::parse))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build(),
        )
        .build()

    private fun playlist(id: String, title: String, artworkUrl: String? = null): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtworkUri(artworkUrl?.let(Uri::parse))
                .setIsBrowsable(true)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                .build(),
        )
        .build()

    private fun staticBrowsable(id: String): MediaItem? = when {
        id == ROOT_ID       -> buildRoot()
        id == PINNED_PLAYLISTS_ID -> folder(id, "Pinned driving playlists")
        id == HOME_ID       -> folder(HOME_ID,       "Home")
        id == AndroidAutoHomeContent.SPEED_DIAL_ID ->
            folder(id, "Speed dial")
        id == AndroidAutoHomeContent.QUICK_PICKS_ID ->
            folder(id, "Quick picks")
        id == LIBRARY_ID    -> folder(LIBRARY_ID,    "Your Library")
        id == PLAYLISTS_ID  -> folder(PLAYLISTS_ID,  "My Playlists")
        id == ALBUMS_ID     -> folder(ALBUMS_ID,     "Albums")
        id == ARTISTS_ID    -> folder(ARTISTS_ID,    "Artists")
        id == SONGS_ID      -> folder(SONGS_ID,      "Device Songs")
        id == HOME_FEED_ID  -> folder(HOME_FEED_ID,  "YT Music Home")
        id == RECENT_ID     -> playlist(RECENT_ID,    "Recently Played")
        id == ON_REPEAT_ID  -> playlist(ON_REPEAT_ID, "On Repeat")
        id == LIKED_ID      -> playlist(LIKED_ID,     "Liked Songs")
        id == DOWNLOADED_ID -> playlist(DOWNLOADED_ID,"Downloads")
        id.startsWith(SPOTIFY_PLAYLIST_PREFIX) ->
            playlist(id, "Spotify Playlist")
        id.startsWith(SPOTIFY_ALBUM_PREFIX) ->
            folder(id, "Spotify Album")
        id.startsWith(SPOTIFY_ARTIST_PREFIX) ->
            folder(id, "Spotify Artist")
        id.startsWith(YT_HOME_SECTION_PREFIX) -> {
            val shelf = AndroidAutoHomeContent.feedShelves(ytHomeFeed)
                .firstOrNull { it.mediaId == id } ?: return null
            folder(id, shelf.title, shelf.artworkUrl)
        }
        id.startsWith(YT_PLAYLIST_PREFIX) -> {
            val plId = id.removePrefix(YT_PLAYLIST_PREFIX)
            val pl = ytLibrary.playlists.find { it.id == plId }
            if (pl != null) ytPlaylistBrowsable(id, pl) else null
        }
        id.startsWith(YT_ALBUM_PREFIX) -> {
            val alId = id.removePrefix(YT_ALBUM_PREFIX)
            val al = ytLibrary.albums.find { it.id == alId }
            if (al != null) ytPlaylistBrowsable(id, al) else null
        }
        id.startsWith(YT_ARTIST_PREFIX) -> {
            val arId = id.removePrefix(YT_ARTIST_PREFIX)
            val ar = ytLibrary.artists.find { it.channelId == arId }
            if (ar != null) MediaItem.Builder()
                .setMediaId(id)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(ar.name)
                        .setSubtitle(ar.subtitle)
                        .setArtworkUri(ar.thumbnail?.let(Uri::parse))
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_ARTIST)
                        .build()
                ).build()
            else null
        }
        id.startsWith(YT_HOME_BROWSE_PREFIX) ->
            playlist(id, "YouTube Music playlist")
        id.startsWith(LOCAL_PLAYLIST_PREFIX) ->
            playlist(id, "Local playlist")
        else -> null
    }

    private fun ytPlaylistBrowsable(mediaId: String, pl: YtmPlaylist): MediaItem =
        MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(pl.title)
                    .setSubtitle(pl.subtitle)
                    .setArtworkUri(pl.thumbnail?.let(Uri::parse))
                    .setIsBrowsable(true)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                    .build(),
            )
            .build()

    /**
     * A YouTube CDN URL is signed for the Innertube client that minted it. Google can reject the
     * URL with 403 before `expire=` when that client is gated or its session token is invalidated.
     * Refresh through a bounded number of distinct client generations rather than allowing
     * ExoPlayer to keep using the invalid cached URL.
     */
    private fun retryWithFreshYoutubeStream(error: androidx.media3.common.PlaybackException): Boolean {
        val rangeReadFailure = isYoutubeRangeReadFailure(error)
        if (!isYoutubeCdn403(error) && !rangeReadFailure) return false

        val videoId = youtubeVideoId(exoPlayer.currentMediaItem?.mediaId) ?: return false
        val recoveryAttempt = youtubeStreamRecoveryAttempts.merge(videoId, 1) { previous, _ ->
            previous + 1
        } ?: 1
        if (recoveryAttempt > MAX_YOUTUBE_STREAM_RECOVERIES) {
            AppLogger.w(
                TAG,
                "YouTube stream read failed for $videoId after " +
                    "$MAX_YOUTUBE_STREAM_RECOVERIES distinct refreshes; not retrying again",
            )
            return false
        }

        val rejected = rejectCachedYoutubeStream(
            videoId = videoId,
            preferMaintainedExtractor = recoveryAttempt == 1,
        )
        // A POSITION_OUT_OF_RANGE error can be caused by a stale partial cache span. Do not carry
        // its byte position into the newly resolved URL; the fresh stream must start at byte zero.
        val resumePosition = if (rangeReadFailure) 0L else exoPlayer.currentPosition.coerceAtLeast(0L)
        val currentItem = exoPlayer.currentMediaItem
        val cacheKey = currentItem?.localConfiguration?.customCacheKey
            ?: currentItem?.localConfiguration?.uri?.toString()
            ?: currentItem?.mediaId
            ?: "https://music.youtube.com/watch?v=$videoId"
        val preservesCompletedDownload = evictRejectedYoutubeCache(videoId, cacheKey)
        AppLogger.w(
            TAG,
            "YouTube ${if (rangeReadFailure) "range read failure" else "CDN 403"} for $videoId; " +
                "discarded ${rejected?.clientLabel ?: "uncached"} URL and stale " +
                "${if (preservesCompletedDownload) "player" else "player/download"} cache data; " +
                "trying recovery generation $recoveryAttempt/$MAX_YOUTUBE_STREAM_RECOVERIES",
        )

        // ResolvingDataSource invokes resolveStreamUrl() on prepare. It sees the removed cache
        // entry and the extractor-recovery marker, so it does not spend its one retry on another
        // URL from the client family that just failed.
        exoPlayer.prepare()
        if (resumePosition > 0L) exoPlayer.seekTo(resumePosition)
        exoPlayer.playWhenReady = true
        return true
    }

    private fun isYoutubeCdn403(error: Throwable): Boolean =
        youtubeHttpStatusCode(error) == 403

    private fun youtubeHttpStatusCode(error: Throwable): Int? {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                return cause.responseCode
            }
            cause = cause.cause
        }
        return null
    }

    private fun isTransientBufferedPrefetchFailure(error: Throwable): Boolean {
        val statusCode = youtubeHttpStatusCode(error)
        if (statusCode != null) {
            return statusCode == 408 || statusCode == 429 || statusCode in 500..599
        }
        var cause: Throwable? = error
        while (cause != null) {
            if (
                cause is java.io.InterruptedIOException ||
                cause is java.net.ConnectException ||
                cause is java.net.UnknownHostException ||
                cause is java.net.SocketException ||
                cause is java.io.EOFException
            ) {
                return true
            }
            cause = cause.cause
        }
        return false
    }

    private fun rejectCachedYoutubeStream(
        videoId: String,
        preferMaintainedExtractor: Boolean,
    ): StreamUrlCache.Entry? {
        val rejected = StreamUrlCache.remove(videoId)
        rejected?.url?.let(YtStreamIdentity::fingerprint)?.let { fingerprint ->
            rejectedStreamFingerprintsByVideoId
                .computeIfAbsent(videoId) { ConcurrentHashMap.newKeySet() }
                .add(fingerprint)
        }
        rejected?.clientLabel?.takeIf(String::isNotBlank)?.let { client ->
            rejectedYouTubeClientsByVideoId
                .computeIfAbsent(videoId) { ConcurrentHashMap.newKeySet() }
                .add(client)
            YtPlayerUtils.recordCdnFailure(client)
        }
        if (preferMaintainedExtractor) {
            preferMaintainedExtractorVideoIds.add(videoId)
        } else {
            preferMaintainedExtractorVideoIds.remove(videoId)
        }
        return rejected
    }

    private fun evictRejectedYoutubeCache(videoId: String, cacheKey: String): Boolean {
        val preservesCompletedDownload =
            com.streamcloud.app.data.downloads.YtMusicDownloadUtil.isDownloaded(cacheKey)
        runCatching { playerCache.removeResource(cacheKey) }
            .onFailure { cacheError ->
                AppLogger.w(TAG, "Could not evict partial player cache for $videoId: ${cacheError.message}")
            }
        if (!preservesCompletedDownload) {
            runCatching { downloadCache.removeResource(cacheKey) }
                .onFailure { cacheError ->
                    AppLogger.w(TAG, "Could not evict partial download cache for $videoId: ${cacheError.message}")
                }
        }
        return preservesCompletedDownload
    }

    private fun isYoutubeRangeReadFailure(error: androidx.media3.common.PlaybackException): Boolean {
        if (error.errorCode ==
            androidx.media3.common.PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE
        ) {
            return true
        }
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException && cause.responseCode == 416) {
                return true
            }
            cause = cause.cause
        }
        return false
    }

    private fun youtubeVideoId(mediaId: String?): String? {
        val raw = mediaId.orEmpty()
        if (!raw.contains("youtube.com/watch")) return null
        return raw.substringAfter("v=", missingDelimiterValue = "")
            .substringBefore('&')
            .takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    }

    private fun requestedSearchQuery(item: MediaItem): String? =
        item.requestMetadata.searchQuery
            ?.trim()
            ?.takeIf(String::isNotBlank)
            ?: item.mediaMetadata.title
                ?.toString()
                ?.trim()
                ?.takeIf {
                    it.isNotBlank() &&
                        item.mediaId.isBlank() &&
                        item.localConfiguration?.uri == null
                }

    /**
     * Android Auto calls onSearch and onGetSearchResult as separate requests, while voice play
     * arrives through onAddMediaItems with RequestMetadata.searchQuery. Keep the result briefly
     * in-process so every route returns the exact same playable media item without duplicate
     * YouTube searches.
     */
    private suspend fun searchCarMusic(query: String): AndroidAutoSearchOutcome<MediaItem> {
        val normalizedQuery = query.trim()
        if (normalizedQuery.isBlank()) {
            return androidAutoSearchOutcome(emptyList(), anyProviderSucceeded = true)
        }
        val selectedProvider = sl.settings.musicHomeProvider.first()
        val configuredLimit = sl.settings.androidAutoSongsSearchLimit.first()
        val localLimit = configuredLimit.takeUnless { it == "unlimited" }?.toIntOrNull() ?: Int.MAX_VALUE
        val cacheKey = "${selectedProvider.id}\u0000$configuredLimit\u0000$normalizedQuery"
        val nowMs = System.currentTimeMillis()
        carSearchResults[cacheKey]?.let { cached ->
            if (nowMs < cached.expiresAtMs) return cached.outcome
            carSearchResults.remove(cacheKey, cached)
        }
        if (selectedProvider == MusicProvider.Spotify) {
            val cookie = sl.settings.spotifyCookie.first()
            if (cookie.isBlank()) {
                return androidAutoSearchOutcome(emptyList(), anyProviderSucceeded = false)
            }
            SpotifyPlaylistRepository.initialize(applicationContext)
            val outcome = runCatching {
                SpotifyPlaylistRepository.searchTracks(cookie, normalizedQuery)
                    .take(localLimit)
                    .map(::spotifyTrackMediaItem)
            }.onFailure {
                AppLogger.w(TAG, "Android Auto Spotify search failed for \"$normalizedQuery\": ${it.message}")
            }.fold(
                onSuccess = { androidAutoSearchOutcome(it, anyProviderSucceeded = true) },
                onFailure = { androidAutoSearchOutcome(emptyList(), anyProviderSucceeded = false) },
            )
            if (outcome.state != AndroidAutoSearchState.PROVIDERS_UNAVAILABLE) {
                carSearchResults[cacheKey] = CachedCarSearchOutcome(
                    outcome = outcome,
                    expiresAtMs = System.currentTimeMillis() + CAR_SEARCH_RESULT_CACHE_TTL_MS,
                )
            }
            return outcome
        }
        val databaseMatches = runCatching {
            LibraryDb.get(this).tracks().search(
                "%$normalizedQuery%",
                localLimit,
            )
        }.getOrDefault(emptyList()).map(::trackEntityItem)
        val localMatches = runCatching {
            // MediaStore accepts bounded pages. Avoid arithmetic on Int.MAX_VALUE for the
            // unlimited option and stop only when the provider has no continuation.
            val batch = 100
            buildList {
                var offset = 0
                while (localLimit == Int.MAX_VALUE || size < localLimit) {
                    val requestSize = if (localLimit == Int.MAX_VALUE) batch
                    else minOf(batch, localLimit - size)
                    val page = localMedia.searchAudio(normalizedQuery, offset, requestSize)
                    addAll(page.items.map(::localAudioItem))
                    if (!page.hasMore) break
                    if (page.items.isEmpty() || offset > Int.MAX_VALUE - page.items.size) break
                    offset += page.items.size
                }
            }
        }.onFailure {
            AppLogger.w(TAG, "Android Auto local search failed: ${it.message}")
        }.getOrDefault(emptyList())
        if (selectedProvider == MusicProvider.Offline) {
            val localAndRoom = (databaseMatches + localMatches)
                .distinctBy(MediaItem::mediaId)
                .sortedByDescending { carSearchScore(it, normalizedQuery) }
                .take(localLimit)
            val outcome = androidAutoSearchOutcome(localAndRoom, anyProviderSucceeded = true)
            carSearchResults[cacheKey] = CachedCarSearchOutcome(
                outcome = outcome,
                expiresAtMs = System.currentTimeMillis() + CAR_SEARCH_RESULT_CACHE_TTL_MS,
            )
            return outcome
        }
        var remoteProviderSucceeded = false
        val nativeTracks = runCatching { YtMusicSearchRepository.songsWithStatus(normalizedQuery) }
            .onFailure { AppLogger.w(TAG, "Android Auto search failed for \"$normalizedQuery\": ${it.message}") }
            .getOrNull()
        if (nativeTracks != null) remoteProviderSucceeded = true
        val youtubeMatches = if (!nativeTracks.isNullOrEmpty()) {
            nativeTracks.take(YOUTUBE_SEARCH_RESULT_CAP).map { track ->
                ytmSong(
                    videoId = track.url.substringAfter("v=").substringBefore("&"),
                    title = track.title, artist = track.uploader, album = null,
                    thumbnail = track.thumbnail, watchUrl = track.url, isMusicVideo = track.isVideo,
                )
            }
        } else {
            val fallbackResult = runCatching { NewPipeRepository.searchSongs(normalizedQuery) }
                .onFailure { AppLogger.w(TAG, "Android Auto fallback search failed: ${it.message}") }
            if (fallbackResult.isSuccess) remoteProviderSucceeded = true
            fallbackResult.getOrDefault(emptyList())
                .take(YOUTUBE_SEARCH_RESULT_CAP)
                .map { track ->
                    ytmSong(
                        videoId = track.url.substringAfter("v=").substringBefore("&"),
                        title = track.title, artist = track.uploader, album = null,
                        thumbnail = track.thumbnail, watchUrl = track.url, isMusicVideo = track.isVideo,
                    )
                }
        }
        val localAndRoom = (databaseMatches + localMatches)
            .distinctBy(MediaItem::mediaId)
            .sortedByDescending { carSearchScore(it, normalizedQuery) }
            .take(localLimit)
        val items = (localAndRoom + youtubeMatches)
            .distinctBy(MediaItem::mediaId)
            .sortedByDescending { carSearchScore(it, normalizedQuery) }
        val outcome = androidAutoSearchOutcome(items, remoteProviderSucceeded)
        if (carSearchResults.size >= 24) carSearchResults.clear()
        if (outcome.state != AndroidAutoSearchState.PROVIDERS_UNAVAILABLE) {
            carSearchResults[cacheKey] = CachedCarSearchOutcome(
                outcome = outcome,
                expiresAtMs = System.currentTimeMillis() + CAR_SEARCH_RESULT_CACHE_TTL_MS,
            )
        }
        return outcome
    }

    private suspend fun searchCarMusicSafely(query: String): AndroidAutoSearchOutcome<MediaItem> =
        try {
            searchCarMusic(query)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            AppLogger.w(TAG, "Android Auto search could not complete for \"$query\": ${error.message}")
            androidAutoSearchOutcome(emptyList(), anyProviderSucceeded = false)
        }

    private fun searchQueueParentId(query: String): String =
        SEARCH_QUEUE_PREFIX + Uri.encode(query.trim())

    private fun searchQueryFromQueueParent(parentId: String): String =
        Uri.decode(parentId.removePrefix(SEARCH_QUEUE_PREFIX))

    private suspend fun androidAutoSearchPlaybackQueue(
        items: List<MediaItem>,
        selectedIndex: Int,
    ): List<MediaItem> {
        val selected = items.getOrNull(selectedIndex)
            ?: return emptyList()
        val mode = sl.settings.androidAutoSongPlaybackMode.first()
        val queueStartingAtSelected = androidAutoQueueStartingAt(items, selectedIndex)
        val videoId = selected.mediaMetadata.extras
            ?.getString(YtPlayback.EXTRA_VIDEO_ID)
            ?.takeIf(String::isNotBlank)
            ?: youtubeVideoId(selected.mediaId)
        val related = if (mode == AndroidAutoSongPlaybackMode.RADIO && videoId != null) {
            runCatching { EndlessPlayback.relatedSongs(this, videoId) }
                .onFailure { error ->
                    AppLogger.w(TAG, "Couldn't load Android Auto radio: ${error.message}")
                }
                .getOrDefault(emptyList())
                .map(::ytmSongItem)
                .map(::attachUri)
        } else {
            emptyList()
        }
        return androidAutoSongPlaybackQueue(mode, queueStartingAtSelected, related)
            .distinctBy(MediaItem::mediaId)
    }

    private suspend fun androidAutoVoiceSearchItems(
        query: String,
        outcome: AndroidAutoSearchOutcome<MediaItem>,
    ): List<MediaItem> {
        if (
            sl.settings.androidAutoVoiceSearchConflict.first() !=
                AndroidAutoVoiceSearchConflict.PREFER_ARTIST ||
            sl.settings.musicHomeProvider.first() != MusicProvider.YouTubeMusic
        ) {
            return outcome.items
        }
        val artist = runCatching {
            YtMusicSearchRepository.artists(query)
                .firstOrNull { it.name.removeSuffix("- Topic").trim().equals(query.trim(), true) }
        }.onFailure {
            AppLogger.w(TAG, "Android Auto artist voice search failed: ${it.message}")
        }.getOrNull() ?: return outcome.items
        val channelId = artist.url.substringAfter("/channel/", "")
            .substringBefore('/')
            .takeIf(String::isNotBlank)
            ?: return outcome.items
        val tracks = runCatching { YtMusicArtistRepository.load(channelId)?.topTracks.orEmpty() }
            .onFailure {
                AppLogger.w(TAG, "Couldn't load voice-searched artist tracks: ${it.message}")
            }
            .getOrDefault(emptyList())
        val artistItems = tracks.mapNotNull { track ->
            val videoId = track.url.substringAfter("v=", "").substringBefore("&")
                .takeIf(String::isNotBlank)
                ?: return@mapNotNull null
            ytmSong(
                videoId = videoId,
                title = track.title,
                artist = track.uploader,
                album = null,
                thumbnail = track.thumbnail,
                watchUrl = track.url,
                isMusicVideo = track.isVideo,
            )
        }
        return artistItems.ifEmpty { outcome.items }
    }

    /** Treat a spoken “title artist” match as stronger than either field alone. */
    private fun carSearchScore(item: MediaItem, query: String): Int {
        val normalized = query.lowercase().trim()
        val title = item.mediaMetadata.title?.toString()?.lowercase()?.trim().orEmpty()
        val artist = item.mediaMetadata.artist?.toString()?.lowercase()?.trim().orEmpty()
        return when {
            "$title $artist" == normalized || "$artist $title" == normalized -> 4
            title == normalized -> 3
            title.contains(normalized) && artist.contains(normalized) -> 2
            title.contains(normalized) || artist.contains(normalized) -> 1
            else -> 0
        }
    }

    private fun attachUri(item: MediaItem): MediaItem {
        if (item.localConfiguration?.uri != null) return item
        val id = item.mediaId.ifBlank { return item }
        return item.buildUpon().setUri(id).setCustomCacheKey(id).build()
    }

    private fun isBrowseQueueParent(mediaId: String): Boolean =
        mediaId in setOf(RECENT_ID, ON_REPEAT_ID, LIKED_ID, DOWNLOADED_ID) ||
            mediaId.startsWith(SEARCH_QUEUE_PREFIX) ||
            mediaId.startsWith(LOCAL_PLAYLIST_PREFIX) ||
            mediaId.startsWith(YT_PLAYLIST_PREFIX) ||
            mediaId.startsWith(YT_ALBUM_PREFIX) ||
            mediaId.startsWith(YT_ARTIST_PREFIX) ||
            mediaId.startsWith(YT_HOME_BROWSE_PREFIX) ||
            mediaId.startsWith(SPOTIFY_PLAYLIST_PREFIX) ||
            mediaId.startsWith(SPOTIFY_ALBUM_PREFIX) ||
            mediaId.startsWith(SPOTIFY_ARTIST_PREFIX)

    private fun withBrowseQueueContext(
        item: MediaItem,
        parentId: String,
        index: Int,
    ): MediaItem {
        if (item.mediaId.startsWith(ERROR_PREFIX)) return item
        val extras = Bundle(item.mediaMetadata.extras ?: Bundle()).apply {
            putString(EXTRA_BROWSE_QUEUE_PARENT_ID, parentId)
            putInt(EXTRA_BROWSE_QUEUE_INDEX, index)
        }
        val metadata = item.mediaMetadata.buildUpon().setExtras(extras).build()
        return item.buildUpon().setMediaMetadata(metadata).build()
    }

    private data class BrowseQueueRequest(
        val parentId: String,
        val selectedMediaId: String,
        val preferredIndex: Int?,
    )

    private data class ProviderBrowsePage(
        val items: List<MediaItem>,
        val totalCount: Int,
        val startIndex: Int = 0,
    )

    private fun browseQueueRequest(item: MediaItem): BrowseQueueRequest? {
        val extras = item.mediaMetadata.extras
        val parentId = extras?.getString(EXTRA_BROWSE_QUEUE_PARENT_ID)
            ?.takeIf(::isBrowseQueueParent)
            ?: item.mediaId.takeIf(::isBrowseQueueParent)
            ?: return null
        val preferredIndex = extras
            ?.takeIf { it.containsKey(EXTRA_BROWSE_QUEUE_INDEX) }
            ?.getInt(EXTRA_BROWSE_QUEUE_INDEX)
        return BrowseQueueRequest(parentId, item.mediaId, preferredIndex)
    }

    private fun browseQueueStartIndex(
        queue: List<MediaItem>,
        request: BrowseQueueRequest,
    ): Int? {
        if (request.selectedMediaId == request.parentId) return 0
        return androidAutoQueueStartIndex(
            queueMediaIds = queue.map(MediaItem::mediaId),
            selectedMediaId = request.selectedMediaId,
            preferredIndex = request.preferredIndex,
        )
    }

    private suspend fun loadBrowseQueue(parentId: String): List<MediaItem> = when {
        parentId.startsWith(SEARCH_QUEUE_PREFIX) ->
            searchCarMusicSafely(searchQueryFromQueueParent(parentId)).items
        parentId == RECENT_ID -> roomTracks { it.recent().first() }
        parentId == ON_REPEAT_ID ->
            roomTracks { it.mostPlayed().first().filter { track -> track.playCount > 0 } }
        parentId == LIKED_ID &&
            sl.settings.musicHomeProvider.first() == MusicProvider.Spotify ->
            spotifyTracksForBrowseQueue(parentId)
        parentId == LIKED_ID -> likedChildren()
        parentId == DOWNLOADED_ID -> roomTracks { it.downloaded().first() }
        parentId.startsWith(SPOTIFY_PLAYLIST_PREFIX) ||
            parentId.startsWith(SPOTIFY_ALBUM_PREFIX) ||
            parentId.startsWith(SPOTIFY_ARTIST_PREFIX) ->
            spotifyTracksForBrowseQueue(parentId)
        parentId.startsWith(LOCAL_PLAYLIST_PREFIX) ->
            localPlaylistTracks(parentId.removePrefix(LOCAL_PLAYLIST_PREFIX))
        parentId.startsWith(YT_PLAYLIST_PREFIX) ->
            ytPlaylistTracks(parentId.removePrefix(YT_PLAYLIST_PREFIX))
        parentId.startsWith(YT_ALBUM_PREFIX) ->
            ytPlaylistTracks(parentId.removePrefix(YT_ALBUM_PREFIX))
        parentId.startsWith(YT_ARTIST_PREFIX) ->
            ytArtistTopSongs(parentId.removePrefix(YT_ARTIST_PREFIX))
        parentId.startsWith(YT_HOME_BROWSE_PREFIX) ->
            ytPlaylistTracks(parentId.removePrefix(YT_HOME_BROWSE_PREFIX))
        else -> emptyList()
    }

    companion object {
        internal val androidAutoCompatSessionToken =
            MutableStateFlow<MediaSessionCompat.Token?>(null)
        private const val TAG    = "MusicPlaybackService"
        private const val CROSSFADE_HANDOFF_DURATION_MS = 350L
        // Keep a small byte runway for the immediate next songs. A 50 MiB speculative warm-up
        // competes with a cold first stream on constrained mobile and TV connections.
        private const val BUFFERED_PREFETCH_TRACK_COUNT = 1
        // Match Metrolist's 1 MiB playback pre-cache range while keeping one upcoming track at a time.
        private const val BUFFERED_PREFETCH_BYTES = 1_048_576L
        private const val BUFFERED_PREFETCH_BUFFER_BYTES = 64 * 1024
        private const val BUFFERED_PREFETCH_MAX_URL_RENEWALS = 2
        private const val BUFFERED_PREFETCH_MAX_TRANSIENT_RETRIES = 4
        private const val BUFFERED_PREFETCH_RETRY_BASE_DELAY_MS = 200L
        private const val BUFFERED_PREFETCH_RETRY_MAX_DELAY_MS = 2_000L
        private const val AUTHENTICATED_LIBRARY_SYNC_DELAY_MS = 5_000L
        private const val STREAM_WEB_SESSION_HEADER = "X-StreamCloud-Web-Session"
        private const val STREAM_WEB_SESSION_VALUE = "1"
        private const val STREAM_VIDEO_ID_HEADER = "X-StreamCloud-Video-Id"
        private const val MAX_YOUTUBE_STREAM_RECOVERIES = 2
        const val ROOT_ID        = "streamcloud_root"
        const val HOME_ID        = "streamcloud_home"
        const val PINNED_PLAYLISTS_ID = "streamcloud_android_auto_pinned"
        private const val PINNED_PLAYLIST_PREFIX = "streamcloud_android_auto_pinned:"
        const val LIBRARY_ID     = "streamcloud_library"
        const val RECENT_ID      = "streamcloud_recent"
        const val ON_REPEAT_ID   = "streamcloud_on_repeat"
        const val LIKED_ID       = "streamcloud_liked"
        const val DOWNLOADED_ID  = "streamcloud_downloaded"
        const val PLAYLISTS_ID   = "streamcloud_playlists"
        const val ALBUMS_ID      = "streamcloud_albums"
        const val ARTISTS_ID     = "streamcloud_artists"
        const val SONGS_ID       = "streamcloud_songs"
        const val HOME_FEED_ID   = "streamcloud_home_feed"
        const val YT_PLAYLIST_PREFIX     = "ytpl_"
        const val YT_ALBUM_PREFIX        = "ytalbum_"
        const val YT_ARTIST_PREFIX       = "ytartist_"
        const val YT_HOME_SECTION_PREFIX = "yths_"
        const val YT_HOME_BROWSE_PREFIX  = "ythbr_"
        private const val SEARCH_QUEUE_PREFIX = "streamcloud_car_search:"
        const val SPOTIFY_PLAYLIST_PREFIX = "sppl_"
        const val SPOTIFY_ALBUM_PREFIX = "spal_"
        const val SPOTIFY_ARTIST_PREFIX = "spar_"
        const val SPOTIFY_TRACK_PREFIX = "sptrack_"
        const val LOCAL_PLAYLIST_PREFIX  = "localpl_"
        const val LOCAL_DESTINATION_PREFIX = "local:"
        const val ERROR_PREFIX = "streamcloud_error_"
        const val EXTRA_RETRYABLE = "com.streamcloud.app.extra.RETRYABLE"
        const val EXTRA_COMMAND_MESSAGE = "com.streamcloud.app.extra.COMMAND_MESSAGE"
        private const val EXTRA_BROWSE_QUEUE_PARENT_ID =
            "com.streamcloud.app.extra.BROWSE_QUEUE_PARENT_ID"
        private const val EXTRA_BROWSE_QUEUE_INDEX =
            "com.streamcloud.app.extra.BROWSE_QUEUE_INDEX"
        const val DEFAULT_LIBRARY_PAGE_SIZE = 50
        const val QUEUE_STATE_PREFS = "streamcloud_playback_state"
        const val QUEUE_STATE_KEY = "queue_snapshot_v1"
        const val QUEUE_SNAPSHOT_INTERVAL_MS = 10_000L
        const val MAX_PERSISTED_QUEUE_ITEMS = 100
        const val MAX_QUEUE_SNAPSHOT_BYTES = 96 * 1024
        const val YOUTUBE_SEARCH_RESULT_CAP = 100
        const val CAR_SEARCH_RESULT_CACHE_TTL_MS = 60_000L
        val AUTO_SECTION_IDS = listOf(
            "playlists", "artists", "albums", "liked_songs", "songs",
            "home", "recently_played", "on_repeat", "downloads",
        )
        private val ANDROID_AUTO_SOURCE_PARENTS = setOf(
            ROOT_ID,
            HOME_ID,
            LIBRARY_ID,
            PLAYLISTS_ID,
            ALBUMS_ID,
            ARTISTS_ID,
            LIKED_ID,
        )

        const val ACTION_LIKE   = "com.streamcloud.app.action.like"
        const val ACTION_REPEAT = "com.streamcloud.app.action.repeat"
        const val ACTION_QUICK_ADD = "com.streamcloud.app.action.quick_add"
        private val RESOLVE_WEAR_STREAM_COMMAND =
            SessionCommand(WearMusicProtocol.ACTION_RESOLVE_STREAM, Bundle.EMPTY)
        private val REJECT_WEAR_STREAM_COMMAND =
            SessionCommand(WearMusicProtocol.ACTION_REJECT_STREAM, Bundle.EMPTY)
        val LIKE_COMMAND   = SessionCommand(ACTION_LIKE,   Bundle())
        val REPEAT_COMMAND = SessionCommand(ACTION_REPEAT, Bundle())
        val QUICK_ADD_COMMAND = SessionCommand(ACTION_QUICK_ADD, Bundle())
    }
}
