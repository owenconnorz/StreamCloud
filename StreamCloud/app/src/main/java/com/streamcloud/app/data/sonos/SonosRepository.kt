package com.streamcloud.app.data.sonos

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.streamcloud.app.audio.MusicController
import com.streamcloud.app.data.newpipe.NewPipeRepository
import com.streamcloud.app.data.ytmusic.YtPlayback
import com.streamcloud.app.data.ytmusic.YtPlayerUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.ConcurrentHashMap

object SonosRepository {

    private const val TAG = "SonosRepository"
    private const val DISCOVERY_PREFS = "sonos_discovery_cache"
    private const val DISCOVERY_DEVICES_KEY = "last_devices"
    private const val DISCOVERY_REFRESH_INTERVAL_MS = 60_000L

    sealed interface CastState {
        object Idle : CastState
        object Discovering : CastState
        data class DevicesFound(
            val devices: List<SonosDevice>,
            val groups: List<SonosGroup> = emptyList(),
            val isRefreshing: Boolean = false,
            val refreshWarning: String? = null,
        ) : CastState
        object Connecting : CastState
        data class Casting(
            val device: SonosDevice,
            val title: String,
            val displayName: String = device.name,
            val warning: String? = null,
        ) : CastState
        data class Error(val message: String) : CastState
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _castState = MutableStateFlow<CastState>(CastState.Idle)
    val castState: StateFlow<CastState> = _castState.asStateFlow()

    private val _devices = MutableStateFlow<List<SonosDevice>>(emptyList())
    val devices: StateFlow<List<SonosDevice>> = _devices.asStateFlow()

    private val _sonosVolume = MutableStateFlow(50)
    val sonosVolume: StateFlow<Int> = _sonosVolume.asStateFlow()

    private val _isSonosPlaying = MutableStateFlow(false)
    val isSonosPlaying: StateFlow<Boolean> = _isSonosPlaying.asStateFlow()

    private val _sonosPositionMs = MutableStateFlow(0L)
    val sonosPositionMs: StateFlow<Long> = _sonosPositionMs.asStateFlow()

    private val _sonosDurationMs = MutableStateFlow(0L)
    val sonosDurationMs: StateFlow<Long> = _sonosDurationMs.asStateFlow()

    @Volatile private var activeDevice: SonosDevice? = null
    private var appContext: Context? = null
    private var queuePlayer: Player? = null
    private var queueListener: Player.Listener? = null
    private var observedQueueMediaId: String? = null
    private var completedQueueMediaId: String? = null
    @Volatile private var furthestSonosPositionMs = 0L
    private var pollingJob: kotlinx.coroutines.Job? = null
    private var discoveryJob: Job? = null
    @Volatile private var lastDiscoveryCompletedAtMs = 0L
    private var connectionJob: kotlinx.coroutines.Job? = null
    private var trackUpdateJob: kotlinx.coroutines.Job? = null
    private val trackUpdateMutex = Mutex()
    private val volumeMutex = Mutex()
    private val discoveryGeneration = AtomicInteger(0)
    private val trackUpdateGeneration = AtomicInteger(0)
    private data class TrackUpdateIntent(val generation: Int, val shouldPlay: Boolean)
    private val trackUpdateIntent = AtomicReference(TrackUpdateIntent(0, true))
    private val upstreamRecoveryAttempts = ConcurrentHashMap.newKeySet<String>()

    private val _isSonosTrackUpdating = MutableStateFlow(false)
    val isSonosTrackUpdating: StateFlow<Boolean> = _isSonosTrackUpdating.asStateFlow()

    private const val STREAM_PREPARATION_TIMEOUT_MS = 35_000L

    private data class PreparedSonosStream(
        val url: String?,
        val mimeType: String,
        val userAgent: String,
        val contentLength: Long?,
    )

    private fun isCurrentTrackUpdate(generation: Int): Boolean =
        trackUpdateGeneration.get() == generation

    private fun setTrackUpdatePlaybackIntent(shouldPlay: Boolean) {
        while (true) {
            val current = trackUpdateIntent.get()
            if (trackUpdateIntent.compareAndSet(current, current.copy(shouldPlay = shouldPlay))) return
        }
    }

