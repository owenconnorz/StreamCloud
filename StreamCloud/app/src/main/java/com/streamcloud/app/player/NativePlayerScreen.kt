package com.streamcloud.app.player

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.Icons as MaterialIcons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.streamcloud.app.data.AppLogger
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.MovieAudioPreferences
import com.streamcloud.app.data.intro.IntroDbService
import com.streamcloud.app.data.library.LibraryDb
import com.streamcloud.app.data.library.WatchedEpisodeEntity
import com.streamcloud.app.data.library.WatchedMovieEntity
import com.streamcloud.app.torrent.TorrentService
import com.streamcloud.app.torrent.TorrentMagnet
import com.streamcloud.app.torrent.TorrentState
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.ui.theme.findAutomaticTvDisplayModeId
import com.streamcloud.app.ui.theme.findMatchingTvDisplayModeId
import com.streamcloud.app.ui.theme.tvFocusBorder
import com.streamcloud.app.ui.theme.tvFocusGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

private val playerClockTimeFormatter = SimpleDateFormat("HH:mm", Locale.getDefault())
private val playerClockDateFormatter = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
private const val TORRENT_PLAYBACK_RETRY_DELAY_MS = 900L
private const val RESTART_PROMPT_COUNTDOWN_SECONDS = 7

private fun normalizedPlaybackTitle(value: String): String =
    value.trim().lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

private suspend fun remotePlaybackProgressSample(
    context: Context,
    expectedTitle: String,
): PlaybackProgressSample? = withContext(Dispatchers.Main.immediate) {
    val appContext = context.applicationContext
    val castClient = runCatching {
        com.google.android.gms.cast.framework.CastContext
            .getSharedInstance(appContext)
            .sessionManager
            .currentCastSession
            ?.remoteMediaClient
    }.getOrNull()
    val castStatus = castClient?.mediaStatus
    val castInfo = castClient?.mediaInfo
    val expectedTitleKey = normalizedPlaybackTitle(expectedTitle)
    val castTitleKey = castInfo?.metadata
        ?.getString(com.google.android.gms.cast.MediaMetadata.KEY_TITLE)
        .orEmpty()
        .let(::normalizedPlaybackTitle)
    if (
        castStatus != null &&
        expectedTitleKey.isNotBlank() &&
        castTitleKey == expectedTitleKey
    ) {
        val durationMs = castInfo?.streamDuration?.takeIf { it > 0L } ?: 0L
        return@withContext PlaybackProgressSample(
            positionMs = castStatus.streamPosition.coerceAtLeast(0L),
            durationMs = durationMs,
            playbackEnded = castStatus.playerState ==
                com.google.android.gms.cast.MediaStatus.PLAYER_STATE_IDLE &&
                castStatus.idleReason ==
                com.google.android.gms.cast.MediaStatus.IDLE_REASON_FINISHED,
        )
    }

    if (com.streamcloud.app.cast.dlna.DlnaRepository.selectedDevice.value != null) {
        return@withContext PlaybackProgressSample(
            positionMs = com.streamcloud.app.cast.dlna.DlnaRepository.positionMs.value.coerceAtLeast(0L),
            durationMs = com.streamcloud.app.cast.dlna.DlnaRepository.durationMs.value.coerceAtLeast(0L),
        )
    }
    null
}

private suspend fun playbackLibraryDb(context: Context): LibraryDb {
    val appContext = context.applicationContext
    val services = ServiceLocator.get(appContext)
    val userId = services.settings.nuvioUserId.first().trim()
    val profileId = services.profiles.activeProfile.first()
        ?.id
        ?.takeIf(String::isNotBlank)
        ?: "default"
    return LibraryDb.getForProfile(appContext, profileId, userId)
}

private fun PlaybackException.httpStatusCode(): Int? {
    var cause: Throwable? = this
    val visited = mutableSetOf<Throwable>()
    while (cause != null && visited.add(cause)) {
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            return cause.responseCode
        }
        cause = cause.cause
    }
    return null
}

@OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)
@SuppressLint("UnsafeOptInUsageError")
@Composable
fun NativePlayerScreen(
    streamUrl: String,
    title: String,
    headers: Map<String, String> = emptyMap(),
    onBack: () -> Unit,

    subtitle: String? = null,

    sources: List<PlayerSource> = emptyList(),
    selectedSourceId: String? = null,
    onSwitchSource: ((PlayerSource) -> Unit)? = null,

    progressKey: WatchProgressKey? = null,
    artworkUrl: String? = null,
    pauseOverlayMetadata: PlayerPauseOverlayMetadata? = null,

    onRefresh: (() -> Unit)? = null,
    onRetryCloudStreamSource: (suspend (PlayerSource) -> PlayerSource?)? = null,
    onSourcesOpened: (() -> Unit)? = null,
    sourceProviderNames: List<String> = emptyList(),
    sourceScanning: Boolean = false,

    restartKey: Any? = null,
    forceDirectPlay: Boolean = false,
    forceHls: Boolean = false,

    // ── Series / binge ────────────────────────────────────────────────────
    seasonNumber: Int? = null,
    episodeNumber: Int? = null,
    episodeTitle: String? = null,
    bingeEpisodes: List<BingeEpisode> = emptyList(),
    currentBingeIndex: Int = -1,
    onPlayBingeEpisode: ((BingeEpisode) -> Unit)? = null,

    // ── Addon subtitles ───────────────────────────────────────────────────
    addonSubtitles: List<AddonSubtitle> = emptyList(),

    // ── Per-provider stream errors ────────────────────────────────────────
    sourceErrors: Map<String, String> = emptyMap(),
    onWatchPartyMedia: ((com.streamcloud.app.data.watchparty.PartyMedia) -> Unit)? = null,
    onOpenRecommendation: ((String, Long) -> Unit)? = null,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val isTv = LocalUiFormFactor.current == UiFormFactor.Tv
    val isLowRamDevice = remember(context) {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
            ?.isLowRamDevice == true
    }
    val memoryClassMiB = remember(context) {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
            ?.memoryClass ?: 256
    }
    val playbackMemoryPolicy = remember(isTv, isLowRamDevice, memoryClassMiB) {
        moviePlaybackMemoryPolicy(isTv, isLowRamDevice, memoryClassMiB)
    }
    val playbackLoadControl = remember(playbackMemoryPolicy) {
        DefaultLoadControl.Builder()
            .apply {
                playbackMemoryPolicy.targetBufferBytes?.let { setTargetBufferBytes(it) }
                val minBufferMs = playbackMemoryPolicy.minBufferMs
                val maxBufferMs = playbackMemoryPolicy.maxBufferMs
                val bufferForPlaybackMs = playbackMemoryPolicy.bufferForPlaybackMs
                val bufferForPlaybackAfterRebufferMs =
                    playbackMemoryPolicy.bufferForPlaybackAfterRebufferMs
                if (
                    minBufferMs != null &&
                    maxBufferMs != null &&
                    bufferForPlaybackMs != null &&
                    bufferForPlaybackAfterRebufferMs != null
                ) {
                    setBufferDurationsMs(
                        minBufferMs,
                        maxBufferMs,
                        bufferForPlaybackMs,
                        bufferForPlaybackAfterRebufferMs,
                    )
                }
            }
            .build()
    }
    val scope = rememberCoroutineScope()
    val sl = remember(context) { ServiceLocator.get(context) }

    var resolvedUrl by remember { mutableStateOf<String?>(null) }
    var resolveError by remember { mutableStateOf<String?>(null) }
    val torrentService = sl.torrentService
    val torrentState by torrentService.state.collectAsState()

    val failedSourceUrls = remember(streamUrl, restartKey) { mutableStateOf<Set<String>>(emptySet()) }
    val autoSwitchIdx    = remember(streamUrl, restartKey) { mutableStateOf(-1) }
    val savedPlaybackCacheSourceId = remember(streamUrl, restartKey) {
        AtomicReference<String?>(null)
    }
    val retryingTorrentUrl = remember(streamUrl, restartKey) { mutableStateOf<String?>(null) }
    val retriedTorrentUrls = remember(streamUrl, restartKey) { mutableStateOf<Set<String>>(emptySet()) }
    var autoSwitchBanner by remember { mutableStateOf<String?>(null) }
    var playbackError by remember(streamUrl, restartKey) { mutableStateOf<String?>(null) }
    var playbackAttempt by remember(streamUrl, restartKey) { mutableStateOf(0) }
    var cloudStreamRefreshAttempted by remember(progressKey?.sourceRoute, progressKey?.title) {
        mutableStateOf(false)
    }
    var cloudStreamRefreshInProgress by remember { mutableStateOf(false) }
    val activeAutoSource = if (autoSwitchIdx.value >= 0) sources.getOrNull(autoSwitchIdx.value) else null
    val latestSources by rememberUpdatedState(sources)
    val latestActiveAutoSource by rememberUpdatedState(activeAutoSource)
    val latestSelectedSourceId by rememberUpdatedState(selectedSourceId)
    val latestOnRetryCloudStreamSource by rememberUpdatedState(onRetryCloudStreamSource)
    val latestOnSwitchSource by rememberUpdatedState(onSwitchSource)
    val effectiveUrl     = activeAutoSource?.url ?: streamUrl
    val effectiveHeaders = activeAutoSource?.headers?.takeIf { it.isNotEmpty() } ?: headers
    val playbackDataSourceFactory = remember(context, effectiveHeaders, addonSubtitles) {
        val playerUserAgent = effectiveHeaders["User-Agent"] ?: "StreamCloud/1.0 (ExoPlayer)"
        val requestHeaders = effectiveHeaders - "User-Agent"
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(playerUserAgent)
            .also { factory ->
                if (requestHeaders.isNotEmpty()) {
                    factory.setDefaultRequestProperties(requestHeaders)
                }
            }
        val subtitleHeaders = addonSubtitles
            .filter { it.headers.isNotEmpty() }
            .associate { it.url to it.headers }
        val resolvingHttpFactory = ResolvingDataSource.Factory(httpFactory) { dataSpec ->
            val extraHeaders = subtitleHeaders[dataSpec.uri.toString()].orEmpty()
            if (extraHeaders.isEmpty()) dataSpec
            else dataSpec.buildUpon()
                .setHttpRequestHeaders(dataSpec.httpRequestHeaders + extraHeaders)
                .build()
        }
        DefaultDataSource.Factory(context, resolvingHttpFactory)
    }
    val playbackMediaSourceFactory = remember(playbackDataSourceFactory) {
        DefaultMediaSourceFactory(playbackDataSourceFactory)
    }
    val playbackMediaItem = remember(resolvedUrl, forceHls) {
        resolvedUrl?.takeIf { it.isNotBlank() }?.let { url ->
            MediaItem.Builder()
                .setUri(url)
                .apply {
                    when {
                        forceHls || url.contains(".m3u8", ignoreCase = true) ->
                            setMimeType(MimeTypes.APPLICATION_M3U8)
                        url.contains(".mpd", ignoreCase = true) ->
                            setMimeType(MimeTypes.APPLICATION_MPD)
                    }
                }
                .build()
        }
    }

    LaunchedEffect(effectiveUrl, restartKey) {
        resolvedUrl  = null
        resolveError = null
        val isTorrent = TorrentMagnet.isTorrentSource(effectiveUrl)
        if (isTorrent) {
            var lastError: String? = null
            val proxied = withContext(Dispatchers.IO) {
                try { torrentService.startStreamFromMagnet(effectiveUrl) }
                catch (e: Throwable) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    lastError = "${e.javaClass.simpleName}: ${e.message}"
                    null
                }
            }
            if (proxied == null) resolveError = "Could not start torrent stream.\n\n${lastError ?: "Unknown error"}"
            else resolvedUrl = proxied
        } else {
            resolvedUrl = effectiveUrl
        }
    }

    LaunchedEffect(autoSwitchBanner, cloudStreamRefreshInProgress) {
        if (autoSwitchBanner != null && !cloudStreamRefreshInProgress) {
            delay(3_000)
            if (!cloudStreamRefreshInProgress) autoSwitchBanner = null
        }
    }

    val player = remember { mutableStateOf<ExoPlayer?>(null) }
    val pendingSourceResumePositionMs = remember(progressKey) { mutableStateOf<Long?>(null) }

    val isCastConnected by com.streamcloud.app.cast.rememberCastController(
        streamUrl  = resolvedUrl.orEmpty(),
        title      = title,
        artworkUrl = artworkUrl,
        headers    = effectiveHeaders,
    )
    val isDlnaCasting by com.streamcloud.app.cast.rememberDlnaCastController(
        streamUrl = resolvedUrl.orEmpty(),
        title     = title,
        headers   = effectiveHeaders,
    )
    val anyDeviceCasting = isCastConnected || isDlnaCasting

    LaunchedEffect(anyDeviceCasting) {
        val p = player.value ?: return@LaunchedEffect
        if (anyDeviceCasting) p.pause() else if (!p.isPlaying) p.play()
    }

    val needsWebView = remember(resolvedUrl, forceDirectPlay, forceHls) {
        if (forceDirectPlay || forceHls) false
        else {
            val u = resolvedUrl?.lowercase().orEmpty()
            u.isNotEmpty() && !u.startsWith("http://127.0.0.1") &&
                !u.endsWith(".mp4") && !u.endsWith(".mkv") && !u.endsWith(".webm") &&
                !u.endsWith(".m4v") && !u.endsWith(".mov") &&
                !u.contains(".m3u8") && !u.contains(".mpd") &&
                !u.startsWith("magnet:") &&
                (u.contains("/embed") || u.contains("/iframe") || u.contains("/video/") ||
                 u.endsWith(".html") || u.endsWith("/"))
        }
    }

    val seekIncrementSec    by sl.settings.seekIncrementSeconds.collectAsState(initial = "10")
    val defaultSpeedStr     by sl.settings.defaultPlaybackSpeed.collectAsState(initial = "1.0")
    val hwDecodingEnabled   by sl.settings.hardwareDecodingEnabled.collectAsState(initial = true)
    val decoderFallbackEnabled by sl.settings.decoderFallbackEnabled.collectAsState(initial = true)
    val tunneledPlaybackEnabled by sl.settings.tunneledPlaybackEnabled.collectAsState(initial = false)
    val matchDisplayFrameRate by sl.settings.matchDisplayFrameRateEnabled.collectAsState(initial = false)
    val gestureVolumeOn     by sl.settings.gestureVolumeEnabled.collectAsState(initial = true)
    val gestureBrightnessOn by sl.settings.gestureBrightnessEnabled.collectAsState(initial = true)
    val resumePlaybackOn    by sl.settings.resumePlayback.collectAsState(initial = true)
    var restartPromptPositionMs by remember(progressKey) { mutableStateOf<Long?>(null) }
    var restartPromptVisible by remember(progressKey) { mutableStateOf(false) }
    var restartPromptShown by remember(progressKey) { mutableStateOf(false) }
    var restartPromptCountdown by remember(progressKey) {
        mutableStateOf(RESTART_PROMPT_COUNTDOWN_SECONDS)
    }
    val pipEnabledOn        by sl.settings.pipEnabled.collectAsState(initial = true)
    val movieAudioFormats   by sl.settings.movieAudioFormats.collectAsState(
        initial = MovieAudioPreferences.defaultIdsCsv,
    )
    val sourceLanguageFilterEnabled by sl.settings.sourceLanguageFilterEnabled.collectAsState(initial = false)
    val sourceLanguageFilterLanguages by sl.settings.sourceLanguageFilterLanguages.collectAsState(
        initial = SourceLanguageFilter.defaultSelected,
    )

    // ── Subtitle style ────────────────────────────────────────────────────
    var subtitleStyle by remember { mutableStateOf(SubtitleStylePrefs.load(context)) }
    val playerViewRef = remember { mutableStateOf<PlayerView?>(null) }

    fun applySubtitleStyle(pv: PlayerView?, style: SubtitleStyleState) {
        val sv = pv?.subtitleView ?: return
        sv.setUserDefaultStyle()
        val alpha = (style.opacityFraction * 255).toInt().coerceIn(0, 255)
        val fgColor = (style.colorArgb and 0x00FFFFFF) or (alpha shl 24)
        sv.setStyle(
            CaptionStyleCompat(
                fgColor,
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
                if (style.outlineEnabled) CaptionStyleCompat.EDGE_TYPE_OUTLINE
                else CaptionStyleCompat.EDGE_TYPE_NONE,
                style.outlineColorArgb,
                if (style.bold) android.graphics.Typeface.DEFAULT_BOLD else null,
            )
        )
        sv.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, style.fontSizeSp)
        sv.setBottomPaddingFraction(style.bottomOffsetFraction)
    }

    LaunchedEffect(subtitleStyle) { applySubtitleStyle(playerViewRef.value, subtitleStyle) }

    LaunchedEffect(
        resolvedUrl,
        needsWebView,
        forceHls,
        restartKey,
        playbackAttempt,
        hwDecodingEnabled,
        decoderFallbackEnabled,
        tunneledPlaybackEnabled,
        playbackDataSourceFactory,
        playbackMediaSourceFactory,
        playbackMediaItem,
        playbackLoadControl,
    ) {
        player.value?.release()
        player.value = null
        playbackError = null
        if (needsWebView) return@LaunchedEffect
        if (resolvedUrl == null) return@LaunchedEffect
        val mediaSourceFactory = playbackMediaSourceFactory
        val mediaItem = playbackMediaItem
        if (mediaSourceFactory == null || mediaItem == null) return@LaunchedEffect
        val source = mediaSourceFactory.createMediaSource(mediaItem)
        val videoAudioAttrs = androidx.media3.common.AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
        val renderersFactory = androidx.media3.exoplayer.DefaultRenderersFactory(context)
            .setEnableDecoderFallback(decoderFallbackEnabled)
            .apply {
                if (!hwDecodingEnabled) {
                    setExtensionRendererMode(
                        androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
                    )
                }
            }
        val trackSelector = androidx.media3.exoplayer.trackselection.DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setTunnelingEnabled(tunneledPlaybackEnabled)
                    .build()
            )
        }
        val sourceResumePosition = pendingSourceResumePositionMs.value
        val savedPosition = if (sourceResumePosition == null && resumePlaybackOn) {
            progressKey?.let { pk ->
                runCatching {
                    val savedProgress = playbackLibraryDb(context)
                        .watchProgress()
                        .byKey(
                            pk.tmdbId,
                            pk.mediaType,
                            pk.seasonNumber ?: 0,
                            pk.episodeNumber ?: 0,
                        )
                    restorableWatchPosition(pk, savedProgress)
                }.getOrNull()
            }
        } else null
        restartPromptPositionMs = restartPromptPosition(progressKey, savedPosition)
        val ex = ExoPlayer.Builder(context)
            .setRenderersFactory(renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(playbackLoadControl)
            .setAudioAttributes(videoAudioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        ex.setMediaSource(source)
        val preferredDolbyMimeTypes = MovieAudioPreferences.mimeTypesFor(movieAudioFormats)
        if (preferredDolbyMimeTypes.isNotEmpty()) {
            ex.trackSelectionParameters = ex.trackSelectionParameters.buildUpon()
                .setPreferredAudioMimeTypes(*preferredDolbyMimeTypes.toTypedArray())
                .build()
        }
        sourceResumePosition?.let { position ->
            val restoreListener = object : Player.Listener {
                private fun restoreWhenReady() {
                    if (ex.playbackState != Player.STATE_READY) return
                    ex.removeListener(this)
                    ex.seekTo(boundedSourceResumePosition(position, ex.duration))
                    if (pendingSourceResumePositionMs.value == position) {
                        pendingSourceResumePositionMs.value = null
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    restoreWhenReady()
                }

                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    restoreWhenReady()
                }
            }
            ex.addListener(restoreListener)
        } ?: savedPosition?.let { position ->
            val restoreListener = object : Player.Listener {
                private fun restoreWhenDurationIsKnown() {
                    if (ex.playbackState != Player.STATE_READY || ex.duration <= 0L) return
                    ex.removeListener(this)
                    if (canRestoreWatchPosition(position, ex.duration)) ex.seekTo(position)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    restoreWhenDurationIsKnown()
                }

                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    restoreWhenDurationIsKnown()
                }
            }
            ex.addListener(restoreListener)
        }
        ex.prepare()
        ex.playWhenReady = true
        val defSpeed = defaultSpeedStr.toFloatOrNull() ?: 1f
        if (defSpeed != 1f) ex.playbackParameters = PlaybackParameters(defSpeed)
        player.value = ex
        applySubtitleStyle(playerViewRef.value, subtitleStyle)
    }

    val activity     = context as? Activity
    val window       = activity?.window
    var isLandscape  by remember { mutableStateOf(true) }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var volumeOverlay    by remember { mutableStateOf<Float?>(null) }
    var brightnessOverlay by remember { mutableStateOf<Float?>(null) }

    DisposableEffect(Unit) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window?.decorView?.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        )
        val prevOrientation = activity?.requestedOrientation
        activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            @Suppress("DEPRECATION")
            window?.decorView?.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
            activity?.requestedOrientation =
                prevOrientation ?: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    LaunchedEffect(isLandscape) {
        activity?.requestedOrientation = if (isLandscape)
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }
    LaunchedEffect(volumeOverlay)     { if (volumeOverlay    != null) { delay(1500); volumeOverlay    = null } }
    LaunchedEffect(brightnessOverlay) { if (brightnessOverlay != null) { delay(1500); brightnessOverlay = null } }

    DisposableEffect(Unit) {
        onDispose { player.value?.release(); player.value = null; torrentService.stopStream() }
    }
    DisposableEffect(Unit) {
        VideoPlaybackService.start(context.applicationContext, title)
        onDispose { VideoPlaybackService.stop(context.applicationContext) }
    }
    DisposableEffect(player.value) {
        val currentEx = player.value ?: return@DisposableEffect onDispose {}
        val session = MediaSession.Builder(context.applicationContext, currentEx).setId("sc_video_player").build()
        onDispose { session.release() }
    }
    DisposableEffect(player.value, matchDisplayFrameRate) {
        val currentEx = player.value
        val activity = context as? Activity
        if (
            currentEx == null || activity == null || !matchDisplayFrameRate ||
            !activity.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK) ||
            android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M
        ) {
            return@DisposableEffect onDispose {}
        }
        val window = activity.window
        val originalModeId = window.attributes.preferredDisplayModeId
        fun setPreferredMode(modeId: Int) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = modeId }
        }
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                val frameRate = currentEx.currentTracks.groups
                    .asSequence()
                    .filter { it.type == C.TRACK_TYPE_VIDEO }
                    .flatMap { group ->
                        (0 until group.mediaTrackGroup.length).asSequence()
                            .filter { group.isTrackSelected(it) }
                            .map { group.getTrackFormat(it).frameRate }
                    }
                    .firstOrNull { it.isFinite() && it > 0f }
                val preferredModeId = if (matchDisplayFrameRate && frameRate != null) {
                    findMatchingTvDisplayModeId(activity, frameRate)
                } else {
                    null
                } ?: findAutomaticTvDisplayModeId(activity)
                setPreferredMode(preferredModeId ?: originalModeId)
            }
        }
        currentEx.addListener(listener)
        listener.onTracksChanged(currentEx.currentTracks)
        onDispose {
            currentEx.removeListener(listener)
            setPreferredMode(originalModeId)
        }
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) { androidx.lifecycle.Lifecycle.Event.ON_STOP -> player.value?.pause(); else -> {} }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val ex = player.value
    val partyMedia = remember(progressKey, title, seasonNumber, episodeNumber) {
        progressKey?.takeIf { it.mediaType == "movie" || it.mediaType == "tv" }?.let { key ->
            com.streamcloud.app.data.watchparty.PartyMedia(
                tmdbId = key.tmdbId.toLong(),
                mediaType = key.mediaType,
                season = key.seasonNumber ?: seasonNumber ?: 0,
                episode = key.episodeNumber ?: episodeNumber ?: 0,
                title = title.take(250),
            )
        }
    }
    var showWatchParty by remember { mutableStateOf(false) }
    DisposableEffect(ex, partyMedia, needsWebView, anyDeviceCasting) {
        val binding = if (ex != null && partyMedia != null && !needsWebView && !anyDeviceCasting) {
            WatchPartyPlayerBinding(context, ex, partyMedia)
        } else null
        onDispose { binding?.close() }
    }
    val playerAppContext = remember(context) { context.applicationContext }
    val completionHandled = remember(ex, progressKey, seasonNumber, episodeNumber) {
        java.util.concurrent.atomic.AtomicBoolean(false)
    }
    val progressSnapshotMutex = remember(progressKey) { Mutex() }

    suspend fun persistWatchProgressSnapshot(
        currentPlayer: Player?,
        flushSync: Boolean = false,
        playbackSample: PlaybackProgressSample? = null,
    ) {
        val key = progressKey ?: return
        val player = currentPlayer ?: return
        progressSnapshotMutex.withLock {
            val sample = playbackSample ?: preferredPlaybackProgressSample(
                local = PlaybackProgressSample(
                    positionMs = player.currentPosition.coerceAtLeast(0L),
                    durationMs = player.duration.coerceAtLeast(0L),
                    playbackEnded = player.playbackState == Player.STATE_ENDED,
                ),
                remote = if (anyDeviceCasting) {
                    remotePlaybackProgressSample(playerAppContext, title)
                } else {
                    null
                },
            )
            if (
                !shouldPersistWatchProgress(
                    positionMs = sample.positionMs,
                    durationMs = sample.durationMs,
                    playbackEnded = sample.playbackEnded,
                    completionHandled = completionHandled.get(),
                )
            ) {
                return@withLock
            }

            val progressDao = playbackLibraryDb(playerAppContext).watchProgress()
            val existing = progressDao.byKey(
                key.tmdbId,
                key.mediaType,
                key.seasonNumber ?: 0,
                key.episodeNumber ?: 0,
            )
            progressDao.upsert(
                com.streamcloud.app.data.library.WatchProgressEntity(
                    tmdbId = key.tmdbId,
                    title = key.title,
                    posterUrl = key.posterUrl,
                    mediaType = key.mediaType,
                    positionMs = sample.positionMs,
                    durationMs = sample.durationMs.takeIf { it > 0L } ?: existing?.durationMs ?: 0L,
                    updatedAt = System.currentTimeMillis(),
                    sourceRoute = key.sourceRoute,
                    seasonNumber = key.seasonNumber ?: 0,
                    episodeNumber = key.episodeNumber ?: 0,
                ),
            )
            if (flushSync) {
                  com.streamcloud.app.data.nuvio.NuvioAutoSync.requestProgressFlush(playerAppContext)
              } else {
                  com.streamcloud.app.data.nuvio.NuvioAutoSync.requestProgress(playerAppContext)
              }
        }
    }
    val completionTarget = remember(progressKey, seasonNumber, episodeNumber) {
        completedWatchTarget(progressKey, seasonNumber, episodeNumber)
    }
    val nextBingeEpisode = if (currentBingeIndex in 0 until bingeEpisodes.lastIndex) {
        bingeEpisodes[currentBingeIndex + 1]
    } else {
        null
    }

    fun markCompletedPlayback(target: CompletedWatchTarget?) {
        target ?: return
        if (!completionHandled.compareAndSet(false, true)) return
        Thread {
            runCatching {
                kotlinx.coroutines.runBlocking {
                    val libraryDb = playbackLibraryDb(playerAppContext)
                    val watchedSeason = (target as? CompletedWatchTarget.Episode)?.seasonNumber ?: 0
                    val watchedEpisode = (target as? CompletedWatchTarget.Episode)?.episodeNumber ?: 0
                    com.streamcloud.app.data.nuvio.NuvioAutoSync.recordWatchedItemAddition(
                        context = playerAppContext,
                        tmdbId = target.tmdbId,
                        seasonNumber = watchedSeason,
                        episodeNumber = watchedEpisode,
                    )
                    when (target) {
                        is CompletedWatchTarget.Episode -> {
                            libraryDb.watchedEpisodes().mark(
                                WatchedEpisodeEntity(
                                    tmdbShowId = target.tmdbId,
                                    seasonNumber = target.seasonNumber,
                                    episodeNumber = target.episodeNumber,
                                    showTitle = target.showTitle,
                                    episodeTitle = target.episodeTitle,
                                ),
                            )
                        }

                        is CompletedWatchTarget.Movie -> {
                            libraryDb.watchedMovies().mark(
                                WatchedMovieEntity(
                                    tmdbId = target.tmdbId,
                                    title = target.title,
                                    posterUrl = target.posterUrl,
                                    mediaType = "movie",
                                ),
                            )
                        }
                    }
                    val mediaType: String
                    val seasonNumber: Int
                    val episodeNumber: Int
                    when (target) {
                        is CompletedWatchTarget.Episode -> {
                            mediaType = "tv"
                            seasonNumber = target.seasonNumber
                            episodeNumber = target.episodeNumber
                        }

                        is CompletedWatchTarget.Movie -> {
                            mediaType = "movie"
                            seasonNumber = 0
                            episodeNumber = 0
                        }
                    }
                    com.streamcloud.app.data.nuvio.NuvioAutoSync.recordWatchProgressDelete(
                        playerAppContext,
                        target.tmdbId,
                        mediaType,
                        seasonNumber,
                        episodeNumber,
                    )
                    libraryDb.watchProgress().removeKey(
                        target.tmdbId,
                        mediaType,
                        seasonNumber,
                        episodeNumber,
                    )
                    if (target is CompletedWatchTarget.Episode) {
                        val watchedEpisodeKeys = libraryDb.watchedEpisodes()
                            .forShow(target.tmdbId)
                            .first()
                            .mapTo(mutableSetOf()) { it.seasonNumber to it.episodeNumber }
                        val nextEpisode = nextUnwatchedBingeEpisode(
                            episodes = bingeEpisodes,
                            tmdbId = target.tmdbId,
                            currentSeason = target.seasonNumber,
                            currentEpisode = target.episodeNumber,
                            watchedEpisodeKeys = watchedEpisodeKeys,
                        )
                        if (nextEpisode != null) {
                            val progressDao = libraryDb.watchProgress()
                            val nextKey = progressKeyForBingeEpisode(nextEpisode)
                            val existingNextProgress = progressDao.byKey(
                                nextKey.tmdbId,
                                nextKey.mediaType,
                                nextKey.seasonNumber ?: 0,
                                nextKey.episodeNumber ?: 0,
                            )
                            progressDao.upsert(
                                continueWatchingEntryForNextEpisode(
                                    episode = nextEpisode,
                                    existing = existingNextProgress,
                                    updatedAt = System.currentTimeMillis(),
                                ),
                            )
                        }
                    }
                    com.streamcloud.app.data.nuvio.NuvioAutoSync.request(playerAppContext)
                }
            }.onFailure {
                completionHandled.set(false)
                Log.e("NativePlayerScreen", "Could not save completed playback as watched", it)
            }
        }.start()
    }

    var isPlaying         by remember { mutableStateOf(true) }
    var isBuffering       by remember(ex) {
        mutableStateOf(ex?.playbackState == Player.STATE_BUFFERING)
    }
    var bufferedPercent   by remember(ex) {
        mutableIntStateOf(ex?.bufferedPercentage?.coerceIn(0, 100) ?: 0)
    }
    var positionMs        by remember { mutableStateOf(0L) }
    var durationMs        by remember { mutableStateOf(0L) }
    var progressBarFocused by remember { mutableStateOf(false) }
    var seekPreviewPositionMs by remember(resolvedUrl, restartKey) {
        mutableStateOf<Long?>(null)
    }
    var seekPreviewActive by remember(resolvedUrl, restartKey) { mutableStateOf(false) }
    var playbackEnded     by remember(streamUrl, restartKey) { mutableStateOf(false) }
    var controlsVisible   by remember { mutableStateOf(true) }
    var lastInteractionTs by remember { mutableStateOf(System.currentTimeMillis()) }
    var heldSeekDirection by remember { mutableIntStateOf(0) }
    var resizeMode        by remember { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var playbackSpeed     by remember { mutableStateOf(1f) }
    var playerClockNow    by remember { mutableStateOf(Date()) }

    LaunchedEffect(Unit) {
        while (true) {
            playerClockNow = Date()
            val millisToNextMinute = 60_000L - (System.currentTimeMillis() % 60_000L)
            delay(millisToNextMinute.coerceAtLeast(1_000L))
        }
    }

    fun advanceAfterSourceFailure(failedUrl: String, failureDetail: String? = null) {
        player.value?.let { currentPlayer ->
            pendingSourceResumePositionMs.value = nextSourceResumePosition(
                currentPositionMs = currentPlayer.currentPosition,
                pendingPositionMs = pendingSourceResumePositionMs.value,
            )
        }
        val failed = failedSourceUrls.value + failedUrl
        failedSourceUrls.value = failed
        val availableSources = latestSources
        val nextIdx = availableSources.indexOfFirst { it.url !in failed }
        if (nextIdx >= 0) {
            autoSwitchBanner = "Source failed · trying ${availableSources[nextIdx].label}…"
            autoSwitchIdx.value = nextIdx
        } else {
            autoSwitchBanner = "All sources failed"
            playbackError = buildString {
                append("All available sources failed. Try refreshing the streams.")
                failureDetail?.takeIf(String::isNotBlank)?.let { append("\n\n").append(it) }
            }
        }
    }

    LaunchedEffect(sources, playbackError, failedSourceUrls.value) {
        if (playbackError == null) return@LaunchedEffect
        val nextIdx = sources.indexOfFirst { it.url !in failedSourceUrls.value }
        if (nextIdx >= 0) {
            playbackError = null
            autoSwitchBanner = "Source failed · trying ${sources[nextIdx].label}…"
            autoSwitchIdx.value = nextIdx
        }
    }

    LaunchedEffect(ex, progressKey, completionTarget, completionHandled, anyDeviceCasting, title) {
        ex ?: return@LaunchedEffect
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(p: Boolean) {
                isPlaying = p
                if (!p && progressKey != null) {
                    scope.launch(Dispatchers.IO) {
                        try {
                            persistWatchProgressSnapshot(ex, flushSync = true)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            Log.w("NativePlayerScreen", "Could not save paused watch progress", error)
                        }
                    }
                }
            }
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK && progressKey != null) {
                    scope.launch(Dispatchers.IO) {
                        try {
                            persistWatchProgressSnapshot(ex, flushSync = true)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            Log.w("NativePlayerScreen", "Could not save seeked watch progress", error)
                        }
                    }
                }
            }
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                bufferedPercent = ex.bufferedPercentage.coerceIn(0, 100)
                durationMs = ex.duration.coerceAtLeast(0L)
                playbackEnded = state == Player.STATE_ENDED
                if (state == Player.STATE_READY && progressKey != null) {
                    val readySource = latestSources.firstOrNull {
                        it.id == latestSelectedSourceId && it.url == effectiveUrl
                    } ?: latestActiveAutoSource?.takeIf { it.url == effectiveUrl }
                        ?: latestSources.firstOrNull { it.url == effectiveUrl }
                    if (readySource != null) {
                        val previousSourceId = savedPlaybackCacheSourceId.getAndSet(readySource.id)
                        if (previousSourceId != readySource.id) {
                            scope.launch(Dispatchers.IO) {
                                if (LastPlaybackSourceCache.canCache(readySource)) {
                                    LastPlaybackSourceCache.save(
                                        playerAppContext,
                                        progressKey,
                                        readySource.copy(isCachedPlaybackLink = false),
                                    )
                                } else {
                                    LastPlaybackSourceCache.clear(playerAppContext, progressKey)
                                }
                            }
                        }
                    }
                }
                if (state == Player.STATE_ENDED) markCompletedPlayback(completionTarget)
            }
            override fun onPlayerError(error: PlaybackException) {
                val httpStatus = error.httpStatusCode()
                val failureDetail = buildString {
                    append(error.errorCodeName).append(" (").append(error.errorCode).append(')')
                    httpStatus?.let { append(" · HTTP ").append(it) }
                }
                AppLogger.e("VideoPlayback", "Media3 playback error: $failureDetail")
                val failedUrl = latestActiveAutoSource?.url ?: streamUrl
                if (TorrentMagnet.isTorrentSource(failedUrl)) {
                    if (retryingTorrentUrl.value == failedUrl) return
                    if (failedUrl !in retriedTorrentUrls.value) {
                        retryingTorrentUrl.value = failedUrl
                        autoSwitchBanner = "Torrent is slow to start · retrying…"
                        resolvedUrl = null
                        scope.launch {
                            delay(TORRENT_PLAYBACK_RETRY_DELAY_MS)
                            val retryUrl = try {
                                withContext(Dispatchers.IO) {
                                    torrentService.startStreamFromMagnet(failedUrl)
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                Log.w("NativePlayerScreen", "Torrent playback retry failed", error)
                                null
                            }
                            if (retryingTorrentUrl.value != failedUrl) return@launch
                            retryingTorrentUrl.value = null
                            retriedTorrentUrls.value = retriedTorrentUrls.value + failedUrl
                            if (retryUrl != null) {
                                resolvedUrl = retryUrl
                                playbackAttempt += 1
                            } else {
                                val failedSource = latestActiveAutoSource
                                    ?: latestSources.firstOrNull { it.id == latestSelectedSourceId }
                                    ?: latestSources.firstOrNull { it.url == failedUrl }
                                if (failedSource?.isCachedPlaybackLink == true && progressKey != null) {
                                    withContext(Dispatchers.IO) {
                                        LastPlaybackSourceCache.clear(playerAppContext, progressKey)
                                    }
                                }
                                advanceAfterSourceFailure(failedUrl)
                            }
                        }
                        return
                    }
                }

                val failedUrls = failedSourceUrls.value + failedUrl
                val failedSource = latestActiveAutoSource
                    ?: latestSources.firstOrNull { it.id == latestSelectedSourceId }
                    ?: latestSources.firstOrNull { it.url == failedUrl }
                if (failedSource?.isCachedPlaybackLink == true && progressKey != null) {
                    scope.launch(Dispatchers.IO) {
                        LastPlaybackSourceCache.clear(playerAppContext, progressKey)
                    }
                }
                val hasUntriedSource = latestSources.any { it.url !in failedUrls }
                if (hasUntriedSource) {
                    advanceAfterSourceFailure(failedUrl, failureDetail)
                    return
                }

                val retryCloudStreamSource = latestOnRetryCloudStreamSource
                val switchSource = latestOnSwitchSource
                if (
                    error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS &&
                    failedSource?.id?.startsWith("cs::") == true &&
                    retryCloudStreamSource != null &&
                    switchSource != null &&
                    !cloudStreamRefreshAttempted &&
                    !cloudStreamRefreshInProgress
                ) {
                    cloudStreamRefreshAttempted = true
                    cloudStreamRefreshInProgress = true
                    failedSourceUrls.value = failedUrls
                    autoSwitchBanner = "Stream rejected · refreshing CloudStream link…"
                    scope.launch {
                        val refreshedSource = try {
                            retryCloudStreamSource.invoke(failedSource)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (refreshError: Exception) {
                            android.util.Log.w(
                                "NativePlayerScreen",
                                "CloudStream source refresh failed",
                                refreshError,
                            )
                            null
                        } finally {
                            cloudStreamRefreshInProgress = false
                        }
                        if (refreshedSource != null) {
                            playbackError = null
                            autoSwitchBanner = "Fresh link found · restarting…"
                            player.value?.let { currentPlayer ->
                                pendingSourceResumePositionMs.value = nextSourceResumePosition(
                                    currentPositionMs = currentPlayer.currentPosition,
                                    pendingPositionMs = pendingSourceResumePositionMs.value,
                                )
                            }
                            switchSource.invoke(refreshedSource)
                        } else {
                            autoSwitchBanner = null
                            playbackError = buildString {
                                append("The provider rejected this stream, and no fresh link was found.")
                                append("\n\nError: ").append(failureDetail)
                            }
                        }
                    }
                    return
                }

                if (latestSources.size <= 1) {
                    playbackError = "This stream could not be played. It may have expired or been rejected by the provider.\n\nError: $failureDetail"
                    return
                }
                advanceAfterSourceFailure(failedUrl, failureDetail)
            }
        }
        ex.addListener(listener)
        try {
            while (true) {
                positionMs = ex.currentPosition.coerceAtLeast(0L)
                durationMs = ex.duration.coerceAtLeast(0L)
                isPlaying  = ex.isPlaying
                isBuffering = ex.playbackState == Player.STATE_BUFFERING
                bufferedPercent = ex.bufferedPercentage.coerceIn(0, 100)
                delay(if (isTv) 1_000 else 500)
            }
        } finally {
            ex.removeListener(listener)
        }
    }

    var showCastDialog by remember { mutableStateOf(false) }
    // Watch progress persistence
    if (progressKey != null) {
        LaunchedEffect(ex, progressKey, completionTarget, completionHandled, anyDeviceCasting, title) {
            val currentPlayer = ex ?: return@LaunchedEffect
            while (true) {
                delay(5_000)
                try {
                    val remoteSample = if (anyDeviceCasting) {
                        remotePlaybackProgressSample(playerAppContext, title)
                    } else {
                        null
                    }
                    val sample = preferredPlaybackProgressSample(
                        local = PlaybackProgressSample(
                            positionMs = currentPlayer.currentPosition.coerceAtLeast(0L),
                            durationMs = currentPlayer.duration.coerceAtLeast(0L),
                            playbackEnded = currentPlayer.playbackState == Player.STATE_ENDED,
                        ),
                        remote = remoteSample,
                    )
                    if (
                        playbackReachedWatchCompletion(
                            sample.positionMs,
                            sample.durationMs,
                            sample.playbackEnded,
                        )
                    ) {
                        markCompletedPlayback(completionTarget)
                    }
                    withContext(Dispatchers.IO) {
                        persistWatchProgressSnapshot(
                            currentPlayer = currentPlayer,
                            playbackSample = sample,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    Log.w("NativePlayerScreen", "Could not persist watch progress", error)
                }
            }
        }
        DisposableEffect(ex, progressKey, anyDeviceCasting, title) {
            onDispose {
                val cur = ex
                if (cur != null) {
                    Thread {
                        runCatching {
                            kotlinx.coroutines.runBlocking {
                                persistWatchProgressSnapshot(cur, flushSync = true)
                            }
                        }.onFailure { error ->
                            Log.w("NativePlayerScreen", "Could not save final watch progress", error)
                        }
                    }.start()
                }
            }
        }
    }

    LaunchedEffect(ex, restartPromptPositionMs) {
        val currentPlayer = ex ?: return@LaunchedEffect
        val restoredPosition = restartPromptPositionMs ?: return@LaunchedEffect
        if (restartPromptShown) return@LaunchedEffect
        val positionGate = (restoredPosition - 1_500L).coerceAtLeast(0L)
        while (true) {
            if (currentPlayer.isPlaying && currentPlayer.currentPosition >= positionGate) {
                restartPromptShown = true
                restartPromptCountdown = RESTART_PROMPT_COUNTDOWN_SECONDS
                restartPromptVisible = true
                return@LaunchedEffect
            }
            delay(100L)
        }
    }

    LaunchedEffect(restartPromptVisible) {
        if (!restartPromptVisible) return@LaunchedEffect
        restartPromptCountdown = RESTART_PROMPT_COUNTDOWN_SECONDS
        repeat(RESTART_PROMPT_COUNTDOWN_SECONDS) {
            delay(1_000L)
            if (!restartPromptVisible) return@LaunchedEffect
            restartPromptCountdown = (restartPromptCountdown - 1).coerceAtLeast(0)
        }
        restartPromptVisible = false
    }

    fun bumpInteraction() { controlsVisible = true; lastInteractionTs = System.currentTimeMillis() }

    fun restartFromBeginning() {
        val currentPlayer = ex ?: return
        currentPlayer.seekTo(0L)
        restartPromptVisible = false
        restartPromptPositionMs = null
        restartPromptShown = true
        bumpInteraction()

        val key = progressKey ?: return
        val season = key.seasonNumber ?: seasonNumber ?: 0
        val episode = key.episodeNumber ?: episodeNumber ?: 0
        val durationAtRestartMs = currentPlayer.duration.coerceAtLeast(0L)
        scope.launch(Dispatchers.IO) {
            runCatching {
                val dao = playbackLibraryDb(playerAppContext).watchProgress()
                val saved = dao.byKey(key.tmdbId, key.mediaType, season, episode)
                if (saved != null) {
                    dao.upsert(
                        saved.copy(
                            positionMs = 0L,
                            durationMs = durationAtRestartMs.takeIf { it > 0L } ?: saved.durationMs,
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                    com.streamcloud.app.data.nuvio.NuvioAutoSync.request(playerAppContext)
                }
            }.onFailure { error ->
                AppLogger.e(
                    "VideoPlayback",
                    "Could not reset saved watch progress after restarting",
                    error,
                )
            }
        }
    }

    LaunchedEffect(heldSeekDirection, ex, seekIncrementSec) {
        val direction = heldSeekDirection
        val p = ex ?: return@LaunchedEffect
        if (direction == 0 || !p.isCurrentMediaItemSeekable) return@LaunchedEffect
        val increment = seekIncrementSec.toIntOrNull() ?: 10
        delay(400)
        while (true) {
            val targetPosition = movieSeekTargetPosition(
                currentPositionMs = p.currentPosition,
                durationMs = p.duration,
                seekIncrementSeconds = increment,
                direction = direction,
            )
            p.seekTo(targetPosition)
            seekPreviewPositionMs = targetPosition
            seekPreviewActive = true
            bumpInteraction()
            delay(250)
        }
    }

    // ── Skip intervals ────────────────────────────────────────────────────
    val activeSource = activeAutoSource ?: sources.firstOrNull { it.id == selectedSourceId }
    val introDbApiKey by sl.settings.introDbApiKey.collectAsState(initial = "")
    var introDbSkipIntervals by remember(progressKey, seasonNumber, episodeNumber) {
        mutableStateOf(emptyList<SkipInterval>())
    }
    LaunchedEffect(progressKey?.tmdbId, progressKey?.mediaType, seasonNumber, episodeNumber, introDbApiKey) {
        introDbSkipIntervals = emptyList()
        val identity = progressKey ?: return@LaunchedEffect
        val isTv = identity.mediaType.equals("tv", ignoreCase = true)
        val season = seasonNumber ?: identity.seasonNumber
        val episode = episodeNumber ?: identity.episodeNumber
        if (isTv && (season == null || episode == null)) return@LaunchedEffect

        val imdbId = try {
            if (isTv) sl.tmdb.tvExternalIds(identity.tmdbId, sl.tmdbApiKey).imdbId
            else sl.tmdb.externalIds(identity.tmdbId, sl.tmdbApiKey).imdbId
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }?.takeIf { it.startsWith("tt", ignoreCase = true) }
            ?: return@LaunchedEffect

        introDbSkipIntervals = IntroDbService.fetchSegments(
            imdbId = imdbId,
            season = if (isTv) season else null,
            episode = if (isTv) episode else null,
            apiKey = introDbApiKey,
        ).map { segment ->
            SkipInterval(
                startMs = segment.startMs,
                endMs = segment.endMs,
                type = segment.type,
            )
        }
    }
    val allSkipIntervals = (activeSource?.skipIntervals.orEmpty() + introDbSkipIntervals)
        .distinctBy { Triple(it.startMs, it.endMs, it.type) }
        .sortedBy(SkipInterval::startMs)
    var dismissedIntervalEnd by remember(progressKey, seasonNumber, episodeNumber) {
        mutableStateOf(-1L)
    }
    val activeSkipInterval = remember(positionMs, allSkipIntervals, dismissedIntervalEnd) {
        allSkipIntervals.firstOrNull { it.startMs <= positionMs && positionMs < it.endMs && it.endMs != dismissedIntervalEnd }
    }

    // ── Next episode prompt and end-of-episode autoplay ────────────────────
    val autoplayNextEnabled by sl.settings.autoplayNext.collectAsState(initial = true)
    var nextEpisodeDismissed by remember(streamUrl, restartKey) { mutableStateOf(false) }
    var nextEpisodeCountdown by remember(streamUrl, restartKey) {
        mutableIntStateOf(NEXT_EPISODE_AUTOPLAY_COUNTDOWN_SECONDS)
    }
    val showNextEpisodeDialog = shouldShowNextEpisodePrompt(
        hasNextEpisode = nextBingeEpisode != null,
        canPlayNext = onPlayBingeEpisode != null,
        dismissed = nextEpisodeDismissed,
        playbackEnded = playbackEnded,
        skipIntervals = allSkipIntervals,
        positionMs = positionMs,
        durationMs = durationMs,
    )
    val nextEpisodePromptCountdown = when {
        !autoplayNextEnabled -> null
        showNextEpisodeDialog -> nextEpisodeCountdown
        else -> null
    }
    val nextEpisodePromptCountdownTotal = NEXT_EPISODE_AUTOPLAY_COUNTDOWN_SECONDS
    fun playNextBingeEpisode() {
        val episode = nextBingeEpisode ?: return
        val play = onPlayBingeEpisode ?: return
        nextEpisodeDismissed = true
        play(episode)
    }

    LaunchedEffect(
        showNextEpisodeDialog,
        autoplayNextEnabled,
        nextBingeEpisode,
        nextEpisodeDismissed,
        streamUrl,
        restartKey,
    ) {
        if (!showNextEpisodeDialog || !autoplayNextEnabled || nextEpisodeDismissed) {
            return@LaunchedEffect
        }
        nextEpisodeCountdown = NEXT_EPISODE_AUTOPLAY_COUNTDOWN_SECONDS
        var secondsRemaining = NEXT_EPISODE_AUTOPLAY_COUNTDOWN_SECONDS
        while (secondsRemaining > 0) {
            delay(1_000)
            secondsRemaining = nextEpisodeCountdownAfterTick(secondsRemaining)
            nextEpisodeCountdown = secondsRemaining
        }
        if (!nextEpisodeDismissed) playNextBingeEpisode()
    }

    // ── UI state ──────────────────────────────────────────────────────────
    val playerFocusRequester = remember { FocusRequester() }
    val primaryPlaybackFocusRequester = remember { FocusRequester() }
    val seekBarFocusRequester = remember { FocusRequester() }
    val restartPromptFocusRequester = remember { FocusRequester() }
    val seekPreviewTabsFocusRequester = remember { FocusRequester() }
    var seekPreviewStripFocused by remember { mutableStateOf(false) }
    var seekPreviewDragging by remember { mutableStateOf(false) }
    var seekPreviewExpandedTv by remember { mutableStateOf(false) }
    var seekPreviewCurrentPage by remember { mutableStateOf(0) }
    var requestSeekBarFocusAfterPreview by remember { mutableStateOf(false) }
    var seekPreviewTab by remember { mutableStateOf(SeekPreviewTab.CHAPTERS) }
    var seekPreviewFrames by remember { mutableStateOf<List<SeekPreviewFrame>>(emptyList()) }
    var seekPreviewLoading by remember { mutableStateOf(false) }
    var seekPreviewUnavailable by remember { mutableStateOf(false) }
    var seekPreviewLoadGeneration by remember { mutableStateOf(0) }
    var activeSeekPreviewSession by remember { mutableStateOf<String?>(null) }
    val latestSeekPreviewPositionMs = remember { AtomicLong(-1L) }
    var seekPreviewRecommendations by remember { mutableStateOf<List<com.streamcloud.app.data.api.TmdbMovie>>(emptyList()) }
    var seekPreviewRecommendationsLoading by remember { mutableStateOf(false) }
    var seekPreviewStats by remember(ex) {
        mutableStateOf(ex?.readSeekPreviewStats() ?: unavailableSeekPreviewStats)
    }
    val seekPreviewLoader = remember(context) { SeekPreviewLoader(context) }
    val seekPreviewSession = listOf(
        progressKey?.toString().orEmpty(),
        resolvedUrl.orEmpty(),
        playbackMediaItem?.localConfiguration?.mimeType.orEmpty(),
        restartKey.toString(),
    ).joinToString("\n")
    DisposableEffect(seekPreviewLoader) {
        onDispose { seekPreviewLoader.close() }
    }
    val progressBarScale by animateFloatAsState(
        targetValue = if (isTv && progressBarFocused) 1.06f else 1f,
        animationSpec = tween(durationMillis = 180),
        label = "movieProgressFocusScale",
    )
    var locked            by remember { mutableStateOf(false) }
    var showSourcesSheet  by remember { mutableStateOf(false) }
    var resumeAfterSourcesDismiss by remember { mutableStateOf(false) }
    var showSpeedSheet    by remember { mutableStateOf(false) }
    var showSubsSheet     by remember { mutableStateOf(false) }
    var showAudioSheet    by remember { mutableStateOf(false) }
    var showSubtitleStyle by remember { mutableStateOf(false) }
    var showSidePanel     by remember { mutableStateOf(false) }
    var sidePanelTab      by remember { mutableStateOf(0) }
    val playerOverlayOpen = showSourcesSheet || showSpeedSheet || showSubsSheet ||
        showAudioSheet || showSubtitleStyle
    val seekPreviewPosition = (seekPreviewPositionMs ?: positionMs)
        .coerceIn(0L, (durationMs - 1L).coerceAtLeast(0L))
    val showSeekPreview = controlsVisible && !playbackEnded && !locked && !needsWebView &&
        !anyDeviceCasting && !showNextEpisodeDialog && durationMs > 0L &&
        (ex?.isCurrentMediaItemSeekable == true || seekPreviewExpandedTv) &&
        (isTv || seekPreviewExpandedTv || seekPreviewDragging || seekPreviewActive)
    val showSeekPreviewPanel = seekPreviewExpandedTv && showSeekPreview
    val showMobileSeekPreview =
        showSeekPreview && !isTv && seekPreviewActive
    val openSeekPreview = {
        seekPreviewPositionMs = positionMs.coerceIn(0L, (durationMs - 1L).coerceAtLeast(0L))
        seekPreviewCurrentPage = seekPreviewPageIndex(durationMs, positionMs)
        seekPreviewActive = true
        seekPreviewTab = SeekPreviewTab.CHAPTERS
        seekPreviewExpandedTv = true
        controlsVisible = true
        bumpInteraction()
    }
    val closeSeekPreview = {
        requestSeekBarFocusAfterPreview = isTv
        seekPreviewExpandedTv = false
        seekPreviewStripFocused = false
        bumpInteraction()
    }
    val previewPageCount = seekPreviewPageCount(durationMs)

    LaunchedEffect(
        seekPreviewPositionMs,
        seekPreviewActive,
        seekPreviewDragging,
        seekPreviewExpandedTv,
        controlsVisible,
        seekPreviewLoading,
    ) {
        if (!controlsVisible) {
            seekPreviewActive = false
            return@LaunchedEffect
        }
        if (
            !seekPreviewActive || seekPreviewDragging || seekPreviewExpandedTv ||
            seekPreviewLoading
        ) {
            return@LaunchedEffect
        }
        delay(1_500L)
        if (
            controlsVisible && !seekPreviewDragging && !seekPreviewExpandedTv &&
            !seekPreviewLoading
        ) {
            seekPreviewActive = false
        }
    }
    LaunchedEffect(seekPreviewPositionMs) {
        latestSeekPreviewPositionMs.set(seekPreviewPositionMs ?: -1L)
    }
    LaunchedEffect(
        showSeekPreview,
        seekPreviewSession,
        seekPreviewExpandedTv,
        seekPreviewCurrentPage,
        resolvedUrl,
        effectiveHeaders,
        durationMs,
        ex,
        playbackMediaSourceFactory,
        playbackMediaItem,
        playbackEnded,
    ) {
        if (activeSeekPreviewSession != seekPreviewSession) {
            seekPreviewLoader.clearSession()
            activeSeekPreviewSession = seekPreviewSession
            seekPreviewFrames = emptyList()
            seekPreviewLoading = false
            seekPreviewUnavailable = false
        }
        if (!showSeekPreview) {
            if (playbackEnded) {
                seekPreviewLoader.clearSession()
            } else {
                seekPreviewLoader.releaseActiveExtractor()
            }
            seekPreviewPositionMs = null
            seekPreviewFrames = emptyList()
            seekPreviewLoading = false
            seekPreviewUnavailable = false
            return@LaunchedEffect
        }
        val sourceUrl = resolvedUrl?.takeIf { it.isNotBlank() }
        val mediaSourceFactory = playbackMediaSourceFactory
        val mediaItem = playbackMediaItem
        val currentPlayer = ex
        if (
            sourceUrl == null || mediaSourceFactory == null || mediaItem == null ||
            currentPlayer == null || !currentPlayer.isCurrentMediaItemSeekable || durationMs <= 0L
        ) {
            seekPreviewLoader.releaseActiveExtractor()
            seekPreviewFrames = emptyList()
            seekPreviewLoading = false
            seekPreviewUnavailable = true
            return@LaunchedEffect
        }

        if (seekPreviewPositionMs == null) {
            seekPreviewPositionMs = currentPlayer.currentPosition.coerceIn(
                0L,
                (durationMs - 1L).coerceAtLeast(0L),
            )
        }

        snapshotFlow { seekPreviewPositionMs }
            .filterNotNull()
            .distinctUntilChanged()
            .debounce(80L)
            .conflate()
            .collect { requestedPositionMs ->
                if (!showSeekPreview || seekPreviewPositionMs != requestedPositionMs) {
                    if (!showSeekPreview) seekPreviewLoading = false
                    return@collect
                }

                seekPreviewLoading = true
                val centerPositionMs = requestedPositionMs
                    .coerceIn(0L, (durationMs - 1L).coerceAtLeast(0L))
                val requestPageIndex = seekPreviewCurrentPage.takeIf { seekPreviewExpandedTv }
                val requestId = latestSeekPreviewPositionMs.get()
                val loadGeneration = seekPreviewLoadGeneration + 1
                seekPreviewLoadGeneration = loadGeneration
                seekPreviewFrames = seekPreviewLoader.cachedFrames(
                    sourceUrl = sourceUrl,
                    mediaItem = mediaItem,
                    headers = effectiveHeaders,
                    durationMs = durationMs,
                    centerPositionMs = centerPositionMs,
                    pageIndex = requestPageIndex,
                )
                seekPreviewUnavailable = false

                try {
                    val frames = withTimeoutOrNull(40_000L) {
                        seekPreviewLoader.loadFrames(
                            sourceUrl = sourceUrl,
                            mediaSourceFactory = mediaSourceFactory,
                            mediaItem = mediaItem,
                            headers = effectiveHeaders,
                            durationMs = durationMs,
                            centerPositionMs = centerPositionMs,
                            requestedPositions = seekPreviewPositions(
                                durationMs,
                                centerPositionMs,
                                requestPageIndex,
                            ),
                            onFramesUpdated = { frames ->
                                if (
                                    loadGeneration == seekPreviewLoadGeneration &&
                                    latestSeekPreviewPositionMs.get() == requestId &&
                                    seekPreviewPositionMs == centerPositionMs
                                ) {
                                    seekPreviewFrames = frames
                                    seekPreviewUnavailable =
                                        frames.none { it.bitmap != null }
                                    if (
                                        frames.count { it.bitmap != null } >=
                                        minOf(3, frames.size)
                                    ) {
                                        seekPreviewLoading = false
                                    }
                                }
                            },
                            shouldContinue = {
                                latestSeekPreviewPositionMs.get() == requestId
                            },
                        )
                    }.orEmpty()
                    if (
                        loadGeneration == seekPreviewLoadGeneration &&
                        latestSeekPreviewPositionMs.get() == requestId &&
                        seekPreviewPositionMs == centerPositionMs
                    ) {
                        seekPreviewFrames = frames
                        seekPreviewUnavailable = frames.none { it.bitmap != null }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.w("NativePlayerScreen", "Seek preview request failed (${failure.javaClass.simpleName})")
                    if (loadGeneration == seekPreviewLoadGeneration) {
                        seekPreviewUnavailable = true
                    }
                } finally {
                    if (loadGeneration == seekPreviewLoadGeneration) {
                        seekPreviewLoading = false
                    }
                }
            }
    }

    LaunchedEffect(
        isTv,
        progressKey?.tmdbId,
        progressKey?.mediaType,
        title,
    ) {
        seekPreviewRecommendations = emptyList()
        if (!isTv) return@LaunchedEffect
        val identity = progressKey
            ?.takeIf { it.tmdbId > 0L && it.mediaType in setOf("movie", "tv") }
            ?: return@LaunchedEffect
        val apiKey = sl.tmdbApiKey
        if (apiKey.isBlank()) return@LaunchedEffect

        seekPreviewRecommendationsLoading = true
        try {
            val results = when (identity.mediaType) {
                "tv" -> {
                    val recommended = sl.tmdb.tvRecommendations(identity.tmdbId, apiKey).results
                    recommended.ifEmpty { sl.tmdb.tvSimilar(identity.tmdbId, apiKey).results }
                }
                else -> {
                    val recommended = sl.tmdb.movieRecommendations(identity.tmdbId, apiKey).results
                    recommended.ifEmpty { sl.tmdb.movieSimilar(identity.tmdbId, apiKey).results }
                }
            }
            seekPreviewRecommendations = results
                .filterNot { it.id == identity.tmdbId }
                .distinctBy { it.id }
                .take(12)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("NativePlayerScreen", "Could not load playback recommendations", error)
            seekPreviewRecommendations = emptyList()
        } finally {
            seekPreviewRecommendationsLoading = false
        }
    }

    LaunchedEffect(isTv, seekPreviewExpandedTv, requestSeekBarFocusAfterPreview) {
        if (isTv && seekPreviewExpandedTv) {
            repeat(10) {
                delay(80)
                if (runCatching { seekPreviewTabsFocusRequester.requestFocus() }.isSuccess) {
                    return@LaunchedEffect
                }
            }
        } else if (requestSeekBarFocusAfterPreview) {
            delay(80)
            runCatching { seekBarFocusRequester.requestFocus() }
            requestSeekBarFocusAfterPreview = false
        }
    }

    LaunchedEffect(isTv, showSeekPreviewPanel, seekPreviewTab, ex) {
        if (!showSeekPreviewPanel || seekPreviewTab != SeekPreviewTab.STATS) return@LaunchedEffect
        val currentPlayer = ex ?: return@LaunchedEffect
        while (true) {
            seekPreviewStats = currentPlayer.readSeekPreviewStats()
            delay(1_000L)
        }
    }

    // Keep TV focus on a visible control while controls are shown. When they
    // auto-hide, return focus to the full-screen key target so a remote press
    // can reveal the overlay again.
    LaunchedEffect(
        isTv,
        controlsVisible,
        playerOverlayOpen,
        seekPreviewExpandedTv,
        restartPromptVisible,
    ) {
        if (!isTv || playerOverlayOpen || seekPreviewExpandedTv) return@LaunchedEffect
        val requester = when {
            controlsVisible -> primaryPlaybackFocusRequester
            else -> playerFocusRequester
        }
        repeat(10) {
            if (runCatching { requester.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(120)
        }
    }
    LaunchedEffect(
        controlsVisible,
        lastInteractionTs,
        anyDeviceCasting,
        showCastDialog,
        seekPreviewExpandedTv,
    ) {
        if (controlsVisible && !anyDeviceCasting && !showCastDialog && !seekPreviewExpandedTv) {
            delay(5_000)
            if (System.currentTimeMillis() - lastInteractionTs >= 4_900) controlsVisible = false
        }
    }

    // Series label for top bar
    val episodeLabel = when {
        seasonNumber != null && episodeNumber != null -> buildString {
            append("S$seasonNumber E$episodeNumber")
            if (!episodeTitle.isNullOrBlank()) append(" · $episodeTitle")
        }
        !episodeTitle.isNullOrBlank() -> episodeTitle
        else -> subtitle
    }
    val pauseEpisodeLabel = when {
        seasonNumber != null && episodeNumber != null -> episodeLabel
        progressKey?.seasonNumber != null && progressKey.episodeNumber != null -> buildString {
            append("S${progressKey.seasonNumber} E${progressKey.episodeNumber}")
            progressKey.episodeTitle?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
        }
        else -> null
    }

    BackHandler(enabled = seekPreviewExpandedTv) { closeSeekPreview() }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(playerFocusRequester).focusable()
            // onPreviewKeyEvent fires before any focused child handles the event, so
            // D-pad input is intercepted even when a button or slider inside the
            // controls overlay has focus. Directional keys seek when controls are
            // hidden or the progress slider itself has focus.
            .onPreviewKeyEvent { event ->
                val seekDirection = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> 0
                }
                if (event.type == KeyEventType.KeyUp) {
                    if (seekDirection != 0 && heldSeekDirection == seekDirection) {
                        heldSeekDirection = 0
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // Any overlay sheet owns D-pad focus — don't intercept.
                if (showSourcesSheet || showSpeedSheet || showSubsSheet || showAudioSheet || showSubtitleStyle) return@onPreviewKeyEvent false
                val p = player.value ?: return@onPreviewKeyEvent false
                if (
                    isTv &&
                    event.key == Key.DirectionDown &&
                    !controlsVisible &&
                    p.isCurrentMediaItemSeekable &&
                    p.duration > 0L
                ) {
                    controlsVisible = true
                    seekPreviewPositionMs = p.currentPosition.coerceIn(
                        0L,
                        (p.duration - 1L).coerceAtLeast(0L),
                    )
                    seekPreviewTab = SeekPreviewTab.CHAPTERS
                    bumpInteraction()
                    return@onPreviewKeyEvent true
                }
                if (seekDirection != 0) {
                    val alreadySeekingInDirection = heldSeekDirection == seekDirection
                    if (!controlsVisible || progressBarFocused || alreadySeekingInDirection) {
                        if (!alreadySeekingInDirection) {
                            heldSeekDirection = seekDirection
                            val targetPosition = movieSeekTargetPosition(
                                currentPositionMs = p.currentPosition,
                                durationMs = p.duration,
                                seekIncrementSeconds = seekIncrementSec.toIntOrNull() ?: 10,
                                direction = seekDirection,
                            )
                            p.seekTo(targetPosition)
                            seekPreviewPositionMs = targetPosition
                            seekPreviewActive = true
                            bumpInteraction()
                        }
                        return@onPreviewKeyEvent true
                    }
                }
                when (event.key) {
                    // Preserve normal focus movement when a non-slider control is focused.
                    Key.DirectionCenter  -> if (!controlsVisible) { if (p.isPlaying) p.pause() else p.play(); bumpInteraction(); true } else { bumpInteraction(); false }
                    Key.DirectionRight, Key.DirectionLeft -> { bumpInteraction(); false }
                    Key.DirectionUp, Key.DirectionDown -> { bumpInteraction(); false }
                    Key.MediaPlayPause   -> { if (p.isPlaying) p.pause() else p.play(); bumpInteraction(); true }
                    Key.MediaPlay        -> { p.play(); bumpInteraction(); true }
                    Key.MediaPause       -> { p.pause(); bumpInteraction(); true }
                    Key.MediaFastForward -> {
                        val targetPosition = (p.currentPosition + 30_000L)
                            .coerceAtMost(p.duration.coerceAtLeast(0L))
                        p.seekTo(targetPosition)
                        seekPreviewPositionMs = targetPosition
                        seekPreviewActive = true
                        bumpInteraction()
                        true
                    }
                    Key.MediaRewind -> {
                        val targetPosition = (p.currentPosition - 10_000L).coerceAtLeast(0L)
                        p.seekTo(targetPosition)
                        seekPreviewPositionMs = targetPosition
                        seekPreviewActive = true
                        bumpInteraction()
                        true
                    }
                    else -> false
                }
            }
    ) {
        // Video surface
        if (anyDeviceCasting) {
            com.streamcloud.app.cast.CastRemoteController(
                title = title, streamUrl = resolvedUrl.orEmpty(),
                artworkUrl = artworkUrl, onBack = onBack, modifier = Modifier.fillMaxSize(),
            )
        } else if (needsWebView && resolvedUrl != null) {
            EmbedWebView(resolvedUrl!!)
        } else if (ex != null) {
            AndroidView(
                modifier = if (showNextEpisodeDialog) {
                    if (isTv || isLandscape) {
                        Modifier.align(Alignment.CenterStart)
                            .fillMaxWidth(0.44f)
                            .padding(start = if (isTv) 40.dp else 20.dp)
                            .aspectRatio(16f / 9f)
                    } else {
                        Modifier.align(Alignment.TopCenter)
                            .fillMaxWidth(0.86f)
                            .padding(top = 28.dp)
                            .aspectRatio(16f / 9f)
                    }
                } else {
                    Modifier.fillMaxSize()
                },
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        // Prevent the PlayerView from stealing D-pad focus away from the
                        // Compose Box that owns the key-event handler.
                        isFocusable = false
                        isFocusableInTouchMode = false
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        this.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setBackgroundColor(android.graphics.Color.BLACK)
                    }.also { playerViewRef.value = it }
                },
                update = { view ->
                    playerViewRef.value = view
                    view.player = ex
                    view.resizeMode = resizeMode
                    applySubtitleStyle(view, subtitleStyle)
                },
            )
        }

        // Gesture layer
        val density = LocalDensity.current
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val widthPx = with(density) { maxWidth.toPx() }
            var lastTapTime by remember { mutableStateOf(0L) }
            var lastTapX    by remember { mutableStateOf(0f) }
            Box(Modifier.fillMaxSize().pointerInput(ex) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startX = down.position.x; val startY = down.position.y
                    val startTime = System.currentTimeMillis()
                    var dragging = false; var dragSide = startX
                    while (true) {
                        val event  = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) {
                            if (!dragging) {
                                if (System.currentTimeMillis() - startTime < 400) {
                                    val now = System.currentTimeMillis()
                                    if (now - lastTapTime < 400 && kotlin.math.abs(startX - lastTapX) < 160f) {
                                        ex?.let { p ->
                                            val seekMs = (seekIncrementSec.toIntOrNull() ?: 10) * 1_000L
                                            val dir = if (startX < widthPx / 2f) -seekMs else +seekMs
                                            val targetPosition = (p.currentPosition + dir)
                                                .coerceIn(0L, p.duration.coerceAtLeast(0L))
                                            p.seekTo(targetPosition)
                                            seekPreviewPositionMs = targetPosition
                                            seekPreviewActive = true
                                        }
                                        bumpInteraction(); lastTapTime = 0L
                                    } else { bumpInteraction(); lastTapTime = now; lastTapX = startX }
                                }
                            }
                            break
                        }
                        val dx = change.position.x - startX; val dy = change.position.y - startY
                        val dist = kotlin.math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
                        if (!dragging && dist > slop) {
                            if (kotlin.math.abs(dy) >= kotlin.math.abs(dx)) { dragging = true; dragSide = startX }
                            else break
                        }
                        if (dragging) {
                            change.consume()
                            val delta = -(change.position.y - change.previousPosition.y) * 0.003f
                            if (dragSide < widthPx / 2f && gestureVolumeOn) {
                                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                val cur    = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (cur + (delta * maxVol).toInt()).coerceIn(0, maxVol), 0)
                                volumeOverlay = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol
                            } else if (dragSide >= widthPx / 2f && gestureBrightnessOn) {
                                val lp = window?.attributes ?: break
                                val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                lp.screenBrightness = (cur + delta).coerceIn(0.01f, 1f)
                                window?.attributes = lp; brightnessOverlay = lp.screenBrightness
                            }
                        }
                    }
                }
            })
        }

        // Clock fades in/out with the controls overlay.
        AnimatedVisibility(
            visible = controlsVisible && !showNextEpisodeDialog,
            enter = fadeIn(tween(300)),
            exit = fadeOut(tween(1500)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(
                    end = if (isTv) 40.dp else 18.dp,
                    top = if (isTv) 22.dp else 14.dp,
                ),
        ) {
            PlayerClock(now = playerClockNow, isTv = isTv)
        }

        // Gesture indicator pills
        volumeOverlay?.let { v ->
            Box(Modifier.align(Alignment.CenterStart).padding(start = 28.dp)) {
                SwipeIndicatorPill(Icons.Default.VolumeUp, "Volume", v)
            }
        }
        brightnessOverlay?.let { b ->
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 28.dp)) {
                SwipeIndicatorPill(Icons.Default.Brightness6, "Brightness", b)
            }
        }

        // Auto-switch banner
        autoSwitchBanner?.let { banner ->
            Box(Modifier.align(Alignment.TopCenter).padding(top = 22.dp)
                .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.72f))
                .padding(horizontal = 18.dp, vertical = 8.dp)) {
                Text(banner, color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
        }

        playbackError?.let { message ->
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "Playback failed",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = { playbackAttempt++ }) {
                        Text("Try again")
                    }
                }
            }
        }

        if (controlsVisible && partyMedia != null && !needsWebView && !anyDeviceCasting && !isTv) {
            FilledTonalButton(
                onClick = { showWatchParty = true },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 60.dp, end = 16.dp),
            ) { Text("Watch Party") }
        }
        if (showWatchParty) {
            com.streamcloud.app.ui.screens.WatchPartyPlayerDialog(
                media = partyMedia,
                onDismiss = { showWatchParty = false },
                onWatch = onWatchPartyMedia,
            )
        }

        // Cast status
        if (anyDeviceCasting) {
            Box(Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = 14.dp)) {
                com.streamcloud.app.cast.CastButton(showDialog = showCastDialog, onShowDialogChange = { showCastDialog = it })
            }
        }

        if (showNextEpisodeDialog) {
            BackHandler { nextEpisodeDismissed = true }
        } else if (
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            pipEnabledOn && !seekPreviewExpandedTv
        ) {
            BackHandler {
                runCatching { activity?.enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().build()) }
                    .onFailure { onBack() }
            }
        }

        // ── Pause artwork overlay ─────────────────────────────────────────
        AnimatedVisibility(
            visible = !isPlaying && !isBuffering && !controlsVisible && !needsWebView &&
                !anyDeviceCasting && !showNextEpisodeDialog,
            enter = fadeIn(tween(400)), exit = fadeOut(tween(300)),
        ) {
            PauseArtworkOverlay(
                artworkUrl = artworkUrl,
                title = pauseOverlayMetadata?.displayTitle
                    ?.takeIf { it.isNotBlank() }
                    ?: progressKey?.showTitle?.takeIf { it.isNotBlank() }
                    ?: title,
                episodeLabel = pauseEpisodeLabel,
                metadata = pauseOverlayMetadata,
                isTv = isTv,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Show an explicit rebuffering status instead of leaving the paused
        // artwork on screen, which can look like playback has stopped.
        AnimatedVisibility(
            visible = isBuffering && !needsWebView && !anyDeviceCasting &&
                playbackError == null && !showNextEpisodeDialog,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.Black.copy(alpha = 0.78f),
                tonalElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = Color.White,
                        strokeWidth = 3.dp,
                    )
                    Text(
                        text = "Buffering · $bufferedPercent% loaded",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // ── Player controls overlay ───────────────────────────────────────
        AnimatedVisibility(visible = controlsVisible && !needsWebView && !anyDeviceCasting &&
            !showNextEpisodeDialog,
            enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .then(
                        if (isTv && !locked) {
                            Modifier.background(
                                Brush.verticalGradient(
                                    0.00f to Color(0x4D060818),
                                    0.28f to Color(0x26060818),
                                    0.48f to Color(0x99070B20),
                                    0.72f to Color(0xDA070B22),
                                    1.00f to Color(0xF5050819),
                                ),
                            )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (!locked) {
                    if (!isTv) {
                        // Keep the touch layout's title at the top; TV metadata is
                        // grouped with the bottom progress controls.
                        Column(Modifier.align(Alignment.TopStart)
                            .padding(
                                start = if (isLandscape) 90.dp else 28.dp,
                                top = if (!isLandscape) 70.dp else 22.dp,
                                end = if (isLandscape) 220.dp else 90.dp,
                            )) {
                            Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall, maxLines = 2)
                            if (!episodeLabel.isNullOrBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(episodeLabel, color = Color.White.copy(alpha = 0.7f),
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                if (!isTv && !locked) {
                    Box(Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = 14.dp)) {
                        PlayerCapsuleIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
                    }
                }
                // Top-right icon row (mobile only — TV keeps top-right clean for the clock)
                if (!isTv) {
                    Row(Modifier.align(Alignment.TopEnd).padding(end = 152.dp, top = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (!locked && !anyDeviceCasting) {
                            com.streamcloud.app.cast.CastButton(showDialog = showCastDialog, onShowDialogChange = { showCastDialog = it })
                        }
                        PlayerCapsuleIcon(if (locked) Icons.Default.LockOpen else Icons.Default.Lock,
                            if (locked) "Unlock" else "Lock controls") { locked = !locked; bumpInteraction() }
                    }
                }

                if (!locked && !isTv && !isBuffering) {
                    // Centre playback buttons (mobile only — TV places transport controls in the bottom bar)
                    Row(Modifier.align(Alignment.Center).tvFocusGroup(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(56.dp)) {
                        OutlinedPlayIcon(Icons.Default.Replay10, "Rewind") {
                            ex?.let { player ->
                                val targetPosition = (
                                    player.currentPosition -
                                        (seekIncrementSec.toIntOrNull() ?: 10) * 1_000L
                                    ).coerceAtLeast(0L)
                                player.seekTo(targetPosition)
                                seekPreviewPositionMs = targetPosition
                                seekPreviewActive = true
                            }
                            bumpInteraction()
                        }
                        OutlinedPlayIcon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            if (isPlaying) "Pause" else "Play", big = true,
                            modifier = Modifier.focusRequester(primaryPlaybackFocusRequester)) {
                            ex ?: return@OutlinedPlayIcon
                            if (ex.isPlaying) ex.pause() else ex.play(); bumpInteraction()
                        }
                        OutlinedPlayIcon(Icons.Default.Forward10, "Forward") {
                            ex?.let { player ->
                                val targetPosition = (
                                    player.currentPosition +
                                        (seekIncrementSec.toIntOrNull() ?: 10) * 1_000L
                                    ).coerceAtMost(durationMs)
                                player.seekTo(targetPosition)
                                seekPreviewPositionMs = targetPosition
                                seekPreviewActive = true
                            }
                            bumpInteraction()
                        }
                    }
                }

                if (!locked) {
                    val tvSourceSubtitle = remember(activeSource, episodeLabel, seekPreviewStats.resolution) {
                        val parts = mutableListOf<String>()
                        if (!episodeLabel.isNullOrBlank()) parts.add(episodeLabel)
                        activeSource?.addonName?.trim()?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
                        activeSource?.label
                            ?.lineSequence()
                            ?.firstOrNull()
                            ?.trim()
                            ?.takeIf { it.isNotBlank() && !it.equals(activeSource.addonName, ignoreCase = true) }
                            ?.take(36)
                            ?.let { parts.add(it) }
                        val quality = activeSource?.qualityTag?.trim()?.takeIf { it.isNotBlank() }
                            ?: seekPreviewStats.resolution.takeIf { it.isNotBlank() && it != "Unavailable" }
                        if (!quality.isNullOrBlank() && parts.none { it.contains(quality, ignoreCase = true) }) {
                            parts.add(quality)
                        }
                        parts.joinToString(" • ").takeIf { it.isNotBlank() }
                    }
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth().padding(
                                horizontal = if (isTv) 42.dp else 28.dp,
                                vertical = if (isTv) 22.dp else 22.dp,
                            ),
                        ) {
                        if (isTv) {
                            Text(
                                text = title,
                                color = Color.White,
                                fontSize = 32.sp,
                                lineHeight = 36.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!tvSourceSubtitle.isNullOrBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = tvSourceSubtitle,
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                        val visiblePositionMs = if (seekPreviewActive || seekPreviewDragging) {
                            seekPreviewPosition
                        } else {
                            positionMs
                        }
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val fraction = if (durationMs > 0L) {
                                visiblePositionMs.toFloat() / durationMs.toFloat()
                            } else {
                                0f
                            }.coerceIn(0f, 1f)
                            if (isTv) {
                                TvGlowingSeekBar(
                                    fraction = fraction,
                                    focused = progressBarFocused,
                                    onSeekFraction = { value ->
                                        val targetPosition = (value * durationMs).toLong()
                                            .coerceIn(0L, (durationMs - 1L).coerceAtLeast(0L))
                                        ex?.seekTo(targetPosition)
                                        latestSeekPreviewPositionMs.set(targetPosition)
                                        seekPreviewPositionMs = targetPosition
                                        seekPreviewActive = true
                                        bumpInteraction()
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(30.dp)
                                        .focusRequester(seekBarFocusRequester)
                                        .onFocusChanged {
                                            progressBarFocused = it.isFocused
                                            if (it.isFocused) bumpInteraction()
                                        }
                                        .focusable(),
                                )
                            } else {
                                Slider(
                                    value = fraction,
                                    onValueChange = { value ->
                                        val targetPosition = (value * durationMs).toLong()
                                            .coerceIn(0L, (durationMs - 1L).coerceAtLeast(0L))
                                        if (!seekPreviewDragging) {
                                            val previewSourceUrl = resolvedUrl
                                                ?.takeIf { it.isNotBlank() }
                                            val previewMediaItem = playbackMediaItem
                                            if (previewSourceUrl != null && previewMediaItem != null) {
                                                seekPreviewFrames = seekPreviewLoader.cachedFrames(
                                                    sourceUrl = previewSourceUrl,
                                                    mediaItem = previewMediaItem,
                                                    headers = effectiveHeaders,
                                                    durationMs = durationMs,
                                                    centerPositionMs = targetPosition,
                                                )
                                            }
                                        }
                                        latestSeekPreviewPositionMs.set(targetPosition)
                                        seekPreviewPositionMs = targetPosition
                                        seekPreviewUnavailable = false
                                        seekPreviewLoading = true
                                        seekPreviewDragging = true
                                        seekPreviewActive = true
                                        bumpInteraction()
                                    },
                                    onValueChangeFinished = {
                                        val targetPosition = seekPreviewPositionMs
                                            .takeIf { seekPreviewDragging }
                                        if (targetPosition != null) {
                                            ex?.seekTo(targetPosition)
                                            seekPreviewActive = true
                                        }
                                        seekPreviewDragging = false
                                        bumpInteraction()
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.30f),
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .focusRequester(seekBarFocusRequester)
                                        .onFocusChanged {
                                            progressBarFocused = it.isFocused
                                        }
                                        .tvFocusBorder(
                                            RoundedCornerShape(18.dp),
                                            borderWidth = 4.dp,
                                            showFocusFill = false,
                                        )
                                        .graphicsLayer {
                                            scaleX = progressBarScale
                                            scaleY = progressBarScale
                                        },
                                )
                            }
                            if (showMobileSeekPreview) {
                                Box(Modifier.matchParentSize()) {
                                    SeekPreviewStrip(
                                        frames = seekPreviewFrames,
                                        centerPositionMs = seekPreviewPosition,
                                        isLoading = seekPreviewLoading,
                                        previewUnavailable = seekPreviewUnavailable,
                                        isTv = true,
                                        onFocusChanged = { focused ->
                                            seekPreviewStripFocused = focused
                                            if (focused) bumpInteraction()
                                        },
                                        onSeek = { targetPosition ->
                                            val boundedPosition = targetPosition.coerceIn(
                                                0L,
                                                (durationMs - 1L).coerceAtLeast(0L),
                                            )
                                            ex?.seekTo(boundedPosition)
                                            seekPreviewPositionMs = boundedPosition
                                            seekPreviewActive = true
                                            bumpInteraction()
                                        },
                                        durationMs = durationMs,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .align(Alignment.TopCenter)
                                            .offset(y = (-108).dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(if (isTv) 4.dp else 0.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 8.dp),
                            ) {
                                if (isTv) {
                                    Text(
                                        formatTime(visiblePositionMs),
                                        color = Color.White.copy(alpha = 0.92f),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                } else {
                                    TimestampChip(formatTime(visiblePositionMs))
                                }
                                if (
                                    durationMs > 0L &&
                                    ex?.isCurrentMediaItemSeekable == true &&
                                    !playbackEnded &&
                                    !locked &&
                                    !needsWebView &&
                                    !anyDeviceCasting &&
                                    !showNextEpisodeDialog
                                ) {
                                    PreviewActionButton(isTv = isTv, onClick = openSeekPreview)
                                }
                            }
                            if (isTv) {
                                Text(
                                    formatTime(durationMs),
                                    color = Color.White.copy(alpha = 0.92f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            } else {
                                TimestampChip(formatTime((durationMs - visiblePositionMs).coerceAtLeast(0L)))
                            }
                        }
                        Spacer(Modifier.height(if (isTv) 16.dp else 14.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isTv) Arrangement.Start else Arrangement.Center,
                        ) {
                            PlayerToolbarPill(
                                onSourcesClick       = if (sources.isNotEmpty()) {{
                                    val wasPlaying = ex?.isPlaying == true
                                    if (wasPlaying) ex?.pause()
                                    resumeAfterSourcesDismiss = wasPlaying
                                    showSourcesSheet = true
                                    onSourcesOpened?.invoke()
                                    bumpInteraction()
                                }} else null,
                                isLandscape          = isLandscape,
                                onRotate             = if (!isTv) {
                                    { isLandscape = !isLandscape; bumpInteraction() }
                                } else {
                                    null
                                },
                                isFill               = resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FILL,
                                onFitClick           = {
                                    resizeMode = if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT)
                                        AspectRatioFrameLayout.RESIZE_MODE_FILL else AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    bumpInteraction()
                                },
                                currentSpeed         = playbackSpeed,
                                onSpeedClick         = { showSpeedSheet = true; bumpInteraction() },
                                onSubsClick          = { showSubsSheet = true; bumpInteraction() },
                                onAudioClick         = { showAudioSheet = true; bumpInteraction() },
                                effectiveUrl         = effectiveUrl,
                                effectiveHeaders     = effectiveHeaders,
                                context              = context,
                                hasBinge             = bingeEpisodes.size > 1,
                                onBingeClick         = { showSidePanel = !showSidePanel; sidePanelTab = 0; bumpInteraction() },
                                isTv                 = isTv,
                                isPlaying            = isPlaying,
                                onTogglePlayback     = {
                                    ex?.let { if (it.isPlaying) it.pause() else it.play() }
                                    bumpInteraction()
                                },
                                onRestartClick       = if (isTv) {
                                    { restartFromBeginning() }
                                } else null,
                                onPartyClick         = if (partyMedia != null) {
                                    { showWatchParty = true; bumpInteraction() }
                                } else null,
                                showPrimaryPlayback  = isTv,
                                primaryFocusRequester = if (isTv) primaryPlaybackFocusRequester else null,
                            )
                        }
                    }
                }
            }
            }
        }

        AnimatedVisibility(
            visible = showSeekPreviewPanel,
            enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.98f, animationSpec = tween(180)),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.98f, animationSpec = tween(120)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.76f)),
                contentAlignment = Alignment.Center,
            ) {
                SeekPreviewPanel(
                    isTv = isTv,
                    selectedTab = seekPreviewTab,
                    pageIndex = seekPreviewCurrentPage,
                    pageCount = previewPageCount,
                    onTabSelected = { seekPreviewTab = it; bumpInteraction() },
                    onPageSelected = { page ->
                        val boundedPage = page.coerceIn(0, (previewPageCount - 1).coerceAtLeast(0))
                        seekPreviewCurrentPage = boundedPage
                        val targetPosition = seekPreviewPageCenterPositionMs(durationMs, boundedPage)
                        seekPreviewFrames = seekPreviewPositions(
                            durationMs,
                            targetPosition,
                            boundedPage,
                        ).map { framePosition ->
                            SeekPreviewFrame(framePosition, bitmap = null)
                        }
                        seekPreviewLoading = true
                        latestSeekPreviewPositionMs.set(targetPosition)
                        seekPreviewPositionMs = targetPosition
                        seekPreviewUnavailable = false
                        seekPreviewActive = true
                        bumpInteraction()
                    },
                    frames = seekPreviewFrames,
                    centerPositionMs = seekPreviewPosition,
                    framesLoading = seekPreviewLoading,
                    framesUnavailable = seekPreviewUnavailable,
                    recommendations = seekPreviewRecommendations,
                    recommendationsLoading = seekPreviewRecommendationsLoading,
                    stats = seekPreviewStats,
                    onFocusChanged = { focused ->
                        seekPreviewStripFocused = focused
                        if (focused) bumpInteraction()
                    },
                    onSeek = { targetPosition ->
                        val boundedPosition = targetPosition.coerceIn(
                            0L,
                            (durationMs - 1L).coerceAtLeast(0L),
                        )
                        ex?.seekTo(boundedPosition)
                        seekPreviewPositionMs = boundedPosition
                        seekPreviewActive = true
                        closeSeekPreview()
                    },
                    onOpenRecommendation = { item ->
                        val recommendationType = progressKey?.mediaType
                            ?.takeIf { it == "movie" || it == "tv" }
                            ?: "movie"
                        if (item.id > 0L) {
                            onOpenRecommendation?.invoke(recommendationType, item.id)
                        }
                    },
                    onClose = closeSeekPreview,
                    durationMs = durationMs,
                    initialFocusRequester = if (isTv) seekPreviewTabsFocusRequester else null,
                    showTabs = true,
                    modifier = Modifier
                        .fillMaxWidth(if (isTv) 0.88f else 0.94f)
                        .widthIn(max = if (isTv) 920.dp else 680.dp)
                        .padding(vertical = if (isTv) 24.dp else 12.dp),
                )
            }
        }

        // ── Skip intro pill ───────────────────────────────────────────────
        AnimatedVisibility(
            visible = activeSkipInterval != null && !locked &&
                !showNextEpisodeDialog,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = 110.dp),
        ) {
            activeSkipInterval?.let { interval ->
                SkipIntroPill(
                    type = interval.type,
                    onClick = {
                        ex?.seekTo(interval.endMs)
                        seekPreviewPositionMs = interval.endMs
                        seekPreviewActive = true
                        dismissedIntervalEnd = interval.endMs
                        bumpInteraction()
                    },
                    onDismiss = { dismissedIntervalEnd = interval.endMs },
                )
            }
        }

        AnimatedVisibility(
            visible = !isTv && restartPromptVisible && !showNextEpisodeDialog &&
                !anyDeviceCasting && !needsWebView,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(120)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(
                    top = if (!isLandscape) 82.dp else 56.dp,
                    end = 0.dp,
                ),
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(0.92f),
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.84f),
                tonalElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier.padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(modifier = Modifier.weight(1f, fill = false)) {
                        Text(
                            text = "Started partway through",
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (progressKey?.mediaType.equals("tv", ignoreCase = true)) {
                                "Restart this episode from the beginning?"
                            } else {
                                "Restart this movie from the beginning?"
                            },
                            color = Color.White.copy(alpha = 0.76f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Button(onClick = { restartFromBeginning() }) {
                        Text("Restart")
                    }
                }
            }
        }

        // Reuse the existing handoff and compact player layout at the 99%
        // threshold or detected outro trigger; autoplay waits for STATE_ENDED.
        if (showNextEpisodeDialog && nextBingeEpisode != null) {
            NextEpisodeHandoff(
                episode = nextBingeEpisode,
                countdownSeconds = nextEpisodePromptCountdown,
                countdownTotalSeconds = nextEpisodePromptCountdownTotal,
                isTv = isTv,
                isLandscape = isLandscape,
                onPlayNext = { playNextBingeEpisode() },
                onDismiss = { nextEpisodeDismissed = true },
            )
        }

        // ── Side panel ────────────────────────────────────────────────────
        if (!showNextEpisodeDialog && isLandscape && !isTv &&
            (bingeEpisodes.size > 1 || sources.isNotEmpty())
        ) {
            if (!showSidePanel) {
                Box(Modifier.align(Alignment.CenterEnd)
                    .clip(RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .tvFocusBorder(RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp))
                    .clickable { showSidePanel = true; bumpInteraction() }
                    .padding(horizontal = 6.dp, vertical = 18.dp)) {
                    Icon(Icons.Default.ChevronLeft, "Open panel", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            AnimatedVisibility(visible = showSidePanel,
                enter = slideInHorizontally { it }, exit = slideOutHorizontally { it },
                modifier = Modifier.align(Alignment.CenterEnd)) {
                PlayerSidePanel(
                    bingeEpisodes     = bingeEpisodes,
                    currentBingeIndex = currentBingeIndex,
                    sources           = sources,
                    selectedSourceId  = selectedSourceId,
                    activeTabIndex    = sidePanelTab,
                    onTabSelected     = { sidePanelTab = it },
                    onEpisodeClick    = { ep -> onPlayBingeEpisode?.invoke(ep); showSidePanel = false },
                    onSourceClick     = { src -> onSwitchSource?.invoke(src); showSidePanel = false },
                    onClose           = { showSidePanel = false },
                )
            }
        }

        // WebView header bar
        if (needsWebView) {
            Row(Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)))
                .padding(top = 12.dp, start = 8.dp, end = 16.dp, bottom = 24.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Spacer(Modifier.width(4.dp))
                Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
        }

        // Loading / error state
        if (ex == null && !needsWebView) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (resolveError != null) {
                    Text(resolveError!!, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
                } else {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    Text(when {
                        streamUrl.startsWith("magnet:", true) || streamUrl.contains("&_sc_fidx=", ignoreCase = true) ->
                            when (val ts = torrentState) {
                                is TorrentState.Connecting -> "Connecting to peers…"
                                is TorrentState.Streaming  -> if (ts.peers > 0) "Buffering • ${ts.peers} peers • ${ts.downloadSpeed / 1024} KB/s" else "Buffering…"
                                else -> "Connecting to peers…"
                            }
                        else -> "Loading…"
                    }, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // ── Bottom sheets ─────────────────────────────────────────────────
        if (showSourcesSheet) {
            SourcesPickerSheet(
                sources          = sources,
                selectedSourceId = selectedSourceId,
                sourceErrors     = sourceErrors,
                providerNames    = sourceProviderNames,
                sidePanelOnPhone = isLandscape && !isTv,
                watchingTitle    = pauseOverlayMetadata?.displayTitle?.takeIf { it.isNotBlank() }
                    ?: progressKey?.showTitle?.takeIf { it.isNotBlank() }
                    ?: title,
                watchingEpisode  = pauseEpisodeLabel ?: episodeLabel,
                watchingMetadata = pauseOverlayMetadata,
                watchingArtwork  = artworkUrl,
                onPick           = { src ->
                    showSourcesSheet = false
                    resumeAfterSourcesDismiss = false
                    onSwitchSource?.invoke(src)
                },
                onDismiss        = {
                    showSourcesSheet = false
                    if (resumeAfterSourcesDismiss) {
                        ex?.play()
                        resumeAfterSourcesDismiss = false
                    }
                },
                onRefresh        = onRefresh,
                sourceScanning   = sourceScanning,
            )
        }

        if (showSpeedSheet) {
            val speeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
            ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }) {
                Column(Modifier.padding(bottom = 32.dp)) {
                    Text("Playback Speed", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                    speeds.forEach { speed ->
                        val label = if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"
                        ListItem(
                            headlineContent = { Text(label) },
                            trailingContent = { if (speed == playbackSpeed) Icon(Icons.Default.Speed, null, tint = MaterialTheme.colorScheme.primary) },
                            modifier = Modifier.clickable {
                                playbackSpeed = speed; ex?.playbackParameters = PlaybackParameters(speed); showSpeedSheet = false
                            },
                        )
                    }
                }
            }
        }

        if (showSubsSheet) {
            val textGroups = ex?.currentTracks?.groups?.filter { it.type == C.TRACK_TYPE_TEXT } ?: emptyList()
            val visibleTextTracks = textGroups.flatMap { group ->
                (0 until group.mediaTrackGroup.length).map { trackIndex -> group to trackIndex }
            }.filter { (group, trackIndex) ->
                val format = group.mediaTrackGroup.getFormat(trackIndex)
                !sourceLanguageFilterEnabled || SourceLanguageFilter.matchesTrack(
                    sourceLanguageFilterLanguages,
                    format.language,
                    format.label,
                )
            }
            val visibleAddonSubtitles = addonSubtitles.filter { subtitle ->
                !sourceLanguageFilterEnabled || SourceLanguageFilter.matchesTrack(
                    sourceLanguageFilterLanguages,
                    subtitle.lang,
                    subtitle.label,
                )
            }
            val hasAnySubtitleTracks =
                textGroups.any { it.mediaTrackGroup.length > 0 } || addonSubtitles.isNotEmpty()
            val subsDisabled = ex?.trackSelectionParameters?.disabledTrackTypes?.contains(C.TRACK_TYPE_TEXT) == true
            ModalBottomSheet(onDismissRequest = { showSubsSheet = false }) {
                Column(Modifier.padding(bottom = 32.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Subtitles", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { showSubsSheet = false; showSubtitleStyle = true }) {
                            Icon(Icons.Default.Tune, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp)); Text("Style")
                        }
                    }
                    if (!hasAnySubtitleTracks) {
                        Text(
                            "No subtitle tracks available",
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        ListItem(headlineContent = { Text("Off") }, leadingContent = {
                            RadioButton(selected = subsDisabled, onClick = {
                                ex?.trackSelectionParameters = ex?.trackSelectionParameters?.buildUpon()
                                    ?.setDisabledTrackTypes(setOf(C.TRACK_TYPE_TEXT))?.build() ?: return@RadioButton
                                showSubsSheet = false
                            })
                        })
                        if (
                            sourceLanguageFilterEnabled &&
                            visibleTextTracks.isEmpty() &&
                            visibleAddonSubtitles.isEmpty()
                        ) {
                            Text(
                                "No subtitle tracks match the selected languages",
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        visibleTextTracks.forEach { (group, trackIndex) ->
                            val fmt = group.mediaTrackGroup.getFormat(trackIndex)
                            ListItem(headlineContent = { Text(fmt.label ?: fmt.language ?: "Track ${trackIndex + 1}") },
                                leadingContent = {
                                    RadioButton(selected = !subsDisabled && group.isTrackSelected(trackIndex), onClick = {
                                        ex?.trackSelectionParameters = ex?.trackSelectionParameters?.buildUpon()
                                            ?.setDisabledTrackTypes(emptySet())
                                            ?.addOverride(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
                                            ?.build() ?: return@RadioButton
                                        showSubsSheet = false
                                    })
                                })
                        }
                        if (visibleAddonSubtitles.isNotEmpty()) {
                            if (visibleTextTracks.isNotEmpty()) {
                                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                                Text("From addons", style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                            }
                            visibleAddonSubtitles.forEach { sub ->
                                ListItem(
                                    headlineContent = { Text(sub.label) },
                                    supportingContent = { Text(sub.addonName, style = MaterialTheme.typography.bodySmall) },
                                    leadingContent = { Icon(Icons.Default.Subtitles, null) },
                                    modifier = Modifier.clickable {
                                        val subtitleUri = Uri.parse(sub.url)
                                        val subtitleMimeType = when (
                                            subtitleUri.lastPathSegment?.substringAfterLast('.', "")?.lowercase()
                                        ) {
                                            "vtt" -> "text/vtt"
                                            "ttml", "xml" -> "application/ttml+xml"
                                            else -> "application/x-subrip"
                                        }
                                        val subConfig = MediaItem.SubtitleConfiguration.Builder(subtitleUri)
                                            .setMimeType(subtitleMimeType)
                                            .setLanguage(sub.lang.ifBlank { null })
                                            .setLabel(sub.label)
                                            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                            .build()
                                        val current = ex?.currentMediaItem ?: return@clickable
                                        val pos = ex?.currentPosition ?: 0L
                                        ex?.setMediaItem(current.buildUpon().setSubtitleConfigurations(listOf(subConfig)).build(), pos)
                                        ex?.prepare(); showSubsSheet = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showAudioSheet) {
            val audioGroups = ex?.currentTracks?.groups?.filter { it.type == C.TRACK_TYPE_AUDIO } ?: emptyList()
            val allAudioTracks = audioGroups.flatMap { group ->
                (0 until group.mediaTrackGroup.length).map { trackIndex -> group to trackIndex }
            }
            val visibleAudioTracks = allAudioTracks.filter { (group, trackIndex) ->
                val format = group.mediaTrackGroup.getFormat(trackIndex)
                !sourceLanguageFilterEnabled || SourceLanguageFilter.matchesTrack(
                    sourceLanguageFilterLanguages,
                    format.language,
                    format.label,
                )
            }
            ModalBottomSheet(onDismissRequest = { showAudioSheet = false }) {
                Column(Modifier.padding(bottom = 32.dp)) {
                    Text("Audio Track", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                    if (visibleAudioTracks.isEmpty()) {
                        Text(
                            if (sourceLanguageFilterEnabled) {
                                "No audio tracks match the selected languages"
                            } else {
                                "No alternate audio tracks available"
                            },
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (allAudioTracks.size <= 1) {
                        Text("No alternate audio tracks available", modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        visibleAudioTracks.forEach { (group, trackIndex) ->
                            val fmt = group.mediaTrackGroup.getFormat(trackIndex)
                            ListItem(headlineContent = { Text(fmt.label ?: fmt.language ?: "Track ${trackIndex + 1}") },
                                leadingContent = {
                                    RadioButton(selected = group.isTrackSelected(trackIndex), onClick = {
                                        ex?.trackSelectionParameters = ex?.trackSelectionParameters?.buildUpon()
                                            ?.addOverride(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
                                            ?.build() ?: return@RadioButton
                                        showAudioSheet = false
                                    })
                                })
                        }
                    }
                }
            }
        }

        if (showSubtitleStyle) {
            SubtitleStyleSheet(
                style     = subtitleStyle,
                onChanged = { newStyle -> subtitleStyle = newStyle; SubtitleStylePrefs.save(context, newStyle); applySubtitleStyle(playerViewRef.value, newStyle) },
                onReset   = { subtitleStyle = SubtitleStylePrefs.reset(context); applySubtitleStyle(playerViewRef.value, subtitleStyle) },
                onDismiss = { showSubtitleStyle = false },
            )
        }
    }
}

@Composable
private fun PlayerClock(
    now: Date,
    isTv: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (isTv) {
        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = playerClockTimeFormatter.format(now),
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 28.sp,
            )
            Text(
                text = playerClockDateFormatter.format(now),
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
        return
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = Color.Black.copy(alpha = 0.48f),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = playerClockTimeFormatter.format(now),
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 20.sp,
            )
            Text(
                text = playerClockDateFormatter.format(now),
                color = Color.White.copy(alpha = 0.82f),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Pause artwork overlay
// ────────────────────────────────────────────────────────────────────────────

@Composable
private fun PauseArtworkOverlay(
    artworkUrl: String?,
    title: String,
    episodeLabel: String?,
    metadata: PlayerPauseOverlayMetadata?,
    isTv: Boolean,
    modifier: Modifier = Modifier,
) {
    val backgroundUrl = metadata?.episodeStillUrl?.takeIf { it.isNotBlank() }
        ?: metadata?.backdropUrl?.takeIf { it.isNotBlank() }
        ?: artworkUrl?.takeIf { it.isNotBlank() }
    val overview = metadata?.overview?.takeIf { it.isNotBlank() }
    val logoUrl = metadata?.titleLogoUrl?.takeIf { it.isNotBlank() }
    var logoLoadFailed by remember(logoUrl) { mutableStateOf(false) }

    Box(modifier.background(Color.Black)) {
        if (backgroundUrl != null) {
            AsyncImage(
                model = backgroundUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0f to Color.Black.copy(alpha = 0.94f),
                        0.55f to Color.Black.copy(alpha = 0.70f),
                        1f to Color.Transparent,
                    ),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.30f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.28f),
                    ),
                ),
            ),
        )

        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .padding(horizontal = if (isTv) 76.dp else 28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .width(if (isTv) 3.dp else 2.dp)
                    .height(if (isTv) 270.dp else 180.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.86f)),
            )
            Spacer(Modifier.width(if (isTv) 24.dp else 16.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .widthIn(max = if (isTv) 720.dp else 520.dp),
                verticalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 10.dp),
            ) {
                Text(
                    text = "YOU'RE WATCHING",
                    color = Color.White.copy(alpha = 0.76f),
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
                )
                if (logoUrl != null && !logoLoadFailed) {
                    AsyncImage(
                        model = logoUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth(0.88f)
                            .widthIn(max = if (isTv) 520.dp else 360.dp)
                            .height(if (isTv) 104.dp else 72.dp),
                        onError = { logoLoadFailed = true },
                    )
                } else {
                    Text(
                        text = title,
                        color = Color.White,
                        style = if (isTv) MaterialTheme.typography.displaySmall
                            else MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!episodeLabel.isNullOrBlank()) {
                    Text(
                        text = episodeLabel,
                        color = Color.White.copy(alpha = 0.82f),
                        style = if (isTv) MaterialTheme.typography.titleLarge
                            else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (overview != null) {
                    Text(
                        text = overview,
                        color = Color.White.copy(alpha = 0.78f),
                        style = if (isTv) MaterialTheme.typography.bodyLarge
                            else MaterialTheme.typography.bodyMedium,
                        maxLines = if (isTv) 5 else 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Skip intro pill
// ────────────────────────────────────────────────────────────────────────────

@Composable
private fun SkipIntroPill(type: String, onClick: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val label = when (type.lowercase()) {
        "outro", "credits" -> "Skip Credits"; "recap" -> "Skip Recap"; else -> "Skip Intro"
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.15f))
            .tvFocusBorder(RoundedCornerShape(50)).clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.FastForward, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Text(label, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        Box(Modifier.size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.40f))
            .clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Close, "Dismiss", tint = Color.White, modifier = Modifier.size(14.dp))
        }
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Next episode prompt
// ────────────────────────────────────────────────────────────────────────────

@Composable
private fun NextEpisodeHandoff(
    episode: BingeEpisode,
    countdownSeconds: Int?,
    countdownTotalSeconds: Int,
    isTv: Boolean,
    isLandscape: Boolean,
    onPlayNext: () -> Unit,
    onDismiss: () -> Unit,
) {
    val playFocusRequester = remember { FocusRequester() }
    val episodeLabel = "S${episode.seasonNumber}E${episode.episodeNumber} · " +
        (episode.episodeTitle?.takeIf { it.isNotBlank() } ?: "Episode ${episode.episodeNumber}")

    LaunchedEffect(isTv) {
        if (isTv) {
            delay(120)
            runCatching { playFocusRequester.requestFocus() }
        }
    }

    val horizontalLayout = isTv || isLandscape
    BoxWithConstraints(
        Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val panelModifier = if (horizontalLayout) {
            Modifier.align(Alignment.CenterEnd)
                .fillMaxWidth(if (isTv) 0.48f else 0.54f)
                .fillMaxHeight()
        } else {
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.56f)
        }
        Column(
            modifier = panelModifier
                .background(Color.Black.copy(alpha = 0.88f))
                .padding(
                    horizontal = if (isTv) 42.dp else 24.dp,
                    vertical = if (isTv) 34.dp else 26.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "UP NEXT",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                episode.title,
                color = Color.White.copy(alpha = 0.72f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                episode.episodeTitle?.takeIf { it.isNotBlank() } ?: "Episode ${episode.episodeNumber}",
                color = Color.White,
                style = if (isTv) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                episodeLabel,
                color = Color.White.copy(alpha = 0.74f),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                episode.overview?.takeIf { it.isNotBlank() } ?: "The next episode is ready to play.",
                color = Color.White.copy(alpha = 0.84f),
                style = if (isTv) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                maxLines = if (isTv) 5 else 4,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f, fill = false))
            if (countdownSeconds != null) {
                Text(
                    "Next episode in $countdownSeconds",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Box(
                    Modifier.fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.24f)),
                ) {
                    Box(
                        Modifier.fillMaxHeight()
                            .fillMaxWidth(
                                ((countdownTotalSeconds - countdownSeconds).toFloat() /
                                    countdownTotalSeconds.coerceAtLeast(1)).coerceIn(0f, 1f),
                            )
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            } else {
                Text(
                    "Autoplay is off. Choose when to play next.",
                    color = Color.White.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) { Text("Not now") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onPlayNext,
                    modifier = Modifier.focusRequester(playFocusRequester)
                        .tvFocusBorder(RoundedCornerShape(12.dp)),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Play next")
                }
            }
        }
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Subtitle style sheet
// ────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubtitleStyleSheet(style: SubtitleStyleState, onChanged: (SubtitleStyleState) -> Unit,
    onReset: () -> Unit, onDismiss: () -> Unit) {
    val colorOptions = listOf(
        "White"  to android.graphics.Color.WHITE,
        "Yellow" to android.graphics.Color.YELLOW,
        "Green"  to android.graphics.Color.GREEN,
        "Cyan"   to android.graphics.Color.CYAN,
        "Orange" to android.graphics.Color.parseColor("#FF8C00"),
    )
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 36.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Subtitle Style", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onReset) { Text("Reset") }
            }
            Spacer(Modifier.height(12.dp))
            SubtitleControlRow("Font size: ${style.fontSizeSp.toInt()}sp") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledIconButton(onClick = { onChanged(style.copy(fontSizeSp = (style.fontSizeSp - 2f).coerceAtLeast(8f))) },
                        modifier = Modifier.size(36.dp)) { Text("−") }
                    Text(style.fontSizeSp.toInt().toString(), style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.widthIn(min = 32.dp), textAlign = TextAlign.Center)
                    FilledIconButton(onClick = { onChanged(style.copy(fontSizeSp = (style.fontSizeSp + 2f).coerceAtMost(48f))) },
                        modifier = Modifier.size(36.dp)) { Text("+") }
                }
            }
            Spacer(Modifier.height(8.dp))
            SubtitleControlRow("Colour") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    colorOptions.forEach { (name, argb) ->
                        val selected = style.colorArgb == argb
                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(argb))
                            .then(if (selected) Modifier.tvFocusBorder(CircleShape) else Modifier)
                            .clickable { onChanged(style.copy(colorArgb = argb)) },
                            contentAlignment = Alignment.Center) {
                            if (selected) Icon(Icons.Default.Check, name,
                                tint = if (argb == android.graphics.Color.WHITE) Color.Black else Color.White,
                                modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            SubtitleControlRow("Outline") {
                Switch(checked = style.outlineEnabled, onCheckedChange = { onChanged(style.copy(outlineEnabled = it)) })
            }
            Spacer(Modifier.height(8.dp))
            SubtitleControlRow("Bold") {
                Switch(checked = style.bold, onCheckedChange = { onChanged(style.copy(bold = it)) })
            }
            Spacer(Modifier.height(8.dp))
            SubtitleControlRow("Opacity: ${(style.opacityFraction * 100).toInt()}%") {
                Slider(value = style.opacityFraction, onValueChange = { onChanged(style.copy(opacityFraction = it)) },
                    modifier = Modifier.width(160.dp))
            }
            Spacer(Modifier.height(8.dp))
            SubtitleControlRow("Position: ${(style.bottomOffsetFraction * 100).toInt()}%") {
                Slider(value = style.bottomOffsetFraction, onValueChange = { onChanged(style.copy(bottomOffsetFraction = it)) },
                    valueRange = 0f..0.25f, modifier = Modifier.width(160.dp))
            }
            Spacer(Modifier.height(8.dp))
            SubtitleControlRow("Delay: ${style.delayMs}ms") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledIconButton(onClick = { onChanged(style.copy(delayMs = style.delayMs - 100)) },
                        modifier = Modifier.size(36.dp)) { Text("−") }
                    Text("${style.delayMs}ms", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.widthIn(min = 60.dp), textAlign = TextAlign.Center)
                    FilledIconButton(onClick = { onChanged(style.copy(delayMs = style.delayMs + 100)) },
                        modifier = Modifier.size(36.dp)) { Text("+") }
                    if (style.delayMs != 0) TextButton(onClick = { onChanged(style.copy(delayMs = 0)) }) { Text("Reset") }
                }
            }
        }
    }
}

@Composable
private fun SubtitleControlRow(label: String, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        control()
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Player side panel
// ────────────────────────────────────────────────────────────────────────────

@Composable
private fun PlayerSidePanel(
    bingeEpisodes: List<BingeEpisode>, currentBingeIndex: Int,
    sources: List<PlayerSource>, selectedSourceId: String?,
    activeTabIndex: Int, onTabSelected: (Int) -> Unit,
    onEpisodeClick: (BingeEpisode) -> Unit, onSourceClick: (PlayerSource) -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tabs = buildList {
        if (bingeEpisodes.size > 1) add("Episodes")
        if (sources.isNotEmpty()) add("Sources")
    }
    Column(Modifier.width(300.dp).fillMaxHeight().background(colors.surface)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { idx, tab ->
                val selected = idx == activeTabIndex
                Box(Modifier.clip(RoundedCornerShape(50))
                    .background(if (selected) colors.primary.copy(alpha = 0.2f) else Color.Transparent)
                    .clickable { onTabSelected(idx) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(tab, color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close", tint = colors.onSurface) }
        }
        HorizontalDivider(color = colors.outlineVariant)
        when (tabs.getOrNull(activeTabIndex)) {
            "Episodes" -> LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                itemsIndexed(bingeEpisodes) { idx, ep ->
                    val isCurrent = idx == currentBingeIndex
                    Row(Modifier.fillMaxWidth()
                        .background(if (isCurrent) colors.primaryContainer else Color.Transparent)
                        .clickable { onEpisodeClick(ep) }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (!ep.posterUrl.isNullOrBlank()) {
                            AsyncImage(model = ep.posterUrl, contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.size(width = 64.dp, height = 42.dp).clip(RoundedCornerShape(6.dp)))
                            Spacer(Modifier.width(10.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text("S${ep.seasonNumber} E${ep.episodeNumber}",
                                color = if (isCurrent) colors.primary else colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall)
                            Text(ep.episodeTitle ?: ep.title, color = colors.onSurface,
                                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (isCurrent) Icon(Icons.Default.PlayArrow, "Now playing",
                            tint = colors.primary, modifier = Modifier.size(18.dp))
                    }
                }
            }
            "Sources" -> LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                items(sources) { src ->
                    val isSelected = src.id == selectedSourceId
                    Row(Modifier.fillMaxWidth()
                        .background(if (isSelected) colors.primary.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable { onSourceClick(src) }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (src.isMagnet) Icons.Default.Bolt else Icons.Default.PlayArrow, null,
                            tint = if (isSelected) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(src.label, color = colors.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            Text(src.addonName + (src.qualityTag?.let { " · $it" } ?: ""),
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        src.fileSizeBytes?.let {
                            Text(PlayerSource.formatFileSize(it), color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Sources picker sheet
// ────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourcesPickerSheet(
    sources: List<PlayerSource>, selectedSourceId: String?,
    sourceErrors: Map<String, String> = emptyMap(),
    providerNames: List<String> = emptyList(),
    sidePanelOnPhone: Boolean = false,
    watchingTitle: String = "",
    watchingEpisode: String? = null,
    watchingMetadata: PlayerPauseOverlayMetadata? = null,
    watchingArtwork: String? = null,
    onPick: (PlayerSource) -> Unit, onDismiss: () -> Unit,
    onRefresh: (() -> Unit)? = null, sourceScanning: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val isTv           = LocalUiFormFactor.current == UiFormFactor.Tv
    val safeSources    = remember(sources) { sources.distinctBy { it.id } }
    val addonFilters   = remember(safeSources, providerNames) {
        listOf("All") + (providerNames + safeSources.map { it.addonName }).distinct()
    }
    var activeFilter   by remember(safeSources) { mutableStateOf("All") }
    val filtered = remember(activeFilter, safeSources) {
        if (activeFilter == "All") safeSources else safeSources.filter { it.addonName == activeFilter }
    }
    val currentAddonError = if (activeFilter != "All") sourceErrors[activeFilter] else null
    val firstFilterFocusRequester = remember { FocusRequester() }
    val firstSourceFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isTv, activeFilter, filtered.firstOrNull()?.id) {
        if (isTv) {
            repeat(10) { attempt ->
                delay(if (attempt == 0) 100L else 80L)
                val requester = if (filtered.isNotEmpty()) {
                    firstSourceFocusRequester
                } else {
                    firstFilterFocusRequester
                }
                if (runCatching { requester.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
    }

    if (isTv) {
        BackHandler(onBack = onDismiss)
        val backdropModel = watchingMetadata?.backdropUrl?.takeIf { it.isNotBlank() }
            ?: watchingMetadata?.episodeStillUrl?.takeIf { it.isNotBlank() }
            ?: watchingArtwork?.takeIf { it.isNotBlank() }
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.background),
        ) {
            if (backdropModel != null) {
                AsyncImage(
                    model = backdropModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(32.dp)
                        .graphicsLayer { alpha = 0.28f },
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.00f to colors.background.copy(alpha = 0.88f),
                            0.42f to colors.background.copy(alpha = 0.94f),
                            1.00f to colors.background.copy(alpha = 0.98f),
                        ),
                    ),
            )
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 44.dp, vertical = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(36.dp),
            ) {
                // Left column: YOU'RE WATCHING info
                Box(
                    Modifier
                        .weight(0.38f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Match the selected Appearance palette.
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(260.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            colors.primary,
                                            colors.secondary,
                                            colors.primaryContainer,
                                        ),
                                    ),
                                ),
                        )
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "YOU'RE WATCHING",
                                color = colors.primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.6.sp,
                            )
                            val titleLogoUrl = watchingMetadata?.titleLogoUrl?.takeIf { it.isNotBlank() }
                            if (titleLogoUrl != null) {
                                AsyncImage(
                                    model = titleLogoUrl,
                                    contentDescription = watchingTitle,
                                    contentScale = ContentScale.Fit,
                                    alignment = Alignment.CenterStart,
                                    modifier = Modifier
                                        .fillMaxWidth(0.88f)
                                        .heightIn(max = 112.dp),
                                )
                            } else if (watchingTitle.isNotBlank()) {
                                Text(
                                    text = watchingTitle,
                                    color = Color.White,
                                    fontSize = 36.sp,
                                    lineHeight = 40.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!watchingEpisode.isNullOrBlank()) {
                                Text(
                                    text = watchingEpisode,
                                    color = Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val overviewText = watchingMetadata?.overview?.takeIf { it.isNotBlank() }
                            if (overviewText != null) {
                                Text(
                                    text = overviewText,
                                    color = Color.White.copy(alpha = 0.76f),
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    maxLines = 5,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Right column: Sources header, filter pills, and rounded source cards
                Column(
                    Modifier
                        .weight(0.62f)
                        .fillMaxHeight(),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvGlassIconButton(
                            icon = Icons.Default.Refresh,
                            label = "Reload sources",
                            enabled = onRefresh != null && !sourceScanning,
                            circular = true,
                            onClick = { onRefresh?.invoke() },
                        )
                        Spacer(Modifier.width(14.dp))
                        Text(
                            text = "Sources",
                            color = colors.onSurface,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        if (sourceScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = colors.primary,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        TvGlassIconButton(
                            icon = Icons.Default.Close,
                            label = "Close sources",
                            circular = true,
                            onClick = onDismiss,
                        )
                    }
                    if (currentAddonError != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x55EF4444))
                                .border(1.dp, Color(0x88F87171), RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.ErrorOutline, null, tint = Color(0xFFFCA5A5), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(currentAddonError, color = Color(0xFFFECACA), fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp),
                        modifier = Modifier.tvFocusGroup(),
                    ) {
                        itemsIndexed(addonFilters, key = { _, it -> it }) { idx, name ->
                            TvSourceFilterChip(
                                label = name,
                                selected = name == activeFilter,
                                hasError = sourceErrors.containsKey(name) && name != "All",
                                focusRequester = if (idx == 0) firstFilterFocusRequester else null,
                                onClick = { activeFilter = name },
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    androidx.compose.foundation.lazy.LazyColumn(
                        Modifier.fillMaxWidth().weight(1f).tvFocusGroup(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp, start = 2.dp, end = 2.dp),
                    ) {
                        itemsIndexed(filtered, key = { _, it -> it.id }) { idx, src ->
                            TvStreamPickerCard(
                                src = src,
                                selected = src.id == selectedSourceId,
                                focusRequester = if (idx == 0) firstSourceFocusRequester else null,
                                onClick = { onPick(src) },
                            )
                        }
                        if (filtered.isEmpty()) {
                            item {
                                Text(
                                    text = when {
                                        sourceScanning -> "Scanning for streams…"
                                        currentAddonError != null -> "No streams — $activeFilter returned an error."
                                        else -> "No streams from $activeFilter."
                                    },
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    if (sidePanelOnPhone) {
        // In landscape phone playback, show a full-height source drawer
        // while keeping the video dimly visible behind it.
        BackHandler(onBack = onDismiss)
        Row(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f)),
        ) {
            // Left: transparent dismiss area — video shows through the tinted overlay.
            Box(
                Modifier
                    .weight(0.42f)
                    .fillMaxHeight()
                    .clickable(onClick = onDismiss),
            )
            // Right: source list panel.
            Column(
                Modifier
                    .weight(0.58f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
                    .background(colors.surface)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onRefresh?.invoke() }, enabled = onRefresh != null && !sourceScanning) {
                        if (sourceScanning) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = colors.primary, strokeWidth = 2.dp)
                        else Icon(Icons.Default.Refresh, "Reload", tint = if (onRefresh != null) colors.onSurface else colors.onSurface.copy(alpha = 0.3f))
                    }
                    Text("Sources", color = colors.onSurface, style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).padding(start = 8.dp))
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = colors.onSurface) }
                }
                AnimatedVisibility(visible = sourceScanning) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp)).background(colors.surfaceVariant.copy(alpha = 0.55f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), color = colors.primary, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Scanning providers…", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (currentAddonError != null) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(currentAddonError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(4.dp))
                androidx.compose.foundation.lazy.LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    modifier = Modifier.tvFocusGroup(),
                ) {
                    itemsIndexed(addonFilters, key = { _, it -> it }) { idx, name ->
                        SourceFilterChip(
                            label = name,
                            selected = name == activeFilter,
                            hasError = sourceErrors.containsKey(name) && name != "All",
                            focusRequester = if (idx == 0) firstFilterFocusRequester else null,
                            onClick = { activeFilter = name },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.lazy.LazyColumn(
                    Modifier.fillMaxWidth().weight(1f).tvFocusGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    itemsIndexed(filtered, key = { _, it -> it.id }) { idx, src ->
                        StreamPickerRow(
                            src = src,
                            selected = src.id == selectedSourceId,
                            focusRequester = if (idx == 0) firstSourceFocusRequester else null,
                            onClick = { onPick(src) },
                        )
                    }
                    if (filtered.isEmpty()) {
                        item {
                            Text(when {
                                sourceScanning -> "Scanning for streams…"
                                currentAddonError != null -> "No streams — $activeFilter returned an error."
                                else -> "No streams from $activeFilter."
                            }, color = colors.onSurfaceVariant, modifier = Modifier.padding(20.dp))
                        }
                    }
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            containerColor = colors.surface,
            scrimColor = Color.Black.copy(alpha = 0.7f),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onRefresh?.invoke() }, enabled = onRefresh != null && !sourceScanning) {
                        if (sourceScanning) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = colors.primary, strokeWidth = 2.dp)
                        else Icon(Icons.Default.Refresh, "Reload", tint = if (onRefresh != null) colors.onSurface else colors.onSurface.copy(alpha = 0.3f))
                    }
                    Text("Sources", color = colors.onSurface, style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).padding(start = 8.dp))
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close", tint = colors.onSurface) }
                }
                AnimatedVisibility(visible = sourceScanning) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp)).background(colors.surfaceVariant.copy(alpha = 0.55f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), color = colors.primary, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Scanning providers…", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                // Per-addon error banner
                if (currentAddonError != null) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(currentAddonError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(4.dp))
                androidx.compose.foundation.lazy.LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    items(addonFilters, key = { it }) { name ->
                        SourceFilterChip(
                            label = name,
                            selected = name == activeFilter,
                            hasError = sourceErrors.containsKey(name) && name != "All",
                            onClick = { activeFilter = name },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.lazy.LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(filtered, key = { it.id }) { src ->
                        StreamPickerRow(src = src, selected = src.id == selectedSourceId, onClick = { onPick(src) })
                    }
                    if (filtered.isEmpty()) {
                        item {
                            Text(when {
                                sourceScanning -> "Scanning for streams…"
                                currentAddonError != null -> "No streams — $activeFilter returned an error."
                                else -> "No streams from $activeFilter."
                            }, color = colors.onSurfaceVariant, modifier = Modifier.padding(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvSourceFilterChip(
    label: String,
    selected: Boolean,
    hasError: Boolean = false,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val active = focused || selected
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .drawBehind {
                if (active) {
                    val pad = if (focused) 3.dp.toPx() else 2.dp.toPx()
                    val r = (size.height + pad * 2) / 2f
                    drawRoundRect(
                        color = colors.primary.copy(alpha = if (focused) 0.45f else 0.28f),
                        topLeft = Offset(-pad, -pad),
                        size = Size(size.width + pad * 2, size.height + pad * 2),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
            }
            .clip(CircleShape)
            .background(
                when {
                    active -> Brush.horizontalGradient(listOf(colors.primary, colors.secondary))
                    hasError -> Brush.horizontalGradient(listOf(Color(0x994A1824), Color(0x9935111B)))
                    else -> Brush.horizontalGradient(
                        listOf(colors.surface.copy(alpha = 0.88f), colors.surfaceVariant.copy(alpha = 0.78f)),
                    )
                },
            )
            .border(
                width = if (active) 2.dp else 1.dp,
                color = when {
                    focused -> colors.onPrimary
                    selected -> colors.onPrimary.copy(alpha = 0.78f)
                    hasError -> Color(0x88F87171)
                    else -> Color.White.copy(alpha = 0.20f)
                },
                shape = CircleShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .focusable()
            .padding(horizontal = 18.dp, vertical = 9.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                color = if (active) colors.onPrimary else colors.onSurface,
                fontSize = 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
            )
            if (hasError && !active) {
                Icon(
                    Icons.Default.ErrorOutline,
                    contentDescription = "Provider error",
                    tint = Color(0xFFFCA5A5),
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun TvStreamPickerCard(
    src: PlayerSource,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val highlighted = focused || selected
    val colors = MaterialTheme.colorScheme
    val cardShape = RoundedCornerShape(14.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .drawBehind {
                if (highlighted) {
                    val pad = if (focused) 3.dp.toPx() else 2.dp.toPx()
                    val r = 16.dp.toPx()
                    drawRoundRect(
                        color = colors.primary.copy(alpha = if (focused) 0.42f else 0.22f),
                        topLeft = Offset(-pad, -pad),
                        size = Size(size.width + pad * 2, size.height + pad * 2),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
            }
            .clip(cardShape)
            .background(
                if (highlighted) {
                    Brush.horizontalGradient(
                        listOf(colors.primary.copy(alpha = 0.76f), colors.primaryContainer.copy(alpha = 0.78f)),
                    )
                } else {
                    Brush.horizontalGradient(
                        listOf(colors.surface.copy(alpha = 0.88f), colors.surfaceVariant.copy(alpha = 0.72f)),
                    )
                },
            )
            .border(
                width = when {
                    focused -> 2.dp
                    selected -> 1.5.dp
                    else -> 1.dp
                },
                color = when {
                    focused -> colors.onPrimary
                    selected -> colors.primary
                    else -> Color.White.copy(alpha = 0.14f)
                },
                shape = cardShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .focusable()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Icon(
            imageVector = if (src.isMagnet) Icons.Default.Bolt else Icons.Default.PlayArrow,
            contentDescription = null,
            tint = if (highlighted) colors.onPrimary else colors.onSurface,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = src.label,
                color = if (highlighted) colors.onPrimary else colors.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${src.addonName} · ${if (src.isMagnet) "Torrent" else "Direct"}" +
                    (src.qualityTag?.let { " · $it" } ?: ""),
                color = if (highlighted) colors.onPrimary.copy(alpha = 0.78f) else colors.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!src.debridHost.isNullOrBlank()) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFEAB308))
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                ) {
                    Text("⚡", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            src.fileSizeBytes?.let { bytes ->
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x9920294D))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        PlayerSource.formatFileSize(bytes),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
            src.qualityTag?.let { q ->
                val badgeBg = when (q) {
                    "4K", "2160p" -> colors.primary
                    "1440p" -> Color(0xFF2563EB)
                    "1080p" -> Color(0xFF1D84F5)
                    "720p" -> Color(0xFF16A34A)
                    else -> Color(0xFF2E4B7C)
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(badgeBg)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = q,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceFilterChip(
    label: String,
    selected: Boolean,
    hasError: Boolean = false,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier
        .clip(RoundedCornerShape(50))
        .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
        .tvFocusBorder(RoundedCornerShape(50))
        .background(
            when {
                selected -> colors.primary
                hasError -> Color(0xFF3B1515)
                else -> colors.surfaceVariant.copy(alpha = 0.5f)
            },
        )
        .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                label,
                color = if (selected) colors.onPrimary else colors.onSurface,
                style = MaterialTheme.typography.labelLarge,
            )
            if (hasError && !selected) {
                Icon(
                    Icons.Default.ErrorOutline,
                    null,
                    tint = Color(0xFFFF6B6B),
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}

@Composable
private fun StreamPickerRow(
    src: PlayerSource,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .tvFocusBorder(RoundedCornerShape(12.dp))
            .background(
                if (selected) colors.primary.copy(alpha = 0.22f)
                else colors.surfaceVariant.copy(alpha = 0.46f),
            )
            .clickable(onClick = onClick).padding(12.dp)) {
        Icon(if (src.isMagnet) Icons.Default.Bolt else Icons.Default.PlayArrow, null,
            tint = colors.primary)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(src.label, color = colors.onSurface, style = MaterialTheme.typography.titleMedium, maxLines = 3)
            Text("${src.addonName} · ${if (src.isMagnet) "Torrent" else "Direct"}" + (src.qualityTag?.let { " · $it" } ?: ""),
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!src.debridHost.isNullOrBlank()) StreamBadge("⚡", Color(0xFFFFC107))
            src.fileSizeBytes?.let {
                StreamBadge(
                    PlayerSource.formatFileSize(it),
                    colors.surfaceVariant,
                    textColor = colors.onSurfaceVariant,
                )
            }
            src.qualityTag?.let { q ->
                StreamBadge(q, when (q) {
                    "4K" -> MaterialTheme.colorScheme.primary; "1440p" -> Color(0xFF0057B7)
                    "1080p" -> Color(0xFF1976D2); "720p" -> Color(0xFF388E3C); else -> Color.White.copy(alpha = 0.15f)
                })
            }
        }
    }
}

@Composable
private fun StreamBadge(label: String, bg: Color, textColor: Color = Color.White) {
    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(bg).padding(horizontal = 5.dp, vertical = 2.dp)) {
        Text(label, color = textColor, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Private composable helpers
// ────────────────────────────────────────────────────────────────────────────

@Composable
private fun OutlinedPlayIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, contentDescription: String,
    big: Boolean = false, isTv: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val size = when {
        isTv && big -> 104.dp
        isTv -> 78.dp
        big -> 84.dp
        else -> 60.dp
    }
    val iconSize = when {
        isTv && big -> 58.dp
        isTv -> 38.dp
        big -> 48.dp
        else -> 32.dp
    }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(if (isTv) Color.Black.copy(alpha = 0.52f) else Color.Transparent)
            .tvFocusBorder(CircleShape, borderWidth = 4.dp, showFocusFill = false)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription, tint = Color.White, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun PlayerCapsuleIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, contentDescription: String, onClick: () -> Unit) {
    Box(Modifier.size(width = 64.dp, height = 44.dp).clip(RoundedCornerShape(50))
        .background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun TimestampChip(text: String) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f))
        .padding(horizontal = 14.dp, vertical = 6.dp)) {
        Text(text, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun PreviewActionButton(isTv: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    var focused by remember { mutableStateOf(false) }
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .onFocusChanged { focused = it.isFocused }
            .then(
                if (isTv) {
                    Modifier.tvFocusBorder(
                        shape = shape,
                        borderWidth = 2.dp,
                        showFocusFill = false,
                    )
                } else {
                    Modifier
                },
            ),
        shape = shape,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (focused) Color(0xFF554779) else Color(0xFF29243A),
            contentColor = Color(0xFFF2ECFF),
        ),
        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 0.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = MaterialIcons.Default.Movie,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "Preview",
                fontSize = if (isTv) 14.sp else 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun TvGlowingSeekBar(
    fraction: Float,
    focused: Boolean,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val colors = MaterialTheme.colorScheme
    Canvas(
        modifier = modifier.pointerInput(Unit) {
            detectTapGestures { offset ->
                if (size.width > 0) {
                    onSeekFraction((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                }
            }
        },
    ) {
        val trackHeight = if (focused) 11.dp.toPx() else 9.dp.toPx()
        val trackTop = (size.height - trackHeight) / 2f
        val cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
        val thumbX = (clamped * size.width).coerceIn(trackHeight / 2f, size.width - trackHeight / 2f)
        val centerY = size.height / 2f

        // Unfilled glassy track
        drawRoundRect(
            color = Color(0x667C86B0),
            topLeft = Offset(0f, trackTop),
            size = Size(size.width, trackHeight),
            cornerRadius = cornerRadius,
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.24f),
            topLeft = Offset(0f, trackTop),
            size = Size(size.width, trackHeight),
            cornerRadius = cornerRadius,
            style = Stroke(width = 1.dp.toPx()),
        )

        // Active track follows the selected Appearance palette.
        if (thumbX > 0f) {
            drawRoundRect(
                color = colors.primary.copy(alpha = if (focused) 0.42f else 0.28f),
                topLeft = Offset(0f, trackTop - 3.dp.toPx()),
                size = Size(thumbX, trackHeight + 6.dp.toPx()),
                cornerRadius = CornerRadius((trackHeight + 6.dp.toPx()) / 2f, (trackHeight + 6.dp.toPx()) / 2f),
            )
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(colors.primary, colors.secondary, colors.primaryContainer),
                    startX = 0f,
                    endX = thumbX.coerceAtLeast(1f),
                ),
                topLeft = Offset(0f, trackTop),
                size = Size(thumbX, trackHeight),
                cornerRadius = cornerRadius,
            )
        }

        // Circular glowing thumb
        val outerGlowRadius = if (focused) 18.dp.toPx() else 15.dp.toPx()
        val thumbRadius = if (focused) 12.5.dp.toPx() else 11.dp.toPx()
        drawCircle(
            color = colors.primary.copy(alpha = if (focused) 0.55f else 0.36f),
            radius = outerGlowRadius,
            center = Offset(thumbX, centerY),
        )
        drawCircle(
            color = colors.primary,
            radius = thumbRadius,
            center = Offset(thumbX, centerY),
        )
        drawCircle(
            color = colors.onPrimary,
            radius = thumbRadius,
            center = Offset(thumbX, centerY),
            style = Stroke(width = if (focused) 3.dp.toPx() else 2.2.dp.toPx()),
        )
    }
}

@Composable
private fun PlayerToolbarPill(
    onSourcesClick: (() -> Unit)?, isLandscape: Boolean = true,
    onRotate: (() -> Unit)? = null, isFill: Boolean = false, onFitClick: () -> Unit = {},
    currentSpeed: Float = 1f, onSpeedClick: () -> Unit = {},
    onSubsClick: () -> Unit = {}, onAudioClick: () -> Unit = {},
    effectiveUrl: String = "", effectiveHeaders: Map<String, String> = emptyMap(),
    context: Context? = null, hasBinge: Boolean = false, onBingeClick: () -> Unit = {},
    isTv: Boolean = false, isPlaying: Boolean = false, onTogglePlayback: () -> Unit = {},
    onRestartClick: (() -> Unit)? = null,
    showPrimaryPlayback: Boolean = true,
    onPartyClick: (() -> Unit)? = null,
    primaryFocusRequester: FocusRequester? = null,
) {
    val speedLabel = if (currentSpeed % 1f == 0f) "${currentSpeed.toInt()}x" else "${currentSpeed}x"
    val scrollState = rememberScrollState()
    if (isTv) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(scrollState).tvFocusGroup(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showPrimaryPlayback) {
                TvPrimaryPlaybackButton(
                    isPlaying = isPlaying,
                    focusRequester = primaryFocusRequester,
                    onClick = onTogglePlayback,
                )
            }
            if (onRestartClick != null) {
                TvGlassIconButton(
                    icon = Icons.Default.Refresh,
                    label = "Restart from the beginning",
                    circular = true,
                    accentRing = true,
                    onClick = onRestartClick,
                )
            }
            TvGlassIconButton(
                icon = Icons.Default.ClosedCaption,
                label = "Subtitles",
                onClick = onSubsClick,
            )
            TvGlassIconButton(
                icon = Icons.Default.VolumeUp,
                label = "Audio",
                onClick = onAudioClick,
            )
            TvGlassIconButton(
                icon = Icons.Default.Tune,
                label = "Sources",
                enabled = onSourcesClick != null,
                onClick = { onSourcesClick?.invoke() },
            )
            if (onPartyClick != null) {
                TvGlassIconButton(
                    icon = Icons.Default.Group,
                    label = "Watch party",
                    onClick = onPartyClick,
                )
            }
            if (effectiveUrl.startsWith("http", true) && context != null) {
                TvGlassIconButton(
                    icon = Icons.Default.OpenInNew,
                    label = "External",
                    onClick = {
                        try {
                            context.startActivity(Intent.createChooser(
                                Intent(Intent.ACTION_VIEW, Uri.parse(effectiveUrl)).apply {
                                    setDataAndType(Uri.parse(effectiveUrl), "video/*")
                                    if (effectiveHeaders.isNotEmpty()) {
                                        putExtra(
                                            "headers",
                                            effectiveHeaders.entries.joinToString("\r\n") { "${it.key}: ${it.value}" },
                                        )
                                    }
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                },
                                "Open with…",
                            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                        } catch (_: Exception) {
                        }
                    },
                )
            }
            TvGlassIconButton(
                icon = Icons.Default.Speed,
                label = speedLabel,
                onClick = onSpeedClick,
            )
            TvGlassIconButton(
                icon = Icons.Default.AspectRatio,
                label = if (isFill) "Fill" else "Fit",
                onClick = onFitClick,
            )
            if (hasBinge) {
                TvGlassIconButton(
                    icon = Icons.Default.QueuePlayNext,
                    label = "Episodes",
                    onClick = onBingeClick,
                )
            }
        }
        return
    }

    Row(Modifier.fillMaxWidth(if (isLandscape) 0.75f else 1f).clip(RoundedCornerShape(50))
        .background(Color.Black.copy(alpha = 0.55f)).horizontalScroll(scrollState).tvFocusGroup()
        .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(0.dp), verticalAlignment = Alignment.CenterVertically) {
        ToolbarItem(Icons.Default.AspectRatio, if (isFill) "Fill" else "Fit") { onFitClick() }
        ToolbarItem(Icons.Default.Speed, speedLabel) { onSpeedClick() }
        ToolbarItem(Icons.Default.ClosedCaption, "Subs") { onSubsClick() }
        ToolbarItem(Icons.Default.VolumeUp, "Audio") { onAudioClick() }
        ToolbarItem(Icons.AutoMirrored.Filled.CompareArrows, "Sources", enabled = onSourcesClick != null) { onSourcesClick?.invoke() }
        if (hasBinge) ToolbarItem(Icons.Default.QueuePlayNext, "Episodes") { onBingeClick() }
        if (effectiveUrl.startsWith("http", true) && context != null) {
            ToolbarItem(Icons.Default.OpenInNew, "External") {
                try {
                    context.startActivity(Intent.createChooser(
                        Intent(Intent.ACTION_VIEW, Uri.parse(effectiveUrl)).apply {
                            setDataAndType(Uri.parse(effectiveUrl), "video/*")
                            if (effectiveHeaders.isNotEmpty())
                                putExtra("headers", effectiveHeaders.entries.joinToString("\r\n") { "${it.key}: ${it.value}" })
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }, "Open with…"
                    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                } catch (_: Exception) {}
            }
        }
        if (onRotate != null) ToolbarItem(Icons.Default.ScreenRotation, if (isLandscape) "Portrait" else "Landscape") { onRotate() }
    }
}

@Composable
private fun TvPrimaryPlaybackButton(
    isPlaying: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow
    val label = if (isPlaying) "Pause" else "Play"
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier
            .size(58.dp)
            .let { base ->
                if (focusRequester != null) base.focusRequester(focusRequester) else base
            }
            .drawBehind {
                val glowRadius = size.minDimension * if (focused) 0.72f else 0.62f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.primary.copy(alpha = if (focused) 0.50f else 0.28f),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = glowRadius,
                    ),
                    radius = glowRadius,
                    center = center,
                )
            }
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(colors.primary, colors.secondary),
                ),
            )
            .border(
                width = if (focused) 3.dp else 1.5.dp,
                color = if (focused) colors.onPrimary else colors.onPrimary.copy(alpha = 0.75f),
                shape = CircleShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = colors.onPrimary, modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun TvGlassIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    circular: Boolean = false,
    accentRing: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val shape = if (circular) CircleShape else RoundedCornerShape(14.dp)
    val activeTint = if (focused) colors.onPrimary else colors.onSurface
    val tint = if (enabled) activeTint else activeTint.copy(alpha = 0.35f)
    Box(
        modifier = Modifier
            .size(46.dp)
            .drawBehind {
                if (focused || accentRing) {
                    val alpha = if (focused) 0.45f else 0.28f
                    if (circular) {
                        val glowRadius = size.minDimension * if (focused) 0.72f else 0.66f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(colors.primary.copy(alpha = alpha), Color.Transparent),
                                center = center,
                                radius = glowRadius,
                            ),
                            radius = glowRadius,
                            center = center,
                        )
                    } else {
                        val pad = 3.dp.toPx()
                        val r = 16.dp.toPx()
                        drawRoundRect(
                            color = colors.primary.copy(alpha = alpha),
                            topLeft = Offset(-pad, -pad),
                            size = Size(size.width + pad * 2, size.height + pad * 2),
                            cornerRadius = CornerRadius(r, r),
                        )
                    }
                }
            }
            .clip(shape)
            .background(
                when {
                    focused -> colors.primary.copy(alpha = 0.88f)
                    accentRing -> colors.surfaceVariant.copy(alpha = 0.72f)
                    else -> colors.surface.copy(alpha = 0.56f)
                },
            )
            .border(
                width = when {
                    focused -> 2.5.dp
                    accentRing -> 2.dp
                    else -> 1.dp
                },
                color = when {
                    focused -> colors.onPrimary
                    accentRing -> colors.primary
                    else -> Color.White.copy(alpha = 0.16f)
                },
                shape = shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(enabled = enabled, onClick = onClick)
            .focusable(enabled = enabled),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun SwipeIndicatorPill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: Float) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.70f))
            .padding(horizontal = 16.dp, vertical = 12.dp)) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(24.dp))
        LinearProgressIndicator(progress = { value }, modifier = Modifier.width(60.dp).height(4.dp).clip(RoundedCornerShape(50)),
            color = Color.White, trackColor = Color.White.copy(alpha = 0.25f))
        Text("${(value * 100).toInt()}%", color = Color.White, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ToolbarItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    iconOnly: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (enabled) Color.White else Color.White.copy(alpha = 0.35f)
    if (iconOnly) {
        Box(
            Modifier
                .size(44.dp)
                .tvFocusBorder(CircleShape)
                .clip(CircleShape)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(22.dp))
        }
        return
    }
    Row(Modifier.clip(RoundedCornerShape(50)).tvFocusBorder(RoundedCornerShape(50))
        .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = tint, style = MaterialTheme.typography.titleMedium, maxLines = 1, softWrap = false)
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Utilities
// ────────────────────────────────────────────────────────────────────────────

private fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val totalSec = ms / 1000; val h = totalSec / 3600; val m = (totalSec % 3600) / 60; val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
private fun EmbedWebView(url: String) {
    AndroidView(modifier = Modifier.fillMaxSize().background(Color.Black),
        factory = { ctx ->
            android.webkit.WebView(ctx).apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                settings.javaScriptEnabled = true; settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.allowFileAccess = false; settings.allowContentAccess = false
                settings.useWideViewPort = true; settings.loadWithOverviewMode = true
                @Suppress("DEPRECATION")
                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                android.webkit.CookieManager.getInstance().let { cm ->
                    cm.setAcceptCookie(true); cm.setAcceptThirdPartyCookies(this, true)
                }
                val activity = ctx as? android.app.Activity
                var customVideoView: View? = null
                var customViewCallback: android.webkit.WebChromeClient.CustomViewCallback? = null
                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onShowCustomView(view: View, callback: android.webkit.WebChromeClient.CustomViewCallback) {
                        customVideoView?.let { (activity?.window?.decorView as? android.view.ViewGroup)?.removeView(it) }
                        customVideoView = view; customViewCallback = callback
                        (activity?.window?.decorView as? android.view.ViewGroup)?.addView(view, -1, -1)
                    }
                    override fun onHideCustomView() {
                        customVideoView?.let { (activity?.window?.decorView as? android.view.ViewGroup)?.removeView(it) }
                        customVideoView = null; customViewCallback?.onCustomViewHidden(); customViewCallback = null
                    }
                }
                webViewClient = android.webkit.WebViewClient(); loadUrl(url)
            }
        },
        update = { webView ->
            val current = webView.originalUrl ?: webView.url
            if (current != url) webView.loadUrl(url)
        },
    )
}

fun extractEmbedUrl(input: String): String {
    val s = input.trim()
    if (s.isEmpty() || s.startsWith("magnet:", true) || s.startsWith("http://", true) || s.startsWith("https://", true)) return s
    return Regex("""src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.takeIf { it.isNotBlank() } ?: s
}
