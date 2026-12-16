package com.streamcloud.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.Icons as MaterialIcons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.streamcloud.app.data.api.TmdbCastMember
import com.streamcloud.app.data.api.TmdbCredits
import com.streamcloud.app.data.api.TmdbEpisode
import com.streamcloud.app.data.api.TmdbMovie
import com.streamcloud.app.data.api.TmdbTvSeasonSummary
import com.streamcloud.app.data.api.TmdbVideo
import com.streamcloud.app.data.library.WatchProgressEntity
import com.streamcloud.app.ui.icons.AppIcons as Icons
import com.streamcloud.app.ui.theme.rememberBannerPalette
import com.streamcloud.app.ui.theme.tvFocusGroup
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private val DetailGold = Color(0xFFF5C518)
private val DetailBg = Color(0xFF090B11)
private val DetailCardBg = Color(0xFF141824)
private val DetailGlassBg = Color(0xC01A1E2B)
private val LocalTvDetailAccent = compositionLocalOf { DetailGold }
private val LocalTvDetailOnAccent = compositionLocalOf { Color(0xFF0A0C12) }

internal enum class TvDetailTab(val label: String) {
    SEASONS("Seasons"),
    EPISODES("Episodes"),
    CAST("Cast & Crew"),
    RELATED("Related"),
    MORE_LIKE_THIS("More Like This"),
}

