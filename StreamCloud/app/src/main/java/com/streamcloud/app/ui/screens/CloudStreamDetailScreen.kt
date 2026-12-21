package com.streamcloud.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.graphics.vector.ImageVector
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.api.TmdbCredits
import com.streamcloud.app.data.api.TmdbEpisode
import com.streamcloud.app.data.api.TmdbGenre
import com.streamcloud.app.data.api.TmdbMovie
import com.streamcloud.app.data.api.TmdbTvSeasonSummary
import com.streamcloud.app.data.api.TmdbVideo
import com.streamcloud.app.data.library.LibraryDb
import com.streamcloud.app.data.library.WatchedMovieEntity
import com.streamcloud.app.data.library.WatchlistEntity
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.async
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.streamcloud.app.data.plugins.PluginRepository
import com.streamcloud.app.data.plugins.PluginRuntime
import com.streamcloud.app.data.shouldPreserveFirstCloudStreamLinkOrder
import com.streamcloud.app.player.PlayerSource
import com.streamcloud.app.player.WatchProgressKey
import com.streamcloud.app.player.observedSourceNamesForPriorityPicker
import com.streamcloud.app.player.prioritizeExtractorSources
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.streamcloud.app.ui.theme.BannerPalette
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Converts a raw plugin error string into a concise, user-friendly message.
 * Returns the original string for errors that don't match known patterns.
 */
private fun friendlyPluginError(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    return when {
        "JsonSyntaxException" in raw || "BEGIN_OBJECT" in raw || "BEGIN_ARRAY" in raw ->
            "Plugin received an unexpected response from its API — it may need updating."
        "IncompatibleClassChangeError" in raw ->
            "Plugin is incompatible with this version of StreamCloud."
        "ClassNotFoundException" in raw || "NoClassDefFoundError" in raw ->
            "Plugin is missing required components — try reinstalling it."
        "SocketTimeoutException" in raw || "ConnectException" in raw ->
            "Network timeout or connection error."
        "UnknownHostException" in raw ->
            "Could not reach the plugin's server — check your connection."
        "SSLException" in raw || "SSLHandshakeException" in raw ->
            "Secure connection failed. The plugin's server may be down."
        "HTTP 4" in raw || "404" in raw ->
            "The plugin's server returned an error."
        else -> raw
    }
}

private sealed class CsDetailState {
    data object Loading : CsDetailState()
    data class Error(val message: String) : CsDetailState()
    data class Ready(val response: LoadResponse) : CsDetailState()
}

