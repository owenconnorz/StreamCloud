package com.nuvio.tv.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import androidx.compose.ui.res.stringResource
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable

@Composable
internal fun MusicHomeScreen(
    state: MusicHomeState,
    onShelfItemClick: (HomeShelf, Int) -> Unit,
    onHeroDetails: (ShelfItem) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    recentSongs: List<Song> = emptyList(),
    localPlaylists: List<StoredPlaylist> = emptyList(),
    accountPlaylists: List<MusicAccountPlaylist> = emptyList(),
    onPlayCurated: (List<Song>, Int) -> Unit = { _, _ -> },
    onPlayMix: (MusicCuratedMix) -> Unit = {},
    onOpenLocalPlaylist: (StoredPlaylist) -> Unit = {},
    onOpenAccountPlaylist: (MusicAccountPlaylist) -> Unit = {},
    mobileMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    val hasPersonal = !state.curation.isEmpty || recentSongs.isNotEmpty() ||
        localPlaylists.isNotEmpty() || accountPlaylists.isNotEmpty()
    when {
        state.loading && state.shelves.isEmpty() && !hasPersonal ->
            MusicLoading(modifier.fillMaxSize())
        state.error != null && state.shelves.isEmpty() && !hasPersonal ->
            MusicErrorState(state.error, onRetry, modifier)
        state.shelves.isEmpty() && !hasPersonal -> MusicEmptyState(
            title = stringResource(R.string.music_p2_no_music_yet),
            message = stringResource(R.string.music_p2_the_music_service_didn_t),
            modifier = modifier
        )
        else -> MusicHomeFeed(
            state = state,
            onShelfItemClick = onShelfItemClick,
            onHeroDetails = onHeroDetails,
            onLoadMore = onLoadMore,
            recentSongs = recentSongs,
            localPlaylists = localPlaylists,
            accountPlaylists = accountPlaylists,
            onPlayCurated = onPlayCurated,
            onPlayMix = onPlayMix,
            onOpenLocalPlaylist = onOpenLocalPlaylist,
            onOpenAccountPlaylist = onOpenAccountPlaylist,
            mobileMode = mobileMode,
            modifier = modifier
        )
    }
}

