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
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.newpipe.YouTubeVideoSection
import com.streamcloud.app.data.ytmusic.YouTubeFeedBlock
import com.streamcloud.app.data.ytmusic.YouTubeFeedPage
import com.streamcloud.app.data.ytmusic.YouTubeVideoPlaylist
import com.streamcloud.app.data.ytmusic.YouTubeSubscribedChannel
import com.streamcloud.app.data.youtube.YouTubeSearchFilters
import com.streamcloud.app.data.youtube.YouTubeVideoApi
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
    onOpenChannel: (String, String, String?) -> Unit = { _, _, _ -> },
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
            onOpenChannel = onOpenChannel,
        )
    } else {
        YouTubeTvVideosScreen(
            onPlayVideo = onPlayVideo,
            tvNavFocusRequester = tvNavFocusRequester,
            onAccountClick = onAccountClick,
            onOpenMusic = onOpenMusic,
            onOpenDownloads = onOpenDownloads,
            onOpenMovies = onOpenMovies,
            onOpenPlaylist = onOpenPlaylist,
            onOpenChannel = onOpenChannel,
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
    onOpenPlaylist: (String, String, String?) -> Unit,
    onOpenChannel: (String, String, String?) -> Unit,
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
    var searchChannels by remember { mutableStateOf<List<YouTubeSubscribedChannel>>(emptyList()) }
    var searchPlaylists by remember { mutableStateOf<List<YouTubeVideoPlaylist>>(emptyList()) }
    var browseSections by remember { mutableStateOf<List<YouTubeVideoSection>>(emptyList()) }
    var youtubePlaylists by remember { mutableStateOf<List<YouTubeVideoPlaylist>>(emptyList()) }
    var subscriptionChannels by remember { mutableStateOf<List<YouTubeSubscribedChannel>>(emptyList()) }
    var loadingBrowse by remember { mutableStateOf(true) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var hasSearched by remember { mutableStateOf(false) }
    var selectedDestination by remember(preferredStartPage) {
        mutableStateOf(
            when (preferredStartPage) {
                "Subs" -> "Subscriptions"
                "Shorts" -> "Shorts"
                "You" -> "You"
                else -> "Home"
            },
        )
    }
    var selectedYouTab by remember { mutableStateOf("Recent") }
    var searchMode by remember { mutableStateOf(false) }
    var searchFilter by remember(preferredSearchFilter) { mutableStateOf(preferredSearchFilter) }
    var searchSelection by remember(preferredSearchFilter) {
        mutableStateOf(YouTubeSearchFilters.quickFilter(preferredSearchFilter))
    }
    var showSearchFilters by remember { mutableStateOf(false) }
    var initialFocusSettled by remember { mutableStateOf(false) }

    fun searchVideos(
        searchText: String,
        selection: YouTubeSearchFilters = searchSelection,
    ) {
        val trimmed = searchText.trim()
        if (trimmed.isEmpty()) return
        query = trimmed
        hasSearched = true
        searching = true
        results = emptyList()
        searchChannels = emptyList()
        searchPlaylists = emptyList()
        error = null
        scope.launch {
            try {
                runCatching { services.settings.addYouTubeSearchHistory(trimmed) }
                val quickFilter = selection.quickFilterLabel()
                results = if (quickFilter == "Videos") {
                    YouTubeVideoApi.search(trimmed, cookie)
                } else {
                    val page = YouTubeVideoApi.searchPage(cookie, trimmed, selection.toParams())
                    searchChannels = page.blocks
                        .filterIsInstance<YouTubeFeedBlock.Channel>()
                        .map(YouTubeFeedBlock.Channel::channel)
                        .distinctBy(YouTubeSubscribedChannel::channelId)
                    searchPlaylists = page.blocks
                        .filterIsInstance<YouTubeFeedBlock.Playlist>()
                        .map(YouTubeFeedBlock.Playlist::playlist)
                        .distinctBy(YouTubeVideoPlaylist::playlistId)
                    val fromInnerTube = page.blocks.flatMap { block ->
                        when (block) {
                            is YouTubeFeedBlock.Video -> listOf(block.item.track)
                            is YouTubeFeedBlock.Shelf -> block.items.map { it.track }
                            else -> emptyList()
                        }
                    }.distinctBy(YtTrack::url)
                    if (fromInnerTube.isNotEmpty() || searchChannels.isNotEmpty() || searchPlaylists.isNotEmpty()) {
                        fromInnerTube
                    } else if (
                        quickFilter == "All" || quickFilter == "Shorts" ||
                        quickFilter == "Live" || quickFilter == "Movies"
                    ) {
                        YouTubeVideoApi.search(
                            when (quickFilter) {
                                "Shorts" -> "$trimmed shorts"
                                "Live" -> "$trimmed live"
                                "Movies" -> "$trimmed movie"
                                else -> trimmed
                            },
                            cookie,
                        )
                    } else {
                        emptyList()
                    }
                }
                if (results.isEmpty() && searchChannels.isEmpty() && searchPlaylists.isEmpty()) {
                    error = "No results found. Try another search."
                }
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
        youtubePlaylists = emptyList()
        results = emptyList()
        error = null
        try {
            browseSections = when (destination) {
                "Home" -> YouTubeVideoApi.browse(cookie)
                "Shorts" -> {
                    val page = YouTubeVideoApi.shorts(cookie)
                    val sections = toYouTubeTvSections(page, "Shorts")
                    if (sections.isEmpty()) error = page.failureReason ?: "No Shorts were found."
                    sections
                }
                "Subscriptions" -> {
                    if (cookie.isBlank()) {
                        error = "Sign in to see the channels you subscribe to."
                        emptyList()
                    } else {
                        val page = YouTubeVideoApi.subscriptions(cookie)
                        val sections = toYouTubeTvSections(page, "Latest")
                        if (sections.isEmpty()) {
                            error = page.failureReason ?: "Your subscriptions feed has no videos yet."
                            emptyList()
                        } else {
                            sections
                        }
                    }
                }
                "You" -> {
                    if (cookie.isBlank()) {
                        error = "Sign in to see your YouTube library."
                        emptyList()
                    } else {
                        val page = when (selectedYouTab) {
                            "Watch later" -> YouTubeVideoApi.watchLater(cookie)
                            "Liked videos" -> YouTubeVideoApi.likedVideos(cookie)
                            "Playlists" -> YouTubeVideoApi.library(cookie)
                            else -> YouTubeVideoApi.history(cookie)
                        }
                        if (selectedYouTab == "Playlists") {
                            youtubePlaylists = page.blocks
                                .filterIsInstance<YouTubeFeedBlock.Playlist>()
                                .map(YouTubeFeedBlock.Playlist::playlist)
                                .distinctBy(YouTubeVideoPlaylist::playlistId)
                            if (youtubePlaylists.isEmpty()) {
                                error = page.failureReason ?: "No video playlists were found for this account."
                            }
                            emptyList()
                        } else {
                            val sections = toYouTubeTvSections(page, selectedYouTab)
                            if (sections.isEmpty()) {
                                error = page.failureReason ?: "This YouTube library section is empty."
                            }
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
                    val videos = YouTubeVideoApi.search(searchQuery, cookie)
                    if (videos.isEmpty()) error = "No $destination videos were found."
                    listOf(YouTubeVideoSection(destination, videos))
                }
                else -> emptyList()
            }
            if (browseSections.isEmpty() && youtubePlaylists.isEmpty() && error == null) {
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

    LaunchedEffect(selectedDestination, selectedYouTab, cookie, searchMode) {
        if (!searchMode &&
            selectedDestination in setOf("Home", "Subscriptions", "Shorts", "You", "Gaming", "News")
        ) {
            loadDestination(selectedDestination)
        }
    }
    LaunchedEffect(selectedDestination, cookie) {
        if (selectedDestination != "Subscriptions" || cookie.isBlank()) {
            subscriptionChannels = emptyList()
            return@LaunchedEffect
        }
        try {
            subscriptionChannels = YouTubeVideoApi.subscriptionChannels(cookie)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            subscriptionChannels = emptyList()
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
            (searchMode && (results.isNotEmpty() || searchChannels.isNotEmpty() || searchPlaylists.isNotEmpty())) ||
            (!searchMode &&
                (browseSections.isNotEmpty() || youtubePlaylists.isNotEmpty() || subscriptionChannels.isNotEmpty()))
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
        YouTubeTvDestination("Shorts", "Shorts", Icons.Filled.PlayArrow),
        YouTubeTvDestination("You", "You", Icons.Filled.AccountCircle),
        YouTubeTvDestination("Music", "Music", Icons.Filled.MusicNote),
        YouTubeTvDestination("Gaming", "Gaming", Icons.Filled.PlayArrow),
        YouTubeTvDestination("News", "News", Icons.Filled.PlayArrow),
        YouTubeTvDestination("Movies", "Movies & Shows", Icons.Filled.Movie),
        YouTubeTvDestination("Downloads", "Downloads", Icons.Filled.VideoLibrary),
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
                            "Downloads" -> onOpenDownloads()
                            "Settings" -> onAccountClick()
                            else -> {
                                selectedDestination = destination.key
                                searchMode = false
                                if (destination.key in setOf("Subscriptions", "You") && cookie.isBlank()) {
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

            if (!searchMode && selectedDestination == "Subscriptions" && subscriptionChannels.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(bottom = 10.dp),
                ) {
                    items(subscriptionChannels, key = YouTubeSubscribedChannel::channelId) { channel ->
                        YouTubeTvChannelCard(
                            channel = channel,
                            onOpen = {
                                onOpenChannel(channel.channelId, channel.title, channel.avatar)
                            },
                            itemFocusRequester = if (channel == subscriptionChannels.firstOrNull()) {
                                initialContentFocus
                            } else {
                                null
                            },
                        )
                    }
                }
            }

            if (!searchMode && selectedDestination == "You") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 10.dp),
                ) {
                    items(listOf("Recent", "Watch later", "Liked videos", "Playlists"), key = { it }) { tab ->
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(22.dp))
                                .clickable { selectedYouTab = tab }
                                .focusable()
                                .tvFocusBorder(RoundedCornerShape(22.dp)),
                            color = if (selectedYouTab == tab) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color(0xFF2B2B2B)
                            },
                            shape = RoundedCornerShape(22.dp),
                        ) {
                            Text(
                                tab,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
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
                    items(
                        listOf(
                            "All", "Videos", "Shorts", "Channels", "Playlists", "Movies", "Live",
                            "Recently uploaded",
                        ),
                        key = { it },
                    ) { filter ->
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(22.dp))
                                .clickable {
                                    val selection = YouTubeSearchFilters.quickFilter(filter)
                                    searchSelection = selection
                                    searchFilter = filter
                                    scope.launch { services.settings.setYouTubeSearchFilter(filter) }
                                    if (hasSearched) searchVideos(query, selection)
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
                    item {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(22.dp))
                                .clickable { showSearchFilters = true }
                                .focusable()
                                .tvFocusBorder(RoundedCornerShape(22.dp)),
                            color = if (searchFilter == "Filters") {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color(0xFF2B2B2B)
                            },
                            shape = RoundedCornerShape(22.dp),
                        ) {
                            Text(
                                "Filters",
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
                searchMode &&
                    (results.isNotEmpty() || searchChannels.isNotEmpty() || searchPlaylists.isNotEmpty()) ->
                    LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(searchChannels, key = YouTubeSubscribedChannel::channelId) { channel ->
                        YouTubeTvChannelCard(
                            channel = channel,
                            onOpen = {
                                onOpenChannel(channel.channelId, channel.title, channel.avatar)
                            },
                            itemFocusRequester = if (channel == searchChannels.firstOrNull()) {
                                initialContentFocus
                            } else {
                                null
                            },
                        )
                    }
                    items(searchPlaylists, key = YouTubeVideoPlaylist::playlistId) { playlist ->
                        YouTubeTvPlaylistRow(
                            playlist = playlist,
                            onOpenPlaylist = onOpenPlaylist,
                            itemFocusRequester = if (
                                searchChannels.isEmpty() && playlist == searchPlaylists.firstOrNull()
                            ) {
                                initialContentFocus
                            } else {
                                null
                            },
                        )
                    }
                    itemsIndexed(results, key = { _, track -> track.url }) { index, track ->
                        YouTubeSearchResult(
                            track = track,
                            onClick = { onPlayVideo(track) },
                            itemFocusRequester = if (
                                searchChannels.isEmpty() &&
                                searchPlaylists.isEmpty() &&
                                index == 0
                            ) initialContentFocus else null,
                        )
                    }
                }
                loadingBrowse || searching -> Box(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                !searchMode && selectedDestination == "You" && youtubePlaylists.isNotEmpty() ->
                    LazyColumn(
                        Modifier.weight(1f),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(youtubePlaylists, key = YouTubeVideoPlaylist::playlistId) { playlist ->
                            YouTubeTvPlaylistRow(
                                playlist = playlist,
                                onOpenPlaylist = onOpenPlaylist,
                                itemFocusRequester = if (playlist == youtubePlaylists.firstOrNull()) {
                                    initialContentFocus
                                } else {
                                    null
                                },
                            )
                        }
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
    if (showSearchFilters) {
        YouTubeSearchFiltersDialog(
            filters = searchSelection,
            onDismiss = { showSearchFilters = false },
            onApply = { selection ->
                searchSelection = selection
                searchFilter = selection.quickFilterLabel() ?: "Filters"
                showSearchFilters = false
                if (hasSearched) searchVideos(query, selection)
            },
        )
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
private fun YouTubeTvPlaylistRow(
    playlist: YouTubeVideoPlaylist,
    onOpenPlaylist: (String, String, String?) -> Unit,
    itemFocusRequester: FocusRequester? = null,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .then(if (itemFocusRequester != null) Modifier.focusRequester(itemFocusRequester) else Modifier)
            .fillMaxWidth()
            .clip(shape)
            .clickable {
                onOpenPlaylist(playlist.playlistId, playlist.title, playlist.thumbnail)
            }
            .focusable()
            .tvFocusBorder(shape)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = playlist.thumbnail,
            contentDescription = playlist.title,
            modifier = Modifier
                .size(width = 210.dp, height = 118.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(
                playlist.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (playlist.videoCountLabel.isNotBlank()) {
                Text(
                    playlist.videoCountLabel,
                    modifier = Modifier.padding(top = 5.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(Icons.Filled.VideoLibrary, contentDescription = "Open playlist", tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun YouTubeTvChannelCard(
    channel: YouTubeSubscribedChannel,
    onOpen: () -> Unit,
    itemFocusRequester: FocusRequester? = null,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .then(if (itemFocusRequester != null) Modifier.focusRequester(itemFocusRequester) else Modifier)
            .width(112.dp)
            .clip(shape)
            .clickable(onClick = onOpen)
            .focusable()
            .tvFocusBorder(shape)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (channel.avatar.isNullOrBlank()) {
            Box(
                Modifier.size(64.dp).clip(RoundedCornerShape(32.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(channel.title.firstOrNull()?.uppercase() ?: "Y", fontWeight = FontWeight.Bold)
            }
        } else {
            AsyncImage(
                model = channel.avatar,
                contentDescription = channel.title,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(32.dp)),
                contentScale = ContentScale.Crop,
            )
        }
        Text(
            channel.title,
            modifier = Modifier.padding(top = 7.dp),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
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
