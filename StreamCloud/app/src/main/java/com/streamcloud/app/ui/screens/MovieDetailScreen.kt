package com.streamcloud.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.ExtractorLink
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import android.util.Log
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.buildStreamProviderPriorityEntries
import com.streamcloud.app.data.orderStreamProviderEntries
import com.streamcloud.app.data.shouldAutoPlayBestStream
import com.streamcloud.app.data.shouldPreserveFirstCloudStreamLinkOrder
import com.streamcloud.app.data.api.TmdbCastMember
import com.streamcloud.app.data.api.TmdbCredits
import com.streamcloud.app.data.api.TmdbEpisode
import com.streamcloud.app.data.api.TmdbMovie
import com.streamcloud.app.data.api.TmdbTitleLogo
import com.streamcloud.app.data.api.TmdbTvSeasonSummary
import com.streamcloud.app.data.api.TmdbVideo
import com.streamcloud.app.data.nuvio.InstalledNuvioProvider
import com.streamcloud.app.data.nuvio.NuvioStream
import com.streamcloud.app.data.plugins.InstalledPlugin
import com.streamcloud.app.data.plugins.PluginRuntime
import com.streamcloud.app.data.plugins.CloudStreamContentKind
import com.streamcloud.app.data.plugins.detectCloudStreamContentKind
import com.streamcloud.app.data.plugins.supportsPickerContent
import com.streamcloud.app.data.plugins.allowsPickerMovieApiFallback
import com.streamcloud.app.data.downloads.MovieDownloader
import com.streamcloud.app.data.library.LibraryDb
import com.streamcloud.app.data.library.WatchlistEntity
import com.streamcloud.app.ui.components.MagnetOptionsSheet
import com.streamcloud.app.ui.components.MovieArtwork
import com.streamcloud.app.data.library.WatchedMovieEntity
import com.streamcloud.app.data.stremio.InstalledStremioAddon
import com.streamcloud.app.data.stremio.StremioStream
import com.streamcloud.app.player.BingeEpisode
import com.streamcloud.app.player.PlayerPauseOverlayMetadata
import com.streamcloud.app.player.buildBingeEpisodeQueue
import com.streamcloud.app.player.LastPlaybackSourceCache
import com.streamcloud.app.player.PlayerSource
import com.streamcloud.app.player.toAddonSubtitles
import com.streamcloud.app.player.StreamCacheRepository
import com.streamcloud.app.player.WatchProgressKey
import com.streamcloud.app.player.observedExtractorNamesForPriorityPicker
import com.streamcloud.app.player.sourceSelectionRoute
import com.streamcloud.app.player.prioritizeExtractorItems
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.MoviesThemeWrapper
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.ui.theme.tvFocusBorder
import com.streamcloud.app.ui.theme.tvFocusGroup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovieDetailScreen(
    movieId: Long,
    mediaType: String = "movie",
    onBack: () -> Unit,
    onPlay: (
        initialUrl: String,
        title: String,
        sources: List<PlayerSource>,
        progressKey: WatchProgressKey,
        bingeEpisodes: List<BingeEpisode>,
        currentBingeIndex: Int,
        pauseOverlayMetadata: PlayerPauseOverlayMetadata,
        continueSourceDiscovery: Boolean,
    ) -> Unit,
    onOpenCsPluginForMovie: (internalName: String, title: String) -> Unit = { _, _ -> },
    onMovieClick: (Long) -> Unit = {},
    onTvClick: (Long) -> Unit = {},
    onPersonClick: (Long, String) -> Unit = { _, _ -> },
    openSourcePickerOnStart: Boolean = false,
    initialPickerSeason: Int? = null,
    initialPickerEpisode: Int? = null,
    autoPlayResumeOnStart: Boolean = false,
    tvNavDownFocusHandoffVersion: Int = 0,
) {
    val context = LocalContext.current
    val sl = remember { ServiceLocator.get(context) }
    val scope = rememberCoroutineScope()
    val activeProfile by sl.profiles.activeProfile.collectAsState(initial = null)
    val nuvioUserId by sl.settings.nuvioUserId.collectAsState(initial = "")
    val profileId = activeProfile?.id ?: "default"
    val storageScopeKey = "$nuvioUserId:$profileId"
    val libraryDb = remember(storageScopeKey) {
        LibraryDb.getForProfile(
            context.applicationContext,
            profileId,
            nuvioUserId,
        )
    }
    val appColorPalette by sl.settings.colorPalette.collectAsState(initial = "modern_blue")
    val autoplayBestStream by sl.settings.autoplayBestStream.collectAsState(initial = false)

    var movie by remember { mutableStateOf<TmdbMovie?>(null) }
    var watchlistPickerEntry by remember { mutableStateOf<WatchlistEntity?>(null) }
    var videos by remember { mutableStateOf<List<TmdbVideo>>(emptyList()) }
    var imdbId by remember { mutableStateOf<String?>(null) }
    var credits by remember { mutableStateOf<TmdbCredits?>(null) }
    var similar by remember { mutableStateOf<List<TmdbMovie>>(emptyList()) }
    var certification by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var overviewExpanded by remember { mutableStateOf(false) }
    var trailerTypeFilter by remember { mutableStateOf("Trailer") }
    var titleLogoUrl by remember(movieId, mediaType) { mutableStateOf<String?>(null) }

    val installedAddons by sl.stremio.addons.collectAsState(initial = emptyList())
    val installedNuvio by sl.nuvio.installed.collectAsState(initial = emptyList())
    val installedCsPlugins by sl.plugins.installed.collectAsState(initial = emptyList())
    val savedProviderOrder by produceState<List<String>?>(null, sl.settings.streamProviderPriorityOrder) {
        sl.settings.streamProviderPriorityOrder.collect { value = it }
    }
    val savedExtractorPriorityOrder by sl.settings.streamExtractorPriorityOrder.collectAsState(initial = emptyList())
    val watchlistDao = remember(storageScopeKey, libraryDb) { libraryDb.watchlist() }
    val isWatchlisted by remember(movieId, storageScopeKey) {
        watchlistDao.isWatchlisted(movieId)
    }.collectAsState(initial = false)
    var resolving by remember { mutableStateOf(false) }
    var resolverMessage by remember { mutableStateOf<String?>(null) }
    var restartFromBeginning by remember(movieId, mediaType) { mutableStateOf(false) }
    var resolutionJob by remember { mutableStateOf<Job?>(null) }

    val isTv = LocalUiFormFactor.current == UiFormFactor.Tv
    val tvActionMenuFocus = remember { FocusRequester() }
    val tvActionMenuHasFocus = remember(movieId, mediaType) { mutableStateOf(false) }
    val tvPrimaryActionFocus = remember { FocusRequester() }
    val tvPrimaryActionHasFocus = remember(movieId, mediaType) { mutableStateOf(false) }
    val initialTvActionFocusApplied = remember(movieId, mediaType) { mutableStateOf(false) }
    val handledTvNavFocusHandoffVersion = remember(movieId, mediaType) {
        mutableStateOf<Int?>(null)
    }
    var showStreamPicker by remember { mutableStateOf(false) }
    var pickerForDownload by remember { mutableStateOf(false) }
    var openInitialSourcePicker by rememberSaveable(movieId, mediaType, openSourcePickerOnStart) {
        mutableStateOf(openSourcePickerOnStart)
    }
    var autoPlayResumePending by rememberSaveable(
        movieId,
        mediaType,
        openSourcePickerOnStart,
        autoPlayResumeOnStart,
    ) {
        mutableStateOf(openSourcePickerOnStart && autoPlayResumeOnStart)
    }
    var showDownloadEpisodePicker by remember { mutableStateOf(false) }
    var pickerSeason by remember { mutableStateOf<Int?>(null) }
    var pickerEpisode by remember { mutableStateOf<Int?>(null) }
    var pickerEpTitle by remember { mutableStateOf<String?>(null) }

    var tvSeasons by remember { mutableStateOf<List<TmdbTvSeasonSummary>>(emptyList()) }
    var selectedSeason by remember { mutableStateOf<Int?>(null) }
    var seasonSelectedByUser by remember(movieId, mediaType) { mutableStateOf(false) }
    var tvEpisodes by remember { mutableStateOf<List<TmdbEpisode>>(emptyList()) }
    var loadingEpisodes by remember { mutableStateOf(false) }

    var csPickerPlugin by remember { mutableStateOf<InstalledPlugin?>(null) }
    var csPickerSources by remember { mutableStateOf<List<ExtractorLink>>(emptyList()) }
    var csPickerSubs by remember { mutableStateOf<List<SubtitleFile>>(emptyList()) }
    var csPickerLoading by remember { mutableStateOf(false) }
    var csPickerError by remember { mutableStateOf<String?>(null) }
    var csPickerSelSource by remember { mutableStateOf<ExtractorLink?>(null) }
    var csPickerSelSub by remember { mutableStateOf<SubtitleFile?>(null) }
    var csPickerDetailUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(movieId, mediaType) {
        imdbId = null; movie = null; credits = null; similar = emptyList()
        videos = emptyList(); certification = null; overviewExpanded = false
        tvSeasons = emptyList(); selectedSeason = null; tvEpisodes = emptyList()
        loadingEpisodes = false; error = null

        try {
            val movieJob = async {
                if (mediaType == "tv") sl.tmdb.tvDetails(movieId, sl.tmdbApiKey)
                else sl.tmdb.details(movieId, sl.tmdbApiKey)
            }
            val videosJob = async {
                runCatching {
                    if (mediaType == "tv") sl.tmdb.tvVideos(movieId, sl.tmdbApiKey).results
                    else sl.tmdb.videos(movieId, sl.tmdbApiKey).results
                }.getOrDefault(emptyList())
            }
            val imdbJob = async {
                runCatching {
                    if (mediaType == "tv") sl.tmdb.tvExternalIds(movieId, sl.tmdbApiKey).imdbId
                    else sl.tmdb.externalIds(movieId, sl.tmdbApiKey).imdbId
                }.getOrNull()
            }
            val creditsJob = async {
                runCatching {
                    if (mediaType == "tv") sl.tmdb.tvCredits(movieId, sl.tmdbApiKey)
                    else sl.tmdb.movieCredits(movieId, sl.tmdbApiKey)
                }.getOrNull()
            }
            val similarJob = async {
                runCatching {
                    if (mediaType == "tv") sl.tmdb.tvSimilar(movieId, sl.tmdbApiKey).results
                    else sl.tmdb.movieSimilar(movieId, sl.tmdbApiKey).results
                }.getOrDefault(emptyList())
            }
            val certJob = async {
                runCatching {
                    if (mediaType == "tv") {
                        sl.tmdb.tvContentRatings(movieId, sl.tmdbApiKey).results
                            .firstOrNull { it.country == "US" }?.rating?.takeIf { it.isNotBlank() }
                    } else {
                        val rdResult = sl.tmdb.movieReleaseDates(movieId, sl.tmdbApiKey).results
                            .firstOrNull { it.country == "US" }
                        rdResult?.releaseDates
                            ?.filter { it.certification.isNotBlank() }
                            ?.maxByOrNull { it.type }
                            ?.certification
                    }
                }.getOrNull()
            }

            val tmdbMovie = movieJob.await()
            movie = tmdbMovie
            videos = videosJob.await()
            imdbId = imdbJob.await()
            credits = creditsJob.await()
            similar = similarJob.await().take(12)
            certification = certJob.await()

            if (mediaType == "tv") {
                val seasons = tmdbMovie.seasons.filter { it.seasonNumber > 0 }
                tvSeasons = seasons
                if (seasons.isNotEmpty() && selectedSeason == null) {
                    selectedSeason = initialPickerSeason
                        ?.takeIf { requested -> seasons.any { it.seasonNumber == requested } }
                        ?: seasons.first().seasonNumber
                }
            }
        } catch (e: Exception) {
            error = "Failed to load: ${e.message}"
        }
    }

    LaunchedEffect(
        movie,
        savedProviderOrder,
        installedAddons,
        installedNuvio,
        installedCsPlugins,
        openSourcePickerOnStart,
    ) {
        val currentMovie = movie ?: return@LaunchedEffect
        val savedOrder = savedProviderOrder ?: return@LaunchedEffect
        if (showStreamPicker || openSourcePickerOnStart) return@LaunchedEffect

        val contentKind = detectCloudStreamContentKind(
            mediaType = mediaType,
            isAdult = currentMovie.adult,
            genreIds = currentMovie.genreIds,
            genreNames = currentMovie.genres.map { it.name },
            originalLanguage = currentMovie.originalLanguage,
            originCountries = currentMovie.originCountry,
            title = currentMovie.displayTitle,
        )
        val eligiblePlugins = installedCsPlugins.filter { it.supportsPickerContent(contentKind) }
        val entries = buildStreamProviderPriorityEntries(
            installedAddons,
            installedNuvio,
            eligiblePlugins,
        )
        val firstProvider = orderStreamProviderEntries(entries, savedOrder).firstOrNull()
            ?: return@LaunchedEffect
        if (!firstProvider.key.startsWith("cs:")) return@LaunchedEffect

        val plugin = eligiblePlugins.firstOrNull {
            "cs:${it.internalName}" == firstProvider.key
        } ?: return@LaunchedEffect
        withTimeoutOrNull(12_000L) {
            val allowMovieApiFallback =
                contentKind == CloudStreamContentKind.MOVIE &&
                    plugin.allowsPickerMovieApiFallback()
            val matches = PluginRuntime.searchWithApi(
                context = context.applicationContext,
                filePath = plugin.filePath,
                query = currentMovie.displayTitle,
                contentKind = contentKind,
                allowMovieApiFallback = allowMovieApiFallback,
            )
            val year = (currentMovie.releaseDate ?: currentMovie.firstAirDate)
                ?.substringBefore('-')
                ?.toIntOrNull()
            val best = pickerBestMatch(matches, currentMovie.displayTitle, year, contentKind)
                ?: return@withTimeoutOrNull
            PluginRuntime.loadDetail(
                context = context.applicationContext,
                filePath = plugin.filePath,
                url = best.response.url,
                preferredApi = best.api,
            )
        }
    }

    LaunchedEffect(movieId, mediaType) {
        titleLogoUrl = runCatching {
            sl.tmdb.images(
                if (mediaType == "tv") "tv" else "movie",
                movieId,
                sl.tmdbApiKey,
            ).logos.sortedWith(
                compareBy<TmdbTitleLogo> {
                    when {
                        it.language?.equals("en", ignoreCase = true) == true -> 0
                        it.language == null -> 1
                        else -> 2
                    }
                }.thenByDescending { it.voteAverage }
                    .thenByDescending { it.width },
            ).firstNotNullOfOrNull { it.imageUrl }
        }.getOrNull()
    }

    LaunchedEffect(movieId, mediaType, selectedSeason) {
        val s = selectedSeason ?: return@LaunchedEffect
        if (mediaType != "tv") return@LaunchedEffect
        loadingEpisodes = true
        tvEpisodes = runCatching {
            sl.tmdb.tvSeasonDetail(movieId, s, sl.tmdbApiKey).episodes
        }.getOrDefault(emptyList())
        loadingEpisodes = false
    }

    val watchedDao = remember(storageScopeKey, libraryDb) { libraryDb.watchedMovies() }
    val isWatched by remember(movieId, storageScopeKey) {
        watchedDao.isWatched(movieId)
    }.collectAsState(initial = false)
    val watchedEpisodeDao = remember(storageScopeKey, libraryDb) {
        libraryDb.watchedEpisodes()
    }
    val watchedEpisodes by remember(movieId, storageScopeKey) {
        watchedEpisodeDao.forShow(movieId)
    }.collectAsState(initial = emptyList())
    val watchedEpisodeKeys = remember(watchedEpisodes) {
        watchedEpisodes.map { it.seasonNumber to it.episodeNumber }.toSet()
    }
    val watchProgressDao = remember(storageScopeKey, libraryDb) { libraryDb.watchProgress() }
    val inProgressEpisode by remember(movieId, mediaType, storageScopeKey) {
        watchProgressDao.latestInProgressEpisode(movieId, mediaType)
    }
        .collectAsState(initial = null)
    val inProgressMovie by remember(movieId, mediaType, storageScopeKey) {
        watchProgressDao.observeByKey(movieId, mediaType, seasonNumber = 0, episodeNumber = 0)
    }
        .collectAsState(initial = null)
    val hasRestartPoint = if (mediaType == "tv") {
        inProgressEpisode != null
    } else {
        inProgressMovie?.positionMs?.let { it > 5_000L } == true
    }
    val episodePlaybackTarget = remember(
        inProgressEpisode,
        watchedEpisodes,
        tvSeasons,
        selectedSeason,
        seasonSelectedByUser,
    ) {
        chooseEpisodePlaybackTarget(
            inProgressEpisode = inProgressEpisode,
            watchedEpisodes = watchedEpisodes,
            seasons = tvSeasons,
            selectedSeason = selectedSeason,
            seasonSelectedByUser = seasonSelectedByUser,
        )
    }

    val addonCount = installedAddons.size + installedNuvio.size + installedCsPlugins.size
    val playEnabled = imdbId != null && addonCount > 0 && !resolving
    val primaryTvActionEnabled =
        playEnabled && (mediaType != "tv" || episodePlaybackTarget != null)
    LaunchedEffect(
        isTv,
        movie != null,
        primaryTvActionEnabled,
        openSourcePickerOnStart,
        tvNavDownFocusHandoffVersion,
    ) {
        if (!isTv || movie == null || openSourcePickerOnStart) {
            return@LaunchedEffect
        }

        val isNewNavFocusHandoff =
            handledTvNavFocusHandoffVersion.value != tvNavDownFocusHandoffVersion
        if (
            initialTvActionFocusApplied.value &&
            !isNewNavFocusHandoff &&
            (!primaryTvActionEnabled || tvPrimaryActionHasFocus.value)
        ) {
            return@LaunchedEffect
        }

        // Wait for the opening D-pad Select/OK key-up to finish before focusing
        // the primary Play/Resume button, preventing accidental autoplay on entry.
        if (!initialTvActionFocusApplied.value) {
            delay(450L)
        } else if (!primaryTvActionEnabled) {
            delay(400L)
        }
        val focusPlayAction = primaryTvActionEnabled
        repeat(30) {
            runCatching {
                if (focusPlayAction) tvPrimaryActionFocus.requestFocus()
                else tvActionMenuFocus.requestFocus()
            }
            delay(80L)
            val targetHasFocus = if (focusPlayAction) {
                tvPrimaryActionHasFocus.value
            } else {
                tvActionMenuHasFocus.value
            }
            if (targetHasFocus) {
                initialTvActionFocusApplied.value = true
                handledTvNavFocusHandoffVersion.value = tvNavDownFocusHandoffVersion
                return@LaunchedEffect
            }
        }
    }

    LaunchedEffect(
        movieId,
        mediaType,
        episodePlaybackTarget?.seasonNumber,
        tvSeasons,
        seasonSelectedByUser,
        initialPickerSeason,
    ) {
        val targetSeason = episodePlaybackTarget?.seasonNumber ?: return@LaunchedEffect
        if (
            mediaType == "tv" &&
            initialPickerSeason == null &&
            !seasonSelectedByUser &&
            tvSeasons.any { it.seasonNumber == targetSeason }
        ) {
            selectedSeason = targetSeason
        }
    }

    suspend fun resetSavedResumePosition(progressKey: WatchProgressKey) {
        val saved = watchProgressDao.byKey(
            progressKey.tmdbId,
            progressKey.mediaType,
            progressKey.seasonNumber ?: 0,
            progressKey.episodeNumber ?: 0,
        )
        if (saved != null) {
            watchProgressDao.upsert(
                saved.copy(positionMs = 0L, updatedAt = System.currentTimeMillis()),
            )
            com.streamcloud.app.data.nuvio.NuvioAutoSync.request(context.applicationContext)
        }
    }

    fun bingePlaybackSelection(progressKey: WatchProgressKey) =
        buildBingeEpisodeQueue(
            tmdbId = movieId,
            showTitle = movie?.displayTitle.orEmpty(),
            fallbackPosterUrl = movie?.posterUrl ?: movie?.backdropUrl,
            currentSeason = progressKey.seasonNumber,
            currentEpisode = progressKey.episodeNumber,
            seasonSummaries = tvSeasons,
            episodeDetails = tvEpisodes,
        )

    fun pauseOverlayMetadataFor(progressKey: WatchProgressKey): PlayerPauseOverlayMetadata {
        val loadedMovie = movie
        val episode = if (mediaType == "tv") {
            tvEpisodes.firstOrNull {
                it.seasonNumber == progressKey.seasonNumber &&
                    it.episodeNumber == progressKey.episodeNumber
            }
        } else {
            null
        }
        return PlayerPauseOverlayMetadata(
            displayTitle = loadedMovie?.displayTitle
                ?: progressKey.showTitle
                ?: progressKey.title,
            overview = episode?.overview?.takeIf { it.isNotBlank() }
                ?: loadedMovie?.overview?.takeIf { it.isNotBlank() },
            backdropUrl = loadedMovie?.backdropUrl ?: loadedMovie?.posterUrl,
            titleLogoUrl = titleLogoUrl,
            episodeStillUrl = episode?.stillUrl,
        )
    }

    suspend fun tryResumeCachedSource(
        season: Int?,
        episode: Int?,
        episodeTitle: String?,
    ): Boolean {
        val loadedMovie = movie ?: return false
        val resumeTitle = buildString {
            append(loadedMovie.displayTitle)
            if (mediaType == "tv" && season != null && episode != null) {
                append(" S${season}E${episode}")
                episodeTitle?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
            }
        }
        val baseProgressKey = WatchProgressKey(
            tmdbId = movieId,
            title = resumeTitle,
            posterUrl = loadedMovie.posterUrl ?: loadedMovie.backdropUrl,
            mediaType = mediaType,
            sourceRoute = sourceSelectionRoute(mediaType, season, episode),
            seasonNumber = season,
            episodeNumber = episode,
            showTitle = loadedMovie.displayTitle.takeIf { mediaType == "tv" },
            episodeTitle = episodeTitle,
        )
        val cachedSource = withContext(Dispatchers.IO) {
            runCatching {
                LastPlaybackSourceCache.get(context.applicationContext, baseProgressKey)
            }.getOrNull()
        } ?: return false

        val progressKey = baseProgressKey.copy(
            sourceRoute = cachedSource.sourceRoute ?: baseProgressKey.sourceRoute,
        )
        val bingeSelection = bingePlaybackSelection(progressKey)
        autoPlayResumePending = false
        showStreamPicker = false
        onPlay(
            cachedSource.url,
            resumeTitle,
            listOf(cachedSource),
            progressKey,
            bingeSelection.episodes,
            bingeSelection.currentIndex,
            pauseOverlayMetadataFor(progressKey),
            true,
        )
        return true
    }

    fun playMovie(restart: Boolean = false, autoPlayResume: Boolean = false) {
        imdbId ?: run { resolverMessage = "Loading IMDB id… try again in a second."; return }
        if (installedAddons.isEmpty() && installedNuvio.isEmpty() && installedCsPlugins.isEmpty()) {
            resolverMessage = "No Stremio addons, Nuvio providers or CloudStream plugins installed."
            return
        }
        autoPlayResumePending = autoPlayResume && !restart
        restartFromBeginning = restart
        resolverMessage = null
        pickerForDownload = false
        pickerSeason = null
        pickerEpisode = null
        pickerEpTitle = null
        if (autoPlayResumePending) {
            showStreamPicker = false
            scope.launch {
                if (!tryResumeCachedSource(null, null, null) && autoPlayResumePending) {
                    showStreamPicker = true
                }
            }
        } else {
            showStreamPicker = true
        }
    }

    fun playEpisode(
        seasonNum: Int,
        episodeNum: Int,
        episodeTitle: String?,
        restart: Boolean = false,
        autoPlayResume: Boolean = false,
    ) {
        imdbId ?: run { resolverMessage = "Loading IMDB id… try again in a second."; return }
        if (installedAddons.isEmpty() && installedNuvio.isEmpty() && installedCsPlugins.isEmpty()) {
            resolverMessage = "No Stremio addons, Nuvio providers or CloudStream plugins installed."
            return
        }
        autoPlayResumePending = autoPlayResume && !restart
        restartFromBeginning = restart
        pickerForDownload = false
        pickerSeason = seasonNum
        pickerEpisode = episodeNum
        pickerEpTitle = episodeTitle
        if (autoPlayResumePending) {
            showStreamPicker = false
            scope.launch {
                if (
                    !tryResumeCachedSource(seasonNum, episodeNum, episodeTitle) &&
                    autoPlayResumePending
                ) {
                    showStreamPicker = true
                }
            }
        } else {
            showStreamPicker = true
        }
    }

    LaunchedEffect(movieId, mediaType, movie, autoPlayResumeOnStart) {
        if (movie == null || !openInitialSourcePicker) return@LaunchedEffect

        // Consume this route argument before starting playback. Returning from the player
        // should restore details without repeating the same Continue Watching request.
        openInitialSourcePicker = false
        pickerSeason = initialPickerSeason
        pickerEpisode = initialPickerEpisode
        pickerEpTitle = null
        pickerForDownload = false

        if (
            autoPlayResumeOnStart &&
            tryResumeCachedSource(initialPickerSeason, initialPickerEpisode, null)
        ) {
            return@LaunchedEffect
        }
        showStreamPicker = true
    }

    fun toggleWatched() {
        val m = movie ?: return
        scope.launch {
            if (isWatched) {
                com.streamcloud.app.data.nuvio.NuvioAutoSync.recordWatchedItemDelete(
                    context = context.applicationContext,
                    tmdbId = movieId,
                    userId = nuvioUserId,
                    localProfileId = profileId,
                )
                watchedDao.unmark(movieId)
            } else {
                com.streamcloud.app.data.nuvio.NuvioAutoSync.recordWatchedItemAddition(
                    context = context.applicationContext,
                    tmdbId = movieId,
                    userId = nuvioUserId,
                    localProfileId = profileId,
                )
                watchedDao.mark(
                    WatchedMovieEntity(
                        tmdbId = movieId, title = m.displayTitle,
                        posterUrl = m.posterUrl, mediaType = mediaType,
                    ),
                )
                watchProgressDao.getAllEntries()
                    .filter { it.tmdbId == movieId && it.mediaType == mediaType }
                    .forEach { entry ->
                        com.streamcloud.app.data.nuvio.NuvioAutoSync.recordWatchProgressDelete(
                            context = context.applicationContext,
                            tmdbId = entry.tmdbId,
                            mediaType = entry.mediaType,
                            seasonNumber = entry.seasonNumber,
                            episodeNumber = entry.episodeNumber,
                            userId = nuvioUserId,
                            localProfileId = profileId,
                        )
                        watchProgressDao.removeKey(
                            entry.tmdbId,
                            entry.mediaType,
                            entry.seasonNumber,
                            entry.episodeNumber,
                        )
                    }
            }
            com.streamcloud.app.data.nuvio.NuvioAutoSync.request(context.applicationContext)
        }
    }

    fun openCsSourcePicker(plugin: InstalledPlugin) {
        val title = movie?.displayTitle ?: return
        val year = movie?.year()
        csPickerPlugin = plugin; csPickerSources = emptyList(); csPickerSubs = emptyList()
        csPickerDetailUrl = null
        csPickerSelSource = null; csPickerSelSub = null; csPickerError = null; csPickerLoading = true
        scope.launch {
            try {
                val results = runCatching { PluginRuntime.search(context, plugin.filePath, title) }.getOrDefault(emptyList())
                val best = pickBestMatch(results, title, year)
                if (best == null) { csPickerError = "No results found for \"$title\" in ${plugin.name}."; return@launch }
                csPickerDetailUrl = best.url
                val detail = runCatching { PluginRuntime.loadDetail(context, plugin.filePath, best.url) }.getOrNull()
                val dataStr = when (detail) {
                    is MovieLoadResponse -> detail.dataUrl
                    is LiveStreamLoadResponse -> detail.dataUrl
                    is TvSeriesLoadResponse -> detail.episodes.singleOrNull()?.data
                    is AnimeLoadResponse -> detail.episodes.values.flatten().singleOrNull()?.data
                    else -> null
                } ?: run { csPickerError = "Could not load details from ${plugin.name}."; return@launch }
                val prioritizeFirstLink = shouldPreserveFirstCloudStreamLinkOrder(
                    "cs:${plugin.internalName}",
                    plugin.name,
                )
                val (links, subs) = runCatching {
                    PluginRuntime.loadLinks(
                        context,
                        plugin.filePath,
                        dataStr,
                        prioritizeFirstLink = prioritizeFirstLink,
                    )
                }
                    .getOrElse { emptyList<ExtractorLink>() to emptyList<SubtitleFile>() }
                if (links.isEmpty()) { csPickerError = "No streams found for \"$title\" in ${plugin.name}."; return@launch }
                val qualityOrderedLinks = if (prioritizeFirstLink) links else links.sortedByDescending { it.quality }
                val observedNames = qualityOrderedLinks
                    .toCsPlayerSources(
                        pluginDisplayName = plugin.name,
                        pluginInternalName = plugin.internalName,
                        resultUrl = csPickerDetailUrl,
                        resultName = title,
                    )
                    .observedExtractorNamesForPriorityPicker()
                if (observedNames.isNotEmpty()) {
                    try {
                        sl.settings.rememberObservedStreamExtractorNames(observedNames)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w("MovieDetailScreen", "Could not save observed extractor names", error)
                    }
                }
                csPickerSources = prioritizeExtractorItems(
                    qualityOrderedLinks,
                    savedExtractorPriorityOrder,
                ) { link -> link.source.takeIf { it.isNotBlank() } ?: link.name }
                csPickerSubs = subs
                csPickerSelSource = csPickerSources.first()
            } catch (e: Throwable) {
                csPickerError = "Error: ${e.message}"
            } finally {
                csPickerLoading = false
            }
        }
    }

    var actionsExpanded by remember { mutableStateOf(false) }
    var magnetSource by remember { mutableStateOf<PlayerSource?>(null) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    val downloadDao = remember(storageScopeKey, libraryDb) { libraryDb.movieDownloads() }
    val downloadEntry by downloadDao.watchById(movieId).collectAsState(initial = null)
    val downloadProgressMap by MovieDownloader.progressFlow.collectAsState(initial = emptyMap())
    val downloadProgress = downloadProgressMap[movieId]

    fun openEpisodeDownloadPicker(seasonNum: Int, episodeNum: Int, episodeTitle: String?) {
        imdbId ?: run {
            resolverMessage = "Loading IMDB id… try again in a second."
            return
        }
        if (installedAddons.isEmpty() && installedNuvio.isEmpty() && installedCsPlugins.isEmpty()) {
            resolverMessage = "No Stremio addons, Nuvio providers or CloudStream plugins installed."
            return
        }
        val requestedTitle = episodeDownloadTitle(
            showTitle = movie?.displayTitle ?: "TV episode",
            season = seasonNum,
            episode = episodeNum,
        )
        tvDownloadConflictMessage(
            existingTitle = downloadEntry?.title,
            existingStatus = downloadEntry?.status,
            hasActiveDownload = downloadProgress != null,
            requestedTitle = requestedTitle,
        )?.let { message ->
            downloadError = message
            return
        }
        resolverMessage = null
        pickerForDownload = true
        pickerSeason = seasonNum; pickerEpisode = episodeNum; pickerEpTitle = episodeTitle
        showStreamPicker = true
    }

    fun downloadSource(source: PlayerSource) {
        if (mediaType == "tv") {
            val season = pickerSeason
            val episode = pickerEpisode
            if (season == null || episode == null) {
                downloadError = "Choose a TV episode before selecting a download source."
                return
            }
            tvDownloadConflictMessage(
                existingTitle = downloadEntry?.title,
                existingStatus = downloadEntry?.status,
                hasActiveDownload = downloadProgress != null,
                requestedTitle = episodeDownloadTitle(
                    showTitle = movie?.displayTitle ?: "TV episode",
                    season = season,
                    episode = episode,
                ),
            )?.let { message ->
                downloadError = message
                return
            }
        }
        if (!source.isMagnet && !source.isDirectDownloadSource()) {
            downloadError = "This source is streaming-only. Choose a source with a Download button."
            return
        }
        if (source.isMagnet) {
            magnetSource = source
            return
        }
        showStreamPicker = false
        pickerForDownload = false
        val m = movie
        scope.launch {
            runCatching {
                MovieDownloader.download(
                    context = context,
                    tmdbId = movieId,
                    title = buildString {
                        append(m?.displayTitle ?: "Movie")
                        val s = pickerSeason; val e = pickerEpisode
                        if (s != null && e != null) append(" S${s}E${e}")
                    },
                    posterUrl = m?.posterUrl,
                    mediaType = mediaType,
                    url = source.url,
                    headers = source.headers,
                )
            }.onFailure { e ->
                downloadError = e.message?.takeIf { it.isNotBlank() }
                    ?: "Download failed — the source may have expired."
            }
        }
    }

    MoviesThemeWrapper(appColorPalette) {
    val detailBaseColors = MaterialTheme.colorScheme
    val detailArtworkTint = detailBaseColors.primaryContainer
    val detailBackdropShade = detailBaseColors.background
    val detailBackdropEdgeShade = detailBaseColors.background
    MaterialTheme(
        colorScheme = detailBaseColors,
    ) {
    val scrollState = rememberScrollState()
    val scrollScope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(movieId, mediaType, isTv) {
        if (isTv) scrollState.scrollTo(0)
    }
    LaunchedEffect(Unit) {
        if (!isTv) try { focusRequester.requestFocus() } catch (_: Exception) {}
    }
    // Split title and actions so mobile can place controls below the artwork.
    val detailHeader: @Composable (Boolean, Boolean) -> Unit = { showTitle, showActions ->
        if (showTitle) {
        if (!isTv && !titleLogoUrl.isNullOrBlank()) {
            AsyncImage(
                model = titleLogoUrl,
                contentDescription = movie?.displayTitle,
                alignment = Alignment.CenterStart,
                contentScale = ContentScale.Fit,
                onError = { titleLogoUrl = null },
                modifier = Modifier
                    .fillMaxWidth(if (isTv) 0.88f else 0.72f)
                    .height(if (isTv) 96.dp else 72.dp),
            )
        } else {
            Text(
                movie?.displayTitle ?: "Loading…",
                style = if (isTv) {
                    MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 36.sp,
                        lineHeight = 42.sp,
                    )
                } else {
                    MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold)
                },
                color = Color.White,
                maxLines = if (isTv) 2 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (!isTv) movie?.genres?.takeIf { it.isNotEmpty() }?.let { genres ->
            Spacer(Modifier.height(4.dp))
            Text(
                genres.joinToString(" • ") { it.name },
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.86f),
            )
        }

        }

        if (showActions) {
        Spacer(Modifier.height(16.dp))
        if (isTv) {
            Row(
                modifier = Modifier.widthIn(max = 420.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (mediaType == "tv") {
                    PlayMovieCta(
                        enabled = playEnabled && episodePlaybackTarget != null,
                        loading = resolving,
                        onClick = {
                            episodePlaybackTarget?.let { target ->
                                val episodeTitle = target.episodeTitle ?: tvEpisodes
                                    .firstOrNull {
                                        it.seasonNumber == target.seasonNumber &&
                                            it.episodeNumber == target.episodeNumber
                                    }
                                    ?.name
                                playEpisode(
                                    target.seasonNumber,
                                    target.episodeNumber,
                                    episodeTitle,
                                    autoPlayResume = target.isContinue,
                                )
                            }
                        },
                        isTv = true,
                        buttonLabel = if (episodePlaybackTarget?.isContinue == true) "Resume" else "Play",
                        modifier = Modifier
                            .widthIn(min = 132.dp, max = 184.dp)
                            .focusRequester(tvPrimaryActionFocus)
                            .onFocusChanged { tvPrimaryActionHasFocus.value = it.isFocused },
                    )
                } else {
                    PlayMovieCta(
                        enabled = playEnabled,
                        loading = resolving,
                        onClick = { playMovie() },
                        isTv = true,
                        buttonLabel = if (hasRestartPoint) "Resume" else "Play",
                        modifier = Modifier
                            .widthIn(min = 132.dp, max = 184.dp)
                            .focusRequester(tvPrimaryActionFocus)
                            .onFocusChanged { tvPrimaryActionHasFocus.value = it.isFocused },
                    )
                }
                if (hasRestartPoint) {
                    RestartPlaybackButton(
                        modifier = Modifier.size(48.dp),
                        description = if (mediaType == "tv") {
                            "Restart episode from the beginning"
                        } else {
                            "Restart movie from the beginning"
                        },
                        isTv = true,
                        onClick = {
                            if (mediaType == "tv") {
                                inProgressEpisode?.let { progress ->
                                    val episodeTitle = tvEpisodes
                                        .firstOrNull {
                                            it.seasonNumber == progress.seasonNumber &&
                                                it.episodeNumber == progress.episodeNumber
                                        }
                                        ?.name
                                    playEpisode(
                                        progress.seasonNumber,
                                        progress.episodeNumber,
                                        episodeTitle,
                                        restart = true,
                                    )
                                }
                            } else {
                                playMovie(restart = true)
                            }
                        },
                    )
                }
                TvDetailWatchedLibraryMenu(
                    isWatched = isWatched,
                    isWatchlisted = isWatchlisted,
                    focusRequester = tvActionMenuFocus,
                    onFocused = { tvActionMenuHasFocus.value = it },
                    onToggleWatched = { toggleWatched() },
                    onOpenWatchlists = {
                        movie?.let { item ->
                            watchlistPickerEntry = WatchlistEntity(
                                tmdbId = movieId,
                                title = item.displayTitle,
                                posterUrl = item.posterUrl,
                                mediaType = mediaType,
                            )
                        }
                    },
                )
            }
        } else if (mediaType == "tv") {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        episodePlaybackTarget?.let { target ->
                            val episodeTitle = target.episodeTitle ?: tvEpisodes
                                .firstOrNull {
                                    it.seasonNumber == target.seasonNumber &&
                                        it.episodeNumber == target.episodeNumber
                                }
                                ?.name
                            playEpisode(
                                target.seasonNumber,
                                target.episodeNumber,
                                episodeTitle,
                                autoPlayResume = target.isContinue,
                            )
                        } ?: run { resolverMessage = "Episodes are not available yet." }
                    },
                    enabled = playEnabled && episodePlaybackTarget != null,
                    modifier = (if (isTv) Modifier else Modifier.weight(1f))
                        .height(if (isTv) 44.dp else 52.dp)
                        .tvFocusBorder(RoundedCornerShape(50))
                        .semantics {
                            contentDescription = episodePlaybackTarget?.buttonLabel
                                ?: "Loading episode"
                        },
                    shape = RoundedCornerShape(50),
                    contentPadding = if (isTv) {
                        ButtonDefaults.ContentPadding
                    } else {
                        PaddingValues(horizontal = 7.dp, vertical = 0.dp)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (episodePlaybackTarget?.isContinue == true) {
                            Color.Black.copy(alpha = 0.52f)
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        contentColor = if (episodePlaybackTarget?.isContinue == true) {
                            Color.White
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        },
                        disabledContainerColor = if (episodePlaybackTarget?.isContinue == true) {
                            Color.Black.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        disabledContentColor = if (episodePlaybackTarget?.isContinue == true) {
                            Color.White.copy(alpha = 0.62f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ),
                ) {
                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(if (isTv) 6.dp else 4.dp))
                    Text(
                        text = episodePlaybackTarget?.let { target ->
                            if (isTv) target.buttonLabel
                            else if (target.isContinue) "Continue" else "Play"
                        } ?: "Loading…",
                        style = (if (isTv) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall)
                            .copy(fontWeight = FontWeight.Bold),
                        maxLines = if (isTv) Int.MAX_VALUE else 1,
                        softWrap = isTv,
                        overflow = if (isTv) TextOverflow.Clip else TextOverflow.Ellipsis,
                    )
                }
                if (hasRestartPoint) {
                    RestartPlaybackButton(
                        modifier = (if (isTv) Modifier else Modifier.weight(1f))
                            .height(if (isTv) 44.dp else 52.dp),
                        description = "Restart episode from the beginning",
                        isTv = isTv,
                        onClick = {
                            inProgressEpisode?.let { progress ->
                                val episodeTitle = tvEpisodes
                                    .firstOrNull {
                                        it.seasonNumber == progress.seasonNumber &&
                                            it.episodeNumber == progress.episodeNumber
                                    }
                                    ?.name
                                playEpisode(
                                    progress.seasonNumber,
                                    progress.episodeNumber,
                                    episodeTitle,
                                    restart = true,
                                )
                            }
                        },
                    )
                }
                if (isTv) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MovieActionCircle(
                            icon = if (isWatched) Icons.Default.CheckCircle else Icons.Default.Check,
                            active = isWatched,
                            description = if (isWatched) "Mark as unwatched" else "Mark as watched",
                        ) { toggleWatched() }
                    }
                } else {
                    AnimatedVisibility(
                        visible = actionsExpanded,
                        enter = fadeIn() + expandHorizontally(expandFrom = Alignment.End),
                        exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MovieActionCircle(
                                icon = if (isWatched) Icons.Default.CheckCircle else Icons.Default.Check,
                                active = isWatched,
                                description = if (isWatched) "Mark as unwatched" else "Mark as watched",
                            ) { toggleWatched() }
                        }
                    }
                    MovieActionCircle(
                        icon = if (actionsExpanded) Icons.Default.Close else Icons.Default.MoreVert,
                        active = false,
                        description = if (actionsExpanded) "Hide more actions" else "Show more actions",
                    ) { actionsExpanded = !actionsExpanded }
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(if (isTv) Modifier else Modifier.weight(1f)) {
                    PlayMovieCta(
                        enabled = playEnabled,
                        loading = resolving,
                        downloadProgress = downloadProgress,
                        onClick = { playMovie() },
                        isTv = isTv,
                        modifier = Modifier,
                    )
                }
                if (hasRestartPoint) {
                    RestartPlaybackButton(
                        modifier = (if (isTv) Modifier else Modifier.weight(1f))
                            .height(if (isTv) 44.dp else 52.dp),
                        description = "Restart movie from the beginning",
                        isTv = isTv,
                        onClick = { playMovie(restart = true) },
                    )
                }
                if (isTv) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MovieActionCircle(
                            icon = if (isWatched) Icons.Default.CheckCircle else Icons.Default.Check,
                            active = isWatched,
                            description = if (isWatched) "Mark as unwatched" else "Mark as watched",
                        ) { toggleWatched() }
                    }
                } else {
                    AnimatedVisibility(
                        visible = actionsExpanded,
                        enter = fadeIn() + expandHorizontally(expandFrom = Alignment.End),
                        exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MovieActionCircle(
                                icon = if (isWatched) Icons.Default.CheckCircle else Icons.Default.Check,
                                active = isWatched,
                                description = if (isWatched) "Mark as unwatched" else "Mark as watched",
                            ) { toggleWatched() }
                        }
                    }
                    MovieActionCircle(
                        icon = if (actionsExpanded) Icons.Default.Close else Icons.Default.MoreVert,
                        active = false,
                        description = if (actionsExpanded) "Hide more actions" else "Show more actions",
                    ) { actionsExpanded = !actionsExpanded }
                }
            }
        }

        resolverMessage?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        }

        if (showTitle && isTv) {
            movie?.let { title ->
                title.overview?.takeIf(String::isNotBlank)?.let { synopsis ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        synopsis,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                        ),
                        color = Color.White.copy(alpha = 0.90f),
                        maxLines = if (overviewExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!overviewExpanded && synopsis.length > 180) {
                        Text(
                            "Show More",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.86f),
                            modifier = Modifier.clickable { overviewExpanded = true },
                        )
                    }
                }

                val year = (title.releaseDate ?: title.firstAirDate)
                    ?.substringBefore('-')?.takeIf { it.length == 4 }
                val metadata = buildList {
                    title.genres.map { it.name }.filter(String::isNotBlank)
                        .takeIf { it.isNotEmpty() }?.let { add(it.joinToString(" • ")) }
                    year?.let(::add)
                    certification?.takeIf(String::isNotBlank)?.let(::add)
                    title.voteAverage.takeIf { it > 0 }?.let {
                        add("★ ${String.format(java.util.Locale.US, "%.1f", it)}")
                    }
                }
                if (metadata.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        metadata.joinToString("   ·   "),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                        color = Color.White.copy(alpha = 0.86f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val supportingInfo = buildList {
                    title.displayRuntime()?.let(::add)
                    if (mediaType == "tv") {
                        val seasonCount = tvSeasons.size.takeIf { it > 0 }
                            ?: title.numberOfSeasons.takeIf { it > 0 }
                        seasonCount?.let { add("$it ${if (it == 1) "Season" else "Seasons"}") }
                    }
                }
                supportingInfo.takeIf { it.isNotEmpty() }?.let { info ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        info.joinToString("   ·   "),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    if (isTv) {
        val activeProgress = if (mediaType == "tv") inProgressEpisode else inProgressMovie
        val resumeFraction = activeProgress?.let { p ->
            if (p.durationMs > 0L) (p.positionMs.toFloat() / p.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
        } ?: 0f
        val resumeMinutesLeft = activeProgress?.let { p ->
            if (p.durationMs > p.positionMs) {
                (((p.durationMs - p.positionMs) + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
            } else {
                null
            }
        }
        val resumeLabel = if (mediaType == "tv") {
            inProgressEpisode?.let { p ->
                val epTitle = episodePlaybackTarget?.episodeTitle?.takeIf { it.isNotBlank() }
                    ?: tvEpisodes.firstOrNull {
                        it.seasonNumber == p.seasonNumber && it.episodeNumber == p.episodeNumber
                    }?.name
                buildString {
                    append("S${p.seasonNumber} E${p.episodeNumber}")
                    if (!epTitle.isNullOrBlank()) append(" • $epTitle")
                }
            }
        } else {
            movie?.displayTitle
        }
        val primaryLabel = if (mediaType == "tv") {
            if (episodePlaybackTarget?.isContinue == true) "Resume" else "Play"
        } else {
            if (hasRestartPoint) "Resume" else "Play"
        }

        TvMovieDetailView(
            movie = movie,
            mediaType = mediaType,
            titleLogoUrl = titleLogoUrl,
            certification = certification,
            tvSeasons = tvSeasons,
            selectedSeason = selectedSeason,
            onSeasonSelected = {
                seasonSelectedByUser = true
                selectedSeason = it
            },
            tvEpisodes = tvEpisodes,
            loadingEpisodes = loadingEpisodes,
            watchedEpisodeKeys = watchedEpisodeKeys,
            credits = credits,
            videos = videos,
            similar = similar,
            hasRestartPoint = hasRestartPoint,
            resumeLabel = resumeLabel,
            resumeProgressFraction = resumeFraction,
            resumeMinutesLeft = resumeMinutesLeft,
            primaryActionLabel = primaryLabel,
            primaryActionEnabled = primaryTvActionEnabled,
            primaryFocusRequester = tvPrimaryActionFocus,
            actionMenuFocusRequester = tvActionMenuFocus,
            onPrimaryFocusChanged = { tvPrimaryActionHasFocus.value = it },
            isWatchlisted = isWatchlisted,
            isWatched = isWatched,
            resolverMessage = resolverMessage,
            error = error,
            onBack = onBack,
            onPlayOrResume = {
                if (mediaType == "tv") {
                    episodePlaybackTarget?.let { target ->
                        val epTitle = target.episodeTitle ?: tvEpisodes.firstOrNull {
                            it.seasonNumber == target.seasonNumber && it.episodeNumber == target.episodeNumber
                        }?.name
                        playEpisode(
                            target.seasonNumber,
                            target.episodeNumber,
                            epTitle,
                            autoPlayResume = target.isContinue,
                        )
                    }
                } else {
                    playMovie(autoPlayResume = hasRestartPoint)
                }
            },
            onRestart = {
                if (mediaType == "tv") {
                    inProgressEpisode?.let { progress ->
                        val epTitle = tvEpisodes.firstOrNull {
                            it.seasonNumber == progress.seasonNumber && it.episodeNumber == progress.episodeNumber
                        }?.name
                        playEpisode(progress.seasonNumber, progress.episodeNumber, epTitle, restart = true)
                    }
                } else {
                    playMovie(restart = true)
                }
            },
            onToggleMyList = {
                movie?.let { item ->
                    watchlistPickerEntry = WatchlistEntity(
                        tmdbId = movieId,
                        title = item.displayTitle,
                        posterUrl = item.posterUrl,
                        mediaType = mediaType,
                    )
                }
            },
            onToggleWatched = { toggleWatched() },
            onOpenSources = {
                if (mediaType == "tv") {
                    val target = episodePlaybackTarget
                    val ep = target?.let { t ->
                        tvEpisodes.firstOrNull {
                            it.seasonNumber == t.seasonNumber && it.episodeNumber == t.episodeNumber
                        }
                    } ?: tvEpisodes.firstOrNull()
                    if (ep != null) {
                        pickerSeason = ep.seasonNumber
                        pickerEpisode = ep.episodeNumber
                        pickerEpTitle = ep.name
                        pickerForDownload = false
                        showStreamPicker = true
                    }
                } else {
                    pickerSeason = null
                    pickerEpisode = null
                    pickerEpTitle = null
                    pickerForDownload = false
                    showStreamPicker = true
                }
            },
            onEpisodeSelected = { ep ->
                playEpisode(ep.seasonNumber, ep.episodeNumber, ep.name)
            },
            onPersonClick = onPersonClick,
            onMovieClick = onMovieClick,
            onTvClick = onTvClick,
        )
    } else {
    BoxWithConstraints(
        Modifier.fillMaxSize().background(detailBackdropShade)
            .focusRequester(focusRequester)
            .then(
                if (!isTv) {
                    Modifier
                        .focusable()
                        .onKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown) {
                                when (event.key) {
                                    Key.DirectionDown -> { scrollScope.launch { scrollState.scrollBy(300f) }; true }
                                    Key.DirectionUp -> { scrollScope.launch { scrollState.scrollBy(-300f) }; true }
                                    else -> false
                                }
                            } else false
                        }
                } else Modifier
            )
    ) {
        val viewportHeight = maxHeight
        val viewportWidth = maxWidth
        val compactTvHero = isTv && viewportWidth < 1000.dp
        // Keep the TV artwork full-bleed and anchor the title stack inside it;
        // a large empty top spacer pushed the old hero content off-screen.
        val artworkHeroTopClearance = if (isTv) 0.dp else 32.dp
        val artworkHeroHeight = if (isTv) {
            (viewportHeight * 0.72f).coerceIn(430.dp, 680.dp)
        } else {
            (viewportWidth * (9f / 16f)).coerceIn(220.dp, 320.dp)
        }
        // Keep the TV detail content clear of the top edge while the backdrop fills it.
        val showTvBackdropBehindClearance = isTv && !movie?.backdropUrl.isNullOrBlank()
        if (showTvBackdropBehindClearance) {
            MovieArtwork(
                primaryUrl = movie?.backdropUrl,
                contentDescription = movie?.displayTitle ?: "Movie artwork",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(artworkHeroTopClearance + artworkHeroHeight)
                    .align(Alignment.TopCenter),
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = if (isTv) {
                            arrayOf(
                                0f to detailBackdropShade.copy(alpha = 0.46f),
                                0.28f to detailBackdropShade.copy(alpha = 0.10f),
                                0.56f to Color.Transparent,
                                0.82f to detailBackdropShade.copy(alpha = 0.76f),
                                1f to detailBackdropShade,
                            )
                        } else {
                            arrayOf(
                                0f to detailArtworkTint.copy(alpha = 0.30f),
                                0.34f to detailArtworkTint.copy(alpha = 0.20f),
                                0.62f to detailArtworkTint.copy(alpha = 0.08f),
                                0.88f to Color.Black.copy(alpha = 0.72f),
                                1f to Color.Black,
                            )
                        },
                    ),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = if (isTv) {
                            arrayOf(
                                0f to detailBackdropEdgeShade.copy(alpha = 0.94f),
                                0.22f to detailBackdropEdgeShade.copy(alpha = 0.76f),
                                0.48f to detailBackdropEdgeShade.copy(alpha = 0.30f),
                                0.72f to Color.Transparent,
                                1f to Color.Transparent,
                            )
                        } else {
                            arrayOf(
                                0f to detailArtworkTint.copy(alpha = 0.20f),
                                0.14f to detailArtworkTint.copy(alpha = 0.09f),
                                0.30f to Color.Transparent,
                                0.70f to Color.Transparent,
                                0.86f to detailArtworkTint.copy(alpha = 0.09f),
                                1f to detailArtworkTint.copy(alpha = 0.20f),
                            )
                        },
                    ),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            0.66f to Color.Transparent,
                            0.84f to Color.Black.copy(alpha = 0.48f),
                            1f to Color.Black,
                        ),
                    ),
                ),
        )
        Column(
            Modifier
                .fillMaxSize()
                // Keep the phone inset outside the scroll viewport; TV artwork
                // starts at the top and places its content within the hero.
                .padding(top = artworkHeroTopClearance)
                .verticalScroll(scrollState),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(artworkHeroHeight),
            ) {
                if (!showTvBackdropBehindClearance) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colorStops = arrayOf(
                                        0f to detailArtworkTint.copy(alpha = 0.36f),
                                        0.18f to detailArtworkTint.copy(alpha = 0.20f),
                                        0.34f to Color.Transparent,
                                        0.66f to Color.Transparent,
                                        0.82f to detailArtworkTint.copy(alpha = 0.20f),
                                        1f to detailArtworkTint.copy(alpha = 0.36f),
                                    ),
                                ),
                            ),
                    )
                    MovieArtwork(
                        primaryUrl = movie?.backdropUrl,
                        fallbackUrl = movie?.posterUrl,
                        contentDescription = movie?.displayTitle ?: "Movie artwork",
                        contentScale = if (isTv) ContentScale.Crop else ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Black.copy(alpha = 0.68f), Color.Transparent),
                                ),
                            )
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.12f),
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.97f),
                                    ),
                                ),
                            ),
                    )
                }
                if (isTv) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .widthIn(max = if (compactTvHero) 620.dp else 720.dp)
                            .fillMaxWidth()
                            .padding(
                                start = if (compactTvHero) 28.dp else 64.dp,
                                end = if (compactTvHero) 24.dp else 48.dp,
                                top = 20.dp,
                                bottom = if (compactTvHero) 28.dp else 42.dp,
                            ),
                    ) {
                        detailHeader(true, true)
                    }
                } else {
                    Column(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                    ) {
                        detailHeader(true, false)
                    }
                }
            }

            // ── Main content ──────────────────────────────────────────────────
            val detailHorizontalPadding = if (isTv) 64.dp else 20.dp
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = detailHorizontalPadding),
            ) {
                if (!isTv) {
                    detailHeader(false, true)
                }
                Spacer(Modifier.height(16.dp))

                // Put series episodes directly after the hero actions, before
                // the rest of the show metadata, on both phone and TV.
                if (mediaType == "tv" && tvSeasons.isNotEmpty()) {
                    TvEpisodesSection(
                        seasons = tvSeasons,
                        selectedSeason = selectedSeason,
                        onSeasonSelected = {
                            seasonSelectedByUser = true
                            selectedSeason = it
                        },
                        loadingEpisodes = loadingEpisodes,
                        episodes = tvEpisodes,
                        watchedEpisodeKeys = watchedEpisodeKeys,
                        onEpisodeSelected = { ep ->
                            playEpisode(ep.seasonNumber, ep.episodeNumber, ep.name)
                        },
                    )
                    Spacer(Modifier.height(16.dp))
                }

                // ── Metadata row: Year · Runtime · Cert · IMDb ────────────────
                movie?.takeIf { !isTv }?.let { m ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val year = (m.releaseDate ?: m.firstAirDate)?.substringBefore('-')
                            ?.takeIf { it.length == 4 }
                        year?.let {
                            Text(
                                if (mediaType == "tv") {
                                    val endY = m.lastAirDate?.substringBefore('-')?.takeIf { it.length == 4 }
                                    val ongoing = m.status in listOf("Returning Series", "In Production", "Planned")
                                    if (endY != null && !ongoing) "$it–$endY" else "$it–"
                                } else it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        m.displayRuntime()?.let { rt ->
                            MetaDot()
                            Text(rt, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        certification?.takeIf { it.isNotBlank() }?.let { cert ->
                            MetaDot()
                            CertBadge(cert)
                        }
                        if (m.voteAverage > 0) {
                            MetaDot()
                            ImdbBadge(m.voteAverage)
                        }
                    }
                }

                // ── CS source finder (movies) ──────────────────────────────────
                val csTitle = movie?.displayTitle.orEmpty()
                if (mediaType != "tv" && installedCsPlugins.isNotEmpty() && csTitle.isNotBlank()) {
                    val safePlugins = remember(installedCsPlugins) { installedCsPlugins.filter { !it.isAdultPlugin() } }
                    if (safePlugins.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Text("Find in Source", style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            safePlugins.forEach { plugin ->
                                Box(
                                    Modifier.clip(RoundedCornerShape(50))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .clickable { openCsSourcePicker(plugin) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                ) {
                                    Text(plugin.name, style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                // ── Director / Writer / Creator ────────────────────────────────
                credits?.takeIf { !isTv || mediaType != "tv" }?.let { cr ->
                    if (mediaType == "tv") {
                        val creatorNames = movie?.createdBy?.map { it.name }?.takeIf { it.isNotEmpty() }
                            ?: cr.crew.filter {
                                it.job?.lowercase() in listOf("creator", "executive producer")
                            }.distinctBy { it.name }.take(3).map { it.name }
                        if (creatorNames.isNotEmpty()) {
                            CreditsRow("Creator", creatorNames.joinToString(", "))
                        }
                    } else {
                        val directors = cr.crew.filter { it.job == "Director" }.distinctBy { it.name }.take(3)
                        val writers = cr.crew.filter { it.job in listOf("Writer", "Screenplay", "Story") }
                            .distinctBy { it.name }.take(3)
                        if (directors.isNotEmpty()) CreditsRow("Director", directors.joinToString(", ") { it.name })
                        if (writers.isNotEmpty()) CreditsRow("Writer", writers.joinToString(", ") { it.name })
                    }
                    Spacer(Modifier.height(12.dp))
                }

                // ── Overview ──────────────────────────────────────────────────
                if (!isTv) {
                    val overview = movie?.overview?.takeIf { it.isNotBlank() } ?: "—"
                    Text(
                        overview,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (overviewExpanded) Int.MAX_VALUE else 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!overviewExpanded && overview.length > 180) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Show More ▾",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.clickable { overviewExpanded = true },
                        )
                    }
                }

                // ── Production / Networks ─────────────────────────────────────
                val logos: List<Pair<String, String?>> = remember(movie) {
                    if (mediaType == "tv") {
                        movie?.networks?.map { it.name to it.logoUrl } ?: emptyList()
                    } else {
                        movie?.productionCompanies?.filter { it.logoPath != null }
                            ?.map { it.name to it.logoUrl } ?: emptyList()
                    }
                }
                if (logos.isNotEmpty()) {
                    Spacer(Modifier.height(28.dp))
                    val sectionTitle = if (mediaType == "tv") "Networks" else "Production"
                    SectionHeader(sectionTitle)
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        logos.forEach { (name, logoUrl) ->
                            Box(
                                Modifier.size(width = 100.dp, height = 56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White)
                                    .padding(8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (logoUrl != null) {
                                    AsyncImage(model = logoUrl, contentDescription = name,
                                        contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                                } else {
                                    Text(name, style = MaterialTheme.typography.labelSmall,
                                        color = Color.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                // ── Cast ──────────────────────────────────────────────────────
                val creators = remember(movie, credits) {
                    movie?.createdBy?.map { it.name }?.filter(String::isNotBlank)?.distinct()?.take(3)
                        ?.takeIf { it.isNotEmpty() }
                        ?: credits?.crew.orEmpty()
                            .filter { it.job?.lowercase() in listOf("creator", "executive producer") }
                            .distinctBy { it.name }.take(3).map { it.name }
                }
                val cast = remember(credits) { credits?.cast?.take(15) ?: emptyList() }
                if (cast.isNotEmpty() || (isTv && mediaType == "tv" && creators.isNotEmpty())) {
                    Spacer(Modifier.height(28.dp))
                    SectionHeader(if (isTv && mediaType == "tv") "Creator and Cast" else "Cast")
                    Spacer(Modifier.height(12.dp))
                }
            }

            // Creator and cast circles stay in one remote-friendly rail.
            val creatorNames = remember(movie, credits) {
                if (isTv && mediaType == "tv") {
                    movie?.createdBy?.map { it.name }?.filter(String::isNotBlank)?.distinct()?.take(3)
                        ?.takeIf { it.isNotEmpty() }
                        ?: credits?.crew.orEmpty()
                            .filter { it.job?.lowercase() in listOf("creator", "executive producer") }
                            .distinctBy { it.name }.take(3).map { it.name }
                } else emptyList()
            }
            val cast = remember(credits) { credits?.cast?.take(15) ?: emptyList() }
            if (cast.isNotEmpty() || (mediaType == "tv" && creatorNames.isNotEmpty())) {
                LazyRow(
                    modifier = Modifier.tvFocusGroup(),
                    contentPadding = PaddingValues(horizontal = detailHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (mediaType == "tv") {
                        items(creatorNames, key = { "creator:$it" }) { name ->
                            val creator = movie?.createdBy?.firstOrNull { it.name == name }
                            val credit = credits?.crew?.firstOrNull { it.name == name }
                            CreatorCircleCard(
                                name = name,
                                imageUrl = creator?.profileUrl ?: credit?.profileUrl,
                                onClick = {
                                    val personId = creator?.id ?: credit?.id ?: 0L
                                    if (personId > 0L) onPersonClick(personId, name)
                                },
                            )
                        }
                    }
                    items(cast, key = { "cast:${it.id}" }) { member ->
                        CastCard(member) { if (member.id > 0L) onPersonClick(member.id, member.name) }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Column(Modifier.padding(horizontal = detailHorizontalPadding)) {

                // ── Trailers ──────────────────────────────────────────────────
                val allTrailerTypes = remember(videos) { videos.map { it.type }.distinct() }
                val filteredVideos = remember(videos, trailerTypeFilter) {
                    videos.filter { it.type == trailerTypeFilter && it.site.equals("YouTube", ignoreCase = true) }
                }
                if (videos.isNotEmpty()) {
                    Spacer(Modifier.height(28.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SectionHeader("Trailers")
                        if (allTrailerTypes.size > 1) {
                            var showTypeMenu by remember { mutableStateOf(false) }
                            Box {
                                Row(
                                    Modifier.clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable { showTypeMenu = true }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(trailerTypeFilter, style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface)
                                    Icon(Icons.Default.KeyboardArrowDown, null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                DropdownMenu(
                                    expanded = showTypeMenu,
                                    onDismissRequest = { showTypeMenu = false },
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    allTrailerTypes.forEach { type ->
                                        DropdownMenuItem(
                                            text = { Text(type) },
                                            onClick = { trailerTypeFilter = type; showTypeMenu = false },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }

            // Trailers grid (outside padding to go wider)
            val filteredVideos = remember(videos, trailerTypeFilter) {
                videos.filter { it.type == trailerTypeFilter && it.site.equals("YouTube", ignoreCase = true) }
                    .ifEmpty { videos.filter { it.site.equals("YouTube", ignoreCase = true) } }
            }
            if (filteredVideos.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.tvFocusGroup(),
                    contentPadding = PaddingValues(horizontal = detailHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(filteredVideos, key = { it.key }) { vid ->
                        TrailerCard(vid) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(vid.watchUrl)))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Column(Modifier.padding(horizontal = detailHorizontalPadding)) {

                // ── Movie/Show Details table ──────────────────────────────────
                val m = movie
                if (m != null) {
                    Spacer(Modifier.height(28.dp))
                    SectionHeader(if (mediaType == "tv") "Show Details" else "Movie Details")
                    Spacer(Modifier.height(12.dp))

                    val detailRows = buildList {
                        m.status?.takeIf { it.isNotBlank() }?.let { add("Status" to it) }
                        m.displayReleaseInfo()?.let { add("Release Info" to it) }
                        m.displayRuntime()?.let { add("Runtime" to it) }
                        certification?.takeIf { it.isNotBlank() }?.let { add("Certification" to it) }
                        m.originCountry.firstOrNull()?.uppercase()?.takeIf { it.isNotBlank() }
                            ?.let { add("Origin Country" to it) }
                        m.originalLanguage?.uppercase()?.takeIf { it.isNotBlank() }
                            ?.let { add("Original Language" to it) }
                    }
                    detailRows.forEachIndexed { idx, (label, value) ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onBackground)
                            Text(value, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // ── More Like This ────────────────────────────────────────────
                if (similar.isNotEmpty()) {
                    Spacer(Modifier.height(28.dp))
                    SectionHeader("More Like This")
                    Spacer(Modifier.height(12.dp))
                }

                error?.let {
                    Spacer(Modifier.height(16.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }

            // TV details use a poster rail; mobile retains its wider grid.
            if (isTv && similar.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusGroup(),
                    contentPadding = PaddingValues(horizontal = detailHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(similar, key = { "similar-${it.id}" }) { sm ->
                        Column(
                            modifier = Modifier
                                .width(142.dp)
                                .clickable {
                                    if (mediaType == "tv") onTvClick(sm.id) else onMovieClick(sm.id)
                                }
                                .tvFocusBorder(RoundedCornerShape(10.dp)),
                        ) {
                            MovieArtwork(
                                primaryUrl = sm.posterUrl,
                                fallbackUrl = sm.backdropUrl,
                                contentDescription = sm.displayTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(204.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                            Text(
                                sm.displayTitle,
                                modifier = Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            } else if (similar.isNotEmpty()) {
                val similarRows = similar.chunked(2)
                Column(Modifier.padding(horizontal = detailHorizontalPadding)) {
                    similarRows.forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { sm ->
                                Box(
                                    Modifier.weight(1f)
                                        .aspectRatio(16f / 9f)
                                        .tvFocusBorder(RoundedCornerShape(10.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable {
                                            if (mediaType == "tv") onTvClick(sm.id) else onMovieClick(sm.id)
                                        },
                                ) {
                                    MovieArtwork(
                                        primaryUrl = sm.backdropUrl,
                                        fallbackUrl = sm.posterUrl,
                                        contentDescription = sm.displayTitle,
                                        contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = if (isTv) 36.dp else 12.dp,
                            vertical = if (isTv) 16.dp else 6.dp,
                        ),
                                    )
                                    Box(
                                        Modifier.fillMaxWidth().align(Alignment.BottomStart)
                                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(0.7f))))
                                            .padding(8.dp),
                                    ) {
                                        Text(sm.displayTitle, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            // Footer
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Powered by TMDB",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
        }

        if (!isTv) {
            // Floating back button for mobile.
            IconButton(
                onClick = onBack,
                modifier = Modifier.padding(12.dp).clip(RoundedCornerShape(50))
                    .background(detailBaseColors.surface.copy(alpha = 0.92f))
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
            }
        }
    }
    }

    // ── CS source picker sheet ────────────────────────────────────────────────
    val csSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pickerPlugin = csPickerPlugin
    if (pickerPlugin != null) {
        ModalBottomSheet(
            onDismissRequest = { csPickerPlugin = null },
            sheetState = csSheetState,
            containerColor = Color(0xFF1C1C1E),
            contentColor = Color.White,
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(pickerPlugin.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White, modifier = Modifier.weight(1f))
                    if (csPickerLoading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                when {
                    csPickerLoading && csPickerSources.isEmpty() -> {
                        Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(12.dp))
                                Text("Searching ${pickerPlugin.name}…", color = Color.White.copy(alpha = 0.6f),
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    csPickerError != null -> {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp)) {
                            Column {
                                Text(csPickerError ?: "", color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(16.dp))
                                TextButton(onClick = { csPickerPlugin = null }) {
                                    Text("Close", color = Color.White.copy(alpha = 0.7f))
                                }
                            }
                        }
                    }
                    else -> {
                        Row(Modifier.fillMaxWidth().height(300.dp)) {
                            Column(Modifier.weight(1f)) {
                                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text("Sources", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
                                    if (!csPickerLoading && csPickerSources.isNotEmpty()) {
                                        Spacer(Modifier.width(6.dp))
                                        Text("${csPickerSources.size}", style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f))
                                    }
                                }
                                LazyColumn(Modifier.fillMaxSize()) {
                                    items(csPickerSources, key = { it.url }) { link ->
                                        val isSelected = link.url == csPickerSelSource?.url
                                        Row(
                                            Modifier.fillMaxWidth().clickable { csPickerSelSource = link }
                                                .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (isSelected) { Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)) }
                                            else Spacer(Modifier.width(24.dp))
                                            Column(Modifier.weight(1f)) {
                                                val qLabel = csQualityLabel(link.quality)
                                                val sourceName = link.name.ifBlank { link.source }
                                                Text(buildString { append(sourceName); if (qLabel != null) append(" · $qLabel") },
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal),
                                                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.75f),
                                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                            VerticalDivider(color = Color.White.copy(alpha = 0.1f))
                            Column(Modifier.weight(1f)) {
                                Text("Subtitles", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                                LazyColumn(Modifier.fillMaxSize()) {
                                    item(key = "no-sub") {
                                        val isSelected = csPickerSelSub == null
                                        Row(Modifier.fillMaxWidth().clickable { csPickerSelSub = null }
                                            .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            if (isSelected) { Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)) }
                                            else Spacer(Modifier.width(24.dp))
                                            Text("No Subtitles", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal),
                                                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.75f))
                                        }
                                    }
                                    items(csPickerSubs, key = { it.url }) { sub ->
                                        val isSelected = sub.url == csPickerSelSub?.url
                                        Row(Modifier.fillMaxWidth().clickable { csPickerSelSub = sub }
                                            .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            if (isSelected) { Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)) }
                                            else Spacer(Modifier.width(24.dp))
                                            Text(sub.lang, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal),
                                                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.75f),
                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                csPickerPlugin = null
                                restartFromBeginning = false
                            }) { Text("Cancel", color = Color.White.copy(alpha = 0.6f)) }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    val selLink = csPickerSelSource ?: return@Button
                                    val m = movie
                                    val displayTitle = m?.displayTitle ?: "Playback"
                                    val sourceRoute = csPickerDetailUrl?.let { detailUrl ->
                                        "cs:${csPickerPlugin?.internalName.orEmpty()}|||$detailUrl" +
                                            "|||$displayTitle|||${m?.posterUrl.orEmpty()}"
                                    } ?: sourceSelectionRoute(mediaType, pickerSeason, pickerEpisode)
                                    val progressKey = WatchProgressKey(tmdbId = movieId, title = displayTitle,
                                        posterUrl = m?.posterUrl ?: m?.backdropUrl, mediaType = mediaType,
                                        sourceRoute = sourceRoute,
                                        seasonNumber = pickerSeason,
                                        episodeNumber = pickerEpisode,
                                        showTitle = m?.displayTitle,
                                        episodeTitle = pickerEpTitle)
                                    val ps = csPickerSources.toCsPlayerSources(
                                        pluginDisplayName = pickerPlugin.name,
                                        pluginInternalName = pickerPlugin.internalName,
                                        resultUrl = csPickerDetailUrl,
                                        resultName = displayTitle,
                                    )
                                    val selIdx = csPickerSources.indexOf(selLink)
                                    val selPs = ps.find { it.url == selLink.url }
                                        ?: if (selIdx >= 0 && selIdx < ps.size) ps[selIdx] else ps.firstOrNull() ?: return@Button
                                    val reordered = listOf(selPs) + ps.filter { it.url != selPs.url }
                                    csPickerPlugin = null
                                    val bingeSelection = bingePlaybackSelection(progressKey)
                                    val startPlayback = {
                                        onPlay(
                                            selPs.url,
                                            displayTitle,
                                            reordered,
                                            progressKey,
                                            bingeSelection.episodes,
                                            bingeSelection.currentIndex,
                                            pauseOverlayMetadataFor(progressKey),
                                            false,
                                        )
                                    }
                                    if (restartFromBeginning) {
                                        restartFromBeginning = false
                                        scope.launch {
                                            resetSavedResumePosition(progressKey)
                                            startPlayback()
                                        }
                                    } else {
                                        startPlayback()
                                    }
                                },
                                enabled = csPickerSelSource != null,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                shape = RoundedCornerShape(8.dp),
                            ) { Text("Apply", color = Color.White) }
                        }
                    }
                }
            }
        }
    }

    watchlistPickerEntry?.let { entry ->
        MovieWatchlistPickerDialog(
            entry = entry,
            onDismiss = { watchlistPickerEntry = null },
        )
    }

    if (showDownloadEpisodePicker) {
        AlertDialog(
            onDismissRequest = { showDownloadEpisodePicker = false },
            title = { Text("Choose an episode") },
            text = {
                Column {
                    Text(
                        "Select an episode, then choose a downloadable source. Selecting a stream will not start playback.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tvSeasons.forEach { season ->
                            FilterChip(
                                selected = selectedSeason == season.seasonNumber,
                                onClick = { selectedSeason = season.seasonNumber },
                                label = { Text("Season ${season.seasonNumber}") },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    when {
                        loadingEpisodes -> Box(
                            modifier = Modifier.fillMaxWidth().height(120.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                        }
                        tvEpisodes.isEmpty() -> Text(
                            "No episodes are available for this season.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        else -> LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                            items(
                                items = tvEpisodes,
                                key = { "${it.seasonNumber}x${it.episodeNumber}" },
                            ) { episode ->
                                Text(
                                    text = episode.displayLabel(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showDownloadEpisodePicker = false
                                            openEpisodeDownloadPicker(
                                                episode.seasonNumber,
                                                episode.episodeNumber,
                                                episode.name,
                                            )
                                        }
                                        .padding(vertical = 12.dp),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDownloadEpisodePicker = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showStreamPicker) {
        StreamPickerOverlay(
            movie = movie, mediaType = mediaType, tmdbId = movieId, imdbId = imdbId,
            season = pickerSeason, episode = pickerEpisode, episodeTitle = pickerEpTitle,
            installedAddons = installedAddons, installedNuvio = installedNuvio, installedCsPlugins = installedCsPlugins,
            // Direct source-page routes honor auto-play too; downloads stay explicit.
            autoPlayBest = shouldAutoPlayBestStream(
                autoPlayEnabled = autoplayBestStream || autoPlayResumePending,
                isDownloadRequest = pickerForDownload,
            ),
            resumeFastStart = autoPlayResumePending,
            onBack = {
                showStreamPicker = false
                pickerForDownload = false
                openInitialSourcePicker = false
                autoPlayResumePending = false
                restartFromBeginning = false
            },
            onPlay = { url, sources, continueSourceDiscovery ->
                if (pickerForDownload) {
                    val selected = sources.firstOrNull { it.url == url }
                    if (selected == null) {
                        downloadError = "This source could not be selected for download."
                    } else {
                        downloadSource(selected)
                    }
                } else {
                    showStreamPicker = false
                    openInitialSourcePicker = false
                    autoPlayResumePending = false
                    val m = movie
                    val displayTitle = buildString {
                        append(m?.displayTitle ?: "Playback")
                        val s = pickerSeason; val e = pickerEpisode
                        if (s != null && e != null) append(" S${s}E${e}")
                        pickerEpTitle?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                    }
                    val selectedSource = sources.firstOrNull { it.url == url }
                    val sourceRoute = selectedSource?.sourceRoute?.takeIf { it.isNotBlank() }
                        ?: sourceSelectionRoute(mediaType, pickerSeason, pickerEpisode)
                    val playbackSources = selectedSource?.let { selected ->
                        com.streamcloud.app.player.prioritizeSelectedProviderSource(sources, selected)
                    } ?: sources
                    val progressKey = WatchProgressKey(tmdbId = movieId, title = displayTitle,
                        posterUrl = m?.posterUrl ?: m?.backdropUrl, mediaType = mediaType,
                        sourceRoute = sourceRoute,
                        seasonNumber = pickerSeason,
                        episodeNumber = pickerEpisode,
                        showTitle = m?.displayTitle,
                        episodeTitle = pickerEpTitle)
                    val bingeSelection = bingePlaybackSelection(progressKey)
                    val startPlayback = {
                        onPlay(
                            url,
                            displayTitle,
                            playbackSources,
                            progressKey,
                            bingeSelection.episodes,
                            bingeSelection.currentIndex,
                            pauseOverlayMetadataFor(progressKey),
                            continueSourceDiscovery,
                        )
                    }
                    if (restartFromBeginning) {
                        restartFromBeginning = false
                        scope.launch {
                            resetSavedResumePosition(progressKey)
                            startPlayback()
                        }
                    } else {
                        startPlayback()
                    }
                }
            },
            onDownload = { source -> downloadSource(source) },
        )
    }

    if (resolving && mediaType != "tv") {
        StreamingLoadingOverlay(
            title = movie?.displayTitle ?: "Loading…",
            backdropUrl = movie?.backdropUrl ?: movie?.posterUrl,
            onBack = { resolutionJob?.cancel(); resolving = false; resolverMessage = null },
        )
    }

    magnetSource?.let { src ->
        MagnetOptionsSheet(
            source = src,
            tmdbId = movieId,
            title = buildString {
                append(movie?.displayTitle ?: "")
                val s = pickerSeason; val e = pickerEpisode
                if (s != null && e != null) append(" S${s}E${e}")
            },
            posterUrl = movie?.posterUrl,
            mediaType = mediaType,
            onDismiss = { magnetSource = null },
        )
    }

    downloadError?.let { msg ->
        androidx.compose.runtime.LaunchedEffect(msg) {
            kotlinx.coroutines.delay(4_000)
            downloadError = null
        }
        androidx.compose.foundation.layout.Box(
            modifier = androidx.compose.ui.Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = androidx.compose.ui.Alignment.BottomCenter,
        ) {
            androidx.compose.material3.Snackbar(
                containerColor = MaterialTheme.colorScheme.errorContainer,
            ) {
                androidx.compose.material3.Text(
                    msg,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    } // dynamic banner colors
    } // MoviesThemeWrapper
}

// ─────────────────────────────────────────────────────────────────────────────
// Small UI components
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun MovieActionCircle(
    icon: ImageVector,
    active: Boolean,
    progress: Float? = null,
    description: String? = null,
    circleOnTv: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val actionShape = if (LocalUiFormFactor.current == UiFormFactor.Mobile || circleOnTv) {
        CircleShape
    } else {
        RoundedCornerShape(14.dp)
    }
    Box(
        modifier = modifier
            .size(52.dp)
            .clip(actionShape)
            .tvFocusBorder(actionShape)
            .background(
                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                else MaterialTheme.colorScheme.surfaceVariant,
            )
            .semantics {
                description?.let { contentDescription = it }
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (progress != null) {
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.size(26.dp),
                strokeWidth = 2.5.dp,
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun TvDetailWatchedLibraryMenu(
    isWatched: Boolean,
    isWatchlisted: Boolean,
    focusRequester: FocusRequester,
    onFocused: (Boolean) -> Unit,
    onToggleWatched: () -> Unit,
    onOpenWatchlists: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        MovieActionCircle(
            icon = if (isWatchlisted) Icons.Default.Check else Icons.Default.Add,
            active = expanded,
            description = "Watch and library actions",
            circleOnTv = true,
            modifier = Modifier
                .focusRequester(focusRequester)
                .onFocusChanged { onFocused(it.isFocused) },
            onClick = { expanded = true },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            DropdownMenuItem(
                text = {
                    Text(if (isWatched) "Mark as unwatched" else "Mark as watched")
                },
                leadingIcon = {
                    Icon(
                        if (isWatched) Icons.Default.CheckCircle else Icons.Default.Check,
                        contentDescription = null,
                    )
                },
                onClick = {
                    expanded = false
                    onToggleWatched()
                },
            )
            DropdownMenuItem(
                text = {
                    Text(if (isWatchlisted) "Manage watchlists" else "Add to library")
                },
                leadingIcon = {
                    Icon(
                        if (isWatchlisted) Icons.Default.Check else Icons.Default.Add,
                        contentDescription = null,
                    )
                },
                onClick = {
                    expanded = false
                    onOpenWatchlists()
                },
            )
        }
    }
}

private fun PlayerSource.isDirectDownloadSource(): Boolean {
    val path = url.substringBefore('?').lowercase()
    if (
        path.endsWith(".m3u8") ||
        path.endsWith(".mpd") ||
        path.contains("/hls/") ||
        path.contains("/dash/")
    ) {
        return false
    }
    val directExtensions = setOf("mp4", "mkv", "avi", "mov", "webm", "ts", "flv", "wmv", "m4v")
    val extension = path.substringAfterLast('.').takeIf { it.length in 2..4 }
    if (extension != null && extension in directExtensions) return true
    return url.startsWith("http://127.") || url.startsWith("http://localhost")
}

internal fun episodeDownloadTitle(showTitle: String, season: Int, episode: Int): String =
    "$showTitle S${season}E${episode}"

internal fun tvDownloadConflictMessage(
    existingTitle: String?,
    existingStatus: String?,
    hasActiveDownload: Boolean,
    requestedTitle: String,
): String? {
    val activeStatuses = setOf("queued", "downloading")
    val isActive = hasActiveDownload || existingStatus in activeStatuses
    val isComplete = existingStatus == "done"
    if (!isActive && !isComplete) return null

    val savedTitle = existingTitle?.takeIf { it.isNotBlank() } ?: "another episode"
    return when {
        isActive ->
            "A download for $savedTitle is already active. Wait for it to finish before downloading another episode from this show."
        savedTitle.equals(requestedTitle, ignoreCase = true) ->
            "$requestedTitle is already downloaded."
        else ->
            "$savedTitle is already downloaded. Current storage supports only one episode per show; this download was not started so the existing episode is not replaced."
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onBackground,
    )
}

@Composable
private fun MetaDot() {
    Text("·", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CertBadge(cert: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(cert, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ImdbBadge(rating: Double) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.clip(RoundedCornerShape(3.dp)).background(Color(0xFFF5C518)).padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Text("IMDb", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.Black, fontSize = 10.sp)
        }
        Text(String.format("%.1f", rating), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
    }
}

@Composable
private fun CreditsRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text("$label:  ", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(4.dp))
}

// ─────────────────────────────────────────────────────────────────────────────
// Cast card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun CreatorCircleCard(
    name: String,
    imageUrl: String?,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(84.dp),
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .tvFocusBorder(CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    name.firstOrNull()?.uppercase() ?: "•",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            name,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Creator",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CastCard(member: TmdbCastMember, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(72.dp).tvFocusBorder(RoundedCornerShape(8.dp))
            .clickable(enabled = member.id > 0L, onClick = onClick),
    ) {
        Box(
            Modifier.size(68.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            if (member.profileUrl != null) {
                AsyncImage(model = member.profileUrl, contentDescription = member.name,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        member.name.take(2).uppercase(),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(member.name, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
        member.creditRole.takeIf { it.isNotBlank() }?.let { role ->
            Text(role, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Trailer card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun TrailerCard(video: TmdbVideo, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(220.dp).tvFocusBorder(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            AsyncImage(model = video.thumbnailUrl, contentDescription = video.name,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.15f)))
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(0.55f)).align(Alignment.Center)) {
                Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(24.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(video.name ?: video.type, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
        video.publishedAt?.substringBefore('-')?.let { year ->
            Text(year, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Nuvio-style episode card (horizontal carousel)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun TvEpisodesSection(
    seasons: List<TmdbTvSeasonSummary>,
    selectedSeason: Int?,
    onSeasonSelected: (Int) -> Unit,
    loadingEpisodes: Boolean,
    episodes: List<TmdbEpisode>,
    watchedEpisodeKeys: Set<Pair<Int, Int>>,
    onEpisodeSelected: (TmdbEpisode) -> Unit,
) {
    SectionHeader("Seasons")
    Spacer(Modifier.height(12.dp))
    LazyRow(
        modifier = Modifier.tvFocusGroup(),
        contentPadding = PaddingValues(0.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(seasons.filter { it.seasonNumber > 0 }, key = { it.seasonNumber }) { season ->
            val isSelected = selectedSeason == season.seasonNumber
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(100.dp)
                    .tvFocusBorder(RoundedCornerShape(10.dp))
                    .clickable { onSeasonSelected(season.seasonNumber) },
            ) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .then(
                            if (isSelected) Modifier.border(
                                2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)
                            ) else Modifier
                        ),
                ) {
                    AsyncImage(
                        model = season.posterUrl,
                        contentDescription = season.name ?: "Season ${season.seasonNumber}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    season.name ?: "Season ${season.seasonNumber}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    ),
                    color = if (isSelected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    Spacer(Modifier.height(20.dp))
    selectedSeason?.let { season ->
        SectionHeader("Season $season")
        Spacer(Modifier.height(12.dp))
    }

    when {
        loadingEpisodes -> Box(Modifier.fillMaxWidth().height(180.dp), Alignment.Center) {
            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.5.dp)
        }
        episodes.isEmpty() -> Text(
            "No episodes found.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        else -> LazyRow(
            modifier = Modifier.tvFocusGroup(),
            contentPadding = PaddingValues(0.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(episodes, key = { "${it.seasonNumber}x${it.episodeNumber}" }) { episode ->
                NuvioEpisodeCard(
                    ep = episode,
                    watched = (episode.seasonNumber to episode.episodeNumber) in watchedEpisodeKeys,
                ) { onEpisodeSelected(episode) }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun NuvioEpisodeCard(ep: TmdbEpisode, watched: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(300.dp).tvFocusBorder(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            AsyncImage(model = ep.stillUrl, contentDescription = ep.name,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            // Episode badge top-left
            Box(
                Modifier.padding(8.dp).clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 6.dp, vertical = 3.dp)
                    .align(Alignment.TopStart),
            ) {
                Text("S${ep.seasonNumber}E${ep.episodeNumber}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White, fontSize = 10.sp)
            }
            if (watched) {
                Box(
                    Modifier.align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(26.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Watched",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            // Bottom gradient + title
            Box(
                Modifier.fillMaxWidth().align(Alignment.BottomStart)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(0.8f))))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Column {
                    Text(ep.name ?: "Episode ${ep.episodeNumber}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ep.overview?.takeIf { it.isNotBlank() }?.let { ov ->
                        Text(ov, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(0.75f),
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ep.runtime?.let { rt ->
                            Text("${rt}m", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(0.7f))
                        }
                        if (ep.voteAverage > 0) {
                            Box(Modifier.clip(RoundedCornerShape(3.dp)).background(Color(0xFFF5C518)).padding(horizontal = 4.dp, vertical = 1.dp)) {
                                Text("IMDb", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.Black, fontSize = 9.sp)
                            }
                            Text(String.format("%.1f", ep.voteAverage), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(0.85f))
                        }
                        ep.airDate?.takeIf { it.isNotBlank() }?.let { date ->
                            Text(date.replace('-', ' ').let {
                                val parts = it.split(" ")
                                if (parts.size == 3) "${parts[0]} ${monthAbbr(parts[1])} ${parts[2]}" else it
                            }, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(0.6f))
                        }
                    }
                }
            }
        }
    }
}

private fun monthAbbr(m: String): String = when (m) {
    "01" -> "Jan"; "02" -> "Feb"; "03" -> "Mar"; "04" -> "Apr"
    "05" -> "May"; "06" -> "Jun"; "07" -> "Jul"; "08" -> "Aug"
    "09" -> "Sep"; "10" -> "Oct"; "11" -> "Nov"; "12" -> "Dec"
    else -> m
}

// ─────────────────────────────────────────────────────────────────────────────
// Play CTA
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun RestartPlaybackButton(
    modifier: Modifier = Modifier,
    description: String,
    isTv: Boolean,
    onClick: () -> Unit,
) {
    if (isTv) {
        Box(
            modifier = modifier
                .size(48.dp)
                .clip(CircleShape)
                .tvFocusBorder(CircleShape)
                .background(Color.Black.copy(alpha = 0.52f))
                .semantics { contentDescription = description }
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Replay, null, modifier = Modifier.size(21.dp), tint = Color.White)
        }
    } else {
        Button(
            onClick = onClick,
            modifier = modifier
                .tvFocusBorder(RoundedCornerShape(50))
                .semantics { contentDescription = description },
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.Black.copy(alpha = 0.52f),
                contentColor = Color.White,
            ),
        ) {
            Icon(Icons.Default.Replay, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                "Restart",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlayMovieCta(
    enabled: Boolean,
    loading: Boolean,
    downloadProgress: Float? = null,
    onClick: () -> Unit,
    isTv: Boolean = false,
    buttonLabel: String = "Play Movie",
    modifier: Modifier = Modifier,
) {
    val primary  = MaterialTheme.colorScheme.primary
    val surface  = MaterialTheme.colorScheme.surface
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val playSurface = if (isTv) primary.copy(alpha = 0.96f) else primary
    val playContent = onPrimary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val isDownloading = downloadProgress != null
    val animatedFill by animateFloatAsState(
        targetValue = downloadProgress ?: 0f,
        label = "dlFill",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .then(if (!isTv) Modifier.fillMaxWidth() else Modifier)
            .height(if (isTv) 44.dp else 52.dp)
            .tvFocusBorder(RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .then(
                if (isDownloading)
                    Modifier.drawBehind {
                        drawRect(color = surface)
                        drawRect(color = primary, size = Size(width = size.width * animatedFill, height = size.height))
                    }
                else
                    Modifier.background(
                        if (enabled) playSurface
                        else if (isTv) Color.Black.copy(alpha = 0.35f) else surface,
                    )
            )
            .clickable(enabled = enabled && !isDownloading, onClick = onClick),
    ) {
        when {
            isDownloading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Default.Download, null, tint = playContent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Downloading · ${(animatedFill * 100).toInt()}%",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = playContent,
                    maxLines = 1,
                    softWrap = false,
                    overflow = if (isTv) TextOverflow.Clip else TextOverflow.Ellipsis,
                )
            }
            loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = playContent)
                Spacer(Modifier.width(12.dp))
                Text("Finding best stream…",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = playContent,
                    maxLines = 1,
                    softWrap = false,
                    overflow = if (isTv) TextOverflow.Clip else TextOverflow.Ellipsis)
            }
            else -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Default.PlayArrow, null,
                    tint = if (enabled) playContent else onSurfaceVariant,
                    modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(6.dp))
                Text(buttonLabel,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (enabled) playContent else onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = if (isTv) TextOverflow.Clip else TextOverflow.Ellipsis)
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Stream conversion helpers (unchanged)
// ─────────────────────────────────────────────────────────────────────────────

private fun StremioStream.toPlayerSource(addon: InstalledStremioAddon): PlayerSource? {
    val playable = toPlayableUrl() ?: return null
    val isMagnet = playable.startsWith("magnet:")
    val label = title?.takeIf { it.isNotBlank() } ?: name ?: description ?: "Stream"
    return PlayerSource(
        id = addon.id + "::" + (infoHash ?: ytId ?: url ?: "").take(64) + "::" + label.hashCode(),
        url = playable, label = label, addonName = addon.name,
        providerKey = "stremio:${addon.id}",
        sourceName = title?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() },
        qualityTag = qualityTag(), isMagnet = isMagnet,
        headers = stremioProxyRequestHeaders(),
    )
}

private fun StremioStream.stremioProxyRequestHeaders(): Map<String, String> {
    val proxyHeaders = behaviorHints?.proxyHeaders ?: return emptyMap()
    val requestObj = proxyHeaders["request"] as? kotlinx.serialization.json.JsonObject ?: return emptyMap()
    val result = mutableMapOf<String, String>()
    for ((k, v) in requestObj) {
        val prim = v as? kotlinx.serialization.json.JsonPrimitive ?: continue
        result[k] = prim.content
    }
    return result
}

private fun StremioStream.toPlayableUrl(): String? = when {
    !url.isNullOrBlank() -> url
    !ytId.isNullOrBlank() -> "https://www.youtube.com/watch?v=$ytId"
    !infoHash.isNullOrBlank() -> {
        val baseTrackers = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://tracker.openbittorrent.com:6969/announce",
            "udp://exodus.desync.com:6969/announce",
            "udp://9.rarbg.com:2810/announce",
        )
        val trackers = (sources?.filter { it.startsWith("tracker:") }?.map { it.removePrefix("tracker:") }
            ?: emptyList()) + baseTrackers
        val name = title?.let { java.net.URLEncoder.encode(it, "UTF-8") } ?: "Stream"
        val trk = trackers.joinToString("&") { "tr=${java.net.URLEncoder.encode(it, "UTF-8")}" }
        "magnet:?xt=urn:btih:$infoHash&dn=$name&$trk"
    }
    else -> null
}

private fun StremioStream.qualityTag(): String? {
    val haystack = listOfNotNull(name, title, description).joinToString(" ").lowercase()
    return when {
        "2160" in haystack || "4k" in haystack || "uhd" in haystack -> "4K"
        "1440" in haystack -> "1440p"
        "1080" in haystack -> "1080p"
        "720" in haystack -> "720p"
        "480" in haystack -> "480p"
        "hd" in haystack -> "HD"
        else -> null
    }
}

private fun PlayerSource.qualityScore(): Int {
    val q = when (qualityTag) { "4K" -> 4; "1440p" -> 3; "1080p" -> 3; "720p" -> 2; "480p" -> 1; else -> 0 }
    return q * 10 + if (!isMagnet) 1 else 0
}

private fun NuvioStream.toPlayerSource(provider: InstalledNuvioProvider): PlayerSource {
    val cleanName = name?.trim()?.takeIf { it.isNotBlank() }
    val label = buildString {
        if (!cleanName.isNullOrBlank()) append(cleanName)
        val desc = title?.trim()?.takeIf { it.isNotBlank() }
        if (!desc.isNullOrBlank()) { if (isNotEmpty()) append("\n"); append(desc) }
        if (isEmpty()) append("Stream")
    }
    val qualityHint = quality?.takeIf { it.isNotBlank() }
        ?: name?.lines()?.drop(1)?.firstOrNull { it.isNotBlank() }?.trim()
    return PlayerSource(
        id = "nuvio::${provider.id}::${url.hashCode()}::${label.hashCode()}",
        url = url, label = label, addonName = provider.name,
        providerKey = "nuvio:${provider.id}",
        sourceName = this.provider?.takeIf { it.isNotBlank() }
            ?: cleanName
            ?: title?.takeIf { it.isNotBlank() },
        qualityTag = normaliseNuvioQuality(qualityHint), isMagnet = url.startsWith("magnet:"),
        headers = headers ?: emptyMap(),
        subtitleTracks = toAddonSubtitles(provider.name),
    )
}

private fun normaliseNuvioQuality(q: String?): String? {
    if (q.isNullOrBlank()) return null
    val s = q.trim()
    return when {
        s.equals("4K", ignoreCase = true) || s.contains("2160") || s.contains("uhd", true) -> "4K"
        s.contains("1440") || s.equals("2K", ignoreCase = true) -> "1440p"
        s.contains("1080") || s.equals("fhd", true) || s.equals("fullhd", true) || s.equals("full hd", true) -> "1080p"
        s.contains("720") || s.equals("hd", ignoreCase = true) -> "720p"
        s.contains("480") || s.equals("sd", ignoreCase = true) -> "480p"
        s.contains("360") -> "360p"
        else -> s
    }
}

private suspend fun resolveCsPluginForMovie(
    context: android.content.Context,
    plugin: InstalledPlugin,
    title: String,
    year: Int?,
): List<PlayerSource> = try {
    val results = runCatching { PluginRuntime.search(context, plugin.filePath, title) }.getOrDefault(emptyList())
    val best = pickBestMatch(results, title, year) ?: return emptyList()
    val detail = runCatching { PluginRuntime.loadDetail(context, plugin.filePath, best.url) }.getOrNull() ?: return emptyList()
    val dataStr: String? = when (detail) {
        is MovieLoadResponse -> detail.dataUrl
        is LiveStreamLoadResponse -> detail.dataUrl
        is TvSeriesLoadResponse -> { val eps = detail.episodes; if (eps.size == 1) eps.first().data else null }
        is AnimeLoadResponse -> { val eps = detail.episodes.values.flatten(); if (eps.size == 1) eps.first().data else null }
        else -> null
    }
    val data = dataStr ?: return emptyList()
    val (links, _) = runCatching { PluginRuntime.loadLinks(context, plugin.filePath, data, isCasting = false) }.getOrElse { return emptyList() }
    links.toCsPlayerSources(
        pluginDisplayName = plugin.name,
        pluginInternalName = plugin.internalName,
        resultUrl = best.url,
        resultName = best.name,
    )
} catch (_: Throwable) { emptyList() }

private fun pickBestMatch(results: List<SearchResponse>, title: String, year: Int?): SearchResponse? {
    if (results.isEmpty()) return null
    val cleanTitle = title.normalizedTitle()
    return results.map { sr ->
        var score = 0
        if (sr.name.normalizedTitle() == cleanTitle) score += 50
        else if (sr.name.normalizedTitle().contains(cleanTitle)) score += 10
        if (year != null) {
            val srYear = (sr as? com.lagradost.cloudstream3.MovieSearchResponse)?.year
                ?: (sr as? com.lagradost.cloudstream3.TvSeriesSearchResponse)?.year
            if (srYear == year) score += 30
        }
        sr to score
    }.sortedByDescending { it.second }.firstOrNull()?.first
}

private fun String.normalizedTitle(): String = lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

private fun List<ExtractorLink>.toCsPlayerSources(
    pluginDisplayName: String,
    pluginInternalName: String? = null,
    resultUrl: String? = null,
    resultName: String = pluginDisplayName,
): List<PlayerSource> =
    this.mapIndexedNotNull { idx, link ->
        if (link.url.isBlank()) return@mapIndexedNotNull null
        val extractorName = link.source.takeIf { it.isNotBlank() }
            ?: link.name.takeIf { it.isNotBlank() && !it.trim().equals(pluginDisplayName.trim(), ignoreCase = true) }
            ?: pluginDisplayName
        val label = when {
            link.name.isBlank() -> extractorName
            link.name.trim().equals(pluginDisplayName.trim(), ignoreCase = true) -> extractorName
            else -> link.name
        }
        PlayerSource(id = "cs::$pluginDisplayName::${link.url.hashCode()}::$idx", url = link.url,
            label = label, addonName = extractorName,
            providerKey = "cs:$pluginInternalName",
            sourceName = extractorName,
            qualityTag = csQualityLabel(link.quality),
            isMagnet = link.url.startsWith("magnet:"),
            sourceRoute = pluginInternalName?.takeIf { !resultUrl.isNullOrBlank() }?.let {
                "cs:$it|||$resultUrl|||$resultName|||"
            },
            headers = buildMap { if (link.referer.isNotBlank()) put("Referer", link.referer); putAll(link.headers) })
    }

private fun csQualityLabel(q: Int): String? = when {
    q >= 2160 -> "4K"; q >= 1440 -> "1440p"; q >= 1080 -> "1080p"
    q >= 720 -> "720p"; q >= 480 -> "480p"; q >= 360 -> "360p"
    q > 0 -> "${q}p"; else -> null
}

private fun TmdbMovie.year(): Int? =
    releaseDate?.takeIf { it.isNotBlank() }?.substringBefore('-')?.toIntOrNull()

private suspend fun speedProbeAndReorder(sources: List<PlayerSource>): List<PlayerSource> {
    if (sources.size <= 1) return sources
    val probeClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS).readTimeout(2, TimeUnit.SECONDS).followRedirects(true).build()
    data class ProbeResult(val source: PlayerSource, val latencyMs: Long, val alive: Boolean)
    val results: List<ProbeResult> = kotlinx.coroutines.coroutineScope {
        sources.map { src ->
            async(Dispatchers.IO) {
                if (src.isMagnet || src.url.isBlank()) return@async ProbeResult(src, Long.MAX_VALUE, false)
                val start = System.currentTimeMillis()
                val ok = runCatching {
                    val req = Request.Builder().url(src.url).header("Range", "bytes=0-0")
                        .apply { src.headers.forEach { (k, v) -> header(k, v) } }.build()
                    probeClient.newCall(req).execute().use { resp -> resp.code in 200..299 || resp.code == 206 || resp.code == 302 }
                }.getOrElse { false }
                val latency = System.currentTimeMillis() - start
                Log.d("StreamCloud", "Speed probe ${src.addonName}/${src.qualityTag}: alive=$ok latency=${latency}ms")
                ProbeResult(src, if (ok) latency else Long.MAX_VALUE, ok)
            }
        }.awaitAll()
    }
    fun effectiveScore(r: ProbeResult): Long {
        if (!r.alive) return Long.MAX_VALUE
        val bonus = when (r.source.qualityTag) { "4K" -> 800L; "1440p" -> 600L; "1080p" -> 400L; "720p" -> 200L; "480p" -> 100L; else -> 0L }
        return r.latencyMs - bonus
    }
    return results.sortedBy { effectiveScore(it) }.map { it.source }
}