@Composable
private fun MusicHomeFeed(
    state: MusicHomeState,
    onShelfItemClick: (HomeShelf, Int) -> Unit,
    onHeroDetails: (ShelfItem) -> Unit,
    onLoadMore: () -> Unit,
    recentSongs: List<Song>,
    localPlaylists: List<StoredPlaylist>,
    accountPlaylists: List<MusicAccountPlaylist>,
    onPlayCurated: (List<Song>, Int) -> Unit,
    onPlayMix: (MusicCuratedMix) -> Unit,
    onOpenLocalPlaylist: (StoredPlaylist) -> Unit,
    onOpenAccountPlaylist: (MusicAccountPlaylist) -> Unit,
    mobileMode: Boolean,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, state.shelves.size) {
        if (nearEnd) onLoadMore()
    }

    val heroShelf = state.shelves.firstOrNull { it.items.isNotEmpty() }
    val heroItem = heroShelf?.items?.firstOrNull()
    // Rows come in any order, and the list would keep the first to come at its top, those above out of sight:
    // until the remote is first in it, it stays at its start
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(entered) {
        if (!entered) snapshotFlow { listState.firstVisibleItemIndex }.collect { if (it > 0) listState.scrollToItem(0) }
    }
    val curatedIds = remember(state.curation) {
        buildSet {
            addAll(state.curation.quickPicks.map { it.videoId })
            state.curation.dailyMixes.forEach { addAll(it.tracks.map { track -> track.videoId }) }
            addAll(state.curation.onRepeat.map { it.videoId })
            state.curation.because.forEach { addAll(it.tracks.map { track -> track.videoId }) }
            addAll(state.curation.forgotten.map { it.videoId })
        }
    }
    val jumpBackSongs = recentSongs.filterNot { it.videoId in curatedIds }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) entered = true },
        contentPadding = PaddingValues(
            top = if (mobileMode) 10.dp else 22.dp,
            bottom = if (mobileMode) 14.dp else 18.dp
        ),
        verticalArrangement = Arrangement.spacedBy(if (mobileMode) 20.dp else 18.dp)
    ) {
        if (heroShelf != null && heroItem != null) {
            item(key = "hero") {
                MusicHero(
                    shelf = heroShelf,
                    item = heroItem,
                    onClick = { onHeroDetails(heroItem) },
                    onPlay = {
                        // A card that carries a playlist/mix id opens as that full queue;
                        // [onShelfItemClick] also plays a plain track card directly.
                        onShelfItemClick(heroShelf, 0)
                    },
                    mobileMode = mobileMode
                )
            }
        }
        val curation = state.curation
        if (curation.quickPicks.isNotEmpty()) {
            item(key = "curated-quick") {
                MusicCuratedSongsRow(
                    title = stringResource(R.string.music_home_quick_picks),
                    subtitle = stringResource(R.string.music_home_quick_picks_sub),
                    songs = curation.quickPicks,
                    onPlay = onPlayCurated
                )
            }
        }
        if (curation.dailyMixes.isNotEmpty()) {
            item(key = "curated-mixes") {
                MusicCuratedMixesRow(mixes = curation.dailyMixes, onPlay = onPlayMix)
            }
        }
        if (jumpBackSongs.isNotEmpty()) {
            item(key = "curated-recents") {
                MusicCuratedSongsRow(
                    title = stringResource(R.string.music_home_jump_back),
                    songs = jumpBackSongs,
                    onPlay = onPlayCurated
                )
            }
        }
        if (curation.onRepeat.isNotEmpty()) {
            item(key = "curated-repeat") {
                MusicCuratedSongsRow(
                    title = stringResource(R.string.music_home_on_repeat),
                    subtitle = stringResource(R.string.music_home_on_repeat_sub),
                    songs = curation.onRepeat,
                    onPlay = onPlayCurated
                )
            }
        }
        curation.because.forEachIndexed { index, feed ->
            item(key = "curated-because-$index") {
                MusicCuratedSongsRow(
                    title = feed.title,
                    songs = feed.tracks,
                    onPlay = onPlayCurated
                )
            }
        }
        if (curation.forgotten.isNotEmpty()) {
            item(key = "curated-forgotten") {
                MusicCuratedSongsRow(
                    title = stringResource(R.string.music_home_forgotten),
                    subtitle = stringResource(R.string.music_home_forgotten_sub),
                    songs = curation.forgotten,
                    onPlay = onPlayCurated
                )
            }
        }
        if (localPlaylists.isNotEmpty()) {
            item(key = "curated-playlists") {
                MusicCuratedPlaylistsRow(
                    playlists = localPlaylists,
                    onOpen = onOpenLocalPlaylist
                )
            }
        }
        if (accountPlaylists.isNotEmpty()) {
            item(key = "curated-account-playlists") {
                MusicCuratedAccountPlaylistsRow(
                    playlists = accountPlaylists,
                    onOpen = onOpenAccountPlaylist
                )
            }
        }
        if (state.curationLoading) {
            item(key = "curated-building") {
                Text(
                    text = stringResource(R.string.music_home_building),
                    color = MusicPalette.textSecondary,
                    fontSize = 10.5.sp,
                    modifier = Modifier.padding(horizontal = 26.dp)
                )
            }
        }
        if (state.shelves.isNotEmpty()) {
            item(key = "yt-header") {
                Text(
                    text = stringResource(R.string.music_home_from_youtube),
                    color = MusicPalette.textMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    modifier = Modifier.padding(horizontal = 26.dp, vertical = 2.dp)
                )
            }
        }
        itemsIndexed(
            items = state.shelves,
            key = { index, shelf -> "${shelf.title}#$index" }
        ) { _, shelf ->
            MusicShelfRow(
                shelf = shelf,
                onItemClick = { _, index -> onShelfItemClick(shelf, index) }
            )
        }
        if (state.loadingMore) {
            item(key = "loading-more") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator(
                        color = MusicPalette.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun MusicCuratedSongsRow(
    title: String,
    subtitle: String? = null,
    songs: List<Song>,
    onPlay: (List<Song>, Int) -> Unit
) {
    if (songs.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MusicSectionHeader(title = title, subtitle = subtitle)
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 27.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(
                items = songs,
                key = { index, song -> "${song.videoId}#$index" }
            ) { index, song ->
                MusicCard(
                    item = song.toCuratedShelfItem(),
                    onClick = { onPlay(songs, index) }
                )
            }
        }
    }
}

@Composable
private fun MusicCuratedMixesRow(
    mixes: List<MusicCuratedMix>,
    onPlay: (MusicCuratedMix) -> Unit
) {
    if (mixes.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MusicSectionHeader(
            title = stringResource(R.string.music_home_daily_mixes),
            subtitle = stringResource(R.string.music_home_daily_mixes_sub)
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 27.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(mixes, key = { _, mix -> mix.id }) { _, mix ->
                val cover = mix.tracks.firstOrNull()
                MusicCard(
                    item = ShelfItem(
                        title = mix.name,
                        subtitle = mix.artists.joinToString(" · "),
                        thumbnailUrl = cover?.thumbnailUrl,
                        videoId = cover?.videoId,
                        browseId = mix.id,
                        isVideo = false
                    ),
                    onClick = { onPlay(mix) }
                )
            }
        }
    }
}

@Composable
private fun MusicCuratedPlaylistsRow(
    playlists: List<StoredPlaylist>,
    onOpen: (StoredPlaylist) -> Unit
) {
    if (playlists.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MusicSectionHeader(title = stringResource(R.string.music_home_your_playlists))
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 27.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(playlists, key = { _, playlist -> playlist.id }) { _, playlist ->
                MusicCard(
                    item = ShelfItem(
                        title = playlist.name,
                        subtitle = if (playlist.songs.size == 1) "1 song" else "${playlist.songs.size} songs",
                        thumbnailUrl = playlist.songs.firstOrNull()?.thumbnailUrl,
                        videoId = null,
                        browseId = playlist.id,
                        isVideo = false
                    ),
                    onClick = { onOpen(playlist) }
                )
            }
        }
    }
}

@Composable
private fun MusicCuratedAccountPlaylistsRow(
    playlists: List<MusicAccountPlaylist>,
    onOpen: (MusicAccountPlaylist) -> Unit
) {
    if (playlists.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MusicSectionHeader(title = stringResource(R.string.music_home_from_account))
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 27.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(playlists, key = { _, playlist -> playlist.id }) { _, playlist ->
                MusicCard(
                    item = ShelfItem(
                        title = playlist.title,
                        subtitle = playlist.count?.let { count ->
                            if (count == 1) "1 song" else "$count songs"
                        } ?: stringResource(R.string.music_screen_playlist),
                        thumbnailUrl = playlist.thumbnailUrl,
                        videoId = null,
                        browseId = "account:playlist:${playlist.id}",
                        isVideo = false
                    ),
                    onClick = { onOpen(playlist) }
                )
            }
        }
    }
}

