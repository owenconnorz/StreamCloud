package com.streamcloud.app.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import com.streamcloud.app.audio.PlaybackBus
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.ytmusic.HomeSection
import com.streamcloud.app.data.ytmusic.YtmSong
import com.streamcloud.app.ui.components.SongRowMenu
import com.streamcloud.app.ui.components.PlayingBars
import com.streamcloud.app.ui.components.MusicSectionArrowButton
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.ui.theme.tvFocusBorder
import com.streamcloud.app.ui.theme.tvFocusGroup
import com.streamcloud.app.ui.viewmodel.MusicViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun shouldExpandMusicSearchBar(
    initialQuery: String,
    formFactor: UiFormFactor,
): Boolean = initialQuery.isNotBlank() ||
    formFactor == UiFormFactor.Mobile ||
    formFactor == UiFormFactor.Tv

@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
fun MusicSearchScreen(
    onBack: () -> Unit,
    onArtistClick: (url: String, thumbnail: String?) -> Unit = { _, _ -> },
    onOpenPlaylist: (id: String, title: String) -> Unit = { _, _ -> },
    initialQuery: String = "",
) {
    val context = LocalContext.current
    val sl = remember { ServiceLocator.get(context) }
    val scope = rememberCoroutineScope()
    val nuvioUserId by sl.settings.nuvioUserId.collectAsState(initial = "")
    val activeProfileId by sl.profiles.activeProfileId.collectAsState(
        initial = sl.profiles.currentActiveId(),
    )
    val storageScopeKey = "$nuvioUserId:${activeProfileId ?: "default"}"
    val vm: MusicViewModel = viewModel(
        key = "music-search-$storageScopeKey",
        factory = MusicViewModel.factory(context),
    )
    val state by vm.state.collectAsState()
    val nowPlayingMediaId by PlaybackBus.nowPlayingMediaId.collectAsState()
    val playbackIsPlaying by PlaybackBus.isPlaying.collectAsState()
    val searchHistory by sl.settings.musicSearchHistory.collectAsState(initial = emptyList())
    val formFactor = LocalUiFormFactor.current
    val trendingSearches = remember(state.ytHome.sections) {
        buildCombinedMusicSuggestions(
            buildMusicQuickChips(
                state.ytHome.sections
                    .filterIsInstance<HomeSection.MoodChips>()
                    .flatMap { it.chips },
            ),
        )
    }
    var query by remember { mutableStateOf(initialQuery) }

    // "View all" toggles per section
    var showAllSongs    by remember { mutableStateOf(false) }
    var showAllVideos   by remember { mutableStateOf(false) }
    var showAllArtists  by remember { mutableStateOf(false) }
    var showAllAlbums   by remember { mutableStateOf(false) }
    // Phones open directly into text entry from the Music home search action.
    // Larger layouts stay compact unless a navigation handoff supplied a query.
    var searchBarVisible by remember(initialQuery, formFactor) {
        mutableStateOf(shouldExpandMusicSearchBar(initialQuery, formFactor))
    }
    var focusContentAfterSearch by remember { mutableStateOf(false) }

    // Reset view-all when query changes
    LaunchedEffect(query) {
        showAllSongs = false
        showAllVideos = false
        showAllArtists = false
        showAllAlbums = false
    }

    val themeAccent = MaterialTheme.colorScheme.primary
    val animAccent by animateColorAsState(
        targetValue = themeAccent,
        animationSpec = tween(durationMillis = 700),
        label = "search-accent",
    )
    val focusRequester = remember { FocusRequester() }
    val firstContentFocusRequester = remember { FocusRequester() }
    val firstContentKey = when {
        query.isNotBlank() -> "filters-${state.searchMode}"
        searchHistory.isNotEmpty() -> "history-${searchHistory.first()}"
        state.suggestions.isNotEmpty() -> "suggestion-${state.suggestions.first()}"
        else -> null
    }

    LaunchedEffect(searchBarVisible) {
        if (searchBarVisible && formFactor == UiFormFactor.Tv) {
            delay(100)
            runCatching { focusRequester.requestFocus() }
        }
    }

    LaunchedEffect(focusContentAfterSearch, firstContentKey) {
        if (formFactor == UiFormFactor.Tv && focusContentAfterSearch && firstContentKey != null) {
            repeat(10) {
                val focused = runCatching {
                    firstContentFocusRequester.requestFocus()
                }.getOrDefault(false)
                if (focused == true) {
                    focusContentAfterSearch = false
                    return@LaunchedEffect
                }
                delay(100)
            }
        }
    }

    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank()) {
            query = initialQuery
            vm.search(initialQuery)
        }
    }

    LaunchedEffect(query) {
        vm.fetchSuggestions(query)
        if (query.length >= 2) {
            kotlinx.coroutines.delay(400)
            vm.search(query)
        }
    }

    fun submitSearch(q: String) {
        if (q.trim().length >= 2) {
            scope.launch { sl.settings.addMusicSearchHistory(q.trim()) }
            vm.search(q)
            focusContentAfterSearch = true
        }
    }

    fun handleRecognizedSearch(recognizedQuery: String) {
        query = recognizedQuery
        submitSearch(recognizedQuery)
    }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val recognizedQuery = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (recognizedQuery.isNotBlank()) {
                query = recognizedQuery
                submitSearch(recognizedQuery)
            }
        }
    }
    fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search music")
        }
        runCatching { voiceSearchLauncher.launch(intent) }
            .onFailure {
                Toast.makeText(context, "Voice search is unavailable on this device", Toast.LENGTH_SHORT).show()
            }
    }

    MusicRecognitionHost(
        onSearchWithQuery = ::handleRecognizedSearch,
    ) { onRecognitionClick ->
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .background(
                    Brush.verticalGradient(
                        0.00f to animAccent.copy(alpha = 0.28f),
                        0.35f to animAccent.copy(alpha = 0.08f),
                        1.00f to Color.Transparent,
                    )
                ),
        ) {

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            if (formFactor == UiFormFactor.Tv) {
                Surface(
                color = Color.Transparent,
                modifier = Modifier.statusBarsPadding(),
            ) {
                if (searchBarVisible) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .then(
                                if (formFactor == UiFormFactor.Tv) {
                                    Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                                } else {
                                    Modifier.padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                                },
                            ),
                        horizontalArrangement = if (formFactor == UiFormFactor.Tv) {
                            Arrangement.Center
                        } else {
                            Arrangement.Start
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (formFactor != UiFormFactor.Tv) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                        }
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = (if (formFactor == UiFormFactor.Tv) {
                                Modifier
                                    .fillMaxWidth(0.82f)
                                    .widthIn(max = 620.dp)
                                    .height(52.dp)
                            } else {
                                Modifier.weight(1f)
                            })
                                .focusRequester(focusRequester)
                                .onPreviewKeyEvent { event ->
                                    if (formFactor == UiFormFactor.Tv &&
                                        event.type == KeyEventType.KeyDown
                                    ) {
                                        when (event.key) {
                                            Key.Back, Key.Escape -> {
                                                submitSearch(query)
                                                true
                                            }
                                            Key.DirectionDown -> runCatching {
                                                firstContentFocusRequester.requestFocus()
                                                true
                                            }.getOrDefault(false)
                                            else -> false
                                        }
                                    } else {
                                        false
                                    }
                                }
                                .tvFocusBorder(RoundedCornerShape(28.dp), borderWidth = 3.dp),
                            placeholder = {
                                Text(
                                    "Search songs, artists, albums...",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            singleLine = true,
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    when {
                                        state.loading -> CircularProgressIndicator(
                                            Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        query.isNotEmpty() -> IconButton(onClick = { query = "" }) {
                                            Icon(Icons.Default.Close, "Clear")
                                        }
                                    }
                                    IconButton(onClick = onRecognitionClick) {
                                        Icon(
                                            Icons.Default.Mic,
                                            contentDescription = "Recognize music nearby",
                                        )
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submitSearch(query) }),
                            shape = RoundedCornerShape(28.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor   = MaterialTheme.colorScheme.surfaceVariant,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                focusedIndicatorColor   = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor  = Color.Transparent,
                            ),
                        )
                    }
                } else {
                    // Compact bar: back button + search icon on the right
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (formFactor != UiFormFactor.Tv) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = { searchBarVisible = true },
                            modifier = if (formFactor == UiFormFactor.Tv) {
                                // Up from the first results still targets this requester while the field is collapsed.
                                Modifier.focusRequester(focusRequester)
                            } else {
                                Modifier
                            },
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = "Search",
                                tint = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                        IconButton(onClick = onRecognitionClick) {
                            Icon(
                                Icons.Default.Mic,
                                contentDescription = "Recognize music nearby",
                                tint = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                }
            }
            }
        },
        bottomBar = {
            if (formFactor != UiFormFactor.Tv) {
                Surface(
                    color = Color.Transparent,
                    modifier = Modifier.windowInsetsPadding(
                        WindowInsets.navigationBars.union(WindowInsets.ime),
                    ),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                        Surface(
                              modifier = Modifier
                                  .weight(1f)
                                  .height(56.dp),
                              shape = RoundedCornerShape(28.dp),
                              color = MaterialTheme.colorScheme.surfaceVariant,
                              tonalElevation = 0.dp,
                              shadowElevation = 0.dp,
                          ) {
                              Row(
                                  modifier = Modifier
                                      .fillMaxSize()
                                      .padding(horizontal = 14.dp),
                                  verticalAlignment = Alignment.CenterVertically,
                              ) {
                                  Icon(
                                      Icons.Default.Search,
                                      contentDescription = null,
                                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                  )
                                  Spacer(Modifier.width(12.dp))
                                  Box(
                                      modifier = Modifier.weight(1f),
                                      contentAlignment = Alignment.CenterStart,
                                  ) {
                                      BasicTextField(
                                          value = query,
                                          onValueChange = { query = it },
                                          modifier = Modifier
                                              .fillMaxWidth()
                                              .focusRequester(focusRequester),
                                          singleLine = true,
                                          textStyle = MaterialTheme.typography.bodyLarge.copy(
                                              color = MaterialTheme.colorScheme.onSurface,
                                          ),
                                          cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                          keyboardActions = KeyboardActions(onSearch = { submitSearch(query) }),
                                          decorationBox = { innerTextField ->
                                              if (query.isEmpty()) {
                                                  Text(
                                                      "Search songs, artists, playlists...",
                                                      style = MaterialTheme.typography.bodyLarge,
                                                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                      maxLines = 1,
                                                      overflow = TextOverflow.Ellipsis,
                                                  )
                                              }
                                              innerTextField()
                                          },
                                      )
                                  }
                                  when {
                                      state.loading -> CircularProgressIndicator(
                                          Modifier.size(18.dp),
                                          strokeWidth = 2.dp,
                                          color = MaterialTheme.colorScheme.primary,
                                      )
                                      query.isNotEmpty() -> IconButton(
                                          onClick = { query = "" },
                                          modifier = Modifier.size(36.dp),
                                      ) {
                                          Icon(Icons.Default.Close, contentDescription = "Clear search")
                                      }
                                  }
                              }
                          }
                        IconButton(
                            onClick = ::startVoiceSearch,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = "Voice search")
                        }
                        IconButton(
                            onClick = onRecognitionClick,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Row(
                                modifier = Modifier
                                    .size(20.dp)
                                    .semantics { contentDescription = "Find a song by listening" },
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf(7.dp, 13.dp, 18.dp, 11.dp, 6.dp).forEach { barHeight ->
                                    Box(
                                        Modifier
                                            .width(2.dp)
                                            .height(barHeight)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.onSurface),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                top    = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 8.dp,
            ),
            modifier = Modifier
                .fillMaxSize()
                .tvFocusGroup(),
        ) {
            if (query.isBlank()) {
                if (formFactor != UiFormFactor.Tv && trendingSearches.isNotEmpty()) {
                    item(key = "mobile-trending-search-buttons") {
                        LazyRow(
                            modifier = Modifier.tvFocusGroup(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(trendingSearches) { _, suggestion ->
                                SuggestionChip(
                                    onClick = {
                                        query = suggestion
                                        submitSearch(suggestion)
                                    },
                                    label = { Text(suggestion) },
                                )
                            }
                        }
                    }
                }

                // ── Search history ──
                if (searchHistory.isNotEmpty()) {
                    item {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, top = 16.dp, end = 8.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Recent searches",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { scope.launch { sl.settings.clearMusicSearchHistory() } }) {
                                Text(
                                    "Clear all",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    itemsIndexed(searchHistory, key = { index, term -> "hist_${index}_$term" }) { index, term ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .then(
                                    if (formFactor == UiFormFactor.Tv && index == 0) {
                                        Modifier
                                            .focusRequester(firstContentFocusRequester)
                                            .focusProperties { up = focusRequester }
                                    } else {
                                        Modifier
                                    },
                                )
                                .tvFocusBorder(RoundedCornerShape(12.dp))
                                .clickable { query = term; submitSearch(term) }
                                .padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(16.dp))
                            Text(
                                term,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            IconButton(
                                onClick = { scope.launch { sl.settings.removeMusicSearchHistory(term) } },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Remove",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    item { HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                }

                // The TV search screen retains its existing query suggestion heading.
                if (formFactor == UiFormFactor.Tv && state.suggestions.isNotEmpty()) {
                    item {
                        Text(
                            "Try searching for",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    item {
                        LazyRow(
                            modifier = Modifier.tvFocusGroup(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(state.suggestions) { index, s ->
                                SuggestionChip(
                                    modifier = if (formFactor == UiFormFactor.Tv && index == 0) {
                                        Modifier
                                            .focusRequester(firstContentFocusRequester)
                                            .focusProperties { up = focusRequester }
                                    } else {
                                        Modifier
                                    },
                                    onClick = { query = s; submitSearch(s) },
                                    label = { Text(s) },
                                )
                            }
                        }
                    }
                }
            } else {
                val sections = state.sections

                // ── Filter pills ───────────────────────────────────────────
                item(key = "filter_pills") {
                    SearchFilterPills(
                        selectedMode = state.searchMode,
                        onModeSelected = { vm.setSearchMode(it) },
                        firstFocusRequester = if (formFactor == UiFormFactor.Tv) {
                            firstContentFocusRequester
                        } else {
                            null
                        },
                        searchFocusRequester = if (formFactor == UiFormFactor.Tv) {
                            focusRequester
                        } else {
                            null
                        },
                    )
                }

                // ── Artists ────────────────────────────────────────────────
                if (sections.artists.isNotEmpty()) {
                    item(key = "hdr_artists") {
                        SearchSectionHeader(
                            title      = "Artists",
                            showingAll = showAllArtists,
                            onViewAll  = { showAllArtists = !showAllArtists },
                        )
                    }
                    val artistList = if (showAllArtists) sections.artists else sections.artists.take(3)
                    items(artistList, key = { "artist_${it.url}" }) { artist ->
                        MusicSearchResultRow(
                            thumbnail = artist.thumbnail,
                            title     = artist.name,
                            subtitle  = "Artist",
                            isCircle  = true,
                            onClick   = { onArtistClick(artist.url, artist.thumbnail) },
                        )
                    }
                }

                // ── Songs ──────────────────────────────────────────────────
                if (sections.songs.isNotEmpty()) {
                    item(key = "hdr_songs") {
                        SearchSectionHeader(
                            title      = "Songs",
                            showingAll = showAllSongs,
                            onViewAll  = { showAllSongs = !showAllSongs },
                        )
                    }
                    val songList = if (showAllSongs) sections.songs else sections.songs.take(4)
                    itemsIndexed(
                        songList,
                        key = { index, track -> "song_${index}_${track.url}" },
                    ) { index, track ->
                        SongResultRow(
                            track         = track,
                            isNowPlaying  = musicMediaIdsMatch(track.url, nowPlayingMediaId),
                            isPlaying     = playbackIsPlaying,
                            onClick       = {
                                vm.play(sections.songs, index)
                                submitSearch(query)
                            },
                            onViewArtist  = { name ->
                                onArtistClick(
                                    "https://music.youtube.com/search?q=${Uri.encode(name)}",
                                    null,
                                )
                            },
                        )
                    }
                }

                // ── Videos ─────────────────────────────────────────────────
                if (sections.videos.isNotEmpty()) {
                    item(key = "hdr_videos") {
                        SearchSectionHeader(
                            title      = "Videos",
                            showingAll = showAllVideos,
                            onViewAll  = { showAllVideos = !showAllVideos },
                        )
                    }
                    val videoList = if (showAllVideos) sections.videos else sections.videos.take(4)
                    itemsIndexed(
                        videoList,
                        key = { index, track -> "video_${index}_${track.url}" },
                    ) { index, track ->
                        SongResultRow(
                            track        = track,
                            isNowPlaying = musicMediaIdsMatch(track.url, nowPlayingMediaId),
                            isPlaying    = playbackIsPlaying,
                            onClick      = {
                                vm.play(sections.videos, index)
                                submitSearch(query)
                            },
                            onViewArtist = { name ->
                                onArtistClick(
                                    "https://music.youtube.com/search?q=${Uri.encode(name)}",
                                    null,
                                )
                            },
                        )
                    }
                }

                // ── Albums ─────────────────────────────────────────────────
                if (sections.albums.isNotEmpty()) {
                    item(key = "hdr_albums") {
                        SearchSectionHeader(
                            title      = "Albums",
                            showingAll = showAllAlbums,
                            onViewAll  = { showAllAlbums = !showAllAlbums },
                        )
                    }
                    val albumList = if (showAllAlbums) sections.albums else sections.albums.take(3)
                    items(albumList, key = { "album_${it.url}" }) { album ->
                        val uri = Uri.parse(album.url)
                        val id  = uri.getQueryParameter("list")
                            ?: uri.lastPathSegment?.takeIf { seg -> seg.isNotBlank() }
                            ?: album.url
                        MusicSearchResultRow(
                            thumbnail = album.thumbnail,
                            title     = album.title,
                            subtitle  = album.artist ?: "Album",
                            isCircle  = false,
                            onClick   = { onOpenPlaylist(id, album.title) },
                        )
                    }
                }

                // ── Suggestions (query typed, no structured results yet) ──
                items(state.suggestions, key = { "sug_$it" }) { suggestion ->
                    MusicSuggestionListRow(
                        text    = suggestion,
                        onClick = { query = suggestion; vm.search(suggestion) },
                    )
                }

                if (sections.songs.isEmpty() && sections.videos.isEmpty() &&
                    sections.artists.isEmpty() && sections.albums.isEmpty() &&
                    state.suggestions.isEmpty() &&
                    query.length >= 2 && !state.loading
                ) {
                    item {
                        Box(
                            Modifier.fillMaxWidth().padding(48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "No results for \"$query\"",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
        } // end outer Box
    }
}

// ── Section header with View all ─────────────────────────────────────────────

@Composable
private fun SearchSectionHeader(title: String, showingAll: Boolean, onViewAll: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 20.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style    = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color    = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        MusicSectionArrowButton(
            contentDescription = if (showingAll) "Show fewer $title" else "Show all $title",
            onClick = onViewAll,
            modifier = Modifier.size(width = 52.dp, height = 40.dp)
                .rotate(if (showingAll) -90f else 0f),
        )
    }
}

// ── Filter pills row ─────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchFilterPills(
    selectedMode: com.streamcloud.app.ui.viewmodel.SearchMode,
    onModeSelected: (com.streamcloud.app.ui.viewmodel.SearchMode) -> Unit,
    firstFocusRequester: FocusRequester? = null,
    searchFocusRequester: FocusRequester? = null,
) {
    val modes = listOf(
        com.streamcloud.app.ui.viewmodel.SearchMode.All     to "All",
        com.streamcloud.app.ui.viewmodel.SearchMode.Songs   to "Songs",
        com.streamcloud.app.ui.viewmodel.SearchMode.Videos  to "Videos",
        com.streamcloud.app.ui.viewmodel.SearchMode.Albums  to "Albums",
        com.streamcloud.app.ui.viewmodel.SearchMode.Artists to "Artists",
    )
    LazyRow(
        modifier = Modifier.tvFocusGroup(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(modes) { index, (mode, label) ->
            FilterChip(
                modifier = if (index == 0 && firstFocusRequester != null) {
                    Modifier
                        .focusRequester(firstFocusRequester)
                        .then(
                            if (searchFocusRequester != null) {
                                Modifier.focusProperties { up = searchFocusRequester }
                            } else {
                                Modifier
                            },
                        )
                } else {
                    Modifier
                },
                selected = selectedMode == mode,
                onClick  = { onModeSelected(mode) },
                label    = { Text(label) },
            )
        }
    }
}

// ── Song result row with 3-dot menu ──────────────────────────────────────────

@Composable
private fun SongResultRow(
    track: YtTrack,
    isNowPlaying: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onViewArtist: (String) -> Unit,
) {
    val song = remember(track.url) {
        YtmSong(
            videoId         = Uri.parse(track.url).getQueryParameter("v")
                                ?: track.url.substringAfterLast("/"),
            title           = track.title,
            artist          = track.uploader,
            album           = null,
            thumbnail       = track.thumbnail,
            durationSeconds = null,
            isVideo         = track.isVideo,
        )
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(CircleShape)
            .background(
                if (isNowPlaying) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            )
            .tvFocusBorder(CircleShape)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = track.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (isNowPlaying) {
                PlayingBars(
                    modifier = Modifier.fillMaxSize(),
                    paused = !isPlaying,
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                color      = if (isNowPlaying) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                fontWeight = FontWeight.Bold,
                maxLines   = 1,
                overflow   = TextOverflow.Ellipsis,
            )
            Text(
                track.uploader,
                color  = if (isNowPlaying) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                style  = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SongRowMenu(
            song         = song,
            onPlay       = onClick,
            onViewArtist = onViewArtist,
        )
    }
}

// ── Generic artist/album row (no menu) ───────────────────────────────────────

@Composable
private fun MusicSearchResultRow(
    thumbnail: String?,
    title: String,
    subtitle: String,
    isCircle: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val imgMod = Modifier
            .size(54.dp)
            .clip(if (isCircle) CircleShape else RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
        if (thumbnail != null) {
            AsyncImage(
                model              = thumbnail,
                contentDescription = null,
                contentScale       = ContentScale.Crop,
                modifier           = imgMod,
            )
        } else {
            Box(imgMod, contentAlignment = Alignment.Center) {
                Icon(Icons.Default.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color      = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
                maxLines   = 1,
                overflow   = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                color  = MaterialTheme.colorScheme.onSurfaceVariant,
                style  = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MusicSuggestionListRow(text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            color    = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint     = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp).rotate(-45f),
        )
    }
}