@Composable
internal fun TvMovieDetailView(
    movie: TmdbMovie?,
    mediaType: String,
    titleLogoUrl: String?,
    certification: String?,
    tvSeasons: List<TmdbTvSeasonSummary>,
    selectedSeason: Int?,
    onSeasonSelected: (Int) -> Unit,
    tvEpisodes: List<TmdbEpisode>,
    loadingEpisodes: Boolean,
    watchedEpisodeKeys: Set<Pair<Int, Int>>,
    credits: TmdbCredits?,
    videos: List<TmdbVideo>,
    similar: List<TmdbMovie>,
    hasRestartPoint: Boolean,
    resumeLabel: String?,
    resumeProgressFraction: Float,
    resumeMinutesLeft: Int?,
    primaryActionLabel: String,
    primaryActionEnabled: Boolean,
    primaryFocusRequester: FocusRequester,
    actionMenuFocusRequester: FocusRequester,
    onPrimaryFocusChanged: (Boolean) -> Unit,
    isWatchlisted: Boolean,
    isWatched: Boolean,
    resolverMessage: String?,
    error: String?,
    onBack: () -> Unit,
    onPlayOrResume: () -> Unit,
    onRestart: () -> Unit,
    onToggleMyList: () -> Unit,
    onToggleWatched: () -> Unit,
    onOpenSources: () -> Unit,
    onEpisodeSelected: (TmdbEpisode) -> Unit,
    onPersonClick: (Long, String) -> Unit,
    onMovieClick: (Long) -> Unit,
    onTvClick: (Long) -> Unit,
    backdropOverrideUrl: String? = null,
) {
    val displayedEpisodes = remember(tvEpisodes) {
        distinctTvEpisodesByNumber(tvEpisodes)
    }

    val context = LocalContext.current
    val artworkPalette = rememberBannerPalette(
        imageUrl = movie?.posterUrl?.takeIf { it.isNotBlank() }
            ?: backdropOverrideUrl?.takeIf { it.isNotBlank() }
            ?: movie?.backdropUrl,
        fallbackAccent = MaterialTheme.colorScheme.primary,
        fallbackOnAccent = MaterialTheme.colorScheme.onPrimary,
        fallbackBackground = DetailBg,
        fallbackSurface = DetailCardBg,
    )
    val detailAccent = artworkPalette.accent
    val scrollState = rememberScrollState()
    val episodesRowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var interactionArmed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(450L)
        interactionArmed = true
        try {
            primaryFocusRequester.requestFocus()
        } catch (_: Exception) {
        }
    }
    var overviewExpanded by remember(movie?.id) { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    val availableTabs = remember(mediaType, tvSeasons.isNotEmpty()) {
        if (mediaType == "tv" && tvSeasons.isNotEmpty()) {
            listOf(
                TvDetailTab.SEASONS,
                TvDetailTab.EPISODES,
                TvDetailTab.CAST,
                TvDetailTab.RELATED,
                TvDetailTab.MORE_LIKE_THIS,
            )
        } else {
            listOf(
                TvDetailTab.CAST,
                TvDetailTab.RELATED,
                TvDetailTab.MORE_LIKE_THIS,
            )
        }
    }
    var selectedTab by remember(availableTabs) { mutableStateOf(availableTabs.first()) }
    var showAllEpisodesGrid by remember(selectedSeason) { mutableStateOf(false) }

    val cast = remember(credits) { credits?.cast?.take(18).orEmpty() }
    val networkLogos: List<Pair<String, String?>> = remember(movie, mediaType) {
        if (mediaType == "tv") {
            movie?.networks?.map { it.name to it.logoUrl }.orEmpty()
        } else {
            movie?.productionCompanies?.filter { it.logoPath != null }?.map { it.name to it.logoUrl }.orEmpty()
        }
    }
    val youtubeVideos = remember(videos) {
        videos.filter { it.site.equals("YouTube", ignoreCase = true) }
    }

    CompositionLocalProvider(
        LocalTvDetailAccent provides detailAccent,
        LocalTvDetailOnAccent provides artworkPalette.onAccent,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DetailBg),
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState),
        ) {
            // ââ Top Cinematic Hero ââââââââââââââââââââââââââââââââââââââââ
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 430.dp),
            ) {
                val heroBackdrop = backdropOverrideUrl?.takeIf { it.isNotBlank() }
                    ?: movie?.backdropUrl
                    ?: movie?.posterUrl
                if (!heroBackdrop.isNullOrBlank()) {
                    AsyncImage(
                        model = heroBackdrop,
                        contentDescription = movie?.displayTitle,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopEnd,
                        modifier = Modifier.matchParentSize(),
                    )
                }

                // Smooth left-to-right gradient so the right artwork stays bright & sharp
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                0.00f to Color(0xFA090B11),
                                0.36f to Color(0xDC090B11),
                                0.56f to Color(0x66090B11),
                                0.78f to Color.Transparent,
                                1.00f to Color.Transparent,
                            ),
                        ),
                )
                // Smooth bottom fade into page background
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0.00f to Color(0x55090B11),
                                0.20f to Color.Transparent,
                                0.72f to Color(0x99090B11),
                                1.00f to DetailBg,
                            ),
                        ),
                )

                // Top floating navigation bar: Back (left) + Bookmark, Share, More (right)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 36.dp, vertical = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvDetailCircleIconButton(
                        icon = MaterialIcons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Back",
                        onClick = onBack,
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvDetailCircleIconButton(
                            icon = if (isWatchlisted) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = if (isWatchlisted) "Saved in My List" else "Save to My List",
                            active = isWatchlisted,
                            onClick = onToggleMyList,
                        )
                        TvDetailCircleIconButton(
                            icon = Icons.Default.Share,
                            contentDescription = "Share",
                            onClick = {
                                val shareText = buildString {
                                    append(movie?.displayTitle ?: "StreamCloud")
                                    movie?.id?.let { id ->
                                        append("\nhttps://www.themoviedb.org/")
                                        append(if (mediaType == "tv") "tv" else "movie")
                                        append("/$id")
                                    }
                                }
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(
                                            Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, shareText)
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            },
                                            "Share",
                                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
                                    )
                                }
                            },
                        )
                        Box {
                            TvDetailCircleIconButton(
                                icon = MaterialIcons.Default.MoreHoriz,
                                contentDescription = "More actions",
                                focusRequester = actionMenuFocusRequester,
                                onClick = { showMoreMenu = true },
                            )
                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                                containerColor = DetailCardBg,
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Choose source", color = Color.White) },
                                    onClick = {
                                        showMoreMenu = false
                                        onOpenSources()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (isWatched) "Mark as unwatched" else "Mark as watched",
                                            color = Color.White,
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        onToggleWatched()
                                    },
                                )
                            }
                        }
                    }
                }

                // Hero Left Metadata & Actions Column
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 42.dp, end = 42.dp, top = 74.dp, bottom = 14.dp)
                        .widthIn(max = 580.dp),
                ) {
                    // Title logo or stylized bold title
                    if (!titleLogoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = titleLogoUrl,
                            contentDescription = movie?.displayTitle,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterStart,
                            modifier = Modifier
                                .fillMaxWidth(0.70f)
                                .heightIn(max = 78.dp),
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                Modifier
                                    .width(5.dp)
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(detailAccent),
                            )
                            Text(
                                text = movie?.displayTitle.orEmpty(),
                                color = Color.White,
                                fontSize = 38.sp,
                                lineHeight = 42.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Metadata row: â 8.5 | TV-14 | 2018 | 9 Seasons | Crime â¢ Drama â¢ Comedy
                    movie?.let { m ->
                        val year = (m.releaseDate ?: m.firstAirDate)?.substringBefore('-')?.takeIf { it.length == 4 }
                        val seasonOrRuntime = if (mediaType == "tv") {
                            val count = tvSeasons.size.takeIf { it > 0 } ?: m.numberOfSeasons.takeIf { it > 0 }
                            count?.let { "$it ${if (it == 1) "Season" else "Seasons"}" }
                        } else {
                            m.displayRuntime()
                        }
                        val genresText = m.genres.map { it.name }.filter(String::isNotBlank).take(3).joinToString(" â¢ ")

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (m.voteAverage > 0.0) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = detailAccent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.1f", m.voteAverage),
                                        color = detailAccent,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            val items = listOfNotNull(
                                certification?.takeIf { it.isNotBlank() },
                                year,
                                seasonOrRuntime,
                                genresText.takeIf { it.isNotBlank() },
                            )
                            items.forEach { item ->
                                Box(
                                    Modifier
                                        .width(1.dp)
                                        .height(13.dp)
                                        .background(Color.White.copy(alpha = 0.28f)),
                                )
                                Text(
                                    text = item,
                                    color = Color.White.copy(alpha = 0.90f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Overview + golden Show More toggle
                    val overview = movie?.overview?.takeIf { it.isNotBlank() }
                    if (overview != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = overview,
                            color = Color.White.copy(alpha = 0.86f),
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = if (overviewExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (overview.length > 165) {
                            Spacer(Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { overviewExpanded = !overviewExpanded }
                                    .padding(vertical = 2.dp),
                            ) {
                                Text(
                                    text = if (overviewExpanded) "Show Less" else "Show More",
                                    color = detailAccent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Icon(
                                    imageVector = if (overviewExpanded) {
                                        MaterialIcons.Default.KeyboardArrowUp
                                    } else {
                                        Icons.Default.KeyboardArrowDown
                                    },
                                    contentDescription = null,
                                    tint = detailAccent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Action buttons: Gold Resume/Play + Restart + My List
                    Row(
                        modifier = Modifier.tvFocusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvDetailPrimaryGoldButton(
                            label = primaryActionLabel,
                            enabled = primaryActionEnabled,
                            focusRequester = primaryFocusRequester,
                            onFocusChanged = onPrimaryFocusChanged,
                            onClick = { if (interactionArmed) onPlayOrResume() },
                        )
                        if (hasRestartPoint) {
                            TvDetailGlassPillButton(
                                icon = Icons.Default.Refresh,
                                label = "Restart",
                                onClick = { if (interactionArmed) onRestart() },
                            )
                        }
                        TvDetailGlassPillButton(
                            icon = if (isWatchlisted) Icons.Default.Check else Icons.Default.Add,
                            label = if (isWatchlisted) "My List" else "My List",
                            active = isWatchlisted,
                            onClick = onToggleMyList,
                        )
                    }

                    // Resume progress bar directly under buttons
                    if (hasRestartPoint && !resumeLabel.isNullOrBlank()) {
                        Spacer(Modifier.height(14.dp))
                        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = resumeLabel,
                                    color = Color.White.copy(alpha = 0.92f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (resumeMinutesLeft != null && resumeMinutesLeft > 0) {
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = "$resumeMinutesLeft min left",
                                        color = detailAccent,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.22f)),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(resumeProgressFraction.coerceIn(0.04f, 1f))
                                        .height(6.dp)
                                        .clip(CircleShape)
                                        .background(detailAccent),
                                )
                            }
                        }
                    }

                    resolverMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                }
            }

            // ââ Pill Tab Bar ââââââââââââââââââââââââââââââââââââââââââââââ
            Box(
                modifier = Modifier
                    .padding(horizontal = 42.dp, vertical = 6.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC161A26))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                    .padding(4.dp),
            ) {
                Row(
                    modifier = Modifier.tvFocusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    availableTabs.forEach { tab ->
                        val active = tab == selectedTab
                        var focused by remember(tab) { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    when {
                                        active -> detailAccent
                                        focused -> Color.White.copy(alpha = 0.16f)
                                        else -> Color.Transparent
                                    },
                                )
                                .border(
                                    width = if (focused && !active) 1.5.dp else 0.dp,
                                    color = if (focused && !active) detailAccent else Color.Transparent,
                                    shape = CircleShape,
                                )
                                .onFocusChanged { focused = it.isFocused }
                                .clickable {
                                    selectedTab = tab
                                    val targetPx = when (tab) {
                                        TvDetailTab.SEASONS -> 380
                                        TvDetailTab.EPISODES -> 620
                                        TvDetailTab.RELATED, TvDetailTab.MORE_LIKE_THIS -> 980
                                        TvDetailTab.CAST -> 1250
                                    }
                                    scope.launch { scrollState.animateScrollTo(targetPx) }
                                }
                                .padding(horizontal = 22.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = tab.label,
                                color = if (active) Color(0xFF0A0C12) else Color.White.copy(alpha = 0.88f),
                                fontSize = 14.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // ââ Seasons Rail (visible immediately at bottom of first screen!) ââ
            if (mediaType == "tv" && tvSeasons.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Seasons",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 42.dp),
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusGroup(),
                    contentPadding = PaddingValues(horizontal = 42.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(tvSeasons, key = { it.seasonNumber }) { season ->
                        TvSeasonBannerCard(
                            season = season,
                            fallbackBackdropUrl = backdropOverrideUrl ?: movie?.backdropUrl,
                            selected = season.seasonNumber == selectedSeason,
                            onClick = { onSeasonSelected(season.seasonNumber) },
                        )
                    }
                }

                // ââ Selected Season Episodes Row ââââââââââââââââââââââââââ
                Spacer(Modifier.height(26.dp))
                val activeSeasonNumber = selectedSeason ?: tvSeasons.firstOrNull()?.seasonNumber ?: 1
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 42.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvGoldSectionHeading("Season $activeSeasonNumber")
                    if (displayedEpisodes.size > 4) {
                        var viewAllFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (viewAllFocused) detailAccent else DetailGlassBg)
                                .border(
                                    width = 1.dp,
                                    color = if (viewAllFocused) detailAccent else Color.White.copy(alpha = 0.24f),
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .onFocusChanged { viewAllFocused = it.isFocused }
                                .clickable { showAllEpisodesGrid = !showAllEpisodesGrid }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = if (showAllEpisodesGrid) "Collapse Episodes" else "View All Episodes â",
                                color = if (viewAllFocused) Color(0xFF0A0C12) else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                if (loadingEpisodes && displayedEpisodes.isEmpty()) {
                    Text(
                        text = "Loading episodesâ¦",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 42.dp, vertical = 20.dp),
                    )
                } else if (showAllEpisodesGrid) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 42.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        displayedEpisodes.chunked(4).forEach { rowEps ->
                            Row(
                                modifier = Modifier.fillMaxWidth().tvFocusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                rowEps.forEach { ep ->
                                    TvEpisodeShowcaseCard(
                                        episode = ep,
                                        fallbackBackdropUrl = movie?.backdropUrl,
                                        isWatched = (ep.seasonNumber to ep.episodeNumber) in watchedEpisodeKeys,
                                        modifier = Modifier.weight(1f),
                                        onClick = { if (interactionArmed) onEpisodeSelected(ep) },
                                    )
                                }
                                repeat(4 - rowEps.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        LazyRow(
                            state = episodesRowState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusGroup(),
                            contentPadding = PaddingValues(horizontal = 42.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(displayedEpisodes, key = { "${it.seasonNumber}:${it.episodeNumber}" }) { ep ->
                                TvEpisodeShowcaseCard(
                                    episode = ep,
                                    fallbackBackdropUrl = backdropOverrideUrl ?: movie?.backdropUrl,
                                    isWatched = (ep.seasonNumber to ep.episodeNumber) in watchedEpisodeKeys,
                                    modifier = Modifier.width(292.dp),
                                    onClick = { if (interactionArmed) onEpisodeSelected(ep) },
                                )
                            }
                        }
                        if (episodesRowState.canScrollBackward) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 10.dp)
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC161A26))
                                    .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                                    .clickable {
                                        val target = (episodesRowState.firstVisibleItemIndex - 2).coerceAtLeast(0)
                                        scope.launch { episodesRowState.animateScrollToItem(target) }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = MaterialIcons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Previous episodes",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        if (episodesRowState.canScrollForward) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 10.dp)
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC161A26))
                                    .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                                    .clickable {
                                        val target = (episodesRowState.firstVisibleItemIndex + 2)
                                            .coerceAtMost((displayedEpisodes.size - 1).coerceAtLeast(0))
                                        scope.launch { episodesRowState.animateScrollToItem(target) }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = MaterialIcons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Next episodes",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            // ââ Networks + More Like This (Side-by-Side like Image 2!) âââ
            if (networkLogos.isNotEmpty() || similar.isNotEmpty()) {
                Spacer(Modifier.height(30.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 42.dp),
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    if (networkLogos.isNotEmpty()) {
                        Column(modifier = Modifier.width(196.dp)) {
                            TvGoldSectionHeading(if (mediaType == "tv") "Networks" else "Production")
                            Spacer(Modifier.height(14.dp))
                            val (netName, netLogoUrl) = networkLogos.first()
                            var netFocused by remember { mutableStateOf(false) }
                            val netShape = RoundedCornerShape(14.dp)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(108.dp)
                                    .drawBehind {
                                        if (netFocused) {
                                            val pad = 4.dp.toPx()
                                            val r = 17.dp.toPx()
                                            drawRoundRect(
                                                color = detailAccent.copy(alpha = 0.42f),
                                                topLeft = Offset(-pad, -pad),
                                                size = Size(size.width + pad * 2, size.height + pad * 2),
                                                cornerRadius = CornerRadius(r, r),
                                            )
                                        }
                                    }
                                    .clip(netShape)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color(0xFFF3F6FC), Color(0xFFDDE4F0)),
                                        ),
                                    )
                                    .border(
                                        width = if (netFocused) 2.5.dp else 1.dp,
                                        color = if (netFocused) detailAccent else Color.White.copy(alpha = 0.25f),
                                        shape = netShape,
                                    )
                                    .onFocusChanged { netFocused = it.isFocused }
                                    .focusable()
                                    .padding(18.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (netLogoUrl != null) {
                                    AsyncImage(
                                        model = netLogoUrl,
                                        contentDescription = netName,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Text(
                                        text = netName,
                                        color = Color(0xFF0A0C12),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                    )
                                }
                            }
                        }
                    }

                    if (similar.isNotEmpty()) {
                        Column(modifier = Modifier.weight(1f)) {
                            TvGoldSectionHeading("More Like This")
                            Spacer(Modifier.height(14.dp))
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusGroup(),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(similar, key = { "similar-tv-${it.id}" }) { sm ->
                                    TvMoreLikeThisCard(
                                        item = sm,
                                        onClick = {
                                            if (mediaType == "tv") onTvClick(sm.id) else onMovieClick(sm.id)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ââ Cast & Crew ââââââââââââââââââââââââââââââââââââââââââââââ
            if (cast.isNotEmpty()) {
                Spacer(Modifier.height(30.dp))
                Box(Modifier.padding(horizontal = 42.dp)) {
                    TvGoldSectionHeading("Cast & Crew")
                }
                Spacer(Modifier.height(14.dp))
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusGroup(),
                    contentPadding = PaddingValues(horizontal = 42.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(cast, key = { "cast-tv-${it.id}-${it.order}" }) { member ->
                        TvCastCircleItem(
                            member = member,
                            onClick = { if (member.id > 0L) onPersonClick(member.id, member.name) },
                        )
                    }
                }
            }

            // ââ Trailers âââââââââââââââââââââââââââââââââââââââââââââââââ
            if (youtubeVideos.isNotEmpty()) {
                Spacer(Modifier.height(30.dp))
                Box(Modifier.padding(horizontal = 42.dp)) {
                    TvGoldSectionHeading("Trailers")
                }
                Spacer(Modifier.height(14.dp))
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusGroup(),
                    contentPadding = PaddingValues(horizontal = 42.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(youtubeVideos.take(10), key = { it.key }) { vid ->
                        TvTrailerShowcaseCard(vid) {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(vid.watchUrl))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        }
                    }
                }
            }

            error?.let {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 42.dp),
                )
            }

            Spacer(Modifier.height(48.dp))
        }
        }
    }
}

@Composable
private fun TvGoldSectionHeading(title: String) {
    val detailAccent = LocalTvDetailAccent.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .width(4.dp)
                .height(22.dp)
                .clip(CircleShape)
                .background(detailAccent),
        )
        Text(
            text = title,
            color = Color.White,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun TvDetailCircleIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean = false,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    val detailAccent = LocalTvDetailAccent.current
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(42.dp)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .drawBehind {
                if (focused) {
                    val glowRadius = size.minDimension * 0.72f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(detailAccent.copy(alpha = 0.45f), Color.Transparent),
                            center = center,
                            radius = glowRadius,
                        ),
                        radius = glowRadius,
                        center = center,
                    )
                }
            }
            .clip(CircleShape)
            .background(if (focused) Color(0xDD272B38) else Color(0x99161924))
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    focused -> detailAccent
                    active -> detailAccent.copy(alpha = 0.7f)
                    else -> Color.White.copy(alpha = 0.22f)
                },
                shape = CircleShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) detailAccent else Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun TvDetailPrimaryGoldButton(
    label: String,
    enabled: Boolean,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val detailAccent = LocalTvDetailAccent.current
    val onAccent = LocalTvDetailOnAccent.current
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .height(46.dp)
            .widthIn(min = 160.dp)
            .focusRequester(focusRequester)
            .drawBehind {
                if (focused) {
                    val pad = 4.dp.toPx()
                    val r = (size.height + pad * 2) / 2f
                    drawRoundRect(
                        color = detailAccent.copy(alpha = 0.48f),
                        topLeft = Offset(-pad, -pad),
                        size = Size(size.width + pad * 2, size.height + pad * 2),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
            }
            .clip(CircleShape)
            .background(if (enabled) detailAccent else detailAccent.copy(alpha = 0.45f))
            .border(
                width = if (focused) 2.5.dp else 0.dp,
                color = if (focused) Color.White else Color.Transparent,
                shape = CircleShape,
            )
            .onFocusChanged {
                focused = it.isFocused
                onFocusChanged(it.isFocused)
            }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 26.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = onAccent,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = label,
                color = onAccent,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TvDetailGlassPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val detailAccent = LocalTvDetailAccent.current
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .height(46.dp)
            .drawBehind {
                if (focused) {
                    val pad = 3.dp.toPx()
                    val r = (size.height + pad * 2) / 2f
                    drawRoundRect(
                        color = detailAccent.copy(alpha = 0.36f),
                        topLeft = Offset(-pad, -pad),
                        size = Size(size.width + pad * 2, size.height + pad * 2),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
            }
            .clip(CircleShape)
            .background(if (focused) Color(0xDD272B38) else DetailGlassBg)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    focused -> detailAccent
                    active -> detailAccent.copy(alpha = 0.72f)
                    else -> Color.White.copy(alpha = 0.28f)
                },
                shape = CircleShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) detailAccent else Color.White,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TvSeasonBannerCard(
    season: TmdbTvSeasonSummary,
    fallbackBackdropUrl: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val detailAccent = LocalTvDetailAccent.current
    val onAccent = LocalTvDetailOnAccent.current
    var focused by remember(season.seasonNumber) { mutableStateOf(false) }
    val highlighted = focused || selected
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .width(164.dp)
            .height(98.dp)
            .drawBehind {
                if (highlighted) {
                    val pad = if (focused) 4.dp.toPx() else 2.dp.toPx()
                    val r = 15.dp.toPx()
                    drawRoundRect(
                        color = detailAccent.copy(alpha = if (focused) 0.45f else 0.26f),
                        topLeft = Offset(-pad, -pad),
                        size = Size(size.width + pad * 2, size.height + pad * 2),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
            }
            .clip(shape)
            .background(DetailCardBg)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .border(
                width = when {
                    focused -> 2.5.dp
                    selected -> 2.dp
                    else -> 1.dp
                },
                color = when {
                    focused -> detailAccent
                    selected -> detailAccent.copy(alpha = 0.85f)
                    else -> Color.White.copy(alpha = 0.20f)
                },
                shape = shape,
            ),
    ) {
        val artUrl = season.posterPath?.takeIf { it.startsWith("http", ignoreCase = true) }
            ?: season.posterUrl
            ?: fallbackBackdropUrl
        if (!artUrl.isNullOrBlank()) {
            AsyncImage(
                model = artUrl,
                contentDescription = "Season ${season.seasonNumber}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(if (highlighted) 32.dp else 38.dp)
                .background(
                    if (highlighted) {
                        Brush.verticalGradient(
                            listOf(detailAccent.copy(alpha = 0.88f), detailAccent),
                        )
                    } else {
                        Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD090B11)))
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Season ${season.seasonNumber}",
                color = if (highlighted) onAccent else Color.White,
                fontSize = 13.sp,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TvEpisodeShowcaseCard(
    episode: TmdbEpisode,
    fallbackBackdropUrl: String?,
    isWatched: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val detailAccent = LocalTvDetailAccent.current
    val onAccent = LocalTvDetailOnAccent.current
    var focused by remember(episode.seasonNumber, episode.episodeNumber) { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val formattedDate = remember(episode.airDate) { formatEpisodeAirDate(episode.airDate) }

    Column(
        modifier = modifier
            .drawBehind {
                if (focused) {
                    val pad = 4.dp.toPx()
                    val r = 17.dp.toPx()
                    drawRoundRect(
                        color = detailAccent.copy(alpha = 0.44f),
                        topLeft = Offset(-pad, -pad),
                        size = Size(size.width + pad * 2, size.height + pad * 2),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
            }
            .clip(shape)
            .background(DetailCardBg)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) detailAccent else Color.White.copy(alpha = 0.16f),
                shape = shape,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp),
        ) {
            val still = episode.stillPath?.takeIf { it.startsWith("http", ignoreCase = true) }
                ?: episode.stillUrl
                ?: fallbackBackdropUrl
            if (!still.isNullOrBlank()) {
                AsyncImage(
                    model = still,
                    contentDescription = episode.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            1.0f to DetailCardBg,
                        ),
                    ),
            )
            // Top-left S5 E2 badge
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xC80A0C12))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "S${episode.seasonNumber} E${episode.episodeNumber}",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (isWatched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(detailAccent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Watched",
                        tint = onAccent,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            // Right-side circular play button overlapping the lower still edge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 6.dp)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (focused) detailAccent else Color(0xB80A0C12))
                    .border(
                        width = 1.5.dp,
                        color = if (focused) detailAccent else Color.White.copy(alpha = 0.72f),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play episode",
                    tint = if (focused) Color(0xFF0A0C12) else Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 2.dp),
        ) {
            Text(
                text = episode.name?.takeIf { it.isNotBlank() } ?: "Episode ${episode.episodeNumber}",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = episode.overview?.takeIf { it.isNotBlank() } ?: "No synopsis available.",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.height(34.dp),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (episode.voteAverage > 0.0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(detailAccent)
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = "IMDb",
                                    color = onAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                            Text(
                                text = String.format(Locale.US, "%.1f", episode.voteAverage),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    if (!formattedDate.isNullOrBlank()) {
                        Text(
                            text = formattedDate,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                }
                episode.runtime?.takeIf { it > 0 }?.let { mins ->
                    Text(
                        text = "${mins}m",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvMoreLikeThisCard(
    item: TmdbMovie,
    onClick: () -> Unit,
) {
    val detailAccent = LocalTvDetailAccent.current
    var focused by remember(item.id) { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .width(190.dp)
            .height(108.dp)
            .drawBehind {
                if (focused) {
                    val pad = 4.dp.toPx()
                    val r = 17.dp.toPx()
                    drawRoundRect(
                        color = detailAccent.copy(alpha = 0.42f),
                        topLeft = Offset(-pad, -pad),
                        size = Size(size.width + pad * 2, size.height + pad * 2),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
            }
            .clip(shape)
            .background(DetailCardBg)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) detailAccent else Color.White.copy(alpha = 0.18f),
                shape = shape,
            ),
    ) {
        val art = item.backdropUrl ?: item.posterUrl
        if (!art.isNullOrBlank()) {
            AsyncImage(
                model = art,
                contentDescription = item.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(40.dp)
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xDC090B11))),
                ),
            contentAlignment = Alignment.BottomStart,
        ) {
            Text(
                text = item.displayTitle,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun TvCastCircleItem(
    member: TmdbCastMember,
    onClick: () -> Unit,
) {
    val detailAccent = LocalTvDetailAccent.current
    var focused by remember(member.id) { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(96.dp)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(DetailCardBg)
                .border(
                    width = if (focused) 2.5.dp else 1.dp,
                    color = if (focused) detailAccent else Color.White.copy(alpha = 0.18f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (!member.profileUrl.isNullOrBlank()) {
                AsyncImage(
                    model = member.profileUrl,
                    contentDescription = member.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = member.name.take(1).uppercase(),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = member.name,
            color = if (focused) detailAccent else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (member.creditRole.isNotBlank()) {
            Text(
                text = member.creditRole,
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TvTrailerShowcaseCard(
    video: TmdbVideo,
    onClick: () -> Unit,
) {
    val detailAccent = LocalTvDetailAccent.current
    val onAccent = LocalTvDetailOnAccent.current
    var focused by remember(video.key) { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .width(236.dp)
            .height(132.dp)
            .clip(shape)
            .background(DetailCardBg)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) detailAccent else Color.White.copy(alpha = 0.18f),
                shape = shape,
            ),
    ) {
        AsyncImage(
            model = video.thumbnailUrl,
            contentDescription = video.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD090B11))),
                ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(40.dp)
                .clip(CircleShape)
                .background(if (focused) detailAccent else Color(0xB80A0C12))
                .border(1.5.dp, if (focused) detailAccent else Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Play trailer",
                tint = if (focused) onAccent else Color.White,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = video.name.orEmpty(),
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

private fun formatEpisodeAirDate(airDate: String?): String? {
    val raw = airDate?.trim()?.takeIf { it.length >= 10 } ?: return null
    return runCatching {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(raw.substring(0, 10)) ?: return null
        SimpleDateFormat("MMM d, yyyy", Locale.US).format(parsed)
    }.getOrNull()
}
