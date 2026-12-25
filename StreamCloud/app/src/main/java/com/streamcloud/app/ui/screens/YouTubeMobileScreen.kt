package com.streamcloud.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.core.content.ContextCompat
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.ytmusic.YouTubeFeedBlock
import com.streamcloud.app.data.ytmusic.YouTubeFeedPage
import com.streamcloud.app.data.ytmusic.YouTubeFeedVideo
import com.streamcloud.app.data.youtube.YouTubeVideoApi
import com.streamcloud.app.data.ytmusic.YouTubeCommunityPost
import com.streamcloud.app.data.ytmusic.YouTubeActionsRepository
import com.streamcloud.app.data.ytmusic.YouTubePlayable
import com.streamcloud.app.data.ytmusic.YouTubeShelfKind
import com.streamcloud.app.data.ytmusic.YouTubeSubscribedChannel
import com.streamcloud.app.data.ytmusic.YouTubeVideoPlaylist
import com.streamcloud.app.data.downloads.YouTubeVideoDownloadRepository
import com.streamcloud.app.data.youtube.YouTubeSearchFilters
import com.streamcloud.app.ui.account.YtMusicLoginActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

private val YouTubeBlack = Color(0xFF0F0F0F)
private val YouTubeCard = Color(0xFF212121)
private val YouTubeChip = Color(0xFF272727)
private val YouTubeText = Color(0xFFF1F1F1)
private val YouTubeMuted = Color(0xFFAAAAAA)
private val YouTubeRed = Color(0xFFFF0033)

private const val PRIMARY_FEED_TIMEOUT_MS = 14_000L
private const val GENERAL_FEED_TIMEOUT_MS = 18_000L
private const val FEED_UI_WATCHDOG_MS = 22_000L

private val topCategories = listOf("Home", "Subs", "Music", "Live")
private val extraCategories = listOf("Gaming", "Technology", "News")

