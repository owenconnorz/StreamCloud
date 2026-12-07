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
import com.streamcloud.app.data.library.LibraryDb
import com.streamcloud.app.data.library.WatchedMovieEntity
import com.streamcloud.app.data.library.WatchlistEntity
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
) {
    val context = LocalContext.current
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
                val sources = links.toPlayerSources(pluginDisplayName ?: pluginInternalName)
                val sorted = if (
                    shouldPreserveFirstCloudStreamLinkOrder(
                        "cs:$pluginInternalName",
                        pluginDisplayName.orEmpty(),
                    )
                ) {
                    sources
                } else {
                    sources.sortedByDescending { it.qualityScoreCs() }
                }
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
            is CsDetailState.Ready  -> CsReadyContent(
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

        // Back button — always visible, overlaid on content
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

private fun List<ExtractorLink>.toPlayerSources(pluginDisplayName: String): List<PlayerSource> =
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
