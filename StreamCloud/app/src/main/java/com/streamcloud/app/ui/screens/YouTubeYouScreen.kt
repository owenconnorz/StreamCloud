package com.streamcloud.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.ytmusic.YouTubeFeedBlock
import com.streamcloud.app.data.ytmusic.YouTubeFeedVideo
import com.streamcloud.app.data.ytmusic.YouTubeVideoPlaylist
import com.streamcloud.app.data.youtube.YouTubeVideoApi
import kotlinx.coroutines.CancellationException

private val YouPageBackground = Color(0xFF0F0F0F)
private val YouPageCard = Color(0xFF222222)
private val YouPageMuted = Color(0xFFAAAAAA)
private val YouPageText = Color(0xFFF1F1F1)

@Composable
internal fun YouTubeYouScreen(
    modifier: Modifier = Modifier,
    accountName: String,
    accountAvatar: String,
    accountCookie: String,
    premiumStatus: Boolean?,
    historyVideos: List<YouTubeFeedVideo>,
    historyLoading: Boolean,
    historyError: String?,
    onRetryHistory: () -> Unit,
    onPlayVideo: (YtTrack) -> Unit,
    onAccountMenu: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMusic: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenPlaylist: (String, String, String?) -> Unit,
) {
    var selectedLibraryTab by rememberSaveable { mutableStateOf("Recent") }
    var libraryVideos by remember(accountCookie) {
        mutableStateOf<Map<String, List<YouTubeFeedVideo>>>(emptyMap())
    }
    var libraryErrors by remember(accountCookie) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var libraryPlaylists by remember(accountCookie) {
        mutableStateOf<List<YouTubeVideoPlaylist>?>(null)
    }
    var libraryLoadingTab by remember(accountCookie) { mutableStateOf<String?>(null) }
    var libraryReloadKey by remember(accountCookie) { mutableStateOf(0) }
    val context = LocalContext.current

    LaunchedEffect(selectedLibraryTab, accountCookie, libraryReloadKey) {
        val tab = selectedLibraryTab
        if (tab !in setOf("Watch later", "Liked videos", "Playlists") || accountCookie.isBlank() ||
            (if (tab == "Playlists") libraryPlaylists != null else libraryVideos.containsKey(tab))
        ) {
            return@LaunchedEffect
        }
        libraryLoadingTab = tab
        try {
            val page = when (tab) {
                "Watch later" -> YouTubeVideoApi.watchLater(accountCookie)
                "Liked videos" -> YouTubeVideoApi.likedVideos(accountCookie)
                else -> YouTubeVideoApi.library(accountCookie)
            }
            if (tab == "Playlists") {
                libraryPlaylists = page.blocks
                    .filterIsInstance<YouTubeFeedBlock.Playlist>()
                    .map(YouTubeFeedBlock.Playlist::playlist)
                    .distinctBy(YouTubeVideoPlaylist::playlistId)
            }
            val videos = page.blocks.flatMap { block ->
                when (block) {
                    is YouTubeFeedBlock.Video -> listOf(block.item)
                    is YouTubeFeedBlock.Shelf -> block.items
                    else -> emptyList()
                }
            }.distinctBy { it.track.url }
            libraryVideos = libraryVideos + (tab to videos)
            page.failureReason?.let { reason -> libraryErrors = libraryErrors + (tab to reason) }
                ?: run { libraryErrors = libraryErrors - tab }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            libraryErrors = libraryErrors + (tab to (error.message ?: "YouTube library could not be loaded."))
            if (tab == "Playlists") libraryPlaylists = emptyList()
            else libraryVideos = libraryVideos + (tab to emptyList())
        } finally {
            if (libraryLoadingTab == tab) libraryLoadingTab = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(YouPageBackground),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.clickable(onClick = onAccountMenu),
                shape = CircleShape,
                color = Color(0xFF24183B),
            ) {
                Row(
                    modifier = Modifier.padding(start = 15.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Accounts", color = YouPageText, fontWeight = FontWeight.SemiBold)
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = "Switch YouTube account",
                        tint = YouPageText,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onOpenSearch) {
                Icon(Icons.Filled.Search, "Search YouTube", tint = YouPageText)
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, "YouTube settings", tint = YouPageText)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccountAvatar(accountAvatar, accountName, 76.dp)
                    Column(Modifier.weight(1f).padding(start = 15.dp)) {
                        Text(
                            accountName.ifBlank { if (accountCookie.isBlank()) "YouTube" else "Your account" },
                            color = YouPageText,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            when {
                                accountCookie.isBlank() -> "Not signed in"
                                premiumStatus == true -> "Premium member"
                                else -> "Connected YouTube account"
                            },
                            color = YouPageMuted,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/feed/you"))
                            runCatching { context.startActivity(intent) }
                        },
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFD9C8FF),
                            contentColor = Color(0xFF17131E),
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("View channel", maxLines = 1, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/premium"))
                            runCatching { context.startActivity(intent) }
                        },
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = YouPageCard),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("Premium benefits", maxLines = 1, color = YouPageText, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (accountCookie.isBlank()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = YouPageCard,
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Sign in to see your account", color = YouPageText, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Your history, Watch later videos and liked videos appear here when your account is connected.",
                                modifier = Modifier.padding(top = 5.dp),
                                color = YouPageMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            TextButton(onClick = onAccountMenu) {
                                Text("Connect account", color = YouPageText)
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(androidx.compose.foundation.rememberScrollState())
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    ShortcutChip("Subscriptions", onOpenSubscriptions)
                    ShortcutChip("Watch later") { selectedLibraryTab = "Watch later" }
                    ShortcutChip("Liked videos") { selectedLibraryTab = "Liked videos" }
                    ShortcutChip("Downloads", onOpenDownloads)
                    ShortcutChip("Music", onOpenMusic)
                }
            }

            item {
                SectionTitle(title = "History", onClick = { selectedLibraryTab = "Recent" })
            }
            item {
                when {
                    historyLoading -> Box(
                        Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator(color = Color(0xFFFF0033)) }
                    historyVideos.isNotEmpty() -> LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(historyVideos.take(12), key = { it.track.url }) { video ->
                            HistoryVideoCard(video = video, onClick = { onPlayVideo(video.track) })
                        }
                    }
                    else -> EmptyState(
                        message = historyError ?: "Your YouTube watch history is empty.",
                        actionLabel = if (historyError != null) "Retry" else null,
                        onAction = onRetryHistory,
                    )
                }
            }

            item {
                SectionTitle(title = "Library")
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(androidx.compose.foundation.rememberScrollState())
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("Recent", "Watch later", "Liked videos", "Playlists", "Downloads").forEach { tab ->
                        val selected = tab == selectedLibraryTab
                        Surface(
                            modifier = Modifier.clickable {
                                selectedLibraryTab = tab
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) Color(0xFF302A3C) else Color.Transparent,
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF4B4B4B)),
                        ) {
                            Text(
                                tab,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                                color = YouPageText,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            when (selectedLibraryTab) {
                "Recent" -> {
                    if (historyVideos.isNotEmpty()) {
                        items(historyVideos.take(8), key = { "recent:${it.track.url}" }) { video ->
                            LibraryVideoRow(video = video, onClick = { onPlayVideo(video.track) })
                        }
                    } else {
                        item {
                            EmptyState(
                                message = historyError ?: "Recently watched videos will appear here.",
                                actionLabel = if (historyError != null) "Retry" else null,
                                onAction = onRetryHistory,
                            )
                        }
                    }
                }
                "Downloads" -> item {
                    EmptyState(
                        message = "Open your StreamCloud downloads to see saved videos. YouTube's own offline downloads remain managed by YouTube.",
                        actionLabel = "Open Library",
                        onAction = onOpenDownloads,
                    )
                }
                "Playlists" -> {
                    val playlists = libraryPlaylists.orEmpty()
                    val error = libraryErrors[selectedLibraryTab]
                    when {
                        accountCookie.isBlank() -> item {
                            EmptyState("Sign in to see your video playlists.", "Connect account", onAccountMenu)
                        }
                        libraryLoadingTab == selectedLibraryTab -> item {
                            Box(Modifier.fillMaxWidth().height(110.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = Color(0xFFFF0033))
                            }
                        }
                        error != null && playlists.isEmpty() -> item {
                            EmptyState(
                                message = error,
                                actionLabel = "Retry",
                                onAction = {
                                    libraryPlaylists = null
                                    libraryErrors = libraryErrors - selectedLibraryTab
                                    libraryReloadKey += 1
                                },
                            )
                        }
                        playlists.isEmpty() -> item {
                            EmptyState("No video playlists were found for this account.", null, onAccountMenu)
                        }
                        else -> items(playlists.take(40), key = YouTubeVideoPlaylist::playlistId) { playlist ->
                            PlaylistRow(playlist) {
                                onOpenPlaylist(playlist.playlistId, playlist.title, playlist.thumbnail)
                            }
                        }
                    }
                }
                "Watch later", "Liked videos" -> {
                    val videos = libraryVideos[selectedLibraryTab].orEmpty()
                    val error = libraryErrors[selectedLibraryTab]
                    when {
                        accountCookie.isBlank() -> item {
                            EmptyState("Sign in to see ${selectedLibraryTab.lowercase()}.", "Connect account", onAccountMenu)
                        }
                        libraryLoadingTab == selectedLibraryTab -> item {
                            Box(Modifier.fillMaxWidth().height(110.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = Color(0xFFFF0033))
                            }
                        }
                        error != null && videos.isEmpty() ->
                            item {
                                EmptyState(
                                    message = error,
                                    actionLabel = "Retry",
                                    onAction = {
                                        libraryVideos = libraryVideos - selectedLibraryTab
                                        libraryErrors = libraryErrors - selectedLibraryTab
                                        libraryReloadKey += 1
                                    },
                                )
                            }
                        videos.isEmpty() -> item {
                            EmptyState(
                                if (selectedLibraryTab == "Watch later") {
                                    "Your Watch later list is empty."
                                } else {
                                    "You haven't liked any videos yet."
                                },
                                null,
                                onAccountMenu,
                            )
                        }
                        else -> items(videos.take(40), key = { "${selectedLibraryTab}:${it.track.url}" }) { video ->
                            LibraryVideoRow(video = video, onClick = { onPlayVideo(video.track) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = 18.dp, end = 18.dp, top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), color = YouPageText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (onClick != null) {
            Icon(Icons.Filled.ArrowForwardIos, contentDescription = "View $title", tint = YouPageMuted, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun ShortcutChip(label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(13.dp),
        color = YouPageCard,
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF3A3A3A)),
    ) {
        Row(
            Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            when (label) {
                "Subscriptions" -> Icon(Icons.Filled.VideoLibrary, null, tint = YouPageText, modifier = Modifier.size(18.dp))
                "Liked videos" -> Icon(Icons.Filled.ThumbUp, null, tint = YouPageText, modifier = Modifier.size(18.dp))
            }
            Text(label, color = YouPageText, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun HistoryVideoCard(video: YouTubeFeedVideo, onClick: () -> Unit) {
    Column(Modifier.width(164.dp).clickable(onClick = onClick)) {
        Box {
            AsyncImage(
                model = video.track.thumbnail,
                contentDescription = video.track.title,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFF292929)),
                contentScale = ContentScale.Crop,
            )
            if (video.track.durationSec > 0) {
                Text(
                    formatProfileDuration(video.track.durationSec),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
                        .clip(RoundedCornerShape(4.dp)).background(Color(0xCC000000))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Text(
            video.track.title,
            modifier = Modifier.padding(top = 7.dp),
            color = YouPageText,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            video.track.uploader,
            color = YouPageMuted,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LibraryVideoRow(video: YouTubeFeedVideo, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = video.track.thumbnail,
            contentDescription = video.track.title,
            modifier = Modifier.size(width = 156.dp, height = 88.dp).clip(RoundedCornerShape(11.dp))
                .background(Color(0xFF292929)),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(video.track.title, color = YouPageText, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(video.track.uploader, video.publishedLabel).filter(String::isNotBlank).joinToString(" · "),
                modifier = Modifier.padding(top = 4.dp),
                color = YouPageMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlaylistRow(playlist: YouTubeVideoPlaylist, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = playlist.thumbnail,
            contentDescription = playlist.title,
            modifier = Modifier.size(76.dp).clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF383838), Color(0xFF161616)))),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                playlist.title,
                color = YouPageText,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (playlist.videoCountLabel.isNotBlank()) {
                Text(
                    playlist.videoCountLabel,
                    color = YouPageMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(Icons.Filled.ArrowForwardIos, "Open playlist", tint = YouPageMuted, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun EmptyState(
    message: String,
    actionLabel: String?,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp)).background(YouPageCard).padding(14.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(message, color = YouPageMuted, style = MaterialTheme.typography.bodyMedium)
        if (actionLabel != null) {
            TextButton(onClick = onAction, contentPadding = PaddingValues(start = 0.dp, top = 4.dp, end = 8.dp, bottom = 0.dp)) {
                Text(actionLabel, color = YouPageText)
            }
        }
    }
}

@Composable
private fun AccountAvatar(url: String, name: String, size: androidx.compose.ui.unit.Dp) {
    if (url.isNotBlank()) {
        AsyncImage(
            model = url,
            contentDescription = "$name account avatar",
            modifier = Modifier.size(size).clip(CircleShape),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier = Modifier.size(size).clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF684182), Color(0xFF315B68)))),
            contentAlignment = Alignment.Center,
        ) {
            Text(name.firstOrNull()?.uppercase() ?: "Y", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 26.sp)
        }
    }
}

private fun formatProfileDuration(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remainder = seconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, remainder)
    else "%d:%02d".format(minutes, remainder)
}