@Composable
fun YouTubeMobileScreen(
    onPlayVideo: (YtTrack) -> Unit,
    onAccountClick: () -> Unit,
    onOpenPlugins: () -> Unit = onAccountClick,
    onOpenMusic: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenPlaylist: (String, String, String?) -> Unit,
    onOpenChannel: (String, String, String?) -> Unit,
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val services = remember(context) { ServiceLocator.get(context) }
    val cookie by services.settings.ytMusicCookie.collectAsState(initial = "")
    val savedSearchHistory by services.settings.youtubeSearchHistory.collectAsState(initial = emptyList())
    val saveSearchHistory by services.settings.youtubeSaveSearchHistory.collectAsState(initial = true)
    val searchHistory = if (saveSearchHistory) savedSearchHistory else emptyList()
    val preferredStartPage by services.settings.youtubeStartPage.collectAsState(initial = "Home")
    val preferredSearchFilter by services.settings.youtubeSearchFilter.collectAsState(initial = "Videos")
    val avatar by services.settings.ytMusicUserAvatar.collectAsState(initial = "")
    val accountName by services.settings.ytMusicUserName.collectAsState(initial = "")
    val accounts by services.settings.ytMusicAccounts.collectAsState(initial = emptyList())
    val activeAccountId by services.settings.activeYtMusicAccountId.collectAsState(initial = null)
    val premiumStatus by com.streamcloud.app.data.ytmusic.YtPlayerUtils.ytMusicPremiumStatus.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingShortDownload by remember { mutableStateOf<YouTubeFeedVideo?>(null) }
    val downloadPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val video = pendingShortDownload
        pendingShortDownload = null
        if (granted && video != null) {
            scope.launch {
                val result = YouTubeVideoDownloadRepository.enqueue(context, video.track, cookie)
                snackbarHostState.showSnackbar(result.message)
            }
        } else if (video != null) {
            scope.launch { snackbarHostState.showSnackbar("Storage permission is needed to save video downloads.") }
        }
    }

    fun downloadShort(video: YouTubeFeedVideo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingShortDownload = video
            downloadPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            scope.launch {
                val result = YouTubeVideoDownloadRepository.enqueue(context, video.track, cookie)
                snackbarHostState.showSnackbar(result.message)
            }
        }
    }

    var destination by remember(preferredStartPage) { mutableStateOf(preferredStartPage) }
    var showAccountMenu by remember { mutableStateOf(false) }
    var moreExpanded by remember { mutableStateOf(false) }
    var searchMode by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchFilter by remember(preferredSearchFilter) { mutableStateOf(preferredSearchFilter) }
    var searchSelection by remember(preferredSearchFilter) {
        mutableStateOf(YouTubeSearchFilters.quickFilter(preferredSearchFilter))
    }
    var showSearchFilters by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<YtTrack>>(emptyList()) }
    var searchChannels by remember { mutableStateOf<List<YouTubeSubscribedChannel>>(emptyList()) }
    var searchPlaylists by remember { mutableStateOf<List<YouTubeVideoPlaylist>>(emptyList()) }
    var searchSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var searchedQuery by remember { mutableStateOf<String?>(null) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var feedBlocks by remember { mutableStateOf<List<YouTubeFeedBlock>>(emptyList()) }
    var continuation by remember { mutableStateOf<String?>(null) }
    var continuationEndpoint by remember { mutableStateOf("browse") }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var usingGeneralFallback by remember { mutableStateOf(false) }
    var feedError by remember { mutableStateOf<String?>(null) }
    var feedStage by remember { mutableStateOf("Starting the feed request") }
    var retryToken by remember { mutableStateOf(0) }
    var subscriptionChannels by remember { mutableStateOf<List<YouTubeSubscribedChannel>>(emptyList()) }

    LaunchedEffect(destination, cookie) {
        if (destination != "Subs" || cookie.isBlank()) {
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

    fun submitSearch(selection: YouTubeSearchFilters = searchSelection) {
        val query = searchQuery.trim()
        if (query.isEmpty()) return
        keyboardController?.hide()
        searchedQuery = query
        searchSuggestions = emptyList()
        searchLoading = true
        searchError = null
        searchChannels = emptyList()
        searchPlaylists = emptyList()
        scope.launch {
            runCatching { services.settings.addYouTubeSearchHistory(query) }
            try {
                val quickFilter = selection.quickFilterLabel()
                searchResults = if (quickFilter == "Videos") {
                    YouTubeVideoApi.search(query, cookie)
                } else {
                    val page = YouTubeVideoApi.searchPage(cookie, query, selection.toParams())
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
                            is YouTubeFeedBlock.Shelf -> block.items.map(YouTubeFeedVideo::track)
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
                                "Shorts" -> "$query shorts"
                                "Live" -> "$query live"
                                "Movies" -> "$query movie"
                                else -> query
                            },
                            cookie,
                        )
                    } else {
                        emptyList()
                    }
                }
                if (searchResults.isEmpty() && searchChannels.isEmpty() && searchPlaylists.isEmpty()) {
                    searchError = "No results found. Try another search."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                searchError = error.message ?: "YouTube search could not be loaded."
            } finally {
                searchLoading = false
            }
        }
    }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val recognizedQuery = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (recognizedQuery.isNotBlank()) {
                searchQuery = recognizedQuery
                submitSearch()
            }
        }
    }

    LaunchedEffect(searchMode, searchQuery) {
        if (!searchMode || searchQuery.isBlank()) {
            searchSuggestions = emptyList()
        } else {
            val query = searchQuery.trim()
            delay(250)
            if (query == searchQuery.trim() && searchedQuery != query) {
                searchSuggestions = runCatching {
                    YouTubeVideoApi.searchSuggestions(query)
                }.getOrDefault(emptyList())
            }
        }
    }

    fun openAccount() {
        searchMode = false
        destination = "You"
    }

    fun startSignIn() {
        context.startActivity(Intent(context, YtMusicLoginActivity::class.java))
    }

    val watchdogHandler = remember { Handler(Looper.getMainLooper()) }
    val latestLoading by rememberUpdatedState(loading)
    val latestFeedBlocks by rememberUpdatedState(feedBlocks)
    val latestFeedStage by rememberUpdatedState(feedStage)

    LaunchedEffect(destination, cookie, retryToken) {
        loading = true
        loadingMore = false
        usingGeneralFallback = false
        feedError = null
        feedStage = if (destination == "You") "Requesting your watch history"
        else "Requesting the $destination feed"
        Log.i("YouTubeHomeFeed", "Starting $destination feed request")
        continuation = null
        continuationEndpoint = "browse"
        if (listState.layoutInfo.totalItemsCount > 0) {
            listState.scrollToItem(0)
        }
        feedBlocks = emptyList()

        val needsGeneralFallback = destination == "Home"
        val primaryFeed = async {
            try {
                Log.i("YouTubeHomeFeed", "Starting primary $destination request")
                withTimeoutOrNull(PRIMARY_FEED_TIMEOUT_MS) {
                    when (destination) {
                        "Home" -> YouTubeVideoApi.home(cookie)
                        "Subs" -> YouTubeVideoApi.subscriptions(cookie)
                        "Shorts" -> YouTubeVideoApi.shorts(cookie)
                        "You" -> YouTubeVideoApi.history(cookie)
                        "Music", "Live", "Gaming", "Technology", "News" -> {
                            val query = when (destination) {
                                "Music" -> "music videos"
                                "Live" -> "live videos"
                                "Gaming" -> "gaming videos"
                                "Technology" -> "technology videos"
                                else -> "news videos"
                            }
                            YouTubeFeedPage(
                                blocks = YouTubeVideoApi.search(query, cookie)
                                    .map { YouTubeFeedBlock.Video(it.asFeedVideo()) },
                            )
                        }
                        else -> YouTubeVideoApi.home(cookie)
                    }
                }
                    ?: YouTubeFeedPage(failureReason = "YouTube feed request timed out.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                YouTubeFeedPage(
                    failureReason = error.message ?: "YouTube couldn't load this feed.",
                )
            }
        }
        val generalFeed = if (needsGeneralFallback) {
            async {
                try {
                    Log.i("YouTubeHomeFeed", "Starting Trending fallback search")
                    withTimeoutOrNull(GENERAL_FEED_TIMEOUT_MS) {
                        val tracks = YouTubeVideoApi.search("trending videos", cookie).take(18)
                        Log.i("YouTubeHomeFeed", "Trending fallback returned ${tracks.size} videos")
                        val items = tracks.map(YtTrack::asFeedVideo)
                        items.takeIf { it.isNotEmpty() }?.let {
                            YouTubeFeedPage(
                                blocks = listOf(
                                    YouTubeFeedBlock.Shelf(
                                        title = "Trending",
                                        kind = YouTubeShelfKind.Videos,
                                        items = it,
                                    ),
                                ),
                            )
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
        } else {
            null
        }

        try {
            if (generalFeed == null) {
                val page = primaryFeed.await()
                feedBlocks = page.blocks
                continuation = page.continuation
                continuationEndpoint = page.continuationEndpoint
                if (page.blocks.isEmpty()) {
                    feedStage = "Primary feed returned no videos"
                    feedError = page.failureReason ?: "YouTube couldn't load this feed."
                } else {
                    feedStage = "Feed loaded"
                }
            } else {
                val firstCompleted = select<Int> {
                    primaryFeed.onAwait { 0 }
                    generalFeed.onAwait { 1 }
                }

                if (firstCompleted == 0) {
                    val page = primaryFeed.await()
                    Log.i("YouTubeHomeFeed", "Primary feed returned ${page.blocks.size} blocks")
                    if (page.blocks.isNotEmpty()) {
                        feedBlocks = page.blocks
                        feedStage = "Feed loaded"
                        continuation = page.continuation
                        continuationEndpoint = page.continuationEndpoint
                    } else {
                        val fallbackPage = generalFeed.await()
                        val selectedPage = YouTubeVideoApi.preferAccountFeed(page, fallbackPage)
                        feedBlocks = selectedPage.blocks
                        continuation = selectedPage.continuation
                        continuationEndpoint = selectedPage.continuationEndpoint
                        val usingFallback = page.blocks.isEmpty() && selectedPage.blocks.isNotEmpty()
                        usingGeneralFallback = usingFallback
                        feedStage = when {
                            usingFallback -> "Trending fallback loaded"
                            selectedPage.blocks.isNotEmpty() -> "Feed loaded"
                            else -> "Both feed sources returned no videos"
                        }
                        if (usingFallback) {
                            feedError = page.failureReason
                        } else if (selectedPage.blocks.isEmpty()) {
                            feedError = page.failureReason
                                ?: fallbackPage?.failureReason
                                ?: "YouTube couldn't load this feed."
                        }
                    }
                } else {
                    val fallbackPage = generalFeed.await()
                    val fallbackBlocks = fallbackPage?.blocks.orEmpty()
                    if (fallbackBlocks.isNotEmpty()) {
                        feedBlocks = fallbackBlocks
                        usingGeneralFallback = true
                        feedStage = "Waiting for account feed"
                    }

                    // The public search can finish before the authenticated browse request.
                    // Keep showing it while the account request completes instead of cancelling
                    // that request and permanently settling on generic recommendations.
                    val page = primaryFeed.await()
                    Log.i("YouTubeHomeFeed", "Primary feed returned ${page.blocks.size} blocks")
                    val selectedPage = YouTubeVideoApi.preferAccountFeed(page, fallbackPage)
                    feedBlocks = selectedPage.blocks
                    continuation = selectedPage.continuation
                    continuationEndpoint = selectedPage.continuationEndpoint
                    usingGeneralFallback = page.blocks.isEmpty() && selectedPage.blocks.isNotEmpty()
                    feedStage = when {
                        page.blocks.isNotEmpty() -> "Feed loaded"
                        selectedPage.blocks.isNotEmpty() -> "Trending fallback loaded"
                        else -> "Both feed sources returned no videos"
                    }
                    if (page.blocks.isEmpty() && selectedPage.blocks.isEmpty()) {
                        feedError = page.failureReason
                            ?: fallbackPage?.failureReason
                            ?: "YouTube couldn't load this feed."
                    } else if (usingGeneralFallback) {
                        feedError = page.failureReason
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e("YouTubeHomeFeed", "Feed request failed at $feedStage", error)
            feedStage = "Feed request failed"
            feedError = error.message ?: "YouTube couldn't load this feed."
        } finally {
            primaryFeed.cancel()
            generalFeed?.cancel()
            loading = false
            Log.i("YouTubeHomeFeed", "Finished $destination feed request")
        }
    }

    DisposableEffect(destination, cookie, retryToken, loading) {
        if (!loading) {
            onDispose {}
        } else {
            val timeout = Runnable {
                if (latestLoading && latestFeedBlocks.isEmpty()) {
                    val stage = latestFeedStage
                    Log.e("YouTubeHomeFeed", "UI watchdog expired during: $stage")
                    feedError = "The feed stopped responding during: $stage. Check your connection and try again."
                    loading = false
                }
            }
            watchdogHandler.postDelayed(timeout, FEED_UI_WATCHDOG_MS)
            onDispose { watchdogHandler.removeCallbacks(timeout) }
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            continuation != null && feedBlocks.isNotEmpty() && lastVisible >= feedBlocks.lastIndex - 2
        }
    }
    LaunchedEffect(shouldLoadMore, continuation, loadingMore, destination, cookie) {
        val token = continuation ?: return@LaunchedEffect
        if (!shouldLoadMore || loadingMore || destination !in setOf("Home", "Subs", "Shorts")) {
            return@LaunchedEffect
        }
        loadingMore = true
        try {
            val next = if (destination == "Shorts") {
                YouTubeVideoApi.continueShorts(cookie, token, continuationEndpoint)
            } else {
                YouTubeVideoApi.continueFeed(cookie, token, continuationEndpoint)
            }
            if (next.blocks.isNotEmpty()) {
                feedBlocks = (feedBlocks + next.blocks).distinctBy(YouTubeFeedBlock::key)
            }
            continuation = next.continuation
            continuationEndpoint = next.continuationEndpoint
            if (next.blocks.isEmpty()) continuation = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            continuation = null
        } finally {
            loadingMore = false
        }
    }

    BackHandler(enabled = searchMode) {
        searchMode = false
        searchQuery = ""
        searchResults = emptyList()
        searchError = null
    }
    BackHandler(enabled = destination == "You" && !searchMode) {
        destination = "Home"
    }
    BackHandler(enabled = destination == "Shorts" && !searchMode) {
        destination = "Home"
    }

    val shortsVideos = remember(feedBlocks) {
        feedBlocks
            .filterIsInstance<YouTubeFeedBlock.Shelf>()
            .filter { it.kind == YouTubeShelfKind.Shorts }
            .flatMap(YouTubeFeedBlock.Shelf::items)
            .distinctBy { it.track.url }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(YouTubeBlack)
            .statusBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            if ((destination != "You" && destination != "Shorts") || searchMode) {
                YouTubeTopBar(
                    searchMode = searchMode,
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onSearch = ::submitSearch,
                    onVoiceSearch = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(
                                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                            )
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search YouTube")
                        }
                        runCatching { voiceSearchLauncher.launch(intent) }
                            .onFailure {
                                scope.launch {
                                    snackbarHostState.showSnackbar("Voice search isn't available on this device.")
                                }
                            }
                    },
                    onOpenSearch = {
                        searchMode = true
                        searchError = null
                    },
                    onAccountMenu = { showAccountMenu = true },
                    onCloseSearch = {
                        searchMode = false
                        searchQuery = ""
                        searchResults = emptyList()
                        searchSuggestions = emptyList()
                        searchedQuery = null
                        searchError = null
                    },
                )
            }

            if (!searchMode && destination != "You" && destination != "Shorts") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 12.dp, end = 10.dp, top = 5.dp, bottom = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    topCategories.forEach { category ->
                        YouTubeCategoryChip(
                            label = category,
                            selected = destination == category,
                            onClick = { destination = category },
                        )
                    }
                    Box {
                        YouTubeCategoryChip(
                            label = "More",
                            selected = destination in extraCategories,
                            onClick = { moreExpanded = true },
                        )
                        DropdownMenu(
                            expanded = moreExpanded,
                            onDismissRequest = { moreExpanded = false },
                        ) {
                            extraCategories.forEach { category ->
                                DropdownMenuItem(
                                    text = { Text(category, color = YouTubeText) },
                                    onClick = {
                                        destination = category
                                        moreExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }
            }

            when {
                searchMode && searchedQuery == searchQuery.trim() && searchedQuery != null ->
                    YouTubeSearchResults(
                        modifier = Modifier.weight(1f),
                        query = searchQuery,
                        results = searchResults,
                        channels = searchChannels,
                        playlists = searchPlaylists,
                        loading = searchLoading,
                        error = searchError,
                        onSearch = ::submitSearch,
                        selectedFilter = searchFilter,
                        onFilterChange = { filter ->
                            val selection = YouTubeSearchFilters.quickFilter(filter)
                            searchSelection = selection
                            searchFilter = filter
                            scope.launch { services.settings.setYouTubeSearchFilter(filter) }
                            if (searchQuery.isNotBlank()) submitSearch(selection)
                        },
                        onOpenFilters = { showSearchFilters = true },
                        onPlayVideo = onPlayVideo,
                        onOpenPlaylist = onOpenPlaylist,
                        onOpenChannel = { channel ->
                            onOpenChannel(channel.channelId, channel.title, channel.avatar)
                        },
                    )
                searchMode -> YouTubeSearchSuggestions(
                    modifier = Modifier.weight(1f),
                    query = searchQuery,
                    history = searchHistory,
                    suggestions = searchSuggestions,
                    onSelect = { term ->
                        searchQuery = term
                        submitSearch()
                    },
                    onClearHistory = {
                        scope.launch { services.settings.clearYouTubeSearchHistory() }
                    },
                )
                destination == "You" -> YouTubeYouScreen(
                    modifier = Modifier.weight(1f),
                    accountName = accountName,
                    accountAvatar = avatar,
                    accountCookie = cookie,
                    premiumStatus = premiumStatus,
                    historyVideos = feedBlocks.flatMap { block ->
                        when (block) {
                            is YouTubeFeedBlock.Video -> listOf(block.item)
                            is YouTubeFeedBlock.Shelf -> block.items
                            else -> emptyList()
                        }
                    }.distinctBy { it.track.url },
                    historyLoading = loading,
                    historyError = feedError,
                    onRetryHistory = { retryToken++ },
                    onPlayVideo = onPlayVideo,
                    onAccountMenu = { showAccountMenu = true },
                    onOpenSearch = {
                        searchMode = true
                        searchError = null
                    },
                    onOpenSettings = onAccountClick,
                    onOpenMusic = onOpenMusic,
                    onOpenSubscriptions = {
                        searchMode = false
                        destination = "Subs"
                    },
                    onOpenDownloads = onOpenDownloads,
                    onOpenPlaylist = onOpenPlaylist,
                )
                destination == "Shorts" -> {
                    when {
                        shortsVideos.isNotEmpty() -> YouTubeShortsViewer(
                            videos = shortsVideos,
                            cookie = cookie,
                            onBack = {
                                searchMode = false
                                destination = "Home"
                            },
                            onOpenSearch = {
                                searchMode = true
                                searchError = null
                            },
                            onLoadMore = {
                                val token = continuation
                                if (token != null && !loadingMore) {
                                    scope.launch {
                                        loadingMore = true
                                        try {
                                            val next = YouTubeVideoApi.continueShorts(
                                                cookie,
                                                token,
                                                continuationEndpoint,
                                            )
                                            if (next.blocks.isNotEmpty()) {
                                                feedBlocks = (feedBlocks + next.blocks)
                                                    .distinctBy(YouTubeFeedBlock::key)
                                            }
                                            continuation = next.continuation
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("More Shorts couldn't be loaded. Retry the feed.")
                                            }
                                        } finally {
                                            loadingMore = false
                                        }
                                    }
                                }
                            },
                            onDownload = ::downloadShort,
                            onMessage = { message ->
                                scope.launch { snackbarHostState.showSnackbar(message) }
                            },
                        )
                        loading -> Box(
                            Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = YouTubeRed)
                        }
                        else -> Column(
                            Modifier.weight(1f).fillMaxWidth().padding(28.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                feedError ?: "No Shorts are available right now.",
                                color = YouTubeMuted,
                            )
                            Spacer(Modifier.height(12.dp))
                            TextButton(onClick = { retryToken++ }) {
                                Text("Try again", color = YouTubeText)
                            }
                        }
                    }
                }
                else -> {
                    if (destination in setOf("Home", "Subs") && cookie.isBlank()) {
                        AccountPrompt(onConnect = ::startSignIn)
                    }
                    if (destination == "Subs" && subscriptionChannels.isNotEmpty()) {
                        YouTubeSubscriptionsShelf(
                            channels = subscriptionChannels,
                            onOpenChannel = { channel ->
                                onOpenChannel(channel.channelId, channel.title, channel.avatar)
                            },
                        )
                    }
                    if (usingGeneralFallback && cookie.isNotBlank()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(YouTubeCard)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (loading) {
                                    "Loading your account feed. Showing general videos for now."
                                } else {
                                    feedError?.let { "Account feed unavailable: $it" }
                                        ?: "Showing general videos while your account feed is unavailable."
                                },
                                modifier = Modifier.weight(1f),
                                color = YouTubeMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            if (!loading) {
                                TextButton(onClick = { retryToken++ }) {
                                    Text("Retry", color = YouTubeText)
                                }
                            }
                        }
                    }
                    if (loading && feedBlocks.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = YouTubeRed)
                                Spacer(Modifier.height(14.dp))
                                Text(feedStage, color = YouTubeMuted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    } else if (feedBlocks.isEmpty() && !feedError.isNullOrBlank()) {
                        Column(
                            Modifier.weight(1f).fillMaxWidth().padding(28.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(feedError.orEmpty(), color = YouTubeMuted)
                            Spacer(Modifier.height(12.dp))
                            TextButton(onClick = { retryToken++ }) {
                                Text("Try again", color = YouTubeText)
                            }
                        }
                    } else {
                        YouTubeFeedList(
                            modifier = Modifier.weight(1f),
                            blocks = feedBlocks,
                            cookie = cookie,
                            listState = listState,
                            loadingMore = loadingMore,
                            onPlayVideo = onPlayVideo,
                            onOpenPlaylist = onOpenPlaylist,
                            onOpenChannel = { channel ->
                                onOpenChannel(channel.channelId, channel.title, channel.avatar)
                            },
                            onMessage = { message ->
                                scope.launch { snackbarHostState.showSnackbar(message) }
                            },
                        )
                    }
                }
            }

            YouTubeBottomBar(
                selected = destination,
                avatar = avatar,
                onHome = {
                    searchMode = false
                    destination = "Home"
                },
                onShorts = {
                    searchMode = false
                    destination = "Shorts"
                },
                onSubscriptions = {
                    searchMode = false
                    destination = "Subs"
                },
                onAccountClick = ::openAccount,
            )
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 58.dp),
        )
        if (showSearchFilters) {
            YouTubeSearchFiltersDialog(
                filters = searchSelection,
                onDismiss = { showSearchFilters = false },
                onApply = { selected ->
                    searchSelection = selected
                    searchFilter = selected.quickFilterLabel() ?: "Filters"
                    showSearchFilters = false
                    if (searchQuery.isNotBlank()) submitSearch(selected)
                },
            )
        }
        if (showAccountMenu) {
            YtMusicAccountSheet(
                userName = accountName,
                avatarUrl = avatar,
                signedIn = cookie.isNotBlank(),
                accounts = accounts,
                activeAccountId = activeAccountId,
                onDismiss = { showAccountMenu = false },
                onSignIn = {
                    showAccountMenu = false
                    context.startActivity(Intent(context, YtMusicLoginActivity::class.java))
                },
                onSwitchAccount = {
                    showAccountMenu = false
                    context.startActivity(Intent(context, YtMusicLoginActivity::class.java))
                },
                onSelectAccount = { accountId ->
                    val account = accounts.firstOrNull { it.id == accountId }
                    if (account != null &&
                        com.streamcloud.app.ui.account.selectSharedYouTubeAccount(context, account.authUser)
                    ) {
                        showAccountMenu = false
                    } else {
                        scope.launch {
                            services.settings.setActiveYtMusicAccount(accountId)
                            showAccountMenu = false
                        }
                    }
                },
                onSignOut = {
                    if (com.streamcloud.app.ui.account.openSharedYouTubeAccountManager(context)) {
                        showAccountMenu = false
                    } else {
                        scope.launch {
                            services.settings.clearYtMusicAccount()
                            com.streamcloud.app.data.newpipe.NewPipeDownloader.instance.ytMusicCookie = ""
                            runCatching { android.webkit.CookieManager.getInstance().removeAllCookies(null) }
                            showAccountMenu = false
                        }
                    }
                },
                onOpenSettings = onAccountClick,
                onOpenPlugins = onOpenPlugins,
            )
        }
    }
}

@Composable
private fun YouTubeTopBar(
    searchMode: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onVoiceSearch: () -> Unit,
    onOpenSearch: () -> Unit,
    onAccountMenu: () -> Unit,
    onCloseSearch: () -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(searchMode) {
        if (searchMode) {
            delay(120)
            runCatching { searchFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(YouTubeBlack)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (searchMode) {
            IconButton(onClick = onCloseSearch) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = YouTubeText)
            }
            Box(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(YouTubeCard)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocusRequester),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = YouTubeText),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    decorationBox = { innerTextField ->
                        if (query.isEmpty()) {
                            Text("Search YouTube", color = YouTubeMuted)
                        }
                        innerTextField()
                    },
                )
            }
            IconButton(
                onClick = {
                    if (query.isBlank()) onVoiceSearch() else onQueryChange("")
                },
            ) {
                Icon(
                    if (query.isBlank()) Icons.Filled.Mic else Icons.Filled.Close,
                    contentDescription = if (query.isBlank()) "Voice search" else "Clear search",
                    tint = YouTubeText,
                )
            }
        } else {
            YouTubeBrand(
                modifier = Modifier.weight(1f).padding(start = 7.dp),
            )
            IconButton(onClick = onAccountMenu) {
                Icon(Icons.Filled.AccountCircle, contentDescription = "YouTube account", tint = YouTubeText)
            }
            IconButton(onClick = onOpenSearch) {
                Icon(Icons.Filled.Search, contentDescription = "Search", tint = YouTubeText)
            }
        }
    }
}