private fun Song.toCuratedShelfItem(): ShelfItem = ShelfItem(
    title = title,
    subtitle = artist,
    thumbnailUrl = thumbnailUrl,
    videoId = videoId,
    browseId = null,
    isVideo = isVideo
)

@Composable
private fun MusicHero(
    shelf: HomeShelf,
    item: ShelfItem,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    mobileMode: Boolean
) {
    val colors = musicAuroraColors(item.thumbnailUrl ?: item.title)
    val shelfSubtitle = shelf.subtitle.withoutMusicServiceBrand()
    val heroSubtitle = item.subtitle.withoutMusicServiceBrand()

    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = if (mobileMode) 16.dp else 26.dp)
            .clip(RoundedCornerShape(19.dp))
            .tintOnFocus(item.thumbnailUrl, item.videoId)
            .background(MusicPalette.ink.copy(alpha = 0.06f))
            .border(1.dp, MusicPalette.ink.copy(alpha = 0.08f), RoundedCornerShape(19.dp))
            .padding(horizontal = if (mobileMode) 16.dp else 18.dp, vertical = if (mobileMode) 16.dp else 18.dp)
    ) {
        if (mobileMode) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.72f)
                            .aspectRatio(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        MusicVinyl(
                            colors = colors,
                            modifier = Modifier.fillMaxSize(0.88f).offset(x = 31.dp, y = 3.dp),
                            spinning = true
                        )
                        MusicArtwork(
                            url = item.thumbnailUrl,
                            modifier = Modifier.fillMaxWidth(0.82f).aspectRatio(1f),
                            cornerRadius = 14.dp,
                            iconSize = 42.dp,
                            artworkPx = 900
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    MusicTag(
                        text = if (item.isVideo) stringResource(R.string.music_p2_video) else stringResource(R.string.music_p2_featured),
                        color = MusicPalette.accentTeal
                    )
                    if (shelfSubtitle.isNotBlank()) MusicTag(shelfSubtitle)
                }
                Text(
                    text = item.title,
                    color = MusicPalette.text,
                    fontFamily = MusicDisplay,
                    fontSize = 28.sp,
                    lineHeight = 31.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (heroSubtitle.isNotBlank()) {
                    Text(
                        text = heroSubtitle,
                        color = MusicPalette.textSecondary,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    HeroAction(
                        icon = Icons.Default.PlayArrow,
                        label = if (item.videoId != null) stringResource(R.string.music_action_play) else stringResource(R.string.music_p2_open),
                        primary = true,
                        onClick = onPlay
                    )
                    if (item.browseId != null) {
                        HeroAction(
                            icon = Icons.Default.ChevronRight,
                            label = stringResource(R.string.music_p2_details),
                            primary = false,
                            onClick = onClick
                        )
                    }
                }
            }
        } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(21.dp)
        ) {
            // The mockup splits the hero 1.02fr / 0.98fr, with the record centred in the
            // artwork column instead of hugging the left edge.
            Box(
                Modifier.weight(1.02f),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.size(212.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MusicVinyl(
                        colors = colors,
                        modifier = Modifier
                            .size(187.dp)
                            .offset(x = 55.dp, y = 7.dp),
                        spinning = true
                    )
                    MusicArtwork(
                        url = item.thumbnailUrl,
                        modifier = Modifier.size(212.dp),
                        cornerRadius = 14.dp,
                        iconSize = 52.dp,
                        artworkPx = 1080
                    )
                }
            }
            Column(Modifier.weight(0.98f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MusicTag(
                        text = if (item.isVideo) stringResource(R.string.music_p2_video) else stringResource(R.string.music_p2_featured),
                        color = MusicPalette.accentTeal
                    )
                    if (shelfSubtitle.isNotBlank()) {
                        MusicTag(shelfSubtitle)
                    }
                }
                Spacer(Modifier.height(9.dp))
                Text(
                    text = item.title,
                    color = MusicPalette.text,
                    fontFamily = MusicDisplay,
                    fontSize = 44.sp,
                    lineHeight = 42.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (heroSubtitle.isNotBlank()) {
                    Spacer(Modifier.height(7.dp))
                    Text(
                        text = heroSubtitle,
                        color = MusicPalette.textSecondary,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(19.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HeroAction(
                        icon = Icons.Default.PlayArrow,
                        label = if (item.videoId != null) stringResource(R.string.music_action_play) else stringResource(R.string.music_p2_open),
                        primary = true,
                        onClick = onPlay
                    )
                    if (item.browseId != null) {
                        HeroAction(
                            icon = Icons.Default.ChevronRight,
                            label = stringResource(R.string.music_p2_details),
                            primary = false,
                            onClick = onClick
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun HeroAction(
    icon: ImageVector,
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val background = when {
        focused -> MusicPalette.accent
        primary -> MusicPalette.text
        else -> Color.Transparent
    }
    val contentColor = when {
        focused -> MusicPalette.background
        primary -> MusicPalette.background
        else -> MusicPalette.text
    }
    Row(
        modifier
            .clip(shape)
            .background(background)
            .border(
                1.dp,
                if (focused) MusicPalette.ink else MusicPalette.ink.copy(alpha = 0.18f),
                shape
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            color = contentColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