    private fun shouldPlayAfterTrackUpdate(generation: Int): Boolean =
        trackUpdateIntent.get().let { it.generation == generation && it.shouldPlay }

    private fun queueTrack(mediaItem: MediaItem): Triple<String, String, String>? {
        val extras = mediaItem.mediaMetadata.extras
        val mediaId = mediaItem.mediaId
        val explicitVideoId = extras?.getString(YtPlayback.EXTRA_VIDEO_ID).orEmpty()
        val mediaUri = mediaItem.localConfiguration?.uri?.toString().orEmpty()
        val videoId = explicitVideoId.ifBlank {
            listOf(mediaId, mediaUri).firstNotNullOfOrNull(::extractVideoId).orEmpty()
        }
        val watchUrl = extras?.getString(YtPlayback.EXTRA_WATCH_URL)
            ?.takeIf { it.isNotBlank() }
            ?: listOf(mediaId, mediaUri).firstOrNull { it.startsWith("http") && extractVideoId(it) != null }
            ?: videoId.takeIf { it.isNotBlank() }
                ?.let { YtPlayback.watchUrl(it) }
        if (videoId.isBlank() || watchUrl.isNullOrBlank()) return null
        return Triple(videoId, mediaItem.mediaMetadata.title?.toString().orEmpty(), watchUrl)
    }

    private fun extractVideoId(value: String): String? {
        if (value.isBlank()) return null
        if (!value.startsWith("http", ignoreCase = true)) {
            return value.takeIf { it.none(Char::isWhitespace) && '/' !in it && '?' !in it }
        }
        return runCatching {
            val uri = Uri.parse(value)
            uri.getQueryParameter("v")
                ?: uri.lastPathSegment?.takeIf { it.isNotBlank() && uri.host in setOf("youtu.be", "www.youtu.be") }
        }.getOrNull()
    }

    private fun detachQueueObserverOnMain() {
        val player = queuePlayer
        val listener = queueListener
        if (player != null && listener != null) {
            player.removeListener(listener)
        }
        queuePlayer = null
        queueListener = null
        observedQueueMediaId = null
        completedQueueMediaId = null
        furthestSonosPositionMs = 0L
    }