@Composable
private fun YouTubeSearchSuggestions(
    modifier: Modifier,
    query: String,
    history: List<String>,
    suggestions: List<String>,
    onSelect: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    val matchingHistory = remember(history, query) {
        if (query.isBlank()) history
        else history.filter { it.startsWith(query.trim(), ignoreCase = true) }
    }
    val visibleSuggestions = remember(suggestions, matchingHistory) {
        suggestions
            .filter(String::isNotBlank)
            .filterNot { candidate ->
                matchingHistory.any { it.equals(candidate, ignoreCase = true) }
            }
            .distinctBy(String::lowercase)
            .take(12)
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
    ) {
        if (matchingHistory.isNotEmpty()) {
            itemsIndexed(
                matchingHistory,
                key = { index, item -> "youtube-history-$index-$item" },
            ) { _, term ->
                YouTubeSearchSuggestionRow(
                    text = term,
                    history = true,
                    onClick = { onSelect(term) },
                    onUseQuery = { onSelect(term) },
                )
            }
        }
        itemsIndexed(
            visibleSuggestions,
            key = { index, item -> "youtube-suggestion-$index-$item" },
        ) { _, term ->
            YouTubeSearchSuggestionRow(
                text = term,
                history = false,
                onClick = { onSelect(term) },
                onUseQuery = { onSelect(term) },
            )
        }
        if (matchingHistory.isEmpty() && visibleSuggestions.isEmpty() && query.isBlank()) {
            item {
                Text(
                    "Your recent YouTube searches will appear here",
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                    color = YouTubeMuted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (query.isNotBlank() && visibleSuggestions.isEmpty() && matchingHistory.isEmpty()) {
            item(key = "youtube-search-query") {
                YouTubeSearchSuggestionRow(
                    text = query.trim(),
                    history = false,
                    onClick = { onSelect(query.trim()) },
                    onUseQuery = { onSelect(query.trim()) },
                )
            }
        }
        if (history.isNotEmpty() && query.isBlank()) {
            item(key = "clear-youtube-search-history") {
                TextButton(
                    onClick = onClearHistory,
                    modifier = Modifier.padding(start = 14.dp, top = 6.dp),
                ) {
                    Text("Clear search history", color = YouTubeMuted)
                }
            }
        }
    }
}

@Composable
private fun YouTubeSearchSuggestionRow(
    text: String,
    history: Boolean,
    onClick: () -> Unit,
    onUseQuery: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (history) Icons.Filled.History else Icons.Filled.Search,
            contentDescription = null,
            tint = YouTubeText,
            modifier = Modifier.size(25.dp),
        )
        Text(
            text,
            modifier = Modifier.weight(1f).padding(start = 24.dp),
            color = YouTubeText,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onUseQuery, modifier = Modifier.size(42.dp)) {
            Icon(
                Icons.Filled.KeyboardArrowUp,
                contentDescription = "Search for $text",
                tint = YouTubeText,
                modifier = Modifier.size(28.dp).rotate(-45f),
            )
        }
    }
}

@Composable
private fun YouTubeBrand(modifier: Modifier = Modifier) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier
                .size(width = 30.dp, height = 21.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(YouTubeRed),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(17.dp),
            )
        }
        Text(
            "YouTube",
            color = YouTubeText,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.5).sp,
        )
    }
}

