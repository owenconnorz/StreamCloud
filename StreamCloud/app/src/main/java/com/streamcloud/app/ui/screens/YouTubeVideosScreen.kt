package com.streamcloud.app.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.newpipe.NewPipeRepository
import com.streamcloud.app.data.newpipe.YtTrack
import com.streamcloud.app.data.newpipe.YouTubeVideoSection
import com.streamcloud.app.ui.account.YtMusicLoginActivity
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.ui.theme.tvFocusBorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

private data class YouTubeBrowseCategory(val title: String, val query: String)

private val browseCategories = listOf(
    YouTubeBrowseCategory("Trending", "trending videos"),
    YouTubeBrowseCategory("Gaming", "popular gaming videos"),
    YouTubeBrowseCategory("Technology", "popular science and technology videos"),
    YouTubeBrowseCategory("News", "latest news videos"),
    YouTubeBrowseCategory("Music", "popular music videos"),
)

@Composable
fun YouTubeVideosScreen(
    onPlayVideo: (YtTrack) -> Unit,
    tvNavFocusRequester: androidx.compose.ui.focus.FocusRequester? = null,
) {
    if (LocalUiFormFactor.current == UiFormFactor.Mobile) {
        YouTubeMobileWebViewScreen()
    } else {
        YouTubeTvVideosScreen(
            onPlayVideo = onPlayVideo,
            tvNavFocusRequester = tvNavFocusRequester,
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeMobileWebViewScreen() {
    val context = LocalContext.current
    val services = remember(context) { ServiceLocator.get(context) }
    val cookie by services.settings.ytMusicCookie.collectAsState(initial = null)
    var pageError by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var canGoBack by remember { mutableStateOf(false) }
    val webView = remember(context) {
        WebView(context).apply {
            overScrollMode = android.view.View.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.loadsImagesAutomatically = true
            settings.setSupportMultipleWindows(false)
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            CookieManager.getInstance().also { manager ->
                manager.setAcceptCookie(true)
                manager.setAcceptThirdPartyCookies(this, true)
            }
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    loading = true
                    pageError = false
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    loading = false
                    canGoBack = view?.canGoBack() == true
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val uri = request?.url ?: return true
                    val host = uri.host.orEmpty().lowercase()
                    if (host == "accounts.google.com" || host.endsWith(".accounts.google.com")) {
                        context.startActivity(
                            Intent(context, YtMusicLoginActivity::class.java),
                        )
                        return true
                    }
                    if (
                        host == "youtube.com" || host.endsWith(".youtube.com") ||
                        host == "google.com" || host.endsWith(".google.com")
                    ) {
                        return false
                    }
                    if (uri.scheme == "https" || uri.scheme == "http") {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                        }
                    }
                    return true
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: android.webkit.WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true) {
                        loading = false
                        pageError = true
                    }
                }
            }
        }
    }

    LaunchedEffect(cookie, webView) {
        val activeCookie = cookie ?: return@LaunchedEffect
        loading = true
        pageError = false
        if (activeCookie.isNotBlank()) {
            try {
                syncYouTubeWebCookies(activeCookie)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The WebView may still have a live session from the login activity.
            }
        }
        if (webView.url.isNullOrBlank()) {
            webView.loadUrl("https://m.youtube.com/")
        } else {
            webView.reload()
        }
    }

    BackHandler(enabled = canGoBack) {
        webView.goBack()
        canGoBack = webView.canGoBack()
    }
    DisposableEffect(webView) {
        onDispose {
            webView.stopLoading()
            webView.onPause()
            webView.destroy()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize(),
        )
        if (loading) {
            Box(
                Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = androidx.compose.ui.graphics.Color(0xFFFF0033))
            }
        } else if (pageError) {
            Column(
                Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    "YouTube couldn't load. Check your connection and try again.",
                    color = androidx.compose.ui.graphics.Color.White,
                )
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = {
                    pageError = false
                    loading = true
                    webView.reload()
                }) {
                    Text("Try again", color = androidx.compose.ui.graphics.Color.White)
                }
            }
        }
    }
}