    private suspend fun attachQueueObserver(
        context: Context,
        playerOverride: Player? = null,
        currentTrackProvider: (() -> Triple<String, String, String>?)? = null,
    ) =
        withContext(Dispatchers.Main) {
            val controller = playerOverride ?: MusicController.get(context.applicationContext)
            detachQueueObserverOnMain()
            observedQueueMediaId = runCatching { currentTrackProvider?.invoke()?.first }
                .getOrNull()
                ?: controller.currentMediaItem?.mediaId
            completedQueueMediaId = null
            furthestSonosPositionMs = 0L
            val listener = object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    val item = mediaItem ?: return
                    if (activeDevice == null || _castState.value !is CastState.Casting) return
                    val itemTrack = queueTrack(item)
                    val providedTrack = runCatching { currentTrackProvider?.invoke() }.getOrNull()
                    val track = when {
                        providedTrack != null && providedTrack.first != observedQueueMediaId -> providedTrack
                        itemTrack != null -> itemTrack
                        else -> providedTrack
                    }
                    val trackKey = track?.first ?: item.mediaId
                    if (trackKey == observedQueueMediaId) return
                    observedQueueMediaId = trackKey
                    completedQueueMediaId = null
                    furthestSonosPositionMs = 0L
                    val (videoId, title, watchUrl) = track ?: run {
                        Log.w(TAG, "Cannot map queue item ${item.mediaId} to a Sonos stream")
                        setActiveTrackWarning("Sonos cannot play the selected queue item.")
                        return
                    }
                    // Sonos owns only one external URI at a time. Media3 remains the queue owner,
                    // and every transition replaces that URI through the generation-aware path.
                    controller.playWhenReady = false
                    controller.pause()
                    updateTrack(context.applicationContext, videoId, title, watchUrl)
                }
            }
            queuePlayer = controller
            queueListener = listener
            controller.addListener(listener)
            controller.pause()
        }

    private suspend fun prepareSonosStream(
        videoId: String,
        watchUrl: String,
    ): PreparedSonosStream {
        // The maintained extractors validate a real byte-range read before returning a stream.
        // Prefer that independently verified, anonymous source for Sonos: some InnerTube URLs
        // accept our tiny preflight but reject Sonos's later long-lived range request with 403.
        val extractorStream = if (watchUrl.isNotBlank()) {
            runCatching {
                NewPipeRepository.resolveVerifiedAudioStream(watchUrl, sonosSafe = true)
            }.getOrNull()
        } else {
            null
        }
        val formatInfo = if (extractorStream == null && videoId.isNotBlank()) {
            runCatching {
                YtPlayerUtils.resolveAudioFormatInfo(videoId, sonosSafe = true)
            }.getOrNull()
        } else {
            null
        }
        // Browser/PoToken URLs depend on session headers that a separate Sonos speaker cannot
        // send, so never expose them through the proxy.
        val sonosFormat = formatInfo?.takeUnless { it.requiresWebSessionHeaders }
        return PreparedSonosStream(
            url = extractorStream?.url ?: sonosFormat?.url,
            mimeType = sonosFormat?.mimeType?.substringBefore(";")?.trim() ?: "audio/mp4",
            userAgent = extractorStream?.userAgent
                ?: sonosFormat?.userAgent
                ?: SonosProxyServer.DEFAULT_UPSTREAM_USER_AGENT,
            contentLength = sonosFormat?.contentLength,
        )
    }

    // ── Position polling ──────────────────────────────────────────────────────

    private fun startCastKeepAlive(context: Context, speakerName: String) {
        runCatching { SonosCastForegroundService.start(context.applicationContext, speakerName) }
            .onFailure { Log.w(TAG, "Could not start Sonos background keep-alive", it) }
    }

    private fun stopCastKeepAlive(context: Context?) {
        context?.let {
            runCatching { SonosCastForegroundService.stop(it.applicationContext) }
                .onFailure { error -> Log.w(TAG, "Could not stop Sonos background keep-alive", error) }
        }
    }

    private fun startPositionPolling(device: SonosDevice) {
        pollingJob?.cancel()
        pollingJob = scope.launch {
            var tick = 0
            while (true) {
                delay(1_000)
                val upstreamFailure = SonosProxyServer.consumeUpstreamFailure()
                if (upstreamFailure != null) {
                    val activeItem = withContext(Dispatchers.Main) {
                        queuePlayer?.currentMediaItem
                    }
                    val activeTrack = activeItem?.let(::queueTrack)
                    if (
                        activeTrack != null &&
                        upstreamRecoveryAttempts.add(activeTrack.first)
                    ) {
                        Log.w(TAG, "Refreshing Sonos stream after upstream failure: $upstreamFailure")
                        updateTrack(
                            appContext ?: return@launch,
                            activeTrack.first,
                            activeTrack.second,
                            activeTrack.third,
                        )
                    } else {
                        Log.w(TAG, "Sonos stream failed after recovery: $upstreamFailure")
                        _isSonosPlaying.value = false
                        setActiveTrackWarning("Sonos playback paused: $upstreamFailure")
                    }
                }
                // GetPositionInfo every second for smooth progress bar
                val positionInfo = runCatching {
                    SonosController.getPositionInfo(device)
                }.getOrNull()
                positionInfo?.let { (pos, dur) ->
                    _sonosPositionMs.value = pos
                    _sonosDurationMs.value = dur
                    if (pos > furthestSonosPositionMs) furthestSonosPositionMs = pos
                }
                // Sync transport state every 5 seconds
                if (tick % 5 == 0) {
                    runCatching { SonosController.getState(device) }.getOrNull()?.let { state ->
                        val wasPlaying = _isSonosPlaying.value
                        val isPlaying = state == "PLAYING"
                        _isSonosPlaying.value = isPlaying
                        if (
                            wasPlaying &&
                            !isPlaying &&
                            state in setOf("STOPPED", "NO_MEDIA_PRESENT")
                        ) {
                            val duration = maxOf(
                                _sonosDurationMs.value,
                                positionInfo?.second ?: 0L,
                            )
                            val reachedEnd = duration <= 0L ||
                                furthestSonosPositionMs >= duration * 85L / 100L ||
                                _sonosPositionMs.value >= duration - 4_000L
                            if (reachedEnd) advanceQueueAfterNaturalEnd()
                        }
                    }
                }
                tick++
            }
        }
    }

    private suspend fun advanceQueueAfterNaturalEnd() {
        withContext(Dispatchers.Main) {
            val controller = queuePlayer ?: return@withContext
            val currentId = controller.currentMediaItem?.mediaId ?: return@withContext
            if (completedQueueMediaId == currentId) return@withContext
            completedQueueMediaId = currentId
            if (!controller.hasNextMediaItem()) return@withContext

            controller.playWhenReady = false
            controller.pause()
            controller.seekToNextMediaItem()
        }
    }

    fun seek(positionMs: Long) {
        val device = activeDevice ?: return
        // Optimistically update UI while the SOAP call is in-flight
        _sonosPositionMs.value = positionMs
        scope.launch { SonosController.seek(device, positionMs) }
    }

    fun startDiscovery(context: Context, forceRefresh: Boolean = false) {
        if (_castState.value is CastState.Casting ||
            _castState.value is CastState.Connecting ||
            discoveryJob?.isActive == true
        ) return

        val appContext = context.applicationContext
        var cachedGroups = (_castState.value as? CastState.DevicesFound)?.groups.orEmpty()
        val savedValue = runCatching {
            appContext.getSharedPreferences(DISCOVERY_PREFS, Context.MODE_PRIVATE)
                .getString(DISCOVERY_DEVICES_KEY, null)
        }.getOrNull()
        val saved = SonosDeviceCache.decode(savedValue)
        val legacyFallbackDevices = if (saved == null) {
            SonosDeviceCache.decodeLegacyDevices(savedValue)
        } else {
            emptyList()
        }
        if (saved != null) {
            _devices.value = saved.devices
            cachedGroups = saved.groups
        }

        val cachedDevices = _devices.value
        val hasCachedTargets = cachedDevices.isNotEmpty() || cachedGroups.isNotEmpty()
        val now = android.os.SystemClock.elapsedRealtime()
        if (
            !forceRefresh &&
            lastDiscoveryCompletedAtMs > 0L &&
            now - lastDiscoveryCompletedAtMs < DISCOVERY_REFRESH_INTERVAL_MS
        ) {
            if (hasCachedTargets) {
                _castState.value = CastState.DevicesFound(
                    devices = cachedDevices,
                    groups = cachedGroups,
                )
            }
            return
        }
        _castState.value = if (!hasCachedTargets) {
            CastState.Discovering
        } else {
            CastState.DevicesFound(
                devices = cachedDevices,
                groups = cachedGroups,
                isRefreshing = true,
            )
        }
        val generation = discoveryGeneration.incrementAndGet()
        discoveryJob = scope.launch {
            val found = SonosDiscovery.discover(appContext).also {
                lastDiscoveryCompletedAtMs = android.os.SystemClock.elapsedRealtime()
            }
            if (generation != discoveryGeneration.get()) return@launch

            if (found.isEmpty()) {
                if (!hasCachedTargets) {
                    if (legacyFallbackDevices.isNotEmpty()) {
                        _castState.update {
                            CastState.DevicesFound(
                                devices = legacyFallbackDevices,
                                refreshWarning = "No speakers responded. Showing saved speakers.",
                            )
                        }
                    } else {
                        _castState.update {
                            CastState.Error("No Sonos devices found on this network.")
                        }
                    }
                } else {
                    _castState.update {
                        CastState.DevicesFound(
                            devices = cachedDevices,
                            groups = cachedGroups,
                            refreshWarning = "No speakers responded. Showing saved devices.",
                        )
                    }
                }
                return@launch
            }

            // Try each discovered device in turn until one answers GetZoneGroupState.
            // Non-Sonos devices (e.g. Vestel) don't support ZoneGroupTopology and
            // return null/error; a real Sonos speaker will respond correctly.
            val allZones = run {
                var zones = emptyList<SonosGroup>()
                for (device in found) {
                    zones = runCatching {
                        SonosDiscovery.buildGroups(device, found)
                    }.getOrDefault(emptyList())
                    if (zones.isNotEmpty()) break
                }
                zones
            }
            if (generation != discoveryGeneration.get()) return@launch
            val topologyResolved = allZones.isNotEmpty()
            val groups = if (topologyResolved) {
                allZones.filter { it.isMultiRoom }
            } else {
                cachedGroups
            }
            val displayDevices = if (topologyResolved) {
                allZones.filter { !it.isMultiRoom }.map { it.coordinatorDevice }
            } else if (hasCachedTargets) {
                // A partial topology response must not replace a known room group with the
                // individual SSDP devices that happen to answer during this scan.
                cachedDevices
            } else {
                found
            }
            _devices.value = displayDevices
            if (topologyResolved || !hasCachedTargets) {
                appContext.getSharedPreferences(DISCOVERY_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(DISCOVERY_DEVICES_KEY, SonosDeviceCache.encode(displayDevices, groups))
                    .apply()
            }
            _castState.value = CastState.DevicesFound(
                devices = displayDevices,
                groups = groups,
                refreshWarning = if (!topologyResolved && hasCachedTargets) {
                    "Room grouping could not refresh. Showing saved speakers."
                } else {
                    null
                },
            )
        }
    }

    fun connect(
        context: Context,
        device: SonosDevice,
        videoId: String,
        title: String,
        watchUrl: String,
        displayName: String = device.name,
        queuePlayerOverride: Player? = null,
        currentTrackProvider: (() -> Triple<String, String, String>?)? = null,
    ) {
        discoveryGeneration.incrementAndGet()
        discoveryJob?.cancel()
        discoveryJob = null
        connectionJob?.cancel()
        _castState.update { CastState.Connecting }
        connectionJob = scope.launch {
            try {
                withContext(Dispatchers.Main) { detachQueueObserverOnMain() }
                val localIp = SonosDiscovery.localIp(context)
                if (localIp == null) {
                    _castState.update { CastState.Error("Cannot determine local IP — connect to WiFi first.") }
                    return@launch
                }

                // Check the selected speaker before resolving a remote stream. This makes a
                // stale discovery result fail promptly instead of displaying Connecting while
                // extractor calls run for tens of seconds.
                val reachable = SonosController.getState(device) != null
                if (!reachable) {
                    _castState.update {
                        CastState.Error(
                            "Cannot reach ${device.name} (${device.host}). " +
                                "Make sure both devices are on the same WiFi network.",
                        )
                    }
                    return@launch
                }

                // Pre-resolve the audio URL + MIME type before starting the proxy.
                // Lazy resolution during Sonos's synchronous URI probe causes the SOAP call
                // to time-out (even at 30 s) and Sonos reports "stream rejected."
                val preparedStream = withTimeoutOrNull(STREAM_PREPARATION_TIMEOUT_MS) {
                    prepareSonosStream(videoId, watchUrl)
                }
                val prepared = preparedStream?.takeIf { it.url != null }
                if (prepared == null) {
                    _castState.update {
                        CastState.Error(
                            "Unable to prepare this stream for Sonos. Check your connection and try again.",
                        )
                    }
                    return@launch
                }
                val preflight = SonosProxyServer.preflight(
                    SonosProxyServer.TrackInfo(
                        videoId = videoId,
                        title = title,
                        watchUrl = watchUrl,
                        resolvedUrl = requireNotNull(prepared.url),
                        mimeType = prepared.mimeType,
                        userAgent = prepared.userAgent,
                        contentLength = prepared.contentLength,
                    ),
                )
                val verifiedTrack = (preflight as? SonosProxyServer.TrackPreflight.Ready)?.track
                if (verifiedTrack == null) {
                    val reason = (preflight as? SonosProxyServer.TrackPreflight.Failed)?.message
                        ?: "The audio source could not be verified."
                    _castState.update { CastState.Error("Sonos cannot play this track: $reason") }
                    return@launch
                }

                // IMPORTANT: call start() BEFORE setTrack().
                // start() internally calls stop() which clears currentTrack — if setTrack() ran
                // first, that track reference would be immediately nulled out by stop(), and
                // Sonos's first HEAD probe would hit a null currentTrack and get a 503.
                val proxyUrl = SonosProxyServer.start(localIp)
                SonosProxyServer.setTrack(verifiedTrack)
                Log.d(
                    TAG,
                    "Proxy URL: $proxyUrl  resolved=verified mime=${verifiedTrack.mimeType} " +
                        "length=${verifiedTrack.contentLength}",
                )

                // Retry up to 2 times: some Sonos firmware takes a moment after Stop()
                // to become ready for a new SetAVTransportURI command.
                var ok = false
                var failReason = ""
                for (attempt in 0 until 2) {
                    if (attempt > 0) delay(2_000L)
                    SonosController.stop(device)

                    val uriError = SonosController.setUri(
                        device,
                        proxyUrl,
                        title,
                        verifiedTrack.mimeType,
                    )
                    if (uriError != null) {
                        failReason = uriError
                        Log.w(TAG, "attempt $attempt: setUri failed — $uriError")
                        continue
                    }

                    if (!SonosController.play(device)) {
                        failReason = "Play command rejected by Sonos"
                        Log.w(TAG, "attempt $attempt: play failed")
                        continue
                    }

                    ok = true
                    break
                }

                if (ok) {
                    _isSonosPlaying.value = true
                    activeDevice  = device
                    appContext    = context.applicationContext
                    upstreamRecoveryAttempts.clear()

                    val observerError = runCatching {
                        attachQueueObserver(
                            context.applicationContext,
                            queuePlayerOverride,
                            currentTrackProvider,
                        )
                    }.exceptionOrNull()
                    if (observerError != null) {
                        Log.w(TAG, "Could not attach Sonos queue controls", observerError)
                        activeDevice = null
                        appContext = null
                        _isSonosPlaying.value = false
                        SonosController.stop(device)
                        SonosProxyServer.stop()
                        _castState.update {
                            CastState.Error("Sonos connected, but queue controls could not be started.")
                        }
                        return@launch
                    }

                    SonosController.getVolume(device)?.let { _sonosVolume.value = it }
                    _sonosPositionMs.value = 0L
                    _sonosDurationMs.value = 0L
                    startCastKeepAlive(context, displayName)
                    startPositionPolling(device)
                    _castState.update { CastState.Casting(device, title, displayName) }
                } else {
                    SonosProxyServer.stop()
                    _castState.update {
                        CastState.Error("Sonos stream failed: $failReason")
                    }
                }
            } catch (e: CancellationException) {
                SonosProxyServer.stop()
                throw e
            } catch (e: Exception) {
                SonosProxyServer.stop()
                Log.w(TAG, "connect failed", e)
                _castState.update { CastState.Error(e.message ?: "Connection failed") }
            }
        }
    }

    fun cancelConnection(context: Context) {
        connectionJob?.cancel()
        connectionJob = null
        scope.launch(Dispatchers.Main) { detachQueueObserverOnMain() }
        SonosProxyServer.stop()
        _castState.update { CastState.Idle }
        startDiscovery(context)
    }

    fun pause() {
        val device = activeDevice ?: return
        _isSonosPlaying.value = false
        scope.launch {
            // Keep pause in the same ordered lane as URI replacement. If SetURI/Play is already
            // blocking, this command runs immediately afterwards and is therefore the final
            // speaker state rather than being overtaken by a late Play.
            trackUpdateMutex.withLock {
                setTrackUpdatePlaybackIntent(shouldPlay = false)
                SonosController.pause(device)
            }
        }
    }

    fun resume() {
        val device = activeDevice ?: return
        _isSonosPlaying.value = true
        scope.launch {
            // A resume received while a replacement is loading is ordered after it, so it can
            // only play the new URI and never revive the old speaker track.
            trackUpdateMutex.withLock {
                setTrackUpdatePlaybackIntent(shouldPlay = true)
                SonosController.play(device)
            }
        }
    }

    fun updateTrack(context: Context, videoId: String, title: String, watchUrl: String) {
        val device = activeDevice ?: return
        trackUpdateJob?.cancel()
        val updateGeneration = trackUpdateGeneration.incrementAndGet()
        trackUpdateIntent.set(TrackUpdateIntent(updateGeneration, shouldPlay = true))
        _isSonosTrackUpdating.value = true
        // Reset UI state immediately so the player shows 0:00 for the new track
        // rather than stale position/duration from the previous one.
        _sonosPositionMs.value = 0L
        _sonosDurationMs.value = 0L
        _isSonosPlaying.value = false
        trackUpdateJob = scope.launch {
            trackUpdateMutex.withLock {
                try {
                val localIp = SonosDiscovery.localIp(context) ?: return@withLock
                currentCoroutineContext().ensureActive()
                if (!isCurrentTrackUpdate(updateGeneration)) return@withLock

                // Use resolveAudioFormatInfo (same as connect()) so we also get the mimeType,
                // which the proxy needs for correct Content-Type in HEAD responses.
                var verifiedTrack: SonosProxyServer.TrackInfo? = null
                var lastPreparationError = "unable to prepare a playable audio stream."
                for (attempt in 0..1) {
                    val prepared = withTimeoutOrNull(STREAM_PREPARATION_TIMEOUT_MS) {
                        prepareSonosStream(videoId, watchUrl)
                    }?.takeIf { it.url != null }
                    currentCoroutineContext().ensureActive()
                    if (!isCurrentTrackUpdate(updateGeneration)) return@withLock

                    if (prepared == null) {
                        lastPreparationError = "unable to prepare a playable audio stream."
                        if (attempt == 0) delay(500L)
                        continue
                    }

                    val preflight = SonosProxyServer.preflight(
                        SonosProxyServer.TrackInfo(
                            videoId = videoId,
                            title = title,
                            watchUrl = watchUrl,
                            resolvedUrl = requireNotNull(prepared.url),
                            mimeType = prepared.mimeType,
                            userAgent = prepared.userAgent,
                            contentLength = prepared.contentLength,
                        ),
                    )
                    currentCoroutineContext().ensureActive()
                    if (!isCurrentTrackUpdate(updateGeneration)) return@withLock
                    verifiedTrack =
                        (preflight as? SonosProxyServer.TrackPreflight.Ready)?.track
                    if (verifiedTrack != null) break

                    lastPreparationError =
                        (preflight as? SonosProxyServer.TrackPreflight.Failed)?.message
                            ?: "The audio source could not be verified."
                    if (attempt == 0) delay(500L)
                }
                if (verifiedTrack == null) {
                    Log.w(TAG, "updateTrack could not verify $videoId: $lastPreparationError")
                    setActiveTrackWarning("Sonos could not play “$title”: $lastPreparationError")
                    return@withLock
                }
                val readyTrack = verifiedTrack

                // start() calls stop() internally which clears currentTrack — must call
                // start() FIRST, then setTrack(), so Sonos's HEAD probe after setUri finds
                // the track rather than getting a 503 No Track Set response.
                val proxyUrl = SonosProxyServer.start(localIp)
                if (!isCurrentTrackUpdate(updateGeneration)) {
                    SonosProxyServer.stop()
                    return@withLock
                }
                SonosProxyServer.setTrack(readyTrack)
                if (!isCurrentTrackUpdate(updateGeneration)) {
                    SonosProxyServer.stop()
                    return@withLock
                }

                // Stop Sonos before SetAVTransportURI — some firmware versions reject the
                // command while the transport is in PLAYING state, which causes a silent
                // failure and leaves the player stuck at 0:00 with nothing loading.
                SonosController.stop(device)
                if (!isCurrentTrackUpdate(updateGeneration)) return@withLock

                var uriError = SonosController.setUri(device, proxyUrl, title, readyTrack.mimeType)
                currentCoroutineContext().ensureActive()
                if (!isCurrentTrackUpdate(updateGeneration)) return@withLock
                if (uriError != null) {
                    Log.w(TAG, "updateTrack setUri failed ($uriError), retrying after 1.5 s")
                    delay(1_500L)
                    currentCoroutineContext().ensureActive()
                    if (!isCurrentTrackUpdate(updateGeneration)) return@withLock
                    SonosController.stop(device)
                    uriError = SonosController.setUri(device, proxyUrl, title, readyTrack.mimeType)
                    currentCoroutineContext().ensureActive()
                    if (!isCurrentTrackUpdate(updateGeneration)) return@withLock
                }

                if (uriError == null) {
                    if (shouldPlayAfterTrackUpdate(updateGeneration) && SonosController.play(device)) {
                        _isSonosPlaying.value = true
                    } else {
                        _isSonosPlaying.value = false
                    }
                    // Preserve the device reference and display name from the current cast state.
                    _castState.update { cs ->
                        if (cs is CastState.Casting) cs.copy(title = title, warning = null) else cs
                    }
                } else {
                    Log.w(TAG, "updateTrack setUri failed after retry: $uriError")
                    setActiveTrackWarning("Sonos could not load “$title”: $uriError")
                }
                } finally {
                    if (trackUpdateGeneration.get() == updateGeneration) {
                        _isSonosTrackUpdating.value = false
                        trackUpdateJob = null
                    }
                }
            }
        }
    }

    private fun setActiveTrackWarning(message: String) {
        _castState.update { state ->
            if (state is CastState.Casting) {
                state.copy(warning = message)
            } else {
                CastState.Error(message)
            }
        }
    }

    fun adjustVolume(delta: Int) {
        val device = activeDevice ?: return
        val newVol = (_sonosVolume.value + delta).coerceIn(0, 100)
        setVolume(newVol)
    }

    fun setVolume(level: Int) {
        val device = activeDevice ?: return
        val previousVolume = _sonosVolume.value
        val clamped = level.coerceIn(0, 100)
        _sonosVolume.value = clamped
        scope.launch {
            volumeMutex.withLock {
                if (activeDevice != device) return@withLock
                val accepted = SonosController.setVolume(device, clamped)
                var confirmedVolume = SonosController.getVolume(device)
                if (accepted && confirmedVolume != clamped) {
                    for (attempt in 0 until 3) {
                        delay(200L)
                        confirmedVolume = SonosController.getVolume(device)
                        if (confirmedVolume == clamped) break
                    }
                }
                if (confirmedVolume != null) {
                    _sonosVolume.value = confirmedVolume
                } else if (!accepted) {
                    Log.w(TAG, "Sonos rejected volume change; restoring the last confirmed volume")
                    _sonosVolume.value = previousVolume
                }
            }
        }
    }

    fun disconnect(resumeOnPhone: Boolean = true) {
        trackUpdateGeneration.incrementAndGet()
        trackUpdateJob?.cancel()
        trackUpdateJob = null
        _isSonosTrackUpdating.value = false
        pollingJob?.cancel()
        pollingJob = null
        _isSonosPlaying.value = false
        _sonosPositionMs.value = 0L
        _sonosDurationMs.value = 0L
        val device = activeDevice
        val ctx    = appContext
        val playerToResume = queuePlayer
        activeDevice = null
        appContext    = null
        upstreamRecoveryAttempts.clear()
        scope.launch(Dispatchers.Main) { detachQueueObserverOnMain() }
        SonosProxyServer.stop()
        stopCastKeepAlive(ctx)
        if (device != null) scope.launch { SonosController.stop(device) }
        _castState.update { CastState.Idle }
        _devices.value    = emptyList()
        _sonosVolume.value = 50

        if (resumeOnPhone && ctx != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.Main) {
                        (playerToResume ?: MusicController.get(ctx)).play()
                    }
                }
            }
        }
    }
}
