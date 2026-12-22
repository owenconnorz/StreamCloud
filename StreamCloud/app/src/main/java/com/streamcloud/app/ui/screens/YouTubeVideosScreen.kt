package com.streamcloud.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.newpipe.NewPipeRepository
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.newpipe.YouTubeVideoSection
import com.streamcloud.app.data.ytmusic.YouTubeFeedBlock
import com.streamcloud.app.data.ytmusic.YouTubeFeedPage
import com.streamcloud.app.data.ytmusic.YouTubeHomeRepository
import com.streamcloud.app.ui.account.YtMusicLoginActivity
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.ui.theme.tvFocusBorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class YouTubeBrowseCategory(val title: String, val query: String)

private val browseCategories = listOf(
    YouTubeBrowseCategory("Trending", "trending videos"),
    YouTubeBrowseCategory("Gaming", "popular gaming videos"),
    YouTubeBrowseCategory("Technology", "popular science and technology videos"),
    YouTubeBrowseCategory("News", "latest news videos"),
    YouTubeBrowseCategory("Music", "popular music videos"),
)

private data class YouTubeTvDestination(
    val key: String,
    val label: String,
    val icon: ImageVector,
)

private fun toYouTubeTvSections(
    page: YouTubeFeedPage,
    standaloneTitle: String,
): List<YouTubeVideoSection> {
    val sections = mutableListOf<YouTubeVideoSection>()
    val standaloneVideos = mutableListOf<YtTrack>()
    fun flushStandalone() {
        if (standaloneVideos.isNotEmpty()) {
            sections += YouTubeVideoSection(standaloneTitle, standaloneVideos.toList())
            standaloneVideos.clear()
        }
    }
    page.blocks.forEach { block ->
        when (block) {
            is YouTubeFeedBlock.Video -> standaloneVideos += block.item.track
            is YouTubeFeedBlock.Shelf -> {
                flushStandalone()
                val videos = block.items.map { it.track }
                if (videos.isNotEmpty()) sections += YouTubeVideoSection(block.title, videos)
            }
            else -> Unit
        }
    }
    flushStandalone()
    return sections
}