private suspend fun syncYouTubeWebCookies(cookieHeader: String) {
    val cookieEntries = cookieHeader.split(';')
        .mapNotNull { raw ->
            val entry = raw.trim()
            val separator = entry.indexOf('=')
            if (separator <= 0) return@mapNotNull null
            val name = entry.substring(0, separator).trim()
            val value = entry.substring(separator + 1).trim()
            if (name.isBlank() || value.isBlank()) null
            else "$name=$value; Domain=.youtube.com; Path=/; Secure"
        }
        .distinctBy { it.substringBefore('=') }
    if (cookieEntries.isEmpty()) return

    val manager = CookieManager.getInstance()
    manager.setAcceptCookie(true)
    suspendCancellableCoroutine { continuation ->
        val remaining = AtomicInteger(cookieEntries.size)
        cookieEntries.forEach { entry ->
            manager.setCookie("https://m.youtube.com", entry) {
                if (remaining.decrementAndGet() == 0 && continuation.isActive) {
                    manager.flush()
                    continuation.resume(Unit)
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun YouTubeTvVideosScreen(
    onPlayVideo: (YtTrack) -> Unit,
    tvNavFocusRequester: androidx.compose.ui.focus.FocusRequester? = null,
) {
    val context = LocalContext.current
    val services = remember(context) { ServiceLocator.get(context) }
    val isTv = LocalUiFormFactor.current == UiFormFactor.Tv
    val scope = rememberCoroutineScope()
    val cookie by services.settings.ytMusicCookie.collectAsState(initial = "")
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<YtTrack>>(emptyList()) }
    var browseSections by remember { mutableStateOf<List<YouTubeVideoSection>>(emptyList()) }
    var loadingBrowse by remember { mutableStateOf(true) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var hasSearched by remember { mutableStateOf(false) }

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
                results = NewPipeRepository.searchYouTubeVideos(trimmed)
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

    LaunchedEffect(Unit) {
        loadingBrowse = true
        try {
            browseSections = NewPipeRepository.browseYouTubeVideos()
            if (browseSections.isEmpty()) {
                error = "YouTube videos could not be loaded. Check your connection and try again."
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "YouTube videos could not be loaded."
        } finally {
            loadingBrowse = false
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = if (isTv) 28.dp else 16.dp)
            .padding(top = if (isTv) 28.dp else 10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "YouTube",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    if (cookie.isNotBlank()) "Using your saved YouTube session"
                    else "Browse and play videos",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (cookie.isBlank()) {
                TextButton(
                    onClick = {
                        context.startActivity(Intent(context, YtMusicLoginActivity::class.java))
                    },
                ) { Text("Connect account") }
            }
        }
        Spacer(Modifier.height(12.dp))

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f).then(
                    if (isTv && tvNavFocusRequester != null) {
                        Modifier.focusRequester(tvNavFocusRequester)
                    } else {
                        Modifier
                    },
                ),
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
        Spacer(Modifier.height(10.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
        ) {
            items(browseCategories, key = YouTubeBrowseCategory::title) { category ->
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { searchVideos(category.query) }
                        .focusable()
                        .tvFocusBorder(RoundedCornerShape(22.dp)),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Text(
                        category.title,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        if (hasSearched) {
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Results for “$query”",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = {
                    hasSearched = false
                    error = null
                }) {
                    Text("Browse")
                }
                if (searching) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }
            if (results.isNotEmpty()) {
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(results, key = YtTrack::url) { track ->
                        YouTubeSearchResult(track = track, onClick = { onPlayVideo(track) })
                    }
                }
            } else if (!searching) {
                YouTubeEmptyState(
                    message = error ?: "No videos found.",
                    onRetry = { searchVideos(query) },
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            error?.takeIf { browseSections.isEmpty() && !loadingBrowse }?.let { message ->
                YouTubeEmptyState(
                    message = message,
                    onRetry = {
                        error = null
                        loadingBrowse = true
                        scope.launch {
                            try {
                                browseSections = NewPipeRepository.browseYouTubeVideos()
                                if (browseSections.isEmpty()) {
                                    error = "YouTube videos could not be loaded. Try again."
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                error = failure.message ?: "YouTube videos could not be loaded."
                            } finally {
                                loadingBrowse = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            if (loadingBrowse) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (browseSections.isNotEmpty()) {
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 10.dp, bottom = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(browseSections, key = YouTubeVideoSection::title) { section ->
                        YouTubeBrowseRail(section = section, onPlayVideo = onPlayVideo)
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeBrowseRail(
    section: YouTubeVideoSection,
    onPlayVideo: (YtTrack) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            section.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(section.videos, key = YtTrack::url) { track ->
                Column(
                    Modifier
                        .width(if (LocalUiFormFactor.current == UiFormFactor.Tv) 240.dp else 190.dp)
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
                            .height(if (LocalUiFormFactor.current == UiFormFactor.Tv) 136.dp else 108.dp)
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
private fun YouTubeSearchResult(track: YtTrack, onClick: () -> Unit) {
    Row(
        Modifier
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
fun YouTubeVideoPlayerRoute(
    watchUrl: String,
    title: String,
    onBack: () -> Unit,
) {
    var stream by remember(watchUrl) {
        mutableStateOf<com.streamcloud.app.data.newpipe.NewPipeRepository.ExtractedVideoStream?>(null)
    }
    var error by remember(watchUrl) { mutableStateOf<String?>(null) }
    var retry by remember(watchUrl) { mutableStateOf(0) }

    LaunchedEffect(watchUrl, retry) {
        stream = null
        error = null
        val resolved = NewPipeRepository.resolveVerifiedMuxedVideoStream(watchUrl)
        if (resolved == null) {
            error = "YouTube couldn't prepare a playable video stream."
        } else {
            stream = resolved
        }
    }

    when {
        stream != null -> com.streamcloud.app.player.NativePlayerScreen(
            streamUrl = stream!!.url,
            title = title,
            headers = mapOf("User-Agent" to stream!!.userAgent),
            forceDirectPlay = true,
            onBack = onBack,
        )
        error != null -> Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(error!!, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { retry++ }) { Text("Try again") }
            TextButton(onClick = onBack) { Text("Go back") }
        }
        else -> Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator() }
    }
}