@Composable
private fun YouTubeCategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) Color(0xFF3F3F3F) else YouTubeChip,
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            color = YouTubeText,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun YouTubeFeedList(
    modifier: Modifier,
    blocks: List<YouTubeFeedBlock>,
    cookie: String,
    listState: LazyListState,
    loadingMore: Boolean,
    onPlayVideo: (YtTrack) -> Unit,
    onOpenPlaylist: (String, String, String?) -> Unit,
    onOpenChannel: (YouTubeSubscribedChannel) -> Unit,
    onMessage: (String) -> Unit,
) {
    val previewCandidateUrl by remember(blocks, listState) {
        derivedStateOf {
            val layout = listState.layoutInfo
            val viewportHeight = (layout.viewportEndOffset - layout.viewportStartOffset)
                .coerceAtLeast(1)
            layout.visibleItemsInfo
                .mapNotNull { visibleItem ->
                    val video = (blocks.getOrNull(visibleItem.index) as? YouTubeFeedBlock.Video)
                        ?.item ?: return@mapNotNull null
                    val visibleStart = maxOf(visibleItem.offset, layout.viewportStartOffset)
                    val visibleEnd = minOf(
                        visibleItem.offset + visibleItem.size,
                        layout.viewportEndOffset,
                    )
                    val visiblePixels = (visibleEnd - visibleStart).coerceAtLeast(0)
                    video.track.url to visiblePixels.toFloat() / viewportHeight
                }
                .maxByOrNull { it.second }
                ?.takeIf { it.second >= 0.42f && !listState.isScrollInProgress }
                ?.first
        }
    }
    var activePreviewUrl by remember(blocks) { mutableStateOf<String?>(null) }
    LaunchedEffect(previewCandidateUrl) {
        activePreviewUrl = null
        val candidate = previewCandidateUrl ?: return@LaunchedEffect
        delay(700L)
        if (!listState.isScrollInProgress) activePreviewUrl = candidate
    }

    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(blocks, key = { index, block -> "${block.key}:$index" }) { _, block ->
            when (block) {
                is YouTubeFeedBlock.Video -> YouTubeVideoCard(
                    video = block.item,
                    isPreviewActive = activePreviewUrl == block.item.track.url,
                    onPlay = { onPlayVideo(block.item.track) },
                    onMessage = onMessage,
                )
                is YouTubeFeedBlock.Shelf -> {
                    if (block.kind == YouTubeShelfKind.Shorts) {
                        YouTubeShortsShelf(
                            title = block.title,
                            videos = block.items,
                            onPlayVideo = onPlayVideo,
                        )
                    } else {
                        YouTubeVideoShelf(
                            title = block.title,
                            videos = block.items,
                            onPlayVideo = onPlayVideo,
                        )
                    }
                }
                is YouTubeFeedBlock.Playables -> YouTubePlayablesShelf(
                    title = block.title,
                    items = block.items,
                    onMessage = onMessage,
                )
                is YouTubeFeedBlock.Community -> YouTubeCommunityCard(
                    post = block.post,
                    cookie = cookie,
                    onMessage = onMessage,
                )
                is YouTubeFeedBlock.Playlist -> YouTubePlaylistCard(
                    playlist = block.playlist,
                    onOpenPlaylist = onOpenPlaylist,
                )
                is YouTubeFeedBlock.Channel -> YouTubeChannelSearchCard(
                    channel = block.channel,
                    onClick = { onOpenChannel(block.channel) },
                )
            }
        }
        if (loadingMore) {
            item(key = "loading-more") {
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                        color = YouTubeRed,
                    )
                }
            }
        }
    }
}

