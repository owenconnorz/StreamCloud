package com.streamcloud.app.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object MoviePlayerSession {

    private val _sources = MutableStateFlow<List<PlayerSource>>(emptyList())
    val sourcesFlow: StateFlow<List<PlayerSource>> = _sources.asStateFlow()
    val sources: List<PlayerSource> get() = _sources.value

    private val _sourceScanning = MutableStateFlow(false)
    val sourceScanningFlow: StateFlow<Boolean> = _sourceScanning.asStateFlow()

    private val _sourceErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val sourceErrorsFlow: StateFlow<Map<String, String>> = _sourceErrors.asStateFlow()
    val sourceErrors: Map<String, String> get() = _sourceErrors.value

    private val _addonSubtitles = MutableStateFlow<List<AddonSubtitle>>(emptyList())
    val addonSubtitlesFlow: StateFlow<List<AddonSubtitle>> = _addonSubtitles.asStateFlow()

    var progressKey: WatchProgressKey? = null
        private set

    var tmdbId: Long = 0L
        private set

    var mediaType: String = "movie"
        private set

    // ── Series / binge fields ─────────────────────────────────────────────────
    var seasonNumber: Int? = null
        private set

    var episodeNumber: Int? = null
        private set

    var episodeTitle: String? = null
        private set

    var pauseOverlayMetadata: PlayerPauseOverlayMetadata? = null
        private set

    private val _bingeEpisodes = MutableStateFlow<List<BingeEpisode>>(emptyList())
    val bingeEpisodesFlow: StateFlow<List<BingeEpisode>> = _bingeEpisodes.asStateFlow()
    val bingeEpisodes: List<BingeEpisode> get() = _bingeEpisodes.value

    var currentBingeIndex: Int = -1
        private set

    private var autoDiscoverSourcesOnStart: Boolean = false

    // ─────────────────────────────────────────────────────────────────────────

    fun set(
        newSources: List<PlayerSource>,
        progressKey: WatchProgressKey? = null,
        tmdbId: Long = 0L,
        mediaType: String = "movie",
        seasonNumber: Int? = progressKey?.seasonNumber,
        episodeNumber: Int? = progressKey?.episodeNumber,
        episodeTitle: String? = progressKey?.episodeTitle,
        pauseOverlayMetadata: PlayerPauseOverlayMetadata? = null,
        bingeEpisodes: List<BingeEpisode> = emptyList(),
        currentBingeIndex: Int = -1,
        autoDiscoverSourcesOnStart: Boolean = false,
    ) {
        _sources.value = newSources
        this.progressKey = progressKey
        this.tmdbId = tmdbId
        this.mediaType = mediaType
        this.seasonNumber = seasonNumber
        this.episodeNumber = episodeNumber
        this.episodeTitle = episodeTitle
        this.pauseOverlayMetadata = pauseOverlayMetadata
        this.autoDiscoverSourcesOnStart = autoDiscoverSourcesOnStart
        _bingeEpisodes.value = bingeEpisodes
        this.currentBingeIndex = currentBingeIndex
        _sourceScanning.value = false
        _sourceErrors.value = emptyMap()
        _addonSubtitles.value = emptyList()
    }

    fun consumeAutoDiscoverSourcesOnStart(): Boolean {
        val shouldDiscover = autoDiscoverSourcesOnStart
        autoDiscoverSourcesOnStart = false
        return shouldDiscover
    }

    fun setSourceScanning(scanning: Boolean) { _sourceScanning.value = scanning }

    fun setSourceError(addonName: String, error: String) {
        _sourceErrors.value = _sourceErrors.value + (addonName to error)
    }

    fun clearSourceError(addonName: String) {
        _sourceErrors.value = _sourceErrors.value - addonName
    }

    fun setAddonSubtitles(subtitles: List<AddonSubtitle>) {
        _addonSubtitles.value = subtitles
    }

    fun prioritizeSource(source: PlayerSource) {
        _sources.value = prioritizeSelectedProviderSource(_sources.value, source)
    }

    fun mergeSources(
        additionalSources: List<PlayerSource>,
        extractorPriorityOrder: List<String> = emptyList(),
    ) {
        if (additionalSources.isEmpty()) return
        val existing = _sources.value
        val existingIds = existing.mapTo(HashSet()) { it.id }
        val genuinelyNew = additionalSources.filter { it.id !in existingIds }
        if (genuinelyNew.isEmpty()) return
        // Existing sources are already ordered by provider priority; quality-sorting the
        // merged list here would silently undo that order for playback-error fallbacks. Only
        // reorder links within each provider so late preferred extractors precede their backups.
        _sources.value = prioritizeExtractorSourcesWithinProviders(
            existing + genuinelyNew,
            extractorPriorityOrder,
        )
    }

    fun clear() {
        _sources.value = emptyList()
        _sourceScanning.value = false
        _sourceErrors.value = emptyMap()
        _addonSubtitles.value = emptyList()
        progressKey = null
        tmdbId = 0L
        mediaType = "movie"
        seasonNumber = null
        episodeNumber = null
        episodeTitle = null
        pauseOverlayMetadata = null
        autoDiscoverSourcesOnStart = false
        _bingeEpisodes.value = emptyList()
        currentBingeIndex = -1
    }
}

// ── Data classes ──────────────────────────────────────────────────────────────

data class WatchProgressKey(
    val tmdbId: Long,
    val title: String,
    val posterUrl: String?,
    val mediaType: String,
    val sourceRoute: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val showTitle: String? = null,
    val episodeTitle: String? = null,
)

internal fun sourceSelectionRoute(
    mediaType: String,
    season: Int? = null,
    episode: Int? = null,
): String = listOf(
    "sources:$mediaType",
    season?.toString().orEmpty(),
    episode?.toString().orEmpty(),
).joinToString("|||")

data class BingeEpisode(
    val tmdbId: Long,
    val title: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val posterUrl: String? = null,
    val episodeTitle: String? = null,
    val progressKey: WatchProgressKey? = null,
    val overview: String? = null,
)

data class PlayerPauseOverlayMetadata(
    val displayTitle: String? = null,
    val overview: String? = null,
    val backdropUrl: String? = null,
    val titleLogoUrl: String? = null,
    val episodeStillUrl: String? = null,
)

data class AddonSubtitle(
    val url: String,
    val lang: String,
    val label: String,
    val addonName: String,
    val headers: Map<String, String> = emptyMap(),
)