// Pre-fetched source count — null = not fetched yet, -1 = failed, >= 0 = count
private sealed class SourcesState {
    data object Idle : SourcesState()
    data object Fetching : SourcesState()
    data class Done(val count: Int) : SourcesState()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudStreamDetailScreen(
    pluginInternalName: String,
    url: String,
    initialTitle: String,
    initialPoster: String?,
    autoPlayOnStart: Boolean = false,
    initialSeasonNumber: Int? = null,
    initialEpisodeNumber: Int? = null,
    onBack: () -> Unit,
    onPlay: (initialUrl: String, title: String, sources: List<PlayerSource>, progressKey: WatchProgressKey) -> Unit,
    onPersonClick: (Long, String) -> Unit = { _, _ -> },
    onMovieClick: (Long) -> Unit = {},
    onTvClick: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val isTv = LocalUiFormFactor.current == UiFormFactor.Tv
    val sl = remember { ServiceLocator.get(context.applicationContext) }
    val extractorPriorityOrder by sl.settings.streamExtractorPriorityOrder.collectAsState(initial = emptyList())
    val repo = remember { PluginRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val libraryDb = remember { LibraryDb.get(context.applicationContext) }
    val watchlistDao = libraryDb.watchlist()
    val watchedDao = libraryDb.watchedMovies()
    val syntheticId = remember(pluginInternalName, url) {
        val h = (pluginInternalName + "|" + url).hashCode().toLong()
        if (h < 0L) h else -(h + 1L)
    }
    val isDefaultWatchlisted by watchlistDao.isWatchlisted(syntheticId).collectAsState(initial = false)
    val isCustomWatchlisted by libraryDb.movieWatchlists()
        .isInAnyWatchlist(syntheticId)
        .collectAsState(initial = false)
    val isWatchlisted = isDefaultWatchlisted || isCustomWatchlisted
    val isWatched by watchedDao.isWatched(syntheticId).collectAsState(initial = false)
    var actionsExpanded by remember { mutableStateOf(false) }
    var watchlistPickerEntry by remember { mutableStateOf<WatchlistEntity?>(null) }

    var state by remember { mutableStateOf<CsDetailState>(CsDetailState.Loading) }
    var sourcesState by remember { mutableStateOf<SourcesState>(SourcesState.Idle) }
    var pluginFilePath by remember { mutableStateOf<String?>(null) }
    var pluginDisplayName by remember { mutableStateOf<String?>(null) }
    // null = idle, non-null = the `data` string of the episode/movie currently resolving
    var resolvingData by remember { mutableStateOf<String?>(null) }
    var cachedSources by remember { mutableStateOf<List<ExtractorLink>>(emptyList()) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(pluginInternalName, url) {
        val installed = repo.installed.first().firstOrNull { it.internalName == pluginInternalName }
        if (installed == null) {
            state = if (pluginInternalName.isBlank()) {
                CsDetailState.Error(
                    "Plugin information was not saved for this item. " +
                    "Please open the item again from the plugin screen and re-save it."
                )
            } else {
                CsDetailState.Error("Plugin '$pluginInternalName' is no longer installed.")
            }
            return@LaunchedEffect
        }
        pluginFilePath = installed.filePath
        pluginDisplayName = installed.name
        try {
            val lr = PluginRuntime.loadDetail(context, installed.filePath, url)
            state = if (lr == null) {
                val msg = PluginRuntime.lastErrorFor(installed.filePath)
                    ?: "Plugin returned no detail page for this item."
                CsDetailState.Error(msg)
            } else {
                // Background pre-fetch of sources for the source count badge
                val dataUrl = (lr as? MovieLoadResponse)?.dataUrl
                if (dataUrl != null) {
                    sourcesState = SourcesState.Fetching
                    scope.launch {
                        try {
                            val (links, _) = PluginRuntime.loadLinks(
                                context,
                                installed.filePath,
                                dataUrl,
                                prioritizeFirstLink = shouldPreserveFirstCloudStreamLinkOrder(
                                    "cs:${installed.internalName}",
                                    installed.name,
                                ),
                            )
                            cachedSources = links
                            sourcesState = SourcesState.Done(links.size)
                        } catch (_: Throwable) {
                            sourcesState = SourcesState.Done(0)
                        }
                    }
                }
                CsDetailState.Ready(lr)
            }
        } catch (e: Throwable) {
            state = CsDetailState.Error("Plugin failed: ${e::class.simpleName}: ${e.message}")
        }
    }

    fun resolveAndPlay(
        data: String,
        episodeTitle: String?,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
        episodeName: String? = null,
    ) {
        val path = pluginFilePath ?: return
        if (resolvingData != null) return          // already resolving — ignore double-tap
        scope.launch {
            resolvingData = data
            try {
                val links = if (data == (state as? CsDetailState.Ready)?.let {
                        (it.response as? MovieLoadResponse)?.dataUrl } && cachedSources.isNotEmpty()
                ) {
                    cachedSources
                } else {
                    val prioritizeFirstLink = shouldPreserveFirstCloudStreamLinkOrder(
                        "cs:$pluginInternalName",
                        pluginDisplayName.orEmpty(),
                    )
                    val (l, _) = PluginRuntime.loadLinks(
                        context,
                        path,
                        data,
                        prioritizeFirstLink = prioritizeFirstLink,
                    )
                    l
                }
                if (links.isEmpty()) {
                    val internalErr = PluginRuntime.lastErrorFor(path)
                    val msg = buildString {
                        append("No streams found")
                        if (!pluginDisplayName.isNullOrBlank()) append(" — $pluginDisplayName")
                        val friendly = friendlyPluginError(internalErr)
                        if (!friendly.isNullOrBlank()) append(": $friendly")
                    }
                    snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Long)
                    return@launch
                }
                val sources = links.toPlayerSources(
                    pluginDisplayName = pluginDisplayName ?: pluginInternalName,
                    pluginInternalName = pluginInternalName,
                )
                val observedNames = sources.observedSourceNamesForPriorityPicker()
                if (observedNames.isNotEmpty()) {
                    try {
                        sl.settings.rememberObservedStreamLinkNames(observedNames)
                    } catch (error: kotlinx.coroutines.CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        android.util.Log.w(
                            "CloudStreamDetail",
                            "Could not save observed link names",
                            error,
                        )
                    }
                }
                val qualityOrdered = if (
                    shouldPreserveFirstCloudStreamLinkOrder(
                        "cs:$pluginInternalName",
                        pluginDisplayName.orEmpty(),
                    )
                ) {
                    sources
                } else {
                    sources.sortedByDescending { it.qualityScoreCs() }
                }
                val sorted = prioritizeExtractorSources(qualityOrdered, extractorPriorityOrder)
                val displayTitle = listOfNotNull(initialTitle, episodeTitle).joinToString(" · ")
                val response = (state as? CsDetailState.Ready)?.response
                val poster = response?.posterUrl ?: initialPoster
                val isEpisode = episodeTitle != null
                val cloudStreamTmdbId = response?.let { loadResponse ->
                    with(LoadResponse.Companion) { loadResponse.getTMDbId() }
                }?.toLongOrNull()?.takeIf { it > 0L }
                val progressKey = WatchProgressKey(
                    tmdbId = if (isEpisode) {
                        cloudStreamTmdbId
                            ?: -((pluginInternalName + "|" + url + "|" + (episodeTitle ?: "")).hashCode().toLong())
                    } else {
                        -((pluginInternalName + "|" + url + "|" + (episodeTitle ?: "")).hashCode().toLong())
                    },
                    title = displayTitle,
                    posterUrl = poster,
                    mediaType = if (isEpisode) "tv" else "movie",
                    sourceRoute = "cs:$pluginInternalName|||$url|||$displayTitle|||${poster ?: ""}",
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    showTitle = if (isEpisode) {
                        response?.name?.takeIf { it.isNotBlank() } ?: initialTitle
                    } else {
                        null
                    },
                    episodeTitle = episodeName?.takeIf { it.isNotBlank() },
                )
                onPlay(sorted.first().url, displayTitle, sorted, progressKey)
            } catch (e: Throwable) {
                val raw = "${e::class.simpleName}: ${e.message}"
                val msg = friendlyPluginError(raw) ?: "Failed to load streams: $raw"
                snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Long)
            } finally {
                resolvingData = null
            }
        }
    }

    LaunchedEffect(
        autoPlayOnStart,
        state,
        initialSeasonNumber,
        initialEpisodeNumber,
        sourcesState,
    ) {
        if (!autoPlayOnStart) return@LaunchedEffect
        val response = (state as? CsDetailState.Ready)?.response ?: return@LaunchedEffect
        when (response) {
            is MovieLoadResponse -> {
                if (sourcesState == SourcesState.Fetching) return@LaunchedEffect
                resolveAndPlay(response.dataUrl, null)
            }
            is TvSeriesLoadResponse -> {
                val episode = response.episodes.firstOrNull {
                    (initialSeasonNumber == null || it.season == initialSeasonNumber) &&
                        (initialEpisodeNumber == null || it.episode == initialEpisodeNumber)
                } ?: if (initialSeasonNumber == null && initialEpisodeNumber == null) {
                    response.episodes.firstOrNull()
                } else {
                    null
                }
                episode?.let {
                    resolveAndPlay(
                        data = it.data,
                        episodeTitle = it.name,
                        seasonNumber = it.season,
                        episodeNumber = it.episode,
                        episodeName = it.name,
                    )
                }
            }
            is AnimeLoadResponse -> {
                val episodes = response.episodes.values.flatten()
                val episode = episodes.firstOrNull {
                    (initialSeasonNumber == null || it.season == initialSeasonNumber) &&
                        (initialEpisodeNumber == null || it.episode == initialEpisodeNumber)
                } ?: if (initialSeasonNumber == null && initialEpisodeNumber == null) {
                    episodes.firstOrNull()
                } else {
                    null
                }
                episode?.let {
                    resolveAndPlay(
                        data = it.data,
                        episodeTitle = it.name,
                        seasonNumber = it.season,
                        episodeNumber = it.episode,
                        episodeName = it.name,
                    )
                }
            }
            else -> Unit
        }
    }

    val themeColors = MaterialTheme.colorScheme
    val bannerPalette = remember(themeColors) {
        BannerPalette(
            accent = themeColors.primary,
            onAccent = themeColors.onPrimary,
            backgroundTint = themeColors.background,
            surfaceTint = themeColors.surfaceContainerHigh,
            accentContainer = themeColors.primaryContainer,
            artworkColor = themeColors.secondary,
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(bannerPalette.backgroundTint)
    ) {
        when (val s = state) {
            is CsDetailState.Loading -> CsLoadingScreen(initialTitle, bannerPalette.accent)
            is CsDetailState.Error  -> CsErrorScreen(
                s.message,
                onBack,
                bannerPalette.accent,
                bannerPalette.onAccent,
            )
            is CsDetailState.Ready  -> if (isTv) {
                CsTvReadyContent(
                    lr                = s.response,
                    sl                = sl,
                    libraryDb         = libraryDb,
                    initialTitle      = initialTitle,
                    initialPoster     = initialPoster,
                    resolvingData     = resolvingData,
                    isWatchlisted     = isWatchlisted,
                    isWatched         = isWatched,
                    onBack            = onBack,
                    onPlayMovie       = { resolveAndPlay((s.response as MovieLoadResponse).dataUrl, null) },
                    onPlayEpisode     = { ep ->
                        resolveAndPlay(
                            data = ep.data,
                            episodeTitle = ep.displayLabel(),
                            seasonNumber = ep.season,
                            episodeNumber = ep.episode,
                            episodeName = ep.name,
                        )
                    },
                    onToggleWatchlist = {
                        watchlistPickerEntry = WatchlistEntity(
                            tmdbId = syntheticId,
                            title = s.response.name.ifBlank { initialTitle },
                            posterUrl = s.response.posterUrl ?: initialPoster,
                            mediaType = "cloudstream",
                            csPlugin = pluginInternalName,
                            csUrl = url,
                        )
                    },
                    onToggleWatched = {
                        scope.launch {
                            if (isWatched) {
                                watchedDao.unmark(syntheticId)
                            } else {
                                watchedDao.mark(
                                    WatchedMovieEntity(
                                        tmdbId    = syntheticId,
                                        title     = s.response.name.ifBlank { initialTitle },
                                        posterUrl = s.response.posterUrl ?: initialPoster,
                                        mediaType = "cloudstream",
                                    )
                                )
                            }
                            com.streamcloud.app.data.nuvio.NuvioAutoSync.request(context.applicationContext)
                        }
                    },
                    onPersonClick = onPersonClick,
                    onMovieClick  = onMovieClick,
                    onTvClick     = onTvClick,
                )
            } else {
                CsReadyContent(
                lr                = s.response,
                initialTitle      = initialTitle,
                initialPoster     = initialPoster,
                pluginName        = pluginDisplayName.orEmpty(),
                bannerPalette     = bannerPalette,
                sourcesState      = sourcesState,
                resolvingData     = resolvingData,
                isWatchlisted     = isWatchlisted,
                isWatched         = isWatched,
                actionsExpanded   = actionsExpanded,
                onActionsExpanded = { actionsExpanded = it },
                onPlayMovie       = { resolveAndPlay((s.response as MovieLoadResponse).dataUrl, null) },
                onPlayEpisode     = { ep ->
                    resolveAndPlay(
                        data = ep.data,
                        episodeTitle = ep.displayLabel(),
                        seasonNumber = ep.season,
                        episodeNumber = ep.episode,
                        episodeName = ep.name,
                    )
                },
                onToggleWatchlist = {
                    watchlistPickerEntry = WatchlistEntity(
                        tmdbId = syntheticId,
                        title = s.response.name.ifBlank { initialTitle },
                        posterUrl = s.response.posterUrl ?: initialPoster,
                        mediaType = "cloudstream",
                        csPlugin = pluginInternalName,
                        csUrl = url,
                    )
                },
                onToggleWatched = {
                    scope.launch {
                        if (isWatched) {
                            watchedDao.unmark(syntheticId)
                        } else {
                            watchedDao.mark(
                                WatchedMovieEntity(
                                    tmdbId    = syntheticId,
                                    title     = s.response.name.ifBlank { initialTitle },
                                    posterUrl = s.response.posterUrl ?: initialPoster,
                                    mediaType = "cloudstream",
                                )
                            )
                        }
                        com.streamcloud.app.data.nuvio.NuvioAutoSync.request(context.applicationContext)
                    }
                },
            )
            }
        }

        // Back button — hidden when TV Ready view draws its own cinematic top bar
        if (!isTv || state !is CsDetailState.Ready) {
            Box(
                Modifier
                    .padding(16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(bannerPalette.surfaceTint.copy(alpha = 0.92f))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp))
            }
        }

        // Snackbar — anchored to the bottom so it's always visible
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    watchlistPickerEntry?.let { entry ->
        MovieWatchlistPickerDialog(
            entry = entry,
            onDismiss = { watchlistPickerEntry = null },
        )
    }
}

@Composable
private fun CsLoadingScreen(title: String, accentColor: Color) {
    val supportingTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = accentColor, strokeWidth = 2.5.dp,
                modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(16.dp))
            Text("Loading $title…", color = supportingTextColor,
                style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun CsErrorScreen(
    message: String,
    onBack: () -> Unit,
    accentColor: Color,
    onAccentColor: Color,
) {
    val titleColor = MaterialTheme.colorScheme.onBackground
    val supportingTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .padding(top = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Couldn't open item",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = titleColor)
        Spacer(Modifier.height(12.dp))
        Text(message, color = supportingTextColor,
            style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onBack,
            colors = ButtonDefaults.buttonColors(
                containerColor = accentColor,
                contentColor = onAccentColor,
            ),
            shape = RoundedCornerShape(50),
        ) { Text("Go back", color = onAccentColor) }
    }
}

@Composable
private fun CsReadyContent(
    lr: LoadResponse,
    initialTitle: String,
    initialPoster: String?,
    pluginName: String,
    bannerPalette: BannerPalette,
    sourcesState: SourcesState,
    resolvingData: String?,
    isWatchlisted: Boolean,
    isWatched: Boolean,
    actionsExpanded: Boolean,
    onActionsExpanded: (Boolean) -> Unit,
    onPlayMovie: () -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleWatched: () -> Unit,
) {
    val titleColor = MaterialTheme.colorScheme.onBackground
    val supportingTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val ratingColor = MaterialTheme.colorScheme.secondary
    val resolving = resolvingData != null
    val isSeries = lr is TvSeriesLoadResponse
    val episodes = (lr as? TvSeriesLoadResponse)?.episodes.orEmpty()
    val displayTitle = lr.name.ifBlank { initialTitle }

    // Use Score.toDouble(10) for a 0-10 scale display value
    val ratingDisplay = lr.score?.let { s ->
        val v = s.toDouble(10)
        if (v > 0) "%.1f".format(v) else null
    }

    LazyColumn(Modifier.fillMaxSize()) {

        // ── Hero backdrop ─────────────────────────────────────────────────────
        item {
            Box(Modifier.fillMaxWidth().height(340.dp)) {
                AsyncImage(
                    model = lr.backgroundPosterUrl?.takeIf { it.isNotBlank() }
                        ?: lr.posterUrl?.takeIf { it.isNotBlank() }
                        ?: initialPoster,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().background(bannerPalette.surfaceTint),
                )
                // Bottom gradient fades into the banner-tinted screen surface.
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f    to Color.Black.copy(alpha = 0.25f),
                            0.55f to Color.Transparent,
                            1f    to bannerPalette.backgroundTint,
                        )
                    )
                )
            }
        }

        // ── Metadata panel ────────────────────────────────────────────────────
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(bannerPalette.backgroundTint)
                    .padding(horizontal = 20.dp)
                    .offset(y = (-20).dp),
            ) {
                // Title
                Text(
                    displayTitle,
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 38.sp,
                    ),
                    color = titleColor,
                )
                Spacer(Modifier.height(8.dp))