@Composable
private fun YouTubePlaylistCard(
    playlist: YouTubeVideoPlaylist,
    onOpenPlaylist: (String, String, String?) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(YouTubeCard)
            .clickable {
                onOpenPlaylist(playlist.playlistId, playlist.title, playlist.thumbnail)
            }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = playlist.thumbnail,
            contentDescription = playlist.title,
            modifier = Modifier.size(width = 112.dp, height = 68.dp)
                .clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                playlist.title,
                color = YouTubeText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (playlist.videoCountLabel.isNotBlank()) {
                Text(
                    playlist.videoCountLabel,
                    color = YouTubeMuted,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
        Icon(Icons.Filled.VideoLibrary, contentDescription = "Open playlist", tint = YouTubeMuted)
    }
}

@Composable
private fun YouTubeVideoCard(
    video: YouTubeFeedVideo,
    isPreviewActive: Boolean,
    onPlay: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val track = video.track
    var creatorName by remember(track.url, track.uploader) {
        mutableStateOf(track.uploader)
    }
    var creatorAvatar by remember(track.url, video.uploaderAvatar) {
        mutableStateOf(video.uploaderAvatar)
    }
    LaunchedEffect(track.url, track.uploader) {
        if (!YouTubeVideoApi.isPlaceholderCreator(track.uploader)) return@LaunchedEffect
        val videoId = track.url.substringAfter("v=", "").substringBefore('&')
            .takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
            ?: return@LaunchedEffect
        val details = runCatching { YouTubeVideoApi.fetchMetadata(videoId) }.getOrNull()
        details?.uploaderName?.takeIf(String::isNotBlank)?.let { creatorName = it }
        if (creatorAvatar.isNullOrBlank()) {
            creatorAvatar = details?.uploaderAvatarUrl
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(YouTubeCard),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color(0xFF303030)),
        ) {
            YouTubeFeedVideoPreview(
                track = track,
                active = isPreviewActive,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().clickable(onClick = onPlay))
            if (track.durationSec > 0) {
                Text(
                    formatYouTubeDuration(track.durationSec),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Column(Modifier.padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)) {
            Text(
                track.title,
                color = YouTubeText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                YouTubeAvatar(
                    imageUrl = creatorAvatar,
                    label = creatorName,
                    size = 34.dp,
                )
                Column(Modifier.weight(1f).padding(start = 9.dp)) {
                    Text(
                        creatorName,
                        color = YouTubeMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val metadata = listOf(video.viewLabel, video.publishedLabel)
                        .filter(String::isNotBlank)
                        .joinToString(" · ")
                    if (metadata.isNotBlank()) {
                        Text(
                            metadata,
                            color = YouTubeMuted,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = { onMessage("Likes aren't available in StreamCloud yet.") }) {
                    Icon(Icons.Filled.ThumbUp, "Likes unavailable", tint = YouTubeText)
                }
                IconButton(onClick = onPlay) {
                    Icon(
                        Icons.Filled.ChatBubbleOutline,
                        "Open video comments",
                        tint = YouTubeText,
                    )
                }
                IconButton(onClick = { onMessage("Saving videos isn't available in StreamCloud yet.") }) {
                    Icon(Icons.Filled.VideoLibrary, "Save unavailable", tint = YouTubeText)
                }
                IconButton(onClick = { onMessage("More options aren't available in StreamCloud yet.") }) {
                    Icon(Icons.Filled.MoreHoriz, "More options", tint = YouTubeText)
                }
            }
        }
    }
}

@Composable
private fun YouTubeShortsShelf(
    title: String,
    videos: List<YouTubeFeedVideo>,
    onPlayVideo: (YtTrack) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(YouTubeCard)
            .padding(top = 11.dp, bottom = 12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 15.dp, end = 7.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title.ifBlank { "Shorts" },
                modifier = Modifier.weight(1f),
                color = YouTubeText,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Icon(Icons.Filled.MoreHoriz, contentDescription = "Shorts options", tint = YouTubeText)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cardWidth = (maxWidth - 15.dp) / 2
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                videos.chunked(2).forEach { rowVideos ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        rowVideos.forEach { video ->
                            YouTubeShortCard(
                                video = video,
                                modifier = Modifier.width(cardWidth),
                                onClick = { onPlayVideo(video.track) },
                            )
                        }
                        if (rowVideos.size == 1) Spacer(Modifier.width(cardWidth))
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeShortCard(
    video: YouTubeFeedVideo,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .aspectRatio(0.58f)
            .clip(RoundedCornerShape(7.dp))
            .background(Color(0xFF303030))
            .clickable(onClick = onClick),
    ) {
        YouTubeFeedThumbnail(
            track = video.track,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xE6000000)),
                    ),
                ),
        )
        Icon(
            Icons.Filled.MoreHoriz,
            contentDescription = "Short options",
            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
            tint = Color.White,
        )
        Text(
            video.track.title,
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun YouTubeVideoShelf(
    title: String,
    videos: List<YouTubeFeedVideo>,
    onPlayVideo: (YtTrack) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(YouTubeCard)
            .padding(vertical = 12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 15.dp, end = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                modifier = Modifier.weight(1f),
                color = YouTubeText,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Filled.MoreHoriz, contentDescription = "Shelf options", tint = YouTubeText)
        }
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = 15.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(videos, key = { it.track.url }) { video ->
                Column(
                    Modifier
                        .width(202.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onPlayVideo(video.track) },
                ) {
                    Box {
                        YouTubeFeedThumbnail(
                            track = video.track,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                        if (video.track.durationSec > 0) {
                            Text(
                                formatYouTubeDuration(video.track.durationSec),
                                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                                    .background(Color(0xCC000000), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    Text(
                        video.track.title,
                        modifier = Modifier.padding(top = 8.dp),
                        color = YouTubeText,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOf(video.track.uploader, video.viewLabel).filter(String::isNotBlank)
                            .joinToString(" · "),
                        color = YouTubeMuted,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun YouTubePlayablesShelf(
    title: String,
    items: List<YouTubePlayable>,
    onMessage: (String) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(YouTubeCard)
            .padding(vertical = 12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 15.dp, end = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                modifier = Modifier.weight(1f),
                color = YouTubeText,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Icon(Icons.Filled.MoreHoriz, contentDescription = "Playables options", tint = YouTubeText)
        }
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = 15.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = YouTubePlayable::title) { item ->
                Column(
                    Modifier
                        .width(178.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            onMessage("YouTube Playables can't run natively in StreamCloud yet.")
                        },
                ) {
                    AsyncImage(
                        model = item.thumbnail,
                        contentDescription = item.title,
                        modifier = Modifier.fillMaxWidth().aspectRatio(0.82f)
                            .clip(RoundedCornerShape(10.dp)).background(Color(0xFF303030)),
                        contentScale = ContentScale.Crop,
                    )
                    Text(
                        item.title,
                        modifier = Modifier.padding(top = 8.dp),
                        color = YouTubeText,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            item.subtitle,
                            color = YouTubeMuted,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeCommunityCard(
    post: YouTubeCommunityPost,
    cookie: String,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var liked by remember(post.postId) { mutableStateOf(post.isLiked) }
    var reactionPending by remember(post.postId) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(YouTubeCard)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            YouTubeAvatar(imageUrl = post.avatar, label = post.author, size = 38.dp)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(
                    post.author,
                    color = YouTubeText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (post.publishedLabel.isNotBlank()) {
                    Text(post.publishedLabel, color = YouTubeMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
            IconButton(
                onClick = {
                    val postUrl = post.postId?.let { "https://www.youtube.com/post/$it" }
                    if (postUrl == null) {
                        onMessage("YouTube didn't provide a link for this post.")
                    } else {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(postUrl)))
                        }.onFailure { onMessage("This post couldn't be opened.") }
                    }
                },
            ) {
                Icon(Icons.Filled.MoreHoriz, "Open community post", tint = YouTubeText)
            }
        }
        if (post.text.isNotBlank()) {
            Text(
                post.text,
                modifier = Modifier.padding(top = 5.dp, bottom = 10.dp),
                color = YouTubeText,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        when {
            post.images.size == 1 -> AsyncImage(
                model = post.images.first(),
                contentDescription = null,
                modifier = Modifier.fillMaxWidth().aspectRatio(0.9f)
                    .clip(RoundedCornerShape(8.dp)).background(Color(0xFF303030)),
                contentScale = ContentScale.Crop,
            )
            post.images.size > 1 -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                post.images.take(2).forEach { image ->
                    AsyncImage(
                        model = image,
                        contentDescription = null,
                        modifier = Modifier.weight(1f).aspectRatio(0.95f)
                            .clip(RoundedCornerShape(8.dp)).background(Color(0xFF303030)),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                enabled = !reactionPending,
                onClick = {
                    if (cookie.isBlank()) {
                        onMessage("Sign in to react to community posts.")
                    } else {
                        val params = if (liked) post.unlikeActionParams else post.likeActionParams
                        if (params.isNullOrBlank()) {
                            onMessage("YouTube didn't provide a reaction action for this post.")
                        } else {
                            scope.launch {
                                reactionPending = true
                                val result = YouTubeActionsRepository.performCommentAction(cookie, params)
                                if (result.success) liked = !liked
                                onMessage(
                                    result.message
                                        ?: if (result.success) "Community post updated." else "YouTube couldn't update this post.",
                                )
                                reactionPending = false
                            }
                        }
                    }
                },
            ) {
                Icon(
                    Icons.Filled.ThumbUp,
                    contentDescription = if (liked) "Unlike post" else "Like post",
                    tint = if (liked) YouTubeRed else YouTubeText,
                )
            }
            Text(post.likeLabel.ifBlank { if (liked) "Liked" else "Like" }, color = YouTubeMuted)
            Spacer(Modifier.width(12.dp))
            Icon(
                Icons.Filled.ChatBubbleOutline,
                contentDescription = "Open post comments",
                tint = YouTubeText,
            )
            Text(
                post.commentLabel.ifBlank { "Comments" },
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        val postUrl = post.postId?.let { "https://www.youtube.com/post/$it" }
                        if (postUrl != null) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(postUrl)))
                            }.onFailure { onMessage("Post comments couldn't be opened.") }
                        } else {
                            onMessage("Comments aren't available for this post in StreamCloud yet.")
                        }
                    }
                    .padding(start = 5.dp),
                color = YouTubeMuted,
            )
        }
    }
}

@Composable
private fun YouTubeSearchResults(
    modifier: Modifier,
    query: String,
    results: List<YtTrack>,
    channels: List<YouTubeSubscribedChannel>,
    playlists: List<YouTubeVideoPlaylist>,
    loading: Boolean,
    error: String?,
    onSearch: () -> Unit,
    selectedFilter: String,
    onFilterChange: (String) -> Unit,
    onOpenFilters: () -> Unit,
    onPlayVideo: (YtTrack) -> Unit,
    onOpenPlaylist: (String, String, String?) -> Unit,
    onOpenChannel: (YouTubeSubscribedChannel) -> Unit,
) {
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "All", "Videos", "Shorts", "Channels", "Playlists", "Movies", "Live", "Recently uploaded",
                ).forEach { filter ->
                    YouTubeCategoryChip(
                        label = filter,
                        selected = filter == selectedFilter,
                        onClick = { onFilterChange(filter) },
                    )
                }
            }
            IconButton(onClick = onOpenFilters) {
                Icon(
                    Icons.Filled.Tune,
                    contentDescription = "Advanced search filters",
                    tint = if (selectedFilter == "Filters") YouTubeRed else YouTubeText,
                )
            }
        }
        if (selectedFilter == "Filters") {
            Text(
                "Advanced filters active",
                modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
                color = YouTubeMuted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        when {
            loading -> Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator(color = YouTubeRed) }
            results.isNotEmpty() || channels.isNotEmpty() || playlists.isNotEmpty() -> LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(channels, key = YouTubeSubscribedChannel::channelId) { channel ->
                    YouTubeChannelSearchCard(channel) { onOpenChannel(channel) }
                }
                items(playlists, key = YouTubeVideoPlaylist::playlistId) { playlist ->
                    YouTubePlaylistCard(
                        playlist = playlist,
                        onOpenPlaylist = onOpenPlaylist,
                    )
                }
                items(results, key = YtTrack::url) { track ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(YouTubeCard)
                            .clickable { onPlayVideo(track) }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = track.thumbnail,
                            contentDescription = track.title,
                            modifier = Modifier.size(width = 144.dp, height = 82.dp)
                                .clip(RoundedCornerShape(7.dp)),
                            contentScale = ContentScale.Crop,
                        )
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(
                                track.title,
                                color = YouTubeText,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOf(track.uploader, track.viewCount.takeIf { it > 0 }?.let(::formatYouTubeViews))
                                    .filterNotNull().joinToString(" · "),
                                color = YouTubeMuted,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            else -> Column(
                Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    error ?: if (query.isBlank()) "Search videos, channels, and more" else "No results found",
                    color = YouTubeMuted,
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onSearch) { Text("Try again", color = YouTubeText) }
                }
            }
        }
    }
}

@Composable
private fun YouTubeChannelSearchCard(
    channel: YouTubeSubscribedChannel,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(YouTubeCard)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (channel.avatar.isNullOrBlank()) {
            Box(
                Modifier.size(54.dp).clip(CircleShape).background(YouTubeChip),
                contentAlignment = Alignment.Center,
            ) {
                Text(channel.title.firstOrNull()?.uppercase() ?: "Y", color = YouTubeText)
            }
        } else {
            AsyncImage(
                model = channel.avatar,
                contentDescription = channel.title,
                modifier = Modifier.size(54.dp).clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                channel.title,
                color = YouTubeText,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                channel.channelId,
                modifier = Modifier.padding(top = 4.dp),
                color = YouTubeMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun YouTubeSubscriptionsShelf(
    channels: List<YouTubeSubscribedChannel>,
    onOpenChannel: (YouTubeSubscribedChannel) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 9.dp)) {
        Text(
            "Subscriptions",
            modifier = Modifier.padding(start = 14.dp, bottom = 8.dp),
            color = YouTubeText,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(channels, key = YouTubeSubscribedChannel::channelId) { channel ->
                Column(
                    Modifier.width(76.dp).clickable { onOpenChannel(channel) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (channel.avatar.isNullOrBlank()) {
                        Box(
                            Modifier.size(58.dp).clip(CircleShape).background(Color(0xFF343434)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                channel.title.firstOrNull()?.uppercase() ?: "Y",
                                color = YouTubeText,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    } else {
                        AsyncImage(
                            model = channel.avatar,
                            contentDescription = channel.title,
                            modifier = Modifier.size(58.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    Text(
                        channel.title,
                        modifier = Modifier.padding(top = 6.dp),
                        color = YouTubeText,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountPrompt(onConnect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp)
            .clip(RoundedCornerShape(8.dp)).background(YouTubeCard)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Sign in to see videos from your subscriptions",
            modifier = Modifier.weight(1f),
            color = YouTubeMuted,
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(onClick = onConnect) { Text("Sign in", color = YouTubeText) }
    }
}

@Composable
private fun YouTubeAvatar(
    imageUrl: String?,
    label: String,
    size: androidx.compose.ui.unit.Dp,
) {
    if (!imageUrl.isNullOrBlank()) {
        AsyncImage(
            model = imageUrl,
            contentDescription = label,
            modifier = Modifier.size(size).clip(CircleShape),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            Modifier.size(size).clip(CircleShape).background(Color(0xFF555555)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label.firstOrNull()?.uppercase() ?: "Y",
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun YouTubeBottomBar(
    selected: String,
    avatar: String,
    onHome: () -> Unit,
    onShorts: () -> Unit,
    onSubscriptions: () -> Unit,
    onAccountClick: () -> Unit,
) {
    Surface(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 7.dp),
        shape = RoundedCornerShape(25.dp),
        color = Color(0xE6191919),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.09f)),
        shadowElevation = 8.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomBarItem(
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.Home,
                label = "Home",
                selected = selected == "Home",
                onClick = onHome,
            )
            BottomBarItem(
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.PlayArrow,
                label = "Shorts",
                selected = selected == "Shorts",
                onClick = onShorts,
            )
            BottomBarItem(
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.VideoLibrary,
                label = "Subs",
                selected = selected == "Subs",
                onClick = onSubscriptions,
            )
            BottomBarItem(
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.AccountCircle,
                label = "You",
                selected = selected == "You",
                onClick = onAccountClick,
                avatar = avatar,
            )
        }
    }
}

@Composable
private fun BottomBarItem(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    avatar: String? = null,
) {
    Column(
        modifier
            .height(46.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) Color(0x24FF0033) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (label == "You" && !avatar.isNullOrBlank()) {
            AsyncImage(
                model = avatar,
                contentDescription = "YouTube account",
                modifier = Modifier.size(24.dp).clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(
                icon,
                contentDescription = label,
                tint = if (selected) Color.White else YouTubeMuted,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            label,
            color = if (selected) Color.White else YouTubeMuted,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
        )
    }
}

private fun YtTrack.asFeedVideo() = YouTubeFeedVideo(
    track = this,
    uploaderAvatar = null,
    viewLabel = viewCount.takeIf { it > 0 }?.let(::formatYouTubeViews).orEmpty(),
    publishedLabel = "",
)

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