@Composable
fun YouTubeVideosScreen(
    onPlayVideo: (YtTrack) -> Unit,
    tvNavFocusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    onAccountClick: () -> Unit = {},
    onOpenPlugins: () -> Unit = onAccountClick,
    onOpenMusic: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenPlaylist: (String, String, String?) -> Unit = { _, _, _ -> },
    onOpenMovies: () -> Unit = {},
) {
    if (LocalUiFormFactor.current == UiFormFactor.Mobile) {
        YouTubeMobileScreen(
            onPlayVideo = onPlayVideo,
            onAccountClick = onAccountClick,
            onOpenPlugins = onOpenPlugins,
            onOpenMusic = onOpenMusic,
            onOpenDownloads = onOpenDownloads,
            onOpenPlaylist = onOpenPlaylist,
        )
    } else {
        YouTubeTvVideosScreen(
            onPlayVideo = onPlayVideo,
            tvNavFocusRequester = tvNavFocusRequester,
            onAccountClick = onAccountClick,
            onOpenMusic = onOpenMusic,
            onOpenDownloads = onOpenDownloads,
            onOpenMovies = onOpenMovies,
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun YouTubeTvVideosScreen(
    onPlayVideo: (YtTrack) -> Unit,
    tvNavFocusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    onAccountClick: () -> Unit,
    onOpenMusic: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenMovies: () -> Unit,
) {
    val context = LocalContext.current
    val services = remember(context) { ServiceLocator.get(context) }
    val scope = rememberCoroutineScope()
    val cookie by services.settings.ytMusicCookie.collectAsState(initial = "")
    val preferredStartPage by services.settings.youtubeStartPage.collectAsState(initial = "Home")
    val preferredSearchFilter by services.settings.youtubeSearchFilter.collectAsState(initial = "Videos")
    val youtubeSearchHistory by services.settings.youtubeSearchHistory.collectAsState(initial = emptyList())
    val localContentFocus = remember { FocusRequester() }
    val initialContentFocus = tvNavFocusRequester ?: localContentFocus
    val initialRailFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<YtTrack>>(emptyList()) }
    var browseSections by remember { mutableStateOf<List<YouTubeVideoSection>>(emptyList()) }
    var loadingBrowse by remember { mutableStateOf(true) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var hasSearched by remember { mutableStateOf(false) }
    var selectedDestination by remember(preferredStartPage) {
        mutableStateOf(if (preferredStartPage == "Subs") "Subscriptions" else "Home")
    }
    var searchMode by remember { mutableStateOf(false) }
    var searchFilter by remember(preferredSearchFilter) { mutableStateOf(preferredSearchFilter) }
    var initialFocusSettled by remember { mutableStateOf(false) }

    fun searchVideos(searchText: String) {
        val trimmed = searchText.trim()
        if (trimmed.isEmpty()) return
        query = trimmed
        hasSearched = true
        searching = true
        results = emptyList()
        error = null
        scope.launch {
            try {
                runCatching { services.settings.addYouTubeSearchHistory(trimmed) }
                val filter = searchFilter
                results = if (filter == "Videos") {
                    NewPipeRepository.searchYouTubeVideos(trimmed, cookie)
                } else {
                    val params = when (filter) {
                        "Shorts" -> "EgIYAQ%3D%3D"
                        "Live" -> "EgJAAQ%3D"
                        else -> null
                    }
                    val page = YouTubeHomeRepository.searchVideos(cookie, trimmed, params)
                    val fromInnerTube = page.blocks.flatMap { block ->
                        when (block) {
                            is YouTubeFeedBlock.Video -> listOf(block.item.track)
                            is YouTubeFeedBlock.Shelf -> block.items.map { it.track }
                            else -> emptyList()
                        }
                    }.distinctBy(YtTrack::url)
                    if (fromInnerTube.isNotEmpty()) {
                        fromInnerTube
                    } else {
                        NewPipeRepository.searchYouTubeVideos(
                            "$trimmed ${if (filter == "Shorts") "shorts" else "live"}",
                            cookie,
                        )
                    }
                }
                if (results.isEmpty()) error = "No videos found. Try another search."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "YouTube search could not be loaded."
            } finally {
                searching = false
            }
        }
    }

    suspend fun loadDestination(destination: String) {
        loadingBrowse = true
        searching = false
        hasSearched = false
        browseSections = emptyList()
        results = emptyList()
        error = null
        try {
            browseSections = when (destination) {
                "Home" -> NewPipeRepository.browseYouTubeVideos(cookie)
                "Subscriptions" -> {
                    if (cookie.isBlank()) {
                        error = "Sign in to see the channels you subscribe to."
                        emptyList()
                    } else {
                        val page = YouTubeHomeRepository.subscriptions(cookie)
                        val sections = toYouTubeTvSections(page, "Latest")
                        if (sections.isEmpty()) {
                            error = page.failureReason ?: "Your subscriptions feed has no videos yet."
                            emptyList()
                        } else {
                            sections
                        }
                    }
                }
                "Gaming", "News" -> {
                    val searchQuery = if (destination == "Gaming") {
                        "popular gaming videos"
                    } else {
                        "latest news videos"
                    }
                    val videos = NewPipeRepository.searchYouTubeVideos(searchQuery, cookie)
                    if (videos.isEmpty()) error = "No $destination videos were found."
                    listOf(YouTubeVideoSection(destination, videos))
                }
                else -> emptyList()
            }
            if (browseSections.isEmpty() && error == null) {
                error = "YouTube videos could not be loaded. Check your connection and try again."
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "YouTube videos could not be loaded."
            browseSections = emptyList()
        } finally {
            loadingBrowse = false
        }
    }

    LaunchedEffect(selectedDestination, cookie, searchMode) {
        if (!searchMode && selectedDestination in setOf("Home", "Subscriptions", "Gaming", "News")) {
            loadDestination(selectedDestination)
        }
    }
    LaunchedEffect(searchMode) {
        if (searchMode) {
            repeat(8) {
                delay(120L)
                if (runCatching { searchFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            }
        }
    }
    LaunchedEffect(loadingBrowse, searchMode, hasSearched, browseSections, results) {
        if (initialFocusSettled || loadingBrowse || (searchMode && !hasSearched)) return@LaunchedEffect
        val target = if (
            (searchMode && results.isNotEmpty()) ||
            (!searchMode && browseSections.isNotEmpty())
        ) {
            initialContentFocus
        } else {
            initialRailFocus
        }
        repeat(10) {
            delay(150L)
            if (runCatching { target.requestFocus() }.getOrDefault(false)) {
                initialFocusSettled = true
                return@LaunchedEffect
            }
        }
    }

    val destinations = listOf(
        YouTubeTvDestination("Home", "Home", Icons.Filled.Home),
        YouTubeTvDestination("Subscriptions", "Subscriptions", Icons.Filled.VideoLibrary),
        YouTubeTvDestination("Music", "Music", Icons.Filled.MusicNote),
        YouTubeTvDestination("Gaming", "Gaming", Icons.Filled.PlayArrow),
        YouTubeTvDestination("News", "News", Icons.Filled.PlayArrow),
        YouTubeTvDestination("Movies", "Movies & Shows", Icons.Filled.Movie),
        YouTubeTvDestination("Library", "Library", Icons.Filled.VideoLibrary),
        YouTubeTvDestination("Settings", "Settings", Icons.Filled.Settings),
    )

    Row(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF111111))
            // Keep the YouTube rail and first content row clear of the shared TV top bar.
            .padding(top = 56.dp),
    ) {
        Column(
            Modifier
                .width(200.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .background(Color(0xFF101010))
                .padding(start = 18.dp, end = 14.dp, top = 28.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.padding(start = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(width = 34.dp, height = 24.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xFFFF0033)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White)
                }
                Text(
                    "YouTube",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            YouTubeTvNavigationButton(
                label = if (cookie.isBlank()) "Sign in" else "Account",
                icon = Icons.Filled.AccountCircle,
                selected = false,
                modifier = Modifier.focusRequester(initialRailFocus),
                onClick = {
                    if (cookie.isBlank()) {
                        context.startActivity(Intent(context, YtMusicLoginActivity::class.java))
                    } else {
                        onAccountClick()
                    }
                },
            )
            YouTubeTvNavigationButton(
                label = "Search",
                icon = Icons.Filled.Search,
                selected = searchMode,
                onClick = {
                    searchMode = true
                    selectedDestination = "Search"
                    hasSearched = false
                    error = null
                },
            )
            Spacer(Modifier.height(2.dp))
            destinations.forEach { destination ->
                YouTubeTvNavigationButton(
                    label = destination.label,
                    icon = destination.icon,
                    selected = !searchMode && selectedDestination == destination.key,
                    onClick = {
                        when (destination.key) {
                            "Music" -> onOpenMusic()
                            "Movies" -> onOpenMovies()
                            "Library" -> onOpenDownloads()
                            "Settings" -> onAccountClick()
                            else -> {
                                selectedDestination = destination.key
                                searchMode = false
                                if (destination.key == "Subscriptions" && cookie.isBlank()) {
                                    context.startActivity(Intent(context, YtMusicLoginActivity::class.java))
                                }
                            }
                        }
                    },
                )
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 30.dp, end = 32.dp, top = 26.dp, bottom = 18.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (searchMode) "Search" else selectedDestination,
                    modifier = Modifier.weight(1f),
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    if (cookie.isBlank()) "Browse videos" else "Signed in to YouTube",
                    color = Color(0xFFBDBDBD),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            if (searchMode) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.weight(1f).focusRequester(searchFocus),
                        singleLine = true,
                        label = { Text("Search YouTube") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { searchVideos(query) }),
                    )
                    Button(
                        onClick = { searchVideos(query) },
                        enabled = query.isNotBlank() && !searching,
                        modifier = Modifier.height(56.dp),
                    ) {
                        if (searching) {
                            CircularProgressIndicator(
                                Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Icon(Icons.Default.Search, contentDescription = "Search videos")
                        }
                    }
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 10.dp),
                ) {
                    items(browseCategories, key = YouTubeBrowseCategory::title) { category ->
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(22.dp))
                                .clickable { searchVideos(category.query) }
                                .focusable()
                                .tvFocusBorder(RoundedCornerShape(22.dp)),
                            color = Color(0xFF2B2B2B),
                            shape = RoundedCornerShape(22.dp),
                        ) {
                            Text(
                                category.title,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 10.dp),
                ) {
                    items(listOf("Videos", "Shorts", "Live"), key = { it }) { filter ->
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(22.dp))
                                .clickable {
                                    searchFilter = filter
                                    scope.launch { services.settings.setYouTubeSearchFilter(filter) }
                                    if (hasSearched) searchVideos(query)
                                }
                                .focusable()
                                .tvFocusBorder(RoundedCornerShape(22.dp)),
                            color = if (searchFilter == filter) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color(0xFF2B2B2B)
                            },
                            shape = RoundedCornerShape(22.dp),
                        ) {
                            Text(
                                filter,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                if (!hasSearched && query.isBlank() && youtubeSearchHistory.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        Text(
                            "Recent searches",
                            color = Color(0xFFBDBDBD),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(youtubeSearchHistory, key = { it }) { recentSearch ->
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(22.dp))
                                        .clickable {
                                            query = recentSearch
                                            searchVideos(recentSearch)
                                        }
                                        .focusable()
                                        .tvFocusBorder(RoundedCornerShape(22.dp)),
                                    color = Color(0xFF2B2B2B),
                                    shape = RoundedCornerShape(22.dp),
                                ) {
                                    Text(
                                        recentSearch,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (searchMode && hasSearched) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Results for “$query”",
                        modifier = Modifier.weight(1f),
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (searching) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            }

            when {
                searchMode && results.isNotEmpty() -> LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(results, key = { _, track -> track.url }) { index, track ->
                        YouTubeSearchResult(
                            track = track,
                            onClick = { onPlayVideo(track) },
                            itemFocusRequester = if (index == 0) initialContentFocus else null,
                        )
                    }
                }
                loadingBrowse || searching -> Box(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                browseSections.isNotEmpty() -> LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    items(browseSections, key = YouTubeVideoSection::title) { section ->
                        YouTubeBrowseRail(
                            section = section,
                            onPlayVideo = onPlayVideo,
                            firstItemFocusRequester = if (section == browseSections.firstOrNull()) {
                                initialContentFocus
                            } else {
                                null
                            },
                        )
                    }
                }
                searchMode && !hasSearched -> Box(Modifier.weight(1f).fillMaxWidth())
                else -> YouTubeEmptyState(
                    message = error ?: if (searchMode) "No videos found." else "YouTube couldn't load this section.",
                    onRetry = {
                        if (searchMode) searchVideos(query)
                        else scope.launch { loadDestination(selectedDestination) }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun YouTubeTvNavigationButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(shape)
            .background(if (selected) Color(0xFFEDEDED) else Color.Transparent)
            .clickable(onClick = onClick)
            .focusable()
            .tvFocusBorder(shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(19.dp),
            tint = if (selected) Color(0xFF111111) else Color(0xFFDEDEDE),
        )
        Text(
            label,
            color = if (selected) Color(0xFF111111) else Color(0xFFE5E5E5),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun YouTubeBrowseRail(
    section: YouTubeVideoSection,
    onPlayVideo: (YtTrack) -> Unit,
    firstItemFocusRequester: FocusRequester? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            section.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(section.videos, key = { _, track -> track.url }) { index, track ->
                Column(
                    Modifier
                        .width(if (LocalUiFormFactor.current == UiFormFactor.Tv) 270.dp else 190.dp)
                        .then(
                            if (index == 0 && firstItemFocusRequester != null) {
                                Modifier.focusRequester(firstItemFocusRequester)
                            } else {
                                Modifier
                            },
                        )
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onPlayVideo(track) }
                        .focusable()
                        .tvFocusBorder(RoundedCornerShape(14.dp))
                        .padding(4.dp),
                ) {
                    AsyncImage(
                        model = track.thumbnail,
                        contentDescription = track.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (LocalUiFormFactor.current == UiFormFactor.Tv) 152.dp else 108.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentScale = ContentScale.Crop,
                    )
                    Text(
                        track.title,
                        modifier = Modifier.padding(top = 7.dp, start = 4.dp, end = 4.dp),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOf(
                            track.uploader,
                            track.viewCount.takeIf { it > 0 }?.let(::formatYouTubeViews),
                            track.durationSec.takeIf { it > 0 }?.let(::formatYouTubeDuration),
                        )
                            .filterNotNull()
                            .filter(String::isNotBlank)
                            .joinToString(" · "),
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun YouTubeSearchResult(
    track: YtTrack,
    onClick: () -> Unit,
    itemFocusRequester: FocusRequester? = null,
) {
    Row(
        Modifier
            .then(
                if (itemFocusRequester != null) Modifier.focusRequester(itemFocusRequester)
                else Modifier,
            )
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .focusable()
            .tvFocusBorder(RoundedCornerShape(14.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = track.thumbnail,
            contentDescription = track.title,
            modifier = Modifier
                .size(width = 144.dp, height = 82.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOf(
                    track.uploader,
                    track.viewCount.takeIf { it > 0 }?.let(::formatYouTubeViews),
                    track.durationSec.takeIf { it > 0 }?.let(::formatYouTubeDuration),
                )
                    .filterNotNull()
                    .filter(String::isNotBlank)
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.Default.PlayArrow,
            contentDescription = "Play ${track.title}",
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun YouTubeEmptyState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onRetry) { Text("Try again") }
    }
}

private fun formatYouTubeDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}

private fun formatYouTubeViews(count: Long): String = when {
    count >= 1_000_000_000 -> "%.1fB views".format(count / 1_000_000_000.0)
    count >= 1_000_000 -> "%.1fM views".format(count / 1_000_000.0)
    count >= 1_000 -> "%.1fK views".format(count / 1_000.0)
    else -> "$count views"
}

@OptIn(UnstableApi::class)
@Composable
internal fun YouTubeVideoPlayerRoute(
    watchUrl: String,
    title: String,
    uploader: String = "",
    onBack: () -> Unit,
    onPlayRelated: (YtTrack) -> Unit = {},
    allowMiniPlayer: Boolean = true,
    miniPlayerSession: YouTubeMiniPlayerSession? = null,
    onSessionAvailable: (YouTubeMiniPlayerSession) -> Unit = {},
    onSessionReleased: (YouTubeMiniPlayerSession) -> Unit = {},
    onMinimize: (YouTubeMiniPlayerSession) -> Unit = {},
) {
    YouTubeWatchPage(
        watchUrl = watchUrl,
        title = title,
        uploader = uploader,
        onBack = onBack,
        onPlayRelated = onPlayRelated,
        allowMiniPlayer = allowMiniPlayer,
        miniPlayerSession = miniPlayerSession,
        onSessionAvailable = onSessionAvailable,
        onSessionReleased = onSessionReleased,
        onMinimize = onMinimize,
    )
}