                // Star · rating · year · tags
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ratingDisplay != null) {
                        Icon(Icons.Filled.Star, null, tint = ratingColor,
                            modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(ratingDisplay, color = supportingTextColor,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                        Spacer(Modifier.width(12.dp))
                    }
                    lr.year?.let { y ->
                        Text(y.toString(), color = supportingTextColor,
                            style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(12.dp))
                    }
                    lr.duration?.let { d ->
                        Text("${d}m", color = supportingTextColor,
                            style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(12.dp))
                    }
                    if (pluginName.isNotBlank()) {
                        Text(pluginName, color = supportingTextColor.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(Modifier.height(20.dp))

                // ── Action row — Play + Bookmark ───────────────────────────
                if (!isSeries) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // Play button
                        val playLabel = when {
                            resolving -> "Finding streams…"
                            sourcesState is SourcesState.Done && (sourcesState as SourcesState.Done).count > 0 ->
                                "Play Movie"
                            sourcesState is SourcesState.Fetching -> "Play Movie"
                            else -> "Play Movie"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .clip(RoundedCornerShape(50))
                                .background(bannerPalette.accent)
                                .clickable(enabled = !resolving, onClick = onPlayMovie)
                                .padding(horizontal = 20.dp),
                        ) {
                            if (resolving) {
                                CircularProgressIndicator(
                                    Modifier.size(18.dp), strokeWidth = 2.dp,
                                    color = bannerPalette.onAccent,
                                )
                                Spacer(Modifier.width(10.dp))
                            } else {
                                Icon(Icons.Default.PlayArrow, null, tint = bannerPalette.onAccent,
                                    modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                playLabel,
                                color = bannerPalette.onAccent,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        AnimatedVisibility(
                            visible = actionsExpanded,
                            enter = fadeIn() + expandHorizontally(expandFrom = Alignment.End),
                            exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CsActionCircle(
                                    icon = if (isWatchlisted) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    active = isWatchlisted,
                                    activeColor = bannerPalette.accent,
                                    surfaceColor = bannerPalette.surfaceTint,
                                    onClick = onToggleWatchlist,
                                )
                                CsActionCircle(
                                    icon = if (isWatched) Icons.Default.CheckCircle else Icons.Default.Check,
                                    active = isWatched,
                                    activeColor = bannerPalette.accent,
                                    surfaceColor = bannerPalette.surfaceTint,
                                    onClick = onToggleWatched,
                                )
                            }
                        }
                        CsActionCircle(
                            icon = if (actionsExpanded) Icons.Default.Close else Icons.Default.MoreVert,
                            active = false,
                            activeColor = bannerPalette.accent,
                            surfaceColor = bannerPalette.surfaceTint,
                            onClick = { onActionsExpanded(!actionsExpanded) },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }

                if (!isSeries) {
                    // ── Tags ───────────────────────────────────────────────────
                    val tags = lr.tags
                    if (!tags.isNullOrEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            tags.take(4).forEach { tag ->
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(bannerPalette.surfaceTint)
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(tag, color = supportingTextColor,
                                        style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    // ── Overview ───────────────────────────────────────────────
                    lr.plot?.takeIf { it.isNotBlank() }?.let { plot ->
                        Spacer(Modifier.height(24.dp))
                        Text("Overview",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = titleColor)
                        Spacer(Modifier.height(8.dp))
                        Text(plot, color = supportingTextColor,
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp))
                    }
                }

                // ── Episodes heading ───────────────────────────────────────
                if (isSeries) {
                    Spacer(Modifier.height(24.dp))
                    Text("Episodes",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = titleColor)
                    Spacer(Modifier.height(8.dp))
                }

                Spacer(Modifier.height(8.dp))
            }
        }

        // ── Episode list ──────────────────────────────────────────────────────
        if (isSeries) {
            items(episodes,
                key = { ep -> ep.season.toString() + ":" + ep.episode + ":" + ep.data.hashCode() }
            ) { ep ->
                EpisodeRow(
                    ep = ep,
                    isResolving = resolvingData == ep.data,
                    disabled = resolving,
                    accentColor = bannerPalette.accent,
                    surfaceColor = bannerPalette.surfaceTint,
                    onClick = { onPlayEpisode(ep) },
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }

        // Keep secondary series metadata below the episode list so episodes are
        // immediately available after the title and essential controls.
        if (isSeries) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(bannerPalette.backgroundTint)
                        .padding(horizontal = 20.dp),
                ) {
                    // ── Tags ───────────────────────────────────────────────
                    val tags = lr.tags
                    if (!tags.isNullOrEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            tags.take(4).forEach { tag ->
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(bannerPalette.surfaceTint)
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(tag, color = supportingTextColor,
                                        style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    // ── Overview ────────────────────────────────────────────
                    lr.plot?.takeIf { it.isNotBlank() }?.let { plot ->
                        Spacer(Modifier.height(24.dp))
                        Text("Overview",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = titleColor)
                        Spacer(Modifier.height(8.dp))
                        Text(plot, color = supportingTextColor,
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp))
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    ep: Episode,
    isResolving: Boolean,
    disabled: Boolean,
    accentColor: Color,
    surfaceColor: Color,
    onClick: () -> Unit,
) {
    val titleColor = MaterialTheme.colorScheme.onSurface
    val supportingTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isResolving) surfaceColor.copy(alpha = 0.6f) else surfaceColor)
            .clickable(enabled = !disabled, onClick = onClick)
            .padding(12.dp),
    ) {
        if (!ep.posterUrl.isNullOrBlank()) {
            AsyncImage(
                model = ep.posterUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 112.dp, height = 68.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(surfaceColor),
            )
            Spacer(Modifier.width(12.dp))
        } else {
            Box(
                Modifier
                    .size(width = 52.dp, height = 52.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(surfaceColor),
                contentAlignment = Alignment.Center,
            ) {
                if (isResolving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = accentColor,
                    )
                } else {
                    Icon(Icons.Default.PlayArrow, null, tint = supportingTextColor,
                        modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                ep.displayLabel(),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (isResolving) titleColor.copy(alpha = 0.6f) else titleColor,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (isResolving) {
                Spacer(Modifier.height(3.dp))
                Text("Finding streams…", style = MaterialTheme.typography.bodySmall,
                    color = accentColor.copy(alpha = 0.8f))
            } else {
                ep.description?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(3.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall,
                        color = supportingTextColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (isResolving) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = accentColor,
            )
        } else {
            Icon(Icons.Default.PlayArrow, null, tint = accentColor,
                modifier = Modifier.size(20.dp))
        }
    }
}

private fun Episode.displayLabel(): String {
    val parts = mutableListOf<String>()
    if (season != null && episode != null) parts += "S${season}E${episode}"
    name?.takeIf { it.isNotBlank() }?.let { parts += it }
    if (parts.isEmpty()) parts += "Episode"
    return parts.joinToString(" · ")
}

private fun List<ExtractorLink>.toPlayerSources(
    pluginDisplayName: String,
    pluginInternalName: String,
): List<PlayerSource> =
    this.mapIndexedNotNull { idx, link ->
        if (link.url.isBlank()) return@mapIndexedNotNull null
        // link.source = individual extractor name (e.g. "4KHDHub", "Vidcloud").
        // link.name   = label set by plugin — often just the plugin display name;
        //               richer extractors set it to full detail including server/quality.
        // Always show at minimum the extractor name so users can tell sources apart.
        val extractorName = link.source.takeIf { it.isNotBlank() } ?: pluginDisplayName
        val label = when {
            link.name.isBlank() -> extractorName
            link.name.trim().equals(pluginDisplayName.trim(), ignoreCase = true) -> extractorName
            else -> link.name
        }
        PlayerSource(
            id = "cs::$pluginDisplayName::${link.url.hashCode()}::$idx",
            url = link.url,
            label = label,
            addonName = extractorName,
            providerKey = "cs:$pluginInternalName",
            sourceName = extractorName,
            qualityTag = qualityLabel(link.quality),
            isMagnet = link.url.startsWith("magnet:"),
            headers = buildMap {
                if (link.referer.isNotBlank()) put("Referer", link.referer)
                putAll(link.headers)
            },
        )
    }

@Composable
private fun CsActionCircle(
    icon: ImageVector,
    active: Boolean,
    activeColor: Color,
    surfaceColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) activeColor.copy(alpha = 0.18f) else surfaceColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}

private fun qualityLabel(q: Int): String? = when {
    q >= 2160 -> "4K"
    q >= 1440 -> "1440p"
    q >= 1080 -> "1080p"
    q >= 720  -> "720p"
    q >= 480  -> "480p"
    q >= 360  -> "360p"
    q > 0     -> "${q}p"
    else      -> null
}

private fun PlayerSource.qualityScoreCs(): Int {
    val q = when (qualityTag) {
        "4K"    -> 4
        "1440p" -> 3
        "1080p" -> 3
        "720p"  -> 2
        "480p"  -> 1
        else    -> 0
    }
    return q * 10 + if (!isMagnet) 1 else 0
}

@Composable
private fun CsTvReadyContent(
    lr: LoadResponse,
    sl: ServiceLocator,
    libraryDb: LibraryDb,
    initialTitle: String,
    initialPoster: String?,
    resolvingData: String?,
    isWatchlisted: Boolean,
    isWatched: Boolean,
    onBack: () -> Unit,
    onPlayMovie: () -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleWatched: () -> Unit,
    onPersonClick: (Long, String) -> Unit,
    onMovieClick: (Long) -> Unit,
    onTvClick: (Long) -> Unit,
) {
    val isSeries = lr is TvSeriesLoadResponse || lr is AnimeLoadResponse
    val mediaType = if (isSeries) "tv" else "movie"
    val displayTitle = lr.name.ifBlank { initialTitle }
    val csEpisodes: List<Episode> = remember(lr) {
        when (lr) {
            is TvSeriesLoadResponse -> lr.episodes
            is AnimeLoadResponse -> lr.episodes.values.flatten()
            else -> emptyList()
        }
    }
    val csSeasonNumbers = remember(csEpisodes) {
        csEpisodes.map { (it.season ?: 1).coerceAtLeast(1) }.distinct().sorted()
    }
    var selectedSeason by remember(lr) { mutableStateOf(csSeasonNumbers.firstOrNull() ?: 1) }

    val primaryFocusRequester = remember { FocusRequester() }
    val actionMenuFocusRequester = remember { FocusRequester() }

    // TMDB enrichment state (non-blocking — screen renders immediately from LoadResponse)
    var resolvedTmdbId by remember(lr) {
        mutableStateOf(
            with(LoadResponse.Companion) { lr.getTMDbId() }?.toLongOrNull()?.takeIf { it > 0L }
        )
    }
    var tmdbMovie by remember(lr) { mutableStateOf<TmdbMovie?>(null) }
    var titleLogoUrl by remember(lr) { mutableStateOf<String?>(null) }
    var certification by remember(lr) { mutableStateOf<String?>(null) }
    var credits by remember(lr) { mutableStateOf<TmdbCredits?>(null) }
    var videos by remember(lr) { mutableStateOf<List<TmdbVideo>>(emptyList()) }
    var similar by remember(lr) { mutableStateOf<List<TmdbMovie>>(emptyList()) }
    var tmdbSeasonEpisodes by remember(lr, selectedSeason) { mutableStateOf<List<TmdbEpisode>>(emptyList()) }

    LaunchedEffect(lr) {
        val tmdbId = resolvedTmdbId ?: runCatching {
            val results = if (isSeries) {
                sl.tmdb.searchTv(sl.tmdbApiKey, displayTitle).results
            } else {
                sl.tmdb.search(sl.tmdbApiKey, displayTitle).results
            }
            val yearStr = lr.year?.toString()
            results.firstOrNull { candidate ->
                val cYear = (candidate.releaseDate ?: candidate.firstAirDate)?.take(4)
                yearStr != null && cYear == yearStr
            }?.id ?: results.firstOrNull()?.id
        }.getOrNull()?.takeIf { it > 0L }
        if (tmdbId == null) return@LaunchedEffect
        resolvedTmdbId = tmdbId

        val detailJob = async {
            runCatching {
                if (isSeries) sl.tmdb.tvDetails(tmdbId, sl.tmdbApiKey)
                else sl.tmdb.details(tmdbId, sl.tmdbApiKey)
            }.getOrNull()
        }
        val logoJob = async {
            runCatching {
                sl.tmdb.images(mediaType, tmdbId, sl.tmdbApiKey).logos
                    .sortedWith(
                        compareBy<com.streamcloud.app.data.api.TmdbTitleLogo> { logo ->
                            when {
                                logo.language?.equals("en", ignoreCase = true) == true -> 0
                                logo.language == null -> 1
                                else -> 2
                            }
                        }.thenByDescending { logo -> logo.voteAverage }
                            .thenByDescending { logo -> logo.width },
                    )
                    .firstOrNull()?.imageUrl
            }.getOrNull()
        }
        val certJob = async {
            runCatching {
                if (isSeries) {
                    sl.tmdb.tvContentRatings(tmdbId, sl.tmdbApiKey).results
                        .firstOrNull { it.country == "US" }?.rating?.takeIf { it.isNotBlank() }
                } else {
                    sl.tmdb.movieReleaseDates(tmdbId, sl.tmdbApiKey).results
                        .firstOrNull { it.country == "US" }
                        ?.releaseDates?.filter { it.certification.isNotBlank() }
                        ?.maxByOrNull { it.type }?.certification
                }
            }.getOrNull()
        }
        val creditsJob = async {
            runCatching {
                if (isSeries) sl.tmdb.tvCredits(tmdbId, sl.tmdbApiKey)
                else sl.tmdb.movieCredits(tmdbId, sl.tmdbApiKey)
            }.getOrNull()
        }
        val videosJob = async {
            runCatching {
                if (isSeries) sl.tmdb.tvVideos(tmdbId, sl.tmdbApiKey).results
                else sl.tmdb.videos(tmdbId, sl.tmdbApiKey).results
            }.getOrDefault(emptyList())
        }
        val similarJob = async {
            runCatching {
                if (isSeries) sl.tmdb.tvSimilar(tmdbId, sl.tmdbApiKey).results
                else sl.tmdb.movieSimilar(tmdbId, sl.tmdbApiKey).results
            }.getOrDefault(emptyList())
        }

        tmdbMovie = detailJob.await()
        titleLogoUrl = logoJob.await()
        certification = certJob.await()
        credits = creditsJob.await()
        videos = videosJob.await()
        similar = similarJob.await()
    }

    LaunchedEffect(resolvedTmdbId, selectedSeason, isSeries) {
        val tid = resolvedTmdbId ?: return@LaunchedEffect
        if (!isSeries) return@LaunchedEffect
        tmdbSeasonEpisodes = runCatching {
            sl.tmdb.tvSeasonDetail(tid, selectedSeason, sl.tmdbApiKey).episodes
        }.getOrDefault(emptyList())
    }

    val watchProgressDao = remember { libraryDb.watchProgress() }
    val progressTmdbId = resolvedTmdbId ?: 0L
    val inProgressEpisode by watchProgressDao
        .latestInProgressEpisode(progressTmdbId, "tv")
        .collectAsState(initial = null)
    val inProgressMovie by watchProgressDao
        .observeByKey(progressTmdbId, "movie", seasonNumber = 0, episodeNumber = 0)
        .collectAsState(initial = null)
    val activeProgress = if (isSeries) inProgressEpisode else inProgressMovie
    val hasRestartPoint = activeProgress?.positionMs?.let { it > 5_000L } == true
    val resumeFraction = activeProgress?.let { p ->
        if (p.durationMs > 0L) (p.positionMs.toFloat() / p.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    } ?: 0f
    val resumeMinutesLeft = activeProgress?.let { p ->
        if (p.durationMs > p.positionMs) {
            (((p.durationMs - p.positionMs) + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
        } else null
    }
    val resumeLabel = if (isSeries) {
        inProgressEpisode?.let { p ->
            val epTitle = csEpisodes.firstOrNull {
                (it.season ?: 1) == p.seasonNumber && (it.episode ?: 0) == p.episodeNumber
            }?.name
            buildString {
                append("S${p.seasonNumber} E${p.episodeNumber}")
                if (!epTitle.isNullOrBlank()) append(" • $epTitle")
            }
        }
    } else {
        displayTitle
    }

    val fallbackBackdrop = lr.backgroundPosterUrl?.takeIf { it.isNotBlank() }
        ?: lr.posterUrl?.takeIf { it.isNotBlank() }
        ?: initialPoster

    val effectiveMovie = remember(tmdbMovie, lr, displayTitle, csSeasonNumbers) {
        tmdbMovie ?: TmdbMovie(
            id = resolvedTmdbId ?: 0L,
            title = if (!isSeries) displayTitle else null,
            name = if (isSeries) displayTitle else null,
            voteAverage = lr.score?.toDouble(10) ?: 0.0,
            releaseDate = if (!isSeries) lr.year?.let { "$it-01-01" } else null,
            firstAirDate = if (isSeries) lr.year?.let { "$it-01-01" } else null,
            overview = lr.plot,
            runtime = lr.duration,
            genres = lr.tags.orEmpty().mapIndexed { idx, tag -> TmdbGenre(id = idx, name = tag) },
            numberOfSeasons = csSeasonNumbers.size,
        )
    }

    val displaySeasons = remember(tmdbMovie, csSeasonNumbers, csEpisodes) {
        val tmdbMap = tmdbMovie?.seasons?.associateBy { it.seasonNumber }.orEmpty()
        csSeasonNumbers.map { seasonNum ->
            val tmdbSeason = tmdbMap[seasonNum]
            val firstEpPoster = csEpisodes.firstOrNull { (it.season ?: 1) == seasonNum }?.posterUrl
            TmdbTvSeasonSummary(
                seasonNumber = seasonNum,
                episodeCount = csEpisodes.count { (it.season ?: 1) == seasonNum },
                name = tmdbSeason?.name ?: "Season $seasonNum",
                posterPath = tmdbSeason?.posterPath ?: firstEpPoster,
            )
        }
    }

    val seasonCsEpisodes = remember(csEpisodes, selectedSeason) {
        csEpisodes.filter { (it.season ?: 1).coerceAtLeast(1) == selectedSeason }
    }
    val displayEpisodes = remember(seasonCsEpisodes, tmdbSeasonEpisodes, selectedSeason) {
        val tmdbEpMap = tmdbSeasonEpisodes.associateBy { it.episodeNumber }
        seasonCsEpisodes.mapIndexed { idx, ep ->
            val epNum = ep.episode ?: (idx + 1)
            val tmdbEp = tmdbEpMap[epNum]
            TmdbEpisode(
                episodeNumber = epNum,
                seasonNumber = selectedSeason,
                name = ep.name?.takeIf { it.isNotBlank() } ?: tmdbEp?.name ?: "Episode $epNum",
                overview = ep.description?.takeIf { it.isNotBlank() } ?: tmdbEp?.overview,
                stillPath = tmdbEp?.stillPath ?: ep.posterUrl,
                runtime = ep.runTime ?: tmdbEp?.runtime,
                voteAverage = tmdbEp?.voteAverage ?: (ep.score?.toDouble(10) ?: 0.0),
                airDate = tmdbEp?.airDate,
            )
        }
    }

    val primaryActionLabel = when {
        resolvingData != null -> "Loading…"
        hasRestartPoint -> "Resume"
        else -> "Play"
    }

    TvMovieDetailView(
        movie = effectiveMovie,
        mediaType = mediaType,
        titleLogoUrl = titleLogoUrl,
        certification = certification,
        tvSeasons = displaySeasons,
        selectedSeason = selectedSeason,
        onSeasonSelected = { selectedSeason = it },
        tvEpisodes = displayEpisodes,
        loadingEpisodes = false,
        watchedEpisodeKeys = emptySet(),
        credits = credits,
        videos = videos,
        similar = similar,
        hasRestartPoint = hasRestartPoint,
        resumeLabel = resumeLabel,
        resumeProgressFraction = resumeFraction,
        resumeMinutesLeft = resumeMinutesLeft,
        primaryActionLabel = primaryActionLabel,
        primaryActionEnabled = resolvingData == null && (lr is MovieLoadResponse || csEpisodes.isNotEmpty()),
        primaryFocusRequester = primaryFocusRequester,
        actionMenuFocusRequester = actionMenuFocusRequester,
        onPrimaryFocusChanged = {},
        isWatchlisted = isWatchlisted,
        isWatched = isWatched,
        resolverMessage = null,
        error = null,
        onBack = onBack,
        onPlayOrResume = {
            if (isSeries) {
                val targetEp = inProgressEpisode?.let { p ->
                    csEpisodes.firstOrNull {
                        (it.season ?: 1) == p.seasonNumber && (it.episode ?: 0) == p.episodeNumber
                    }
                } ?: seasonCsEpisodes.firstOrNull() ?: csEpisodes.firstOrNull()
                if (targetEp != null) onPlayEpisode(targetEp)
            } else {
                onPlayMovie()
            }
        },
        onRestart = {
            if (isSeries) {
                val targetEp = inProgressEpisode?.let { p ->
                    csEpisodes.firstOrNull {
                        (it.season ?: 1) == p.seasonNumber && (it.episode ?: 0) == p.episodeNumber
                    }
                } ?: csEpisodes.firstOrNull()
                if (targetEp != null) onPlayEpisode(targetEp)
            } else {
                onPlayMovie()
            }
        },
        onToggleMyList = onToggleWatchlist,
        onToggleWatched = onToggleWatched,
        onOpenSources = {
            if (isSeries) {
                val targetEp = seasonCsEpisodes.firstOrNull() ?: csEpisodes.firstOrNull()
                if (targetEp != null) onPlayEpisode(targetEp)
            } else {
                onPlayMovie()
            }
        },
        onEpisodeSelected = { tmdbEp ->
            val match = seasonCsEpisodes.firstOrNull {
                (it.episode ?: 0) == tmdbEp.episodeNumber
            } ?: seasonCsEpisodes.getOrNull((tmdbEp.episodeNumber - 1).coerceAtLeast(0))
            if (match != null) onPlayEpisode(match)
        },
        onPersonClick = onPersonClick,
        onMovieClick = onMovieClick,
        onTvClick = onTvClick,
        backdropOverrideUrl = tmdbMovie?.backdropUrl ?: fallbackBackdrop,
    )
}
