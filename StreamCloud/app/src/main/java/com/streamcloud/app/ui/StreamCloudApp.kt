package com.streamcloud.app.ui

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.GridView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material.icons.Icons as MaterialIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.PaddingValues
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.player.NativePlayerScreen
import com.streamcloud.app.player.toAddonSubtitles
import com.streamcloud.app.ui.screens.AdultScreen
import com.streamcloud.app.ui.screens.AdultSearchScreen
import com.streamcloud.app.ui.screens.LibraryScreen
import com.streamcloud.app.ui.screens.LiveTvScreen
import com.streamcloud.app.ui.screens.LocalFilesScreen
import com.streamcloud.app.ui.screens.LocalImageViewerScreen
import com.streamcloud.app.ui.screens.MovieDetailScreen
import com.streamcloud.app.ui.screens.MovieSearchScreen
import com.streamcloud.app.ui.screens.MoviesScreen
import com.streamcloud.app.ui.screens.MusicScreen
import com.streamcloud.app.ui.screens.MusicSearchScreen
import com.streamcloud.app.ui.screens.discoverPlayerSources
import com.streamcloud.app.ui.screens.PluginPickerScreen
import com.streamcloud.app.ui.screens.PluginsScreen
import com.streamcloud.app.ui.screens.SettingsHubScreen
import com.streamcloud.app.ui.screens.ProfilePickerScreen
import com.streamcloud.app.ui.screens.profileAvatarDrawable
import com.streamcloud.app.ui.screens.StremioUnifiedDetailScreen
import com.streamcloud.app.ui.screens.YtMusicAccountSheet
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.ui.haptics.performSystemClickHaptic
import com.streamcloud.app.ui.viewmodel.AdultViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material.icons.filled.Menu
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layoutId
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.constraintlayout.compose.ConstraintSet
import androidx.constraintlayout.compose.Dimension
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.media3.common.util.UnstableApi
import com.streamcloud.app.data.util.GoogleAccountHelper
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.streamcloud.app.ui.theme.AlbumArtThemeBus
import com.streamcloud.app.ui.theme.TvOverscanPadding
import com.streamcloud.app.ui.theme.palettes
import com.streamcloud.app.ui.theme.normalizeAppColorPaletteId
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import androidx.compose.ui.text.style.TextOverflow
import com.streamcloud.app.ui.theme.tvFocusBorder
import com.streamcloud.app.ui.theme.tvFocusGroup
import com.streamcloud.app.ui.theme.tvDpadRepeatThrottle
import com.streamcloud.app.data.ytmusic.YouTubeVideoOpenRequest
import androidx.compose.ui.focus.onFocusChanged
import java.net.URLDecoder
import java.net.URLEncoder
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.TransformOrigin
import kotlinx.coroutines.flow.filterNotNull
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

private sealed class Tab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val outlinedIcon: ImageVector,
    val navigationIconResource: Int? = null,
) {
    data object Movies   : Tab("movies", "Movies", Icons.Filled.Theaters, Icons.Outlined.Theaters, com.streamcloud.app.R.drawable.ic_streamcloud_movies)
    data object Music    : Tab("music", "Music", Icons.Filled.MusicNote, Icons.Outlined.MusicNote, com.streamcloud.app.R.drawable.ic_streamcloud_music)
    data object YouTube  : Tab("youtube", "YouTube", Icons.Filled.OndemandVideo, Icons.Outlined.OndemandVideo)
    data object Library  : Tab("library", "Library", Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks, com.streamcloud.app.R.drawable.ic_streamcloud_library)
    data object LocalFiles : Tab("local_files", "Local Files", Icons.Filled.Folder, Icons.Outlined.Folder)
    data object LiveTv   : Tab("live_tv", "Live TV", Icons.Filled.LiveTv, Icons.Outlined.LiveTv)
    data object Adult    : Tab("adult", "Adult", Icons.Filled.Whatshot, Icons.Outlined.Whatshot)
    data object Settings : Tab("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

private const val TV_NAV_TRANSITION_DURATION_MS = 200

private fun shouldSkipTvRouteTransition(fromRoute: String?, toRoute: String?): Boolean =
    fromRoute?.startsWith("player/") == true || toRoute?.startsWith("player/") == true

private sealed interface MobileNavEntry {
    val key: String

    data class Destination(val tab: Tab) : MobileNavEntry {
        override val key: String = tab.route
    }
}

private const val MOBILE_SEARCH_ENTRY_KEY = "search"

private data class AppStartupPreferences(
    val navOrderCsv: String?,
    val nsfwEnabled: Boolean,
    val hiddenTabsCsv: String?,
    val nuvioUserId: String,
)

@OptIn(UnstableApi::class, ExperimentalComposeUiApi::class)
@Composable
fun StreamCloudApp(
    onStartupContentReady: () -> Unit = {},
    youtubeVideoOpenRequest: YouTubeVideoOpenRequest? = null,
    onYouTubeVideoOpenConsumed: (YouTubeVideoOpenRequest) -> Unit = {},
    musicSourcePickerRequest: Int = 0,
    onMusicSourcePickerRequestConsumed: (Int) -> Unit = {},
    navigationRouteRequest: String? = null,
    onNavigationRouteRequestConsumed: (String) -> Unit = {},
) {
    val nav = rememberNavController()
    val hapticView = LocalView.current
    val playerSurfaceState = com.streamcloud.app.ui.player.rememberPlayerSurfaceState()
    var youtubeMiniPlayerSession by remember {
        mutableStateOf<com.streamcloud.app.ui.screens.YouTubeMiniPlayerSession?>(null)
    }
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val context = LocalContext.current
    val sl = remember { ServiceLocator.get(context) }
    DisposableEffect(youtubeMiniPlayerSession) {
        val ownedPlayer = youtubeMiniPlayerSession?.player
        onDispose {
            ownedPlayer?.release()
        }
    }
    val appearancePalette by sl.settings.colorPalette.collectAsState(initial = "modern_blue")
    val isTvFormFactor = LocalUiFormFactor.current == UiFormFactor.Tv
    var librarySectionMode by remember(isTvFormFactor) {
        mutableStateOf(if (isTvFormFactor) "Movies" else "Music")
    }
    var libraryMoviePaletteActive by remember(isTvFormFactor) {
        mutableStateOf(isTvFormFactor)
    }
    val isMusicRoute = remember(currentRoute, librarySectionMode) {
        val route = currentRoute ?: return@remember false
        (route == Tab.Library.route && librarySectionMode == "Music") ||
            route == Tab.Music.route ||
            route.startsWith("music-section/") ||
            route.startsWith("music-search") ||
            route == "spotify-search" ||
            route.startsWith("spotify-artist/") ||
            route.startsWith("spotify-album/") ||
            route.startsWith("spotify-playlist/") ||
            route.startsWith("yt-playlist/") ||
            route.startsWith("artist/") ||
            route.startsWith("artist-section/")
    }
    val useSelectedAppPalette = !isMusicRoute
    var adultHomeNavigationVisible by remember { mutableStateOf(false) }
    var settingsHasSubPage by remember { mutableStateOf(false) }
    var settingsBackRequest by remember { mutableStateOf(0) }
    var settingsFocusRequest by remember { mutableStateOf(0) }
    var settingsUpdateRequest by remember { mutableIntStateOf(0) }
    var showExitConfirmation by remember { mutableStateOf(false) }
    val isMediaRoute = currentRoute != null && (
        currentRoute == Tab.Movies.route ||
        currentRoute == Tab.LocalFiles.route ||
        currentRoute == Tab.YouTube.route ||
        currentRoute == Tab.LiveTv.route ||
        currentRoute.startsWith("cloudstream") ||
        currentRoute.startsWith("cs-detail/") ||
        currentRoute.startsWith("cs-section/") ||
        currentRoute.startsWith("movie/") ||
        currentRoute.startsWith("tv/") ||
        currentRoute.startsWith("youtube-channel/") ||
        currentRoute.startsWith("youtube-playlist/") ||
        currentRoute.startsWith("player/")
    )
    val isVideoPlayerRoute = currentRoute?.startsWith("player/") == true

    val musicHomeProvider by sl.settings.musicHomeProvider.collectAsState(
        initial = com.streamcloud.app.data.music.MusicProvider.YouTubeMusic,
    )
    val nsfwEnabled by sl.settings.nsfwEnabled.collectAsState(initial = false)
    val navOrderCsv by sl.settings.navTabOrderCsv.collectAsState(initial = null)
    val navHiddenCsv by sl.settings.navHiddenTabsCsv.collectAsState(initial = null)
    val mobileSearchEnabled = navHiddenCsv
        ?.split(",")
        ?.none { it.trim() == MOBILE_SEARCH_ENTRY_KEY }
        ?: true
    val activeProfile by sl.profiles.activeProfile.collectAsState(initial = null)
    val nuvioUserId by sl.settings.nuvioUserId.collectAsState(initial = "")
    var libraryScopeReady by remember { mutableStateOf(false) }
    var hasStartedOnce by remember { mutableStateOf(false) }
    var resolvedStartRoute by remember { mutableStateOf<String?>(null) }
    var startupContentReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val startup = combine(
            sl.settings.navTabOrderCsv,
            sl.settings.nsfwEnabled,
            sl.settings.navHiddenTabsCsv,
            sl.settings.nuvioUserId,
        ) { orderCsv, adultEnabled, hiddenCsv, userId ->
            AppStartupPreferences(orderCsv, adultEnabled, hiddenCsv, userId)
        }.first()

        withContext(Dispatchers.IO) {
            com.streamcloud.app.data.nuvio.NuvioAccountScopeStore
                .setCurrentUserId(context.applicationContext, startup.nuvioUserId.trim())
        }

        val hiddenRoutes = startup.hiddenTabsCsv
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: setOf(Tab.LocalFiles.route, Tab.LiveTv.route)
        val validRoutes = buildSet<String> {
            add(Tab.Movies.route)
            add(Tab.Music.route)
            add(Tab.Library.route)
            if (Tab.LocalFiles.route !in hiddenRoutes) add(Tab.LocalFiles.route)
            if (Tab.LiveTv.route !in hiddenRoutes) add(Tab.LiveTv.route)
            if (startup.nsfwEnabled && Tab.Adult.route !in hiddenRoutes) add(Tab.Adult.route)
        }
        resolvedStartRoute = startup.navOrderCsv
            ?.takeIf { it.isNotBlank() }
            ?.split(",")
            ?.map { it.trim() }
            ?.firstOrNull { it in validRoutes }
            ?: Tab.Movies.route
        libraryScopeReady = true
    }
    LaunchedEffect(youtubeVideoOpenRequest, libraryScopeReady, resolvedStartRoute) {
        val request = youtubeVideoOpenRequest ?: return@LaunchedEffect
        if (!libraryScopeReady || resolvedStartRoute == null) return@LaunchedEffect
        val route = request.playerRoute()
        if (route == null) {
            onYouTubeVideoOpenConsumed(request)
            return@LaunchedEffect
        }
        nav.currentBackStackEntryFlow.first()
        nav.navigate(route) {
            launchSingleTop = true
        }
        onYouTubeVideoOpenConsumed(request)
    }
    LaunchedEffect(musicSourcePickerRequest, libraryScopeReady, resolvedStartRoute) {
        if (musicSourcePickerRequest <= 0 || !libraryScopeReady || resolvedStartRoute == null) {
            return@LaunchedEffect
        }
        nav.currentBackStackEntryFlow.first()
        navigateToTab(nav, Tab.Music.route)
    }
    LaunchedEffect(navigationRouteRequest, libraryScopeReady, resolvedStartRoute) {
        val route = navigationRouteRequest ?: return@LaunchedEffect
        if (!libraryScopeReady || resolvedStartRoute == null) return@LaunchedEffect
        if (route in setOf(Tab.Music.route, Tab.Movies.route, Tab.Library.route)) {
            nav.currentBackStackEntryFlow.first()
            navigateToTab(nav, route)
        }
        onNavigationRouteRequestConsumed(route)
    }
    val miniNowPlayingId by com.streamcloud.app.audio.PlaybackBus.nowPlayingMediaId.collectAsState(initial = null)
    var dismissedMiniPlayerId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(miniNowPlayingId) {
        dismissedMiniPlayerId = null
    }



    LaunchedEffect(Unit) {
        runCatching { com.streamcloud.app.audio.PlaybackBus.ensureAttached(context) }


        runCatching { com.streamcloud.app.ui.theme.AlbumArtThemeBus.attach(context) }
    }
    LaunchedEffect(activeProfile?.id, startupContentReady) {
        if (!startupContentReady) return@LaunchedEffect
        // Let the first screen start rendering before cloud-library work competes
        // for network and CPU during a cold launch.
        delay(2_000L)
        val appContext = context.applicationContext
        val result = com.streamcloud.app.data.nuvio.NuvioAutoSync.syncNow(appContext)
        result.exceptionOrNull()?.let { failure ->
            android.util.Log.w(
                "StreamCloud",
                "Nuvio startup sync failed: ${failure.message}",
                failure,
            )
            com.streamcloud.app.data.nuvio.NuvioAutoSync.request(appContext)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (hasStartedOnce) {
            com.streamcloud.app.data.nuvio.NuvioAutoSync.request(context.applicationContext)
        } else {
            hasStartedOnce = true
        }
    }

    val tabs = remember(isTvFormFactor, nsfwEnabled, navOrderCsv, navHiddenCsv) {
        val hiddenRoutes = navHiddenCsv
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: setOf(Tab.LocalFiles.route, Tab.LiveTv.route)



        val pool: Map<String, Tab> = buildMap {
            put(Tab.Movies.route, Tab.Movies)
            put(Tab.Music.route, Tab.Music)
            if (Tab.YouTube.route !in hiddenRoutes) {
                put(Tab.YouTube.route, Tab.YouTube)
            }
            put(Tab.Library.route, Tab.Library)
            if (Tab.LocalFiles.route !in hiddenRoutes) {
                put(Tab.LocalFiles.route, Tab.LocalFiles)
            }
            if (Tab.LiveTv.route !in hiddenRoutes) {
                put(Tab.LiveTv.route, Tab.LiveTv)
            }
            if (nsfwEnabled && Tab.Adult.route !in hiddenRoutes) {
                put(Tab.Adult.route, Tab.Adult)
            }
        }



        val requestedOrder = navOrderCsv
            ?.takeIf { it.isNotBlank() }
            ?.split(",")
            ?.mapNotNull { pool[it.trim()] }
            ?.distinct()
            .orEmpty()
        val seen = requestedOrder.map { it.route }.toSet()
        val middle = requestedOrder + pool.values.filter { it.route !in seen }


        middle + Tab.Settings
    }
    val navigationTabs = remember(tabs) {
        tabs.filterNot { it.route == Tab.Adult.route }
    }

    LaunchedEffect(resolvedStartRoute, libraryScopeReady) {
        if (resolvedStartRoute != null && libraryScopeReady) {
            startupContentReady = true
            onStartupContentReady()
        }
    }

    val navLiquidGlass by sl.settings.navLiquidGlass.collectAsState(initial = true)
    val hazeState = remember { HazeState() }
    val navJellyProgress = remember { Animatable(0f) }
    var previousJellyRoute by remember { mutableStateOf(currentRoute) }
    var navJellyDirection by remember { mutableStateOf(1f) }
    LaunchedEffect(currentRoute, navigationTabs) {
        val fromIndex = navigationTabs.indexOfFirst { it.route == previousJellyRoute }
        val toIndex = navigationTabs.indexOfFirst { it.route == currentRoute }
        val routeChanged = previousJellyRoute != currentRoute
        previousJellyRoute = currentRoute
        if (routeChanged && fromIndex >= 0 && toIndex >= 0) {
            navJellyDirection = if (toIndex >= fromIndex) 1f else -1f
            navJellyProgress.snapTo(0f)
            navJellyProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 550, easing = LinearEasing),
            )
            navJellyProgress.snapTo(0f)
        }
    }

    val showNavLabels by sl.settings.navLabels.collectAsState(initial = true)
    val navAccentColor = remember(
        appearancePalette,
        useSelectedAppPalette,
    ) {
        val selectedPaletteId = normalizeAppColorPaletteId(appearancePalette)
        val navPaletteId = if (selectedPaletteId == "monochrome" && !useSelectedAppPalette) {
            "modern_blue"
        } else {
            selectedPaletteId
        }
        palettes[navPaletteId]!!.primary
    }
    val hasAlbumArt by AlbumArtThemeBus.hasArtwork.collectAsState()
    val albumArtNavBackground by AlbumArtThemeBus.navPillBg.collectAsState()
    val navPillColor = when {
        isMusicRoute && hasAlbumArt -> albumArtNavBackground
        isMusicRoute -> MaterialTheme.colorScheme.surfaceContainer
        else -> MaterialTheme.colorScheme.surface
    }
    val isDarkNavigationTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val youtubeNavAccentColor = Color(0xFFFF453A)
    val youtubeNavInactiveColor =
        if (isDarkNavigationTheme) Color(0xADFFFFFF) else Color(0x99000000)
    val youtubeNavGlassSurfaceColor =
        if (isDarkNavigationTheme) Color.White.copy(alpha = 0.14f)
        else Color.White.copy(alpha = 0.28f)
    val youtubeNavGlassBaseColor =
        if (isDarkNavigationTheme) Color(0xFF1C1C1E) else Color(0xFFF4F4F6)
    val youtubeNavSolidSurfaceColor = youtubeNavGlassBaseColor
    val youtubeNavSurfaceColor =
        if (navLiquidGlass) youtubeNavGlassSurfaceColor else youtubeNavSolidSurfaceColor
    val animatedNavPillColor by animateColorAsState(
        targetValue = navPillColor,
        animationSpec = tween(450),
        label = "dynamicNavPillColor",
    )
    val openContextualSearch = {
        val route = when {
            isMusicRoute && musicHomeProvider == com.streamcloud.app.data.music.MusicProvider.Spotify ->
                "spotify-search"
            isMusicRoute -> "music-search"
            else -> "movie-search"
        }
        nav.navigate(route)
    }
    val musicNavAccentColor = MaterialTheme.colorScheme.primary

    // Fold after a deliberate downward scroll; reveal immediately when scrolling back up.
    var navExpanded by remember { mutableStateOf(true) }
    var nestedContentScrollOffset by remember { mutableStateOf(0f) }
    var navHideScrollAccumulator by remember { mutableStateOf(0f) }
    val navCollapseThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    val navScrollConnection = remember(navCollapseThresholdPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val scrollOffset =
                    (nestedContentScrollOffset - consumed.y).coerceAtLeast(0f)
                nestedContentScrollOffset = scrollOffset
                when {
                    scrollOffset <= 1f -> {
                        nestedContentScrollOffset = 0f
                        navHideScrollAccumulator = 0f
                        navExpanded = true
                    }
                    consumed.y > 0f -> {
                        navHideScrollAccumulator = 0f
                        navExpanded = true
                    }
                    consumed.y < 0f && navExpanded -> {
                        navHideScrollAccumulator += -consumed.y
                        if (navHideScrollAccumulator >= navCollapseThresholdPx) {
                            navHideScrollAccumulator = 0f
                            navExpanded = false
                        }
                    }
                }
                return Offset.Zero
            }
        }
    }
    // Always expand when navigating to a new top-level tab
    LaunchedEffect(currentRoute) {
        navExpanded = true
        nestedContentScrollOffset = 0f
        navHideScrollAccumulator = 0f
        if (currentRoute == Tab.Settings.route) settingsFocusRequest++
    }

    // Swipeable tabs (all tabs except Settings)
    val swipeableTabs = remember(tabs) {
        tabs.filter { it.route != Tab.Settings.route && it.route != Tab.Adult.route }
    }

    // Animated pill size â shrinks when user scrolls down
    val isLibraryModeSelectorVisible =
        currentRoute == Tab.Library.route && !isTvFormFactor
    val bottomDockCollapsed =
        !navExpanded && !isLibraryModeSelectorVisible && currentRoute != Tab.Adult.route
    val navPillVPad = if (bottomDockCollapsed) 2.dp else 3.dp

    // Mini player is hidden on Settings, Plugins, and Adult routes
    val isSettingsOrAdult = currentRoute == Tab.Settings.route ||
        currentRoute == "plugins" || currentRoute == "plugin-picker" ||
        currentRoute == "reddit-login" ||
        currentRoute == "pornhub-login" ||
        currentRoute == "xhamster-login" ||
        currentRoute == "xnxx-login" ||
        currentRoute == "xfree-login" ||
        currentRoute?.startsWith("adult-search/") == true ||
        currentRoute == Tab.Adult.route
    val isMusicSearchRoute = currentRoute?.startsWith("music-search") == true
    val showMiniPlayer = currentRoute != null &&
        !isMediaRoute &&
        !isSettingsOrAdult &&
        !isMusicSearchRoute &&
        miniNowPlayingId != null &&
        miniNowPlayingId != dismissedMiniPlayerId

    // Open the profile chooser as the first app screen, before showing the home page.
    // Saveable so that Android rebuilding the Activity (for example while YouTube is
    // in front) does not look like a fresh launch. A cold start still asks.
    var showProfilePicker by rememberSaveable { mutableStateOf(true) }

    // Avoid binding the music playback service during cold start on low-powered TVs.
    // Warm it when the user reaches Music, while keeping first-screen rendering unblocked.
    LaunchedEffect(currentRoute, showProfilePicker) {
        if (!showProfilePicker && currentRoute == Tab.Music.route) {
            com.streamcloud.app.audio.MusicController.prewarm(context)
        }
    }

    val isAppRoot = currentRoute != null &&
        tabs.any { it.route == currentRoute } &&
        !(currentRoute == Tab.Settings.route && settingsHasSubPage) &&
        !showProfilePicker

    BackHandler(enabled = isAppRoot) {
        showExitConfirmation = true
    }

    if (showExitConfirmation) {
        com.streamcloud.app.ui.theme.SelectedAppPaletteTheme(enabled = useSelectedAppPalette) {
            AlertDialog(
                onDismissRequest = { showExitConfirmation = false },
                title = { Text("Exit app") },
                text = { Text("Do you want to exit the app?") },
                dismissButton = {
                    TextButton(onClick = { showExitConfirmation = false }) {
                        Text("No")
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showExitConfirmation = false
                            (context as? Activity)?.finish()
                        },
                    ) {
                        Text("Yes")
                    }
                },
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
    if (showProfilePicker) {
        com.streamcloud.app.ui.theme.SelectedAppPaletteTheme {
            ProfilePickerScreen(
                repo = sl.profiles,
                onDone = { showProfilePicker = false },
            )
        }
    } else {
    com.streamcloud.app.ui.theme.SelectedAppPaletteTheme(
        enabled = useSelectedAppPalette,
    ) {
    com.streamcloud.app.ui.theme.MusicArtworkTheme(
        enabled = isMusicRoute,
    ) {
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {},
    ) { padding ->
        val useRail = LocalUiFormFactor.current != UiFormFactor.Mobile
        val isTv = LocalUiFormFactor.current == UiFormFactor.Tv
        val showRail = useRail && if (isTv) {
            // Hide TV navigation on movie and TV details so artwork and actions use the full screen.
            !isVideoPlayerRoute &&
                currentRoute?.startsWith("movie/") != true &&
                currentRoute?.startsWith("tv/") != true
        } else {
            (currentRoute == null || tabs.any { it.route == currentRoute }) &&
                (currentRoute != Tab.Adult.route || adultHomeNavigationVisible)
        }
        val firstRailFocus = remember { FocusRequester() }
        val firstTvNavFocus = remember { FocusRequester() }
        val tvNavSearchFocus = remember { FocusRequester() }
        val firstMovieCardFocus = remember { FocusRequester() }
        // Shared requester for the active tab's exact Down target from the
        // persistent TV nav (for example, the movie hero or selected settings row).
        val tvNavHeroFocus = remember { FocusRequester() }
        LaunchedEffect(showRail) {
            // On non-TV form factors, firstRailFocus is attached to the first NavigationRailItem.
            // TV navigation stays visible while startup focus remains on screen content.
            if (showRail && !isTv) try { firstRailFocus.requestFocus() } catch (_: Exception) {}
        }
        var tvNavHasFocus by remember { mutableStateOf(false) }
        var tvNavDownFocusHandoffVersion by remember { mutableStateOf(0) }
        var tvMusicPlayerWasExpanded by remember { mutableStateOf(false) }
        LaunchedEffect(isTv, currentRoute, playerSurfaceState.progress) {
            if (!isTv || currentRoute != Tab.Music.route) return@LaunchedEffect

            if (playerSurfaceState.progress > 0.02f) {
                tvMusicPlayerWasExpanded = true
                return@LaunchedEffect
            }
            if (!tvMusicPlayerWasExpanded) return@LaunchedEffect

            tvMusicPlayerWasExpanded = false
            repeat(10) {
                kotlinx.coroutines.delay(120L)
                val focused = runCatching { tvNavHeroFocus.requestFocus() }.isSuccess
                if (focused) return@LaunchedEffect
            }
        }
        fun focusTvNavigation() {
            runCatching { firstTvNavFocus.requestFocus() }
        }
        Row(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .onPreviewKeyEvent { event ->
                    if (
                        isTv &&
                        showRail &&
                        event.type == KeyEventType.KeyDown &&
                        event.key == Key.Menu
                    ) {
                        focusTvNavigation()
                        true
                    } else {
                        false
                    }
                }
                .tvDpadRepeatThrottle(
                    bubblePhase = true,
                    onMoveFocusFailed = { direction ->
                        if (
                            direction == FocusDirection.Up &&
                            isTv &&
                            showRail
                        ) {
                            focusTvNavigation()
                        }
                    },
                ),
        ) {
            if (showRail && !isTv) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxHeight(),
                ) {
                    Spacer(Modifier.height(16.dp))
                    navigationTabs.forEachIndexed { idx, tab ->
                        val selected = currentRoute == tab.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = {
                                hapticView.performSystemClickHaptic()
                                navigateToTab(nav, tab.route)
                            },
                            modifier = if (idx == 0) Modifier.focusRequester(firstRailFocus) else Modifier,
                            icon = {
                                val resource = tab.navigationIconResource
                                if (resource != null) {
                                    Icon(
                                        painter = painterResource(resource),
                                        contentDescription = tab.label,
                                        tint = LocalContentColor.current,
                                    )
                                } else {
                                    Icon(if (selected) tab.icon else tab.outlinedIcon, contentDescription = tab.label)
                                }
                            },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelLarge) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                indicatorColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .nestedScroll(navScrollConnection)
                    .pointerInput(swipeableTabs, currentRoute, settingsHasSubPage, showMiniPlayer, useRail) {
                        val edgePx = 52.dp.toPx()
                        val bottomNavGestureHeight = if (showMiniPlayer) 176.dp.toPx() else 100.dp.toPx()
                        val isRootTab = swipeableTabs.any { it.route == currentRoute } &&
                            !(currentRoute == Tab.Settings.route && settingsHasSubPage)

                        awaitEachGesture {
                            // Wait for first finger down â don't require it to be unconsumed
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startX = down.position.x
                            val startY = down.position.y

                            if (!useRail && startY >= size.height - bottomNavGestureHeight) {
                                return@awaitEachGesture
                            }

                            // Only fire from the left or right edge strip
                            if (startX > edgePx && startX < size.width - edgePx) return@awaitEachGesture

                            var endX = startX
                            var endY = startY

                            // Track pointer at Final pass so children handle their gestures first
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                endX = change.position.x
                                endY = change.position.y
                                if (!change.pressed) break
                            }

                            val dx = endX - startX
                            val dy = endY - startY

                            // Must be sufficiently horizontal (2:1 ratio) and at least 72dp
                            if (kotlin.math.abs(dx) < kotlin.math.abs(dy) * 2f) return@awaitEachGesture
                            if (kotlin.math.abs(dx) < 72.dp.toPx()) return@awaitEachGesture

                            // A right-edge swipe is always a one-level back gesture
                            // while inside a nested destination. Do this before any
                            // tab handling so playlists, details, searches, and
                            // settings sub-pages cannot jump to a tab home.
                            if (!isRootTab && dx > 0f) {
                                if (currentRoute == Tab.Settings.route && settingsHasSubPage) {
                                    settingsBackRequest++
                                } else if (nav.previousBackStackEntry != null) {
                                    nav.popBackStack()
                                }
                                return@awaitEachGesture
                            }

                            if (!isRootTab) return@awaitEachGesture
                            val idx = swipeableTabs.indexOfFirst { it.route == currentRoute }
                            if (idx < 0) return@awaitEachGesture

                            val target = swipeableTabs.getOrNull(
                                if (dx > 0) idx - 1 else idx + 1
                            ) ?: return@awaitEachGesture

                            navigateToTab(nav, target.route)
                        }
                    }
            ) {
                Column(
                    Modifier.fillMaxSize(),
                ) {
                    Box(
                        Modifier.weight(1f).fillMaxSize().then(
                            if (isTv) {
                                Modifier
                                    .tvFocusGroup()
                            } else Modifier,
                        ),
                    ) {
                        val startRoute = resolvedStartRoute
                         if (startRoute != null && libraryScopeReady) {
                         key(
                             activeProfile?.id ?: "no-profile",
                             nuvioUserId.ifBlank { "signed-out" },
                         ) {
                         NavHost(
                 modifier = Modifier
                     .fillMaxSize()
                     // Keep the glass and mini-player outside the page backdrop source.
                     .hazeSource(hazeState),
                 navController = nav,
                 startDestination = startRoute,
                  enterTransition = {
                        val fromRoute = initialState.destination.route
                        val toRoute = targetState.destination.route
                        when {
                            isTv && shouldSkipTvRouteTransition(fromRoute, toRoute) ->
                                EnterTransition.None
                            isTv -> fadeIn(
                                animationSpec = tween(durationMillis = TV_NAV_TRANSITION_DURATION_MS),
                            )
                            else -> fadeIn(animationSpec = tween(durationMillis = 150, delayMillis = 35))
                        }
                   },
                   exitTransition = {
                        val fromRoute = initialState.destination.route
                        val toRoute = targetState.destination.route
                        when {
                            isTv && shouldSkipTvRouteTransition(fromRoute, toRoute) ->
                                ExitTransition.None
                            isTv -> fadeOut(
                                animationSpec = tween(durationMillis = TV_NAV_TRANSITION_DURATION_MS),
                            )
                            else -> fadeOut(animationSpec = tween(durationMillis = 35))
                        }
                   },
                   popEnterTransition = {
                        val fromRoute = initialState.destination.route
                        val toRoute = targetState.destination.route
                        when {
                            isTv && shouldSkipTvRouteTransition(fromRoute, toRoute) ->
                                EnterTransition.None
                            isTv -> fadeIn(
                                animationSpec = tween(durationMillis = TV_NAV_TRANSITION_DURATION_MS),
                            )
                            else -> fadeIn(animationSpec = tween(durationMillis = 150, delayMillis = 35))
                        }
                   },
                   popExitTransition = {
                        val fromRoute = initialState.destination.route
                        val toRoute = targetState.destination.route
                        when {
                            isTv && shouldSkipTvRouteTransition(fromRoute, toRoute) ->
                                ExitTransition.None
                            isTv -> fadeOut(
                                animationSpec = tween(durationMillis = TV_NAV_TRANSITION_DURATION_MS),
                            )
                            else -> fadeOut(animationSpec = tween(durationMillis = 35))
                        }
                   },
             ) {
                composable(Tab.Movies.route) {
                    MoviesScreen(
                        initialFocusRequester = firstMovieCardFocus,
                        initialFocusEnabled = !showProfilePicker,
                        allowTvIdleScreen = !showMiniPlayer,
                        tvNavHeroFocus = tvNavHeroFocus,
                        tvNavSafeFocusRequester = firstTvNavFocus,
                        tvNavSearchFocusRequester = tvNavSearchFocus,
                        tvNavSafeFocusReceived = tvNavHasFocus,
                        tvNavDownFocusHandoffVersion = tvNavDownFocusHandoffVersion,
                        adultContentEnabled = nsfwEnabled,
                        onOpenAdultContent = { navigateToTab(nav, Tab.Adult.route) },
                        onMovieClick = { id -> nav.navigate("movie/$id") },
                        onTvClick = { id -> nav.navigate("tv/$id") },
                        onOpenCloudStreamPlugin = { internalName ->
                            val n = URLEncoder.encode(internalName, "UTF-8")
                            nav.navigate("cloudstream/$n")
                        },
                        onSearchClick = { nav.navigate("movie-search") },
                        onPluginsClick = { nav.navigate("plugin-picker") },
                        onProfileClick = { navigateToTab(nav, Tab.Settings.route) },
                        onOpenCollections = { nav.navigate("collections") },
                        onOpenCatalog = { src, t, sub ->
                            val s = URLEncoder.encode(src, "UTF-8")
                            val tt = URLEncoder.encode(t, "UTF-8")
                            val ss = URLEncoder.encode(sub.ifBlank { " " }, "UTF-8")
                            nav.navigate("catalog/$s/$tt/$ss")
                        },
                        onOpenStremio = { addonId, type, metaId, ttl, poster ->
                            val a = URLEncoder.encode(addonId, "UTF-8")
                            val ty = URLEncoder.encode(type, "UTF-8")
                            val m = URLEncoder.encode(metaId, "UTF-8")
                            val tt = URLEncoder.encode(ttl, "UTF-8")
                            val p = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                            nav.navigate("stremio-detail/$a/$ty/$m/$tt/$p")
                        },
                        onOpenCsItem = { plugin, itemUrl, itemName, poster ->
                            val p = URLEncoder.encode(plugin, "UTF-8")
                            val u = URLEncoder.encode(itemUrl, "UTF-8")
                            val n = URLEncoder.encode(itemName, "UTF-8")
                            val po = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                            nav.navigate("cs-detail/$p/$u/$n/$po")
                        },
                        onResumeCsItem = { plugin, itemUrl, itemName, poster, season, episode ->
                            val p = URLEncoder.encode(plugin, "UTF-8")
                            val u = URLEncoder.encode(itemUrl, "UTF-8")
                            val n = URLEncoder.encode(itemName, "UTF-8")
                            val po = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                            nav.navigate(
                                "cs-detail/$p/$u/$n/$po?autoPlayResume=true" +
                                    "&season=${season?.toString().orEmpty()}" +
                                    "&episode=${episode?.toString().orEmpty()}",
                            )
                        },
                        onOpenSourcePage = { id, mediaType, season, episode ->
                            val route = if (mediaType == "tv") "tv" else "movie"
                            nav.navigate(
                                "$route/$id?openSources=true" +
                                    "&season=${season?.toString().orEmpty()}" +
                                    "&episode=${episode?.toString().orEmpty()}",
                            )
                        },
                        onResumeSourcePage = { id, mediaType, season, episode ->
                            val route = if (mediaType == "tv") "tv" else "movie"
                            nav.navigate(
                                "$route/$id?openSources=true" +
                                    "&season=${season?.toString().orEmpty()}" +
                                    "&episode=${episode?.toString().orEmpty()}" +
                                    "&autoPlayResume=true",
                            )
                        },
                        onViewAllCsSection = { plugin, section, displayName ->
                            val p = URLEncoder.encode(plugin, "UTF-8")
                            val s = URLEncoder.encode(section, "UTF-8")
                            val d = URLEncoder.encode(displayName, "UTF-8")
                            nav.navigate("cs-section/$p/$s/$d")
                        },
                        onOpenCollectionFolder = { folderId ->
                            nav.navigate("collection-folder/$folderId")
                        },
                        onOpenCollectionTabbed = { collectionId ->
                            nav.navigate("collection-tabbed/$collectionId")
                        },
                    )
                        }
                composable(
                    "collection-folder/{folderId}",
                    arguments = listOf(navArgument("folderId") { type = NavType.LongType }),
                ) { entry ->
                    val folderId = entry.arguments!!.getLong("folderId")
                    com.streamcloud.app.ui.theme.MoviesThemeWrapper(appearancePalette) {
                        com.streamcloud.app.ui.screens.CollectionFolderPageScreen(
                            folderId = folderId,
                            onBack = { nav.popBackStack() },
                            onMovieClick = { id -> nav.navigate("movie/$id") },
                            onTvClick = { id -> nav.navigate("tv/$id") },
                            onOpenCsItem = { plugin, itemUrl, itemName, poster ->
                                val p = URLEncoder.encode(plugin, "UTF-8")
                                val u = URLEncoder.encode(itemUrl, "UTF-8")
                                val n = URLEncoder.encode(itemName, "UTF-8")
                                val po = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                                nav.navigate("cs-detail/$p/$u/$n/$po")
                            },
                            onViewAllCsSection = { plugin, section, displayName ->
                                val p = URLEncoder.encode(plugin, "UTF-8")
                                val s = URLEncoder.encode(section, "UTF-8")
                                val d = URLEncoder.encode(displayName, "UTF-8")
                                nav.navigate("cs-section/$p/$s/$d")
                            },
                            onOpenCatalog = { src, t, sub ->
                                val s = URLEncoder.encode(src, "UTF-8")
                                val tt = URLEncoder.encode(t, "UTF-8")
                                val ss = URLEncoder.encode(sub.ifBlank { " " }, "UTF-8")
                                nav.navigate("catalog/$s/$tt/$ss")
                            },
                            onOpenStremio = { addonId, type, metaId, ttl, poster ->
                                val a = URLEncoder.encode(addonId, "UTF-8")
                                val ty = URLEncoder.encode(type, "UTF-8")
                                val m = URLEncoder.encode(metaId, "UTF-8")
                                val tt = URLEncoder.encode(ttl, "UTF-8")
                                val p = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                                nav.navigate("stremio-detail/$a/$ty/$m/$tt/$p")
                            },
                        )
                    }
                }
                composable(
                    "collection-tabbed/{collectionId}",
                    arguments = listOf(navArgument("collectionId") { type = NavType.LongType }),
                ) { entry ->
                    val collectionId = entry.arguments!!.getLong("collectionId")
                    com.streamcloud.app.ui.theme.MoviesThemeWrapper(appearancePalette) {
                        com.streamcloud.app.ui.screens.CollectionTabbedScreen(
                            collectionId = collectionId,
                            onBack = { nav.popBackStack() },
                            onMovieClick = { id -> nav.navigate("movie/$id") },
                            onTvClick = { id -> nav.navigate("tv/$id") },
                            onOpenCsItem = { plugin, itemUrl, itemName, poster ->
                                val p = URLEncoder.encode(plugin, "UTF-8")
                                val u = URLEncoder.encode(itemUrl, "UTF-8")
                                val n = URLEncoder.encode(itemName, "UTF-8")
                                val po = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                                nav.navigate("cs-detail/$p/$u/$n/$po")
                            },
                            onViewAllCsSection = { plugin, section, displayName ->
                                val p = URLEncoder.encode(plugin, "UTF-8")
                                val s = URLEncoder.encode(section, "UTF-8")
                                val d = URLEncoder.encode(displayName, "UTF-8")
                                nav.navigate("cs-section/$p/$s/$d")
                            },
                            onOpenCatalog = { src, t, sub ->
                                val s = URLEncoder.encode(src, "UTF-8")
                                val tt = URLEncoder.encode(t, "UTF-8")
                                val ss = URLEncoder.encode(sub.ifBlank { " " }, "UTF-8")
                                nav.navigate("catalog/$s/$tt/$ss")
                            },
                            onOpenStremio = { addonId, type, metaId, ttl, poster ->
                                val a = URLEncoder.encode(addonId, "UTF-8")
                                val ty = URLEncoder.encode(type, "UTF-8")
                                val m = URLEncoder.encode(metaId, "UTF-8")
                                val tt = URLEncoder.encode(ttl, "UTF-8")
                                val p = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                                nav.navigate("stremio-detail/$a/$ty/$m/$tt/$p")
                            },
                        )
                    }
                }
                composable("collections") {
                    val ctx = LocalContext.current
                    val pluginRepo = remember { com.streamcloud.app.data.plugins.PluginRepository(ctx.applicationContext) }
                    val stremioRepo = remember { com.streamcloud.app.data.ServiceLocator.get(ctx).stremio }
                    val installedPlugins by pluginRepo.installed.collectAsState(initial = emptyList())
                    val installedAddons by stremioRepo.addons.collectAsState(initial = emptyList())
                    com.streamcloud.app.ui.theme.StaticAppTheme {
                        com.streamcloud.app.ui.screens.CollectionsScreen(
                            onBack = { nav.popBackStack() },
                            installedCsPlugins = installedPlugins,
                            installedStremioAddons = installedAddons,
                            onOpenCatalog = { src, t, sub ->
                                val s = URLEncoder.encode(src, "UTF-8")
                                val tt = URLEncoder.encode(t, "UTF-8")
                                val ss = URLEncoder.encode(sub.ifBlank { " " }, "UTF-8")
                                nav.navigate("catalog/$s/$tt/$ss")
                            },
                        )
                    }
                }
                composable(
                    "catalog/{src}/{title}/{subtitle}",
                    arguments = listOf(
                        navArgument("src") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                        navArgument("subtitle") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val src = URLDecoder.decode(entry.arguments!!.getString("src")!!, "UTF-8")
                    val t = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    val sub = URLDecoder.decode(entry.arguments!!.getString("subtitle")!!, "UTF-8")
                    com.streamcloud.app.ui.theme.MoviesThemeWrapper(appearancePalette) {
                        com.streamcloud.app.ui.screens.CatalogPageScreen(
                            source = src,
                            title = t,
                            subtitle = sub.trim(),
                            onBack = { nav.popBackStack() },
                            onMovieClick = { id -> nav.navigate("movie/$id") },
                            onTvClick = { id -> nav.navigate("tv/$id") },
                            onOpenStremio = { addonId, type, metaId, ttl, poster ->
                                val a = URLEncoder.encode(addonId, "UTF-8")
                                val ty = URLEncoder.encode(type, "UTF-8")
                                val m = URLEncoder.encode(metaId, "UTF-8")
                                val tt = URLEncoder.encode(ttl, "UTF-8")
                                val p = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                                nav.navigate("stremio-detail/$a/$ty/$m/$tt/$p")
                            },
                        )
                    }
                }
                composable(
                    "cloudstream/{name}",
                    arguments = listOf(navArgument("name") { type = NavType.StringType }),
                ) { entry ->
                    val name = URLDecoder.decode(entry.arguments!!.getString("name")!!, "UTF-8")
                    com.streamcloud.app.ui.screens.CloudStreamPluginScreen(
                        internalName = name,
                        onBack = { nav.popBackStack() },
                        onOpenItem = { plugin, itemUrl, itemName, poster ->
                            val p = URLEncoder.encode(plugin, "UTF-8")
                            val u = URLEncoder.encode(itemUrl, "UTF-8")
                            val n = URLEncoder.encode(itemName, "UTF-8")
                            val po = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                            nav.navigate("cs-detail/$p/$u/$n/$po")
                        },
                    )
                }
                composable(
                    "cloudstream-movie/{name}/{title}",
                    arguments = listOf(
                        navArgument("name")  { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val name  = URLDecoder.decode(entry.arguments!!.getString("name")!!,  "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    com.streamcloud.app.ui.screens.CloudStreamPluginScreen(
                        internalName = name,
                        initialSearch = title,
                        onBack = { nav.popBackStack() },
                        onOpenItem = { plugin, itemUrl, itemName, poster ->
                            val p  = URLEncoder.encode(plugin,  "UTF-8")
                            val u  = URLEncoder.encode(itemUrl, "UTF-8")
                            val n  = URLEncoder.encode(itemName, "UTF-8")
                            val po = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                            nav.navigate("cs-detail/$p/$u/$n/$po")
                        },
                    )
                }
                composable(
                    "cs-section/{plugin}/{section}/{display}",
                    arguments = listOf(
                        navArgument("plugin")  { type = NavType.StringType },
                        navArgument("section") { type = NavType.StringType },
                        navArgument("display") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val plugin  = URLDecoder.decode(entry.arguments!!.getString("plugin")!!,  "UTF-8")
                    val section = URLDecoder.decode(entry.arguments!!.getString("section")!!, "UTF-8")
                    val display = URLDecoder.decode(entry.arguments!!.getString("display")!!, "UTF-8")
                    com.streamcloud.app.ui.screens.CsSectionListScreen(
                        pluginInternalName = plugin,
                        sectionName = section,
                        pluginDisplayName = display,
                        onBack = { nav.popBackStack() },
                        onOpenItem = { p, u, n, po ->
                            val ep = URLEncoder.encode(p, "UTF-8")
                            val eu = URLEncoder.encode(u, "UTF-8")
                            val en = URLEncoder.encode(n, "UTF-8")
                            val epo = URLEncoder.encode(po.orEmpty().ifBlank { " " }, "UTF-8")
                            nav.navigate("cs-detail/$ep/$eu/$en/$epo")
                        },
                    )
                }
                composable(
                    "cs-detail/{plugin}/{url}/{name}/{poster}?autoPlayResume={autoPlayResume}&season={season}&episode={episode}",
                    arguments = listOf(
                        navArgument("plugin") { type = NavType.StringType },
                        navArgument("url") { type = NavType.StringType },
                        navArgument("name") { type = NavType.StringType },
                        navArgument("poster") { type = NavType.StringType },
                        navArgument("autoPlayResume") { type = NavType.BoolType; defaultValue = false },
                        navArgument("season") {
                            type = NavType.StringType; nullable = true; defaultValue = null
                        },
                        navArgument("episode") {
                            type = NavType.StringType; nullable = true; defaultValue = null
                        },
                    ),
                ) { entry ->
                    val plugin = URLDecoder.decode(entry.arguments!!.getString("plugin")!!, "UTF-8")
                    val itemUrl = URLDecoder.decode(entry.arguments!!.getString("url")!!, "UTF-8")
                    val itemName = URLDecoder.decode(entry.arguments!!.getString("name")!!, "UTF-8")
                    val poster = URLDecoder.decode(entry.arguments!!.getString("poster")!!, "UTF-8").trim()
                    com.streamcloud.app.ui.screens.CloudStreamDetailScreen(
                        pluginInternalName = plugin,
                        url = itemUrl,
                        initialTitle = itemName,
                        initialPoster = poster.takeIf { it.isNotBlank() },
                        autoPlayOnStart =
                            entry.arguments?.getBoolean("autoPlayResume") == true && !isTvFormFactor,
                        initialSeasonNumber =
                            entry.arguments?.getString("season")?.toIntOrNull(),
                        initialEpisodeNumber =
                            entry.arguments?.getString("episode")?.toIntOrNull(),
                        onBack = { nav.popBackStack() },
                        onPersonClick = { personId, personName ->
                            val enc = URLEncoder.encode(personName, "UTF-8")
                            nav.navigate("person/$personId/$enc")
                        },
                        onMovieClick = { id -> nav.navigate("movie/$id") },
                        onTvClick = { id -> nav.navigate("tv/$id") },
                        onPlay = { initialUrl, title, sources, progressKey ->
                            com.streamcloud.app.player.MoviePlayerSession.set(
                                sources, progressKey,
                                tmdbId = progressKey.tmdbId,
                                mediaType = progressKey.mediaType,
                            )
                            val u = URLEncoder.encode(initialUrl, "UTF-8")
                            val t = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("player/movie/$u/$t")
                        },
                    )
                }
                composable(
                    "movie/{id}?openSources={openSources}&season={season}&episode={episode}&autoPlayResume={autoPlayResume}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.LongType },
                        navArgument("openSources") { type = NavType.BoolType; defaultValue = false },
                        navArgument("season") {
                            type = NavType.StringType; nullable = true; defaultValue = null
                        },
                        navArgument("episode") {
                            type = NavType.StringType; nullable = true; defaultValue = null
                        },
                        navArgument("autoPlayResume") {
                            type = NavType.BoolType; defaultValue = false
                        },
                    ),
                ) { entry ->
                    MovieDetailScreen(
                        movieId = entry.arguments!!.getLong("id"),
                        mediaType = "movie",
                        tvNavDownFocusHandoffVersion = tvNavDownFocusHandoffVersion,
                        openSourcePickerOnStart =
                            entry.arguments?.getBoolean("openSources") == true && !isTvFormFactor,
                        initialPickerSeason =
                            entry.arguments?.getString("season")?.toIntOrNull(),
                        initialPickerEpisode =
                            entry.arguments?.getString("episode")?.toIntOrNull(),
                        autoPlayResumeOnStart =
                            entry.arguments?.getBoolean("autoPlayResume") == true && !isTvFormFactor,
                        onBack = { nav.popBackStack() },
                        onPlay = {
                            initialUrl, title, sources, progressKey, bingeEpisodes, currentBingeIndex,
                            pauseOverlayMetadata, continueSourceDiscovery ->
                            com.streamcloud.app.player.MoviePlayerSession.set(
                                sources, progressKey,
                                tmdbId = progressKey.tmdbId,
                                mediaType = progressKey.mediaType,
                                pauseOverlayMetadata = pauseOverlayMetadata,
                                bingeEpisodes = bingeEpisodes,
                                currentBingeIndex = currentBingeIndex,
                                autoDiscoverSourcesOnStart = continueSourceDiscovery,
                            )
                            val u = URLEncoder.encode(initialUrl, "UTF-8")
                            val t = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("player/movie/$u/$t")
                        },
                        onOpenCsPluginForMovie = { name, title ->
                            val n = URLEncoder.encode(name,  "UTF-8")
                            val t = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("cloudstream-movie/$n/$t")
                        },
                        onMovieClick = { id -> nav.navigate("movie/$id") },
                        onTvClick = { id -> nav.navigate("tv/$id") },
                        onPersonClick = { id, name ->
                            val encodedName = URLEncoder.encode(name, "UTF-8")
                            nav.navigate("person/$id/$encodedName")
                        },
                    )
                }
                composable(
                    "person/{id}/{name}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.LongType },
                        navArgument("name") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val personId = entry.arguments!!.getLong("id")
                    val personName = URLDecoder.decode(
                        entry.arguments!!.getString("name")!!,
                        "UTF-8",
                    )
                    com.streamcloud.app.ui.screens.ActorFilmographyScreen(
                        personId = personId,
                        personName = personName,
                        onBack = { nav.popBackStack() },
                        onMovieClick = { id -> nav.navigate("movie/$id") },
                        onTvClick = { id -> nav.navigate("tv/$id") },
                    )
                }
                composable(
                    "tv/{id}?openSources={openSources}&season={season}&episode={episode}&autoPlayResume={autoPlayResume}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.LongType },
                        navArgument("openSources") { type = NavType.BoolType; defaultValue = false },
                        navArgument("season") {
                            type = NavType.StringType; nullable = true; defaultValue = null
                        },
                        navArgument("episode") {
                            type = NavType.StringType; nullable = true; defaultValue = null
                        },
                        navArgument("autoPlayResume") {
                            type = NavType.BoolType; defaultValue = false
                        },
                    ),
                ) { entry ->
                    val autoPlayResume = entry.arguments?.getBoolean("autoPlayResume") == true
                    MovieDetailScreen(
                        movieId = entry.arguments!!.getLong("id"),
                        mediaType = "tv",
                        tvNavDownFocusHandoffVersion = tvNavDownFocusHandoffVersion,
                        openSourcePickerOnStart =
                            entry.arguments?.getBoolean("openSources") == true &&
                                (!isTvFormFactor || autoPlayResume),
                        initialPickerSeason =
                            entry.arguments?.getString("season")?.toIntOrNull(),
                        initialPickerEpisode =
                            entry.arguments?.getString("episode")?.toIntOrNull(),
                        autoPlayResumeOnStart = autoPlayResume,
                        onBack = { nav.popBackStack() },
                        onPlay = {
                            initialUrl, title, sources, progressKey, bingeEpisodes, currentBingeIndex,
                            pauseOverlayMetadata, continueSourceDiscovery ->
                            com.streamcloud.app.player.MoviePlayerSession.set(
                                sources, progressKey,
                                tmdbId = progressKey.tmdbId,
                                mediaType = progressKey.mediaType,
                                pauseOverlayMetadata = pauseOverlayMetadata,
                                bingeEpisodes = bingeEpisodes,
                                currentBingeIndex = currentBingeIndex,
                                autoDiscoverSourcesOnStart = continueSourceDiscovery,
                            )
                            val u = URLEncoder.encode(initialUrl, "UTF-8")
                            val t = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("player/movie/$u/$t")
                        },
                        onOpenCsPluginForMovie = { name, title ->
                            val n = URLEncoder.encode(name,  "UTF-8")
                            val t = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("cloudstream-movie/$n/$t")
                        },
                        onMovieClick = { id -> nav.navigate("movie/$id") },
                        onTvClick = { id -> nav.navigate("tv/$id") },
                        onPersonClick = { id, name ->
                            val encodedName = URLEncoder.encode(name, "UTF-8")
                            nav.navigate("person/$id/$encodedName")
                        },
                    )
                }
                composable(
                    "stremio-detail/{addonId}/{type}/{metaId}/{title}/{poster}",
                    arguments = listOf(
                        navArgument("addonId") { type = NavType.StringType },
                        navArgument("type") { type = NavType.StringType },
                        navArgument("metaId") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                        navArgument("poster") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val a = URLDecoder.decode(entry.arguments!!.getString("addonId")!!, "UTF-8")
                    val t = URLDecoder.decode(entry.arguments!!.getString("type")!!, "UTF-8")
                    val m = URLDecoder.decode(entry.arguments!!.getString("metaId")!!, "UTF-8")
                    val tt = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    val pp = URLDecoder.decode(entry.arguments!!.getString("poster")!!, "UTF-8").trim()
                    StremioUnifiedDetailScreen(
                        addonId = a,
                        type = t,
                        metaId = m,
                        initialTitle = tt,
                        initialPoster = pp.takeIf { it.isNotBlank() },
                        onBack = { nav.popBackStack() },
                        onPlay = { initialUrl, title, sources, progressKey, bingeEpisodes, currentBingeIndex, pauseOverlayMetadata ->
                            com.streamcloud.app.player.MoviePlayerSession.set(
                                sources,
                                progressKey,
                                tmdbId = progressKey.tmdbId,
                                mediaType = progressKey.mediaType,
                                pauseOverlayMetadata = pauseOverlayMetadata,
                                bingeEpisodes = bingeEpisodes,
                                currentBingeIndex = currentBingeIndex,
                            )
                            val u = URLEncoder.encode(initialUrl, "UTF-8")
                            val tArg = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("player/movie/$u/$tArg")
                        },
                        onDirectStremioPlay = { source, title, posterUrl ->
                            com.streamcloud.app.player.MoviePlayerSession.set(
                                newSources = listOf(source),
                                progressKey = com.streamcloud.app.player.WatchProgressKey(
                                    tmdbId = 0L,
                                    title = title,
                                    posterUrl = posterUrl,
                                    mediaType = "stremio",
                                ),
                            )
                            val u = URLEncoder.encode(source.url, "UTF-8")
                            val tArg = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("player/movie/$u/$tArg")
                        },
                    )
                }
                composable(Tab.Music.route)    {
                    MusicScreen(
                        openSourcePickerRequest = musicSourcePickerRequest,
                        onSourcePickerRequestConsumed = onMusicSourcePickerRequestConsumed,
                        tvNavFocusRequester = tvNavHeroFocus,
                        onOpenPlugins = { nav.navigate("plugins") },
                        onOpenLibrary = {
                            librarySectionMode = "Music"
                            navigateToTab(nav, Tab.Library.route)
                        },
                        onOpenYouTubeVideos = {
                            nav.navigate(Tab.YouTube.route) {
                                launchSingleTop = true
                            }
                        },
                        onOpenHomeSection = { section ->
                            nav.navigate("music-section/${URLEncoder.encode(section, "UTF-8")}")
                        },
                        onSpotifyPlaylistClick = { id, title ->
                            when {
                                id.startsWith("artist:") -> {
                                    val artistId = URLEncoder.encode(id.removePrefix("artist:"), "UTF-8")
                                    val artistName = URLEncoder.encode(title, "UTF-8")
                                    nav.navigate("spotify-artist/$artistId/$artistName")
                                }
                                id.startsWith("album:") -> {
                                    val albumId = URLEncoder.encode(id.removePrefix("album:"), "UTF-8")
                                    val albumName = URLEncoder.encode(title, "UTF-8")
                                    nav.navigate("spotify-album/$albumId/$albumName")
                                }
                                else -> {
                                    val i = URLEncoder.encode(id, "UTF-8")
                                    val t = URLEncoder.encode(title, "UTF-8")
                                    nav.navigate("spotify-playlist/$i/$t")
                                }
                            }
                        },
                        onArtistClick = { url, thumb ->
                            val u = URLEncoder.encode(url, "UTF-8")
                            val t = URLEncoder.encode(thumb.orEmpty(), "UTF-8")
                            nav.navigate("artist/$u?thumb=$t")
                        },
                        onOpenPlaylist = { id, title, thumbnail ->
                            com.streamcloud.app.data.ytmusic.YtPlaylistArtworkHandoff
                                .remember(id, thumbnail)
                            val i = URLEncoder.encode(id, "UTF-8")
                            val t = URLEncoder.encode(title, "UTF-8")
                            val th = URLEncoder.encode(thumbnail.orEmpty(), "UTF-8")
                            nav.navigate("yt-playlist/$i/$t?thumb=$th")
                        },
                        onSearchWithQuery = { q -> nav.navigate("music-search?q=${java.net.URLEncoder.encode(q, "UTF-8")}") },
                        onSearchClick = { nav.navigate("music-search") },
                        onSpotifySearchClick = { nav.navigate("spotify-search") },
                        onProfileClick = { navigateToTab(nav, Tab.Settings.route) },
                    )
                }
                composable(
                    "music-section/{section}",
                    arguments = listOf(
                        navArgument("section") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val section = URLDecoder.decode(
                        entry.arguments!!.getString("section")!!,
                        "UTF-8",
                    )
                    com.streamcloud.app.ui.screens.MusicHomeSectionScreen(
                        sectionKey = section,
                        onBack = { nav.popBackStack() },
                        onOpenPlaylist = { id, title, thumbnail ->
                            com.streamcloud.app.data.ytmusic.YtPlaylistArtworkHandoff
                                .remember(id, thumbnail)
                            val encodedId = URLEncoder.encode(id, "UTF-8")
                            val encodedTitle = URLEncoder.encode(title, "UTF-8")
                            val encodedThumbnail = URLEncoder.encode(thumbnail.orEmpty(), "UTF-8")
                            nav.navigate("yt-playlist/$encodedId/$encodedTitle?thumb=$encodedThumbnail")
                        },
                    )
                }
                composable(Tab.YouTube.route) {
                    if (com.streamcloud.app.youtube.YouTubeApp.AVAILABLE) {
                        // Open the flavor-specific YouTube client; Back returns to the previous StreamCloud tab.
                        val context = androidx.compose.ui.platform.LocalContext.current
                        LaunchedEffect(Unit) {
                            com.streamcloud.app.youtube.YouTubeApp.open(context)
                            if (nav.previousBackStackEntry != null) {
                                nav.popBackStack()
                            } else {
                                navigateToTab(nav, Tab.Movies.route)
                            }
                        }
                        return@composable
                    }
                    com.streamcloud.app.ui.screens.YouTubeVideosScreen(
                        tvNavFocusRequester = tvNavHeroFocus,
                        onAccountClick = { navigateToTab(nav, Tab.Settings.route) },
                        onOpenPlugins = { nav.navigate("plugins") },
                        onOpenMusic = { navigateToTab(nav, Tab.Music.route) },
                        onOpenDownloads = { navigateToTab(nav, Tab.Library.route) },
                        onOpenMovies = { navigateToTab(nav, Tab.Movies.route) },
                        onOpenPlaylist = { id, title, thumbnail ->
                            val encodedId = URLEncoder.encode(id, "UTF-8")
                            val encodedTitle = URLEncoder.encode(title, "UTF-8")
                            val encodedThumbnail = URLEncoder.encode(thumbnail.orEmpty(), "UTF-8")
                            nav.navigate("youtube-playlist/$encodedId/$encodedTitle?thumb=$encodedThumbnail")
                        },
                        onOpenChannel = { id, title, avatar ->
                            val encodedId = URLEncoder.encode(id, "UTF-8")
                            val encodedTitle = URLEncoder.encode(title, "UTF-8")
                            val encodedAvatar = URLEncoder.encode(avatar.orEmpty(), "UTF-8")
                            nav.navigate("youtube-channel/$encodedId/$encodedTitle?avatar=$encodedAvatar")
                        },
                        onPlayVideo = { track ->
                            val url = URLEncoder.encode(track.url, "UTF-8")
                            val title = URLEncoder.encode(track.title, "UTF-8")
                            val uploader = URLEncoder.encode(track.uploader, "UTF-8")
                            nav.navigate("player/youtube/$url/$title?uploader=$uploader")
                        },
                    )
                }
                composable("movie-search") {
                    MovieSearchScreen(
                        tvNavDownFocusHandoffVersion = tvNavDownFocusHandoffVersion,
                        onBack = { nav.popBackStack() },
                        onMovieClick = { id -> nav.navigate("movie/$id") },
                        onTvClick = { id -> nav.navigate("tv/$id") },
                        onOpenCsItem = { plugin, itemUrl, itemName, poster ->
                            val p = URLEncoder.encode(plugin, "UTF-8")
                            val u = URLEncoder.encode(itemUrl, "UTF-8")
                            val n = URLEncoder.encode(itemName, "UTF-8")
                            val po = URLEncoder.encode(poster ?: "", "UTF-8")
                            nav.navigate("cs-detail/$p/$u/$n/$po")
                        },
                        onResumeCsItem = { plugin, itemUrl, itemName, poster, season, episode ->
                            val p = URLEncoder.encode(plugin, "UTF-8")
                            val u = URLEncoder.encode(itemUrl, "UTF-8")
                            val n = URLEncoder.encode(itemName, "UTF-8")
                            val po = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                            nav.navigate(
                                "cs-detail/$p/$u/$n/$po?autoPlayResume=true" +
                                    "&season=${season?.toString().orEmpty()}" +
                                    "&episode=${episode?.toString().orEmpty()}",
                            )
                        },
                        onResumeSourcePage = { id, mediaType, season, episode ->
                            val route = if (mediaType == "tv") "tv" else "movie"
                            nav.navigate(
                                "$route/$id?openSources=true" +
                                    "&season=${season?.toString().orEmpty()}" +
                                    "&episode=${episode?.toString().orEmpty()}" +
                                    "&autoPlayResume=true",
                            )
                        },
                        onOpenStremio = { addonId, type, metaId, title, poster ->
                            val a = URLEncoder.encode(addonId, "UTF-8")
                            val ty = URLEncoder.encode(type, "UTF-8")
                            val m = URLEncoder.encode(metaId, "UTF-8")
                            val tt = URLEncoder.encode(title, "UTF-8")
                            val p = URLEncoder.encode(poster ?: "", "UTF-8")
                            nav.navigate("stremio-detail/$a/$ty/$m/$tt/$p")
                        },
                        onOpenAi = { prompt ->
                            val encoded = URLEncoder.encode(prompt, "UTF-8")
                            nav.navigate("ai-search?q=$encoded")
                        },
                        onOpenLiveTv = { navigateToTab(nav, Tab.LiveTv.route) },
                        onOpenRadio = { navigateToTab(nav, Tab.Music.route) },
                    )
                }
                composable(
                    "ai-search?q={q}",
                    arguments = listOf(navArgument("q") {
                        type = NavType.StringType
                        defaultValue = ""
                    }),
                ) { entry ->
                    com.streamcloud.app.ui.screens.AiScreen(
                        initialPrompt = entry.arguments?.getString("q").orEmpty(),
                    )
                }
                composable("plugin-picker") {
                    com.streamcloud.app.ui.theme.StaticAppTheme {
                        PluginPickerScreen(
                            onBack = { nav.popBackStack() },
                            showAdultShortcut = tabs.any { it.route == Tab.Adult.route },
                            onOpenAdult = { navigateToTab(nav, Tab.Adult.route) },
                            onOpenPlugin = { internalName ->
                                val n = URLEncoder.encode(internalName, "UTF-8")
                                nav.navigate("cloudstream/$n")
                            },
                        )
                    }
                }
                composable(
                    "music-search?q={q}",
                    arguments = listOf(navArgument("q") { defaultValue = "" }),
                ) { entry ->
                    MusicSearchScreen(
                        initialQuery = entry.arguments?.getString("q") ?: "",
                        onBack = { nav.popBackStack() },
                        onArtistClick = { url, thumb ->
                            val u = URLEncoder.encode(url, "UTF-8")
                            val t = URLEncoder.encode(thumb.orEmpty(), "UTF-8")
                            nav.navigate("artist/$u?thumb=$t")
                        },
                        onOpenPlaylist = { id, title ->
                            val i = URLEncoder.encode(id, "UTF-8")
                            val t = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("yt-playlist/$i/$t")
                        },
                    )
                }
                composable("spotify-search") {
                    com.streamcloud.app.ui.screens.SpotifyTheme {
                        com.streamcloud.app.ui.screens.SpotifySearchScreen(
                            onBack = { nav.popBackStack() },
                            onOpenPlaylist = { id, title ->
                                val encodedId = URLEncoder.encode(id, "UTF-8")
                                val encodedTitle = URLEncoder.encode(title, "UTF-8")
                                nav.navigate("spotify-playlist/$encodedId/$encodedTitle")
                            },
                            onOpenArtist = { artist ->
                                val id = URLEncoder.encode(artist.id, "UTF-8")
                                val name = URLEncoder.encode(artist.name, "UTF-8")
                                val thumb = URLEncoder.encode(artist.imageUrl.orEmpty(), "UTF-8")
                                nav.navigate("spotify-artist/$id/$name?thumb=$thumb")
                            },
                            onOpenAlbum = { album ->
                                val id = URLEncoder.encode(album.id, "UTF-8")
                                val name = URLEncoder.encode(album.name, "UTF-8")
                                val thumb = URLEncoder.encode(album.imageUrl.orEmpty(), "UTF-8")
                                nav.navigate("spotify-album/$id/$name?thumb=$thumb")
                            },
                        )
                    }
                }
                composable(
                    "spotify-artist/{id}/{title}?thumb={thumb}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                        navArgument("thumb") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { entry ->
                    val args = entry.arguments!!
                    val artistId = URLDecoder.decode(args.getString("id")!!, "UTF-8")
                    val title = URLDecoder.decode(args.getString("title")!!, "UTF-8")
                    val thumb = args.getString("thumb")
                        ?.let { URLDecoder.decode(it, "UTF-8") }
                        ?.takeIf(String::isNotBlank)
                    com.streamcloud.app.ui.screens.SpotifyTheme {
                        com.streamcloud.app.ui.screens.SpotifyArtistScreen(
                            artistId = artistId,
                            initialName = title,
                            initialImageUrl = thumb,
                            onBack = { nav.popBackStack() },
                            onOpenAlbum = { album ->
                                val id = URLEncoder.encode(album.id, "UTF-8")
                                val name = URLEncoder.encode(album.name, "UTF-8")
                                val image = URLEncoder.encode(album.imageUrl.orEmpty(), "UTF-8")
                                nav.navigate("spotify-album/$id/$name?thumb=$image")
                            },
                            onOpenArtist = { artist ->
                                val id = URLEncoder.encode(artist.id, "UTF-8")
                                val name = URLEncoder.encode(artist.name, "UTF-8")
                                val image = URLEncoder.encode(artist.imageUrl.orEmpty(), "UTF-8")
                                nav.navigate("spotify-artist/$id/$name?thumb=$image")
                            },
                            onOpenPlaylist = { playlist ->
                                val id = URLEncoder.encode(playlist.id, "UTF-8")
                                val name = URLEncoder.encode(playlist.name, "UTF-8")
                                nav.navigate("spotify-playlist/$id/$name")
                            },
                        )
                    }
                }
                composable(
                    "spotify-album/{id}/{title}?thumb={thumb}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                        navArgument("thumb") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { entry ->
                    val args = entry.arguments!!
                    val albumId = URLDecoder.decode(args.getString("id")!!, "UTF-8")
                    val title = URLDecoder.decode(args.getString("title")!!, "UTF-8")
                    val thumb = args.getString("thumb")
                        ?.let { URLDecoder.decode(it, "UTF-8") }
                        ?.takeIf(String::isNotBlank)
                    com.streamcloud.app.ui.screens.SpotifyTheme {
                        com.streamcloud.app.ui.screens.SpotifyAlbumScreen(
                            albumId = albumId,
                            initialName = title,
                            initialImageUrl = thumb,
                            onBack = { nav.popBackStack() },
                            onOpenArtist = { artist ->
                                val id = URLEncoder.encode(artist.id, "UTF-8")
                                val name = URLEncoder.encode(artist.name, "UTF-8")
                                val image = URLEncoder.encode(artist.imageUrl.orEmpty(), "UTF-8")
                                nav.navigate("spotify-artist/$id/$name?thumb=$image")
                            },
                            onOpenAlbum = { album ->
                                val id = URLEncoder.encode(album.id, "UTF-8")
                                val name = URLEncoder.encode(album.name, "UTF-8")
                                val image = URLEncoder.encode(album.imageUrl.orEmpty(), "UTF-8")
                                nav.navigate("spotify-album/$id/$name?thumb=$image")
                            },
                        )
                    }
                }
                composable(
                    "artist/{url}?thumb={thumb}",
                    arguments = listOf(
                        navArgument("url") { type = NavType.StringType },
                        navArgument("thumb") {
                            type = NavType.StringType; nullable = true; defaultValue = null
                        },
                    ),
                ) { entry ->
                    val url = URLDecoder.decode(entry.arguments!!.getString("url")!!, "UTF-8")
                    val thumb = entry.arguments!!.getString("thumb")
                        ?.let { URLDecoder.decode(it, "UTF-8") }
                        ?.takeIf { it.isNotBlank() }
                    val artistContext = LocalContext.current
                    val artistVm: com.streamcloud.app.ui.viewmodel.MusicViewModel =
                        androidx.lifecycle.viewmodel.compose.viewModel(
                            key = "artist-music-$nuvioUserId-${activeProfile?.id ?: "default"}",
                            factory = com.streamcloud.app.ui.viewmodel.MusicViewModel.factory(artistContext)
                        )
                    com.streamcloud.app.ui.screens.MusicArtistScreen(
                        channelUrl = url,
                        initialAvatar = thumb,
                        onBack = { nav.popBackStack() },
                        onPlay = { tracks, startIndex -> artistVm.play(tracks, startIndex) },
                        onAlbumClick = { id, title, thumb ->
                            val i = URLEncoder.encode(id, "UTF-8")
                            val t = URLEncoder.encode(title, "UTF-8")
                            val th = URLEncoder.encode(thumb.orEmpty(), "UTF-8")
                            nav.navigate("yt-playlist/$i/$t?thumb=$th")
                        },
                        onArtistClick = { artistUrl, artistThumb ->
                            val u = URLEncoder.encode(artistUrl, "UTF-8")
                            val t = URLEncoder.encode(artistThumb.orEmpty(), "UTF-8")
                            nav.navigate("artist/$u?thumb=$t")
                        },
                        onShowMore = { sectionType ->
                            val u = URLEncoder.encode(url, "UTF-8")
                            val section = URLEncoder.encode(sectionType, "UTF-8")
                            nav.navigate("artist-section/$u/$section")
                        },
                    )
                }
                composable(
                    "artist-section/{url}/{section}",
                    arguments = listOf(
                        navArgument("url") { type = NavType.StringType },
                        navArgument("section") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val url = URLDecoder.decode(entry.arguments!!.getString("url")!!, "UTF-8")
                    val section = URLDecoder.decode(entry.arguments!!.getString("section")!!, "UTF-8")
                    val artistContext = LocalContext.current
                    val artistVm: com.streamcloud.app.ui.viewmodel.MusicViewModel =
                        androidx.lifecycle.viewmodel.compose.viewModel(
                            key = "artist-section-music-$nuvioUserId-${activeProfile?.id ?: "default"}",
                            factory = com.streamcloud.app.ui.viewmodel.MusicViewModel.factory(artistContext)
                        )
                    com.streamcloud.app.ui.screens.MusicArtistSectionScreen(
                        channelUrl = url,
                        sectionType = section,
                        onBack = { nav.popBackStack() },
                        onPlay = { tracks, startIndex -> artistVm.play(tracks, startIndex) },
                        onAlbumClick = { id, title, thumb ->
                            val i = URLEncoder.encode(id, "UTF-8")
                            val t = URLEncoder.encode(title, "UTF-8")
                            val th = URLEncoder.encode(thumb.orEmpty(), "UTF-8")
                            nav.navigate("yt-playlist/$i/$t?thumb=$th")
                        },
                        onArtistClick = { artistUrl, artistThumb ->
                            val u = URLEncoder.encode(artistUrl, "UTF-8")
                            val t = URLEncoder.encode(artistThumb.orEmpty(), "UTF-8")
                            nav.navigate("artist/$u?thumb=$t")
                        },
                    )
                }
                composable(Tab.Library.route)  {
                    LibraryScreen(
                        tvNavFocusRequester = tvNavHeroFocus,
                        selectedSectionMode = librarySectionMode,
                        onSectionModeChange = { librarySectionMode = it },
                        onMoviePaletteModeChanged = { libraryMoviePaletteActive = it },
                        onOpenPlaylist = { id, title ->
                            val i = URLEncoder.encode(id, "UTF-8")
                            val t = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("yt-playlist/$i/$t")
                        },
                        onOpenSpotifyPlaylist = { id, title ->
                            val i = URLEncoder.encode(id, "UTF-8")
                            val t = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("spotify-playlist/$i/$t")
                        },
                        onOpenArtist = { url ->
                            val u = URLEncoder.encode(url, "UTF-8")
                            nav.navigate("artist/$u")
                        },
                        onProfileClick = { navigateToTab(nav, Tab.Settings.route) },
                        onMovieClick = { id -> nav.navigate("movie/$id") },
                        onPlayLocalFile = { filePath, title, tmdbId, mediaType ->
                            val videoUri = if (filePath.startsWith("content://")) filePath else "file://$filePath"
                            com.streamcloud.app.player.MoviePlayerSession.set(
                                listOf(
                                    com.streamcloud.app.player.PlayerSource(
                                        id = "local::$tmdbId",
                                        url = videoUri,
                                        label = title,
                                        addonName = "Downloaded",
                                    )
                                ),
                                progressKey = com.streamcloud.app.player.WatchProgressKey(
                                    tmdbId = tmdbId,
                                    title = title,
                                    posterUrl = null,
                                    mediaType = mediaType,
                                    sourceRoute =
                                        com.streamcloud.app.player.sourceSelectionRoute(mediaType),
                                ),
                                tmdbId = tmdbId,
                                mediaType = mediaType,
                            )
                            val u = java.net.URLEncoder.encode(videoUri, "UTF-8")
                            val t = java.net.URLEncoder.encode(title, "UTF-8")
                            nav.navigate("player/movie/$u/$t")
                        },
                        onTvClick = { id -> nav.navigate("tv/$id") },
                        onCsClick = { plugin, itemUrl, itemName, poster ->
                            val p  = URLEncoder.encode(plugin,  "UTF-8")
                            val u  = URLEncoder.encode(itemUrl, "UTF-8")
                            val n  = URLEncoder.encode(itemName, "UTF-8")
                            val po = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                            nav.navigate("cs-detail/$p/$u/$n/$po")
                        },
                        onStremioClick = { addonId, type, metaId, title, poster ->
                            val a = URLEncoder.encode(addonId, "UTF-8")
                            val t = URLEncoder.encode(type, "UTF-8")
                            val m = URLEncoder.encode(metaId, "UTF-8")
                            val n = URLEncoder.encode(title, "UTF-8")
                            val p = URLEncoder.encode(poster.orEmpty().ifBlank { " " }, "UTF-8")
                            nav.navigate("stremio-detail/$a/$t/$m/$n/$p")
                        },
                         onDirectMediaClick = { itemUrl, itemName ->
                             if (itemUrl.isNotBlank()) {
                                 val u = URLEncoder.encode(itemUrl, "UTF-8")
                                 val n = URLEncoder.encode(itemName, "UTF-8")
                                 nav.navigate("player/url/$u/$n")
                             }
                         },
                         onAdultProviderClick = { provider, itemUrl, itemName ->
                             if (itemUrl.isNotBlank()) {
                                  val path = runCatching {
                                      java.net.URI(itemUrl).path.orEmpty()
                                  }.getOrDefault("")
                                  val idFromPath = path
                                      .split('/')
                                      .filter(String::isNotBlank)
                                      .lastOrNull()
                                      .orEmpty()
                                  val t = URLEncoder.encode(itemName, "UTF-8")
                                  when (provider.lowercase()) {
                                       "porn4days", "pornhd3x", "pornslash" -> {
                                           val u = URLEncoder.encode(itemUrl, "UTF-8")
                                           nav.navigate("player/adult-web/${provider.lowercase()}/$u/$t")
                                       }
                                       "xnxx" -> {
                                           val u = URLEncoder.encode(itemUrl, "UTF-8")
                                           nav.navigate("player/xnxx/$u/$t")
                                       }
                                       "pornmz" -> {
                                           val u = URLEncoder.encode(itemUrl, "UTF-8")
                                           nav.navigate("player/pornmz/$u/$t")
                                       }
                                       "beeg" -> {
                                           val u = URLEncoder.encode(itemUrl, "UTF-8")
                                           nav.navigate("player/beeg/$u/$t")
                                       }
                                      "pornhub" -> {
                                          val id = itemUrl.substringAfter("viewkey=", "")
                                              .substringBefore('&')
                                              .ifBlank { idFromPath }
                                          val v = URLEncoder.encode("pornhub://$id", "UTF-8")
                                          val e = URLEncoder.encode(itemUrl, "UTF-8")
                                          nav.navigate("player/eporner/$v/$e/$t")
                                      }
                                      "xhamster" -> {
                                          if (idFromPath.matches(Regex("[A-Za-z0-9_-]{1,100}"))) {
                                              val id = URLEncoder.encode(idFromPath, "UTF-8")
                                              nav.navigate("player/xhamster/$id/$t")
                                          }
                                      }
                                      "xfree" -> {
                                          val id = runCatching {
                                              java.net.URI(itemUrl).rawQuery.orEmpty()
                                                  .split('&')
                                                  .firstOrNull { it.substringBefore('=') == "id" }
                                                  ?.substringAfter('=')
                                                  ?.let { URLDecoder.decode(it, "UTF-8") }
                                          }.getOrNull()
                                          if (id != null && id.matches(Regex("\\d{1,12}"))) {
                                              val encodedId = URLEncoder.encode(id, "UTF-8")
                                              nav.navigate("player/xfree/$encodedId/$t")
                                          }
                                      }
                                      "eporner" -> {
                                          if (idFromPath.matches(Regex("[A-Za-z0-9_-]{1,100}"))) {
                                              val v = URLEncoder.encode(idFromPath, "UTF-8")
                                              val e = URLEncoder.encode(itemUrl, "UTF-8")
                                              nav.navigate("player/eporner/$v/$e/$t")
                                          }
                                      }
                                  }
                             }
                         },
                    )
                }
                composable(
                    "spotify-playlist/{id}/{title}",
                    arguments = listOf(
                        navArgument("id")    { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                    ),
                ) { entry ->
                    com.streamcloud.app.ui.screens.SpotifyTheme {
                        com.streamcloud.app.ui.screens.SpotifyPlaylistScreen(
                            playlistId    = URLDecoder.decode(entry.arguments!!.getString("id")!!,    "UTF-8"),
                            playlistTitle = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8"),
                            onBack        = { nav.popBackStack() },
                        )
                    }
                }
                composable(
                    "youtube-channel/{id}/{title}?avatar={avatar}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                        navArgument("avatar") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { entry ->
                    val id = URLDecoder.decode(entry.arguments!!.getString("id")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    val avatar = entry.arguments!!.getString("avatar")
                        ?.let { URLDecoder.decode(it, "UTF-8") }
                        ?.takeIf(String::isNotBlank)
                    com.streamcloud.app.ui.screens.YouTubeChannelScreen(
                        channelId = id,
                        channelTitle = title,
                        avatarUrl = avatar,
                        onBack = { nav.popBackStack() },
                        onPlayVideo = { track ->
                            val url = URLEncoder.encode(track.url, "UTF-8")
                            val videoTitle = URLEncoder.encode(track.title, "UTF-8")
                            val uploader = URLEncoder.encode(track.uploader, "UTF-8")
                            nav.navigate("player/youtube/$url/$videoTitle?uploader=$uploader")
                        },
                        onOpenPlaylist = { playlistId, playlistTitle, thumbnail ->
                            val encodedPlaylistId = URLEncoder.encode(playlistId, "UTF-8")
                            val encodedPlaylistTitle = URLEncoder.encode(playlistTitle, "UTF-8")
                            val encodedThumbnail = URLEncoder.encode(thumbnail.orEmpty(), "UTF-8")
                            nav.navigate(
                                "youtube-playlist/$encodedPlaylistId/$encodedPlaylistTitle?thumb=$encodedThumbnail",
                            )
                        },
                    )
                }
                composable(
                    "youtube-playlist/{id}/{title}?thumb={thumb}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                        navArgument("thumb") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { entry ->
                    val id = URLDecoder.decode(entry.arguments!!.getString("id")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    val thumbnail = entry.arguments!!.getString("thumb")
                        ?.let { URLDecoder.decode(it, "UTF-8") }
                        ?.takeIf(String::isNotBlank)
                    com.streamcloud.app.ui.screens.YouTubePlaylistScreen(
                        playlistId = id,
                        title = title,
                        thumbnail = thumbnail,
                        onBack = { nav.popBackStack() },
                        onPlayVideo = { track ->
                            val url = URLEncoder.encode(track.url, "UTF-8")
                            val videoTitle = URLEncoder.encode(track.title, "UTF-8")
                            val uploader = URLEncoder.encode(track.uploader, "UTF-8")
                            nav.navigate("player/youtube/$url/$videoTitle?uploader=$uploader")
                        },
                    )
                }
                composable(
                    "yt-playlist/{id}/{title}?thumb={thumb}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                        navArgument("thumb") {
                            type = NavType.StringType; nullable = true; defaultValue = null
                        },
                    ),
                ) { entry ->
                    val id = URLDecoder.decode(entry.arguments!!.getString("id")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    val thumb = entry.arguments!!.getString("thumb")
                        ?.let { URLDecoder.decode(it, "UTF-8") }
                        ?.takeIf { it.isNotBlank() }
                    com.streamcloud.app.ui.screens.YtPlaylistScreen(
                        playlistId = id,
                        title = title,
                        initialThumb = thumb,
                        onBack = { nav.popBackStack() },
                    )
                }
                composable(Tab.LocalFiles.route) {
                    LocalFilesScreen(
                        tvNavFocusRequester = tvNavHeroFocus,
                        onPlayAudio = { item ->
                            val url = URLEncoder.encode(item.uri.toString(), "UTF-8")
                            val title = URLEncoder.encode(item.title, "UTF-8")
                            nav.navigate("player/url/$url/$title")
                        },
                        onPlayVideo = { item ->
                            val url = URLEncoder.encode(item.uri.toString(), "UTF-8")
                            val title = URLEncoder.encode(item.title, "UTF-8")
                            nav.navigate("player/url/$url/$title")
                        },
                        onOpenImage = { item ->
                            val uri = URLEncoder.encode(item.uri.toString(), "UTF-8")
                            val title = URLEncoder.encode(item.title, "UTF-8")
                            nav.navigate("local-image/$uri/$title")
                        },
                    )
                }
                composable(
                    "local-image/{uri}/{title}",
                    arguments = listOf(
                        navArgument("uri") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                    ),
                ) { entry ->
                    LocalImageViewerScreen(
                        imageUri = URLDecoder.decode(entry.arguments!!.getString("uri")!!, "UTF-8"),
                        title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8"),
                        onBack = { nav.popBackStack() },
                    )
                }
                composable(Tab.LiveTv.route) {
                    LiveTvScreen(
                        tvNavFocusRequester = tvNavHeroFocus,
                        onPlayChannel = { url, title, _ ->
                            val encodedUrl = URLEncoder.encode(url, "UTF-8")
                            val encodedTitle = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("player/url/$encodedUrl/$encodedTitle")
                        },
                    )
                }
                composable(Tab.Adult.route) {
                    AdultScreen(
                        onPlay = { videoId, embed, title ->
                            val t = URLEncoder.encode(title, "UTF-8")
                            if (
                                videoId.startsWith("porn4days://") ||
                                videoId.startsWith("pornhd3x://") ||
                                videoId.startsWith("pornslash://")
                            ) {
                                val source = videoId.substringBefore("://")
                                val u = URLEncoder.encode(embed, "UTF-8")
                                val destination = if (videoId.substringAfter("://") == "home") {
                                    "player/adult-webview"
                                } else {
                                    "player/adult-web"
                                }
                                nav.navigate("$destination/$source/$u/$t")
                            } else if (videoId.startsWith("pornmz://")) {
                                val u = URLEncoder.encode(embed, "UTF-8")
                                nav.navigate("player/pornmz/$u/$t")
                            } else if (videoId.startsWith("beeg://")) {
                                val u = URLEncoder.encode(embed, "UTF-8")
                                nav.navigate("player/beeg/$u/$t")
                            } else if (videoId.startsWith("xnxx://")) {
                                val u = URLEncoder.encode(embed, "UTF-8")
                                nav.navigate("player/xnxx/$u/$t")
                            } else if (videoId.startsWith("xhamster://")) {
                                val id = URLEncoder.encode(
                                    videoId.removePrefix("xhamster://"),
                                    "UTF-8",
                                )
                                nav.navigate("player/xhamster/$id/$t")
                            } else if (videoId.startsWith("xfree://")) {
                                val id = URLEncoder.encode(
                                    videoId.removePrefix("xfree://"),
                                    "UTF-8",
                                )
                                nav.navigate("player/xfree/$id/$t")
                            } else {
                                val v = URLEncoder.encode(videoId, "UTF-8")
                                val e = URLEncoder.encode(embed, "UTF-8")
                                nav.navigate("player/eporner/$v/$e/$t")
                            }
                        },
                        onDownloadXHamster = { videoId, title ->
                            val id = URLEncoder.encode(videoId, "UTF-8")
                            val t = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("player/xhamster/$id/$t?download=true")
                        },
                        onOpenRedditLogin = { nav.navigate("reddit-login") },
                        onOpenSearch = { source ->
                            nav.navigate("adult-search/${source.name}")
                        },
                        onAppNavigationVisibilityChanged = { visible ->
                            adultHomeNavigationVisible = visible
                        },
                    )
                }

                composable(
                    "adult-search/{source}",
                    arguments = listOf(
                        navArgument("source") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val source = runCatching {
                        com.streamcloud.app.data.api.AdultSource.valueOf(
                            entry.arguments?.getString("source").orEmpty(),
                        )
                    }.getOrDefault(com.streamcloud.app.data.api.AdultSource.Eporner)
                    AdultSearchScreen(
                        source = source,
                        onBack = { nav.popBackStack() },
                        onPlay = { videoId, embed, title ->
                            val t = URLEncoder.encode(title, "UTF-8")
                            if (
                                videoId.startsWith("porn4days://") ||
                                videoId.startsWith("pornhd3x://") ||
                                videoId.startsWith("pornslash://")
                            ) {
                                val source = videoId.substringBefore("://")
                                val u = URLEncoder.encode(embed, "UTF-8")
                                val destination = if (videoId.substringAfter("://") == "home") {
                                    "player/adult-webview"
                                } else {
                                    "player/adult-web"
                                }
                                nav.navigate("$destination/$source/$u/$t")
                            } else if (videoId.startsWith("pornmz://")) {
                                val u = URLEncoder.encode(embed, "UTF-8")
                                nav.navigate("player/pornmz/$u/$t")
                            } else if (videoId.startsWith("beeg://")) {
                                val u = URLEncoder.encode(embed, "UTF-8")
                                nav.navigate("player/beeg/$u/$t")
                            } else if (videoId.startsWith("xnxx://")) {
                                val u = URLEncoder.encode(embed, "UTF-8")
                                nav.navigate("player/xnxx/$u/$t")
                            } else if (videoId.startsWith("xhamster://")) {
                                val id = URLEncoder.encode(
                                    videoId.removePrefix("xhamster://"),
                                    "UTF-8",
                                )
                                nav.navigate("player/xhamster/$id/$t")
                            } else if (videoId.startsWith("xfree://")) {
                                val id = URLEncoder.encode(
                                    videoId.removePrefix("xfree://"),
                                    "UTF-8",
                                )
                                nav.navigate("player/xfree/$id/$t")
                            } else {
                                val v = URLEncoder.encode(videoId, "UTF-8")
                                val e = URLEncoder.encode(embed, "UTF-8")
                                nav.navigate("player/eporner/$v/$e/$t")
                            }
                        },
                    )
                }
                composable(
                    "player/adult-web/{source}/{url}/{title}",
                    arguments = listOf(
                        navArgument("source") { type = NavType.StringType },
                        navArgument("url") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val source = URLDecoder.decode(entry.arguments!!.getString("source")!!, "UTF-8")
                    val url = URLDecoder.decode(entry.arguments!!.getString("url")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    com.streamcloud.app.player.AdultWebsitePlayerScreen(
                        sourceKey = source,
                        pageUrl = url,
                        title = title,
                        onBack = { nav.popBackStack() },
                        onOpenOfficialPage = {
                            val encodedUrl = URLEncoder.encode(url, "UTF-8")
                            val encodedTitle = URLEncoder.encode(title, "UTF-8")
                            nav.navigate("player/adult-webview/$source/$encodedUrl/$encodedTitle")
                        },
                    )
                }

                composable(
                    "player/adult-webview/{source}/{url}/{title}",
                    arguments = listOf(
                        navArgument("source") { type = NavType.StringType },
                        navArgument("url") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val source = URLDecoder.decode(entry.arguments!!.getString("source")!!, "UTF-8")
                    val url = URLDecoder.decode(entry.arguments!!.getString("url")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    com.streamcloud.app.player.AdultWebsiteBrowserScreen(
                        sourceKey = source,
                        pageUrl = url,
                        title = title,
                        onBack = { nav.popBackStack() },
                    )
                }

                composable(
                    "player/xhamster/{id}/{title}?download={download}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                        navArgument("download") {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                    ),
                ) { entry ->
                    val id = URLDecoder.decode(entry.arguments!!.getString("id")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    com.streamcloud.app.player.XHamsterPlayerScreen(
                        videoId = id,
                        title = title,
                        onBack = { nav.popBackStack() },
                        downloadWhenAvailable = entry.arguments?.getBoolean("download") == true,
                    )
                }

                composable(
                    "player/beeg/{url}/{title}",
                    arguments = listOf(
                        navArgument("url") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val url = URLDecoder.decode(entry.arguments!!.getString("url")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    com.streamcloud.app.player.BeegPlayerScreen(
                        pageUrl = url,
                        title = title,
                        onBack = { nav.popBackStack() },
                    )
                }

                composable(
                    "player/xnxx/{url}/{title}",
                    arguments = listOf(
                        navArgument("url") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val url = URLDecoder.decode(entry.arguments!!.getString("url")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    com.streamcloud.app.player.XnxxPlayerScreen(
                        pageUrl = url,
                        title = title,
                        onBack = { nav.popBackStack() },
                    )
                }

                composable(
                    "player/pornmz/{url}/{title}",
                    arguments = listOf(
                        navArgument("url") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val url = URLDecoder.decode(entry.arguments!!.getString("url")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    com.streamcloud.app.player.PornMzPlayerScreen(
                        pageUrl = url,
                        title = title,
                        onBack = { nav.popBackStack() },
                    )
                }

                composable(
                    "player/xfree/{id}/{title}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val id = URLDecoder.decode(entry.arguments!!.getString("id")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    com.streamcloud.app.player.XFreePlayerScreen(
                        videoId = id,
                        title = title,
                        onBack = { nav.popBackStack() },
                    )
                }

                composable(
                    "player/eporner/{id}/{embed}/{title}",
                    arguments = listOf(
                        navArgument("id")    { type = NavType.StringType },
                        navArgument("embed") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                    )
                ) { entry ->
                    val id    = URLDecoder.decode(entry.arguments!!.getString("id")!!,    "UTF-8")
                    val embed = URLDecoder.decode(entry.arguments!!.getString("embed")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    var resolvedUrl by remember(id, embed) { mutableStateOf<String?>(null) }
                    var resolvedHeaders by remember(id, embed) {
                        mutableStateOf<Map<String, String>>(emptyMap())
                    }
                    var resolvedSources by remember(id, embed) {
                        mutableStateOf<List<com.streamcloud.app.player.PlayerSource>>(emptyList())
                    }
                    var resolveError by remember(id, embed) { mutableStateOf<String?>(null) }
                    var resolveAttempt by remember(id, embed) { mutableStateOf(0) }
                    LaunchedEffect(id, embed, resolveAttempt) {
                        resolvedUrl = null
                        resolvedHeaders = emptyMap()
                        resolvedSources = emptyList()
                        resolveError = null
                        runCatching<Triple<String, Map<String, String>, List<com.streamcloud.app.player.PlayerSource>>> {
                            if (id.startsWith("pornhub://")) {
                                com.streamcloud.app.data.api.PornhubPlaybackResolver.resolve(id, embed)
                                    .let { playback ->
                                        Triple(
                                            playback.url,
                                            playback.headers,
                                            playback.alternateSources.map { source ->
                                                com.streamcloud.app.player.PlayerSource(
                                                    id = "pornhub:${source.quality}:${source.url.hashCode()}",
                                                    url = source.url,
                                                    label = "${source.quality}p",
                                                    addonName = "Pornhub",
                                                    qualityTag = "${source.quality}p",
                                                    headers = playback.headers,
                                                )
                                            },
                                        )
                                    }
                            } else {
                                com.streamcloud.app.data.api.EpornerPlaybackResolver.resolve(id, embed)
                                    .let { playback ->
                                        Triple(playback.url, playback.headers, emptyList())
                                    }
                            }
                        }
                            .onSuccess {
                                resolvedUrl = it.first
                                resolvedHeaders = it.second
                                resolvedSources = it.third
                            }
                            .onFailure {
                                resolveError = it.message
                                    ?.takeIf(String::isNotBlank)
                                    ?: "This provider could not prepare the video."
                            }
                    }
                    if (resolvedUrl != null) {
                        com.streamcloud.app.ui.theme.SelectedAppPaletteTheme {
                            NativePlayerScreen(
                                streamUrl = resolvedUrl!!,
                                title = title,
                                headers = resolvedHeaders,
                                sources = resolvedSources,
                                onBack = { nav.popBackStack() },
                                forceDirectPlay = id.startsWith("pornhub://"),
                                onRefresh = if (id.startsWith("pornhub://")) {
                                    { resolveAttempt++ }
                                } else {
                                    null
                                },
                            )
                        }
                    } else if (resolveError != null) {
                        Column(
                            Modifier.fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                                .padding(24.dp),
                            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                "This video could not be prepared.",
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                resolveError!!,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(20.dp))
                            androidx.compose.material3.Button(
                                onClick = { resolveAttempt++ },
                            ) { Text("Try again") }
                            androidx.compose.material3.TextButton(
                                onClick = { nav.popBackStack() },
                            ) { Text("Go back") }
                        }
                    } else {
                        Box(
                            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                            contentAlignment = androidx.compose.ui.Alignment.Center,
                        ) { androidx.compose.material3.CircularProgressIndicator() }
                    }
                }

                composable(
                    "player/youtube/{url}/{title}?uploader={uploader}",
                    arguments = listOf(
                        navArgument("url") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                        navArgument("uploader") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                    ),
                ) { entry ->
                    val url = URLDecoder.decode(entry.arguments!!.getString("url")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    val uploader = URLDecoder.decode(
                        entry.arguments?.getString("uploader").orEmpty(),
                        "UTF-8",
                    )
                    com.streamcloud.app.ui.screens.YouTubeVideoPlayerRoute(
                        watchUrl = url,
                        title = title,
                        uploader = uploader,
                        onBack = { nav.popBackStack() },
                        allowMiniPlayer = !isTv,
                        miniPlayerSession = youtubeMiniPlayerSession?.takeIf { it.watchUrl == url },
                        onSessionAvailable = { youtubeMiniPlayerSession = it },
                        onSessionReleased = { session ->
                            if (youtubeMiniPlayerSession?.player === session.player) {
                                youtubeMiniPlayerSession = null
                            } else {
                                session.player.release()
                            }
                        },
                        onMinimize = { session ->
                            youtubeMiniPlayerSession = session
                            nav.popBackStack()
                        },
                        onPlayRelated = { track ->
                            val nextUrl = URLEncoder.encode(track.url, "UTF-8")
                            val nextTitle = URLEncoder.encode(track.title, "UTF-8")
                            val nextUploader = URLEncoder.encode(track.uploader, "UTF-8")
                            nav.navigate(
                                "player/youtube/$nextUrl/$nextTitle?uploader=$nextUploader",
                            )
                        },
                    )
                }
                composable(
                    "player/url/{url}/{title}",
                    arguments = listOf(
                        navArgument("url")   { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                    )
                ) { entry ->
                    val url   = URLDecoder.decode(entry.arguments!!.getString("url")!!,   "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")
                    com.streamcloud.app.ui.theme.SelectedAppPaletteTheme {
                        NativePlayerScreen(
                            streamUrl = url,
                            title = title,
                            onBack = { nav.popBackStack() },
                        )
                    }
                }


                composable(
                    "player/movie/{url}/{title}",
                    arguments = listOf(
                        navArgument("url")   { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType },
                    )
                ) { entry ->
                    val initial = URLDecoder.decode(entry.arguments!!.getString("url")!!, "UTF-8")
                    val title = URLDecoder.decode(entry.arguments!!.getString("title")!!, "UTF-8")


                    val sources by com.streamcloud.app.player.MoviePlayerSession.sourcesFlow.collectAsState()
                    val sourceScanning by com.streamcloud.app.player.MoviePlayerSession.sourceScanningFlow.collectAsState()
                    val sourceErrors by com.streamcloud.app.player.MoviePlayerSession.sourceErrorsFlow.collectAsState()
                    val addonSubtitles by com.streamcloud.app.player.MoviePlayerSession.addonSubtitlesFlow.collectAsState()
                    val bingeEpisodes by com.streamcloud.app.player.MoviePlayerSession.bingeEpisodesFlow.collectAsState()
                    var currentUrl by remember(initial) { mutableStateOf(initial) }
                    var currentId by remember(initial) {
                        mutableStateOf(sources.firstOrNull { it.url == initial }?.id)
                    }
                    val active = sources.firstOrNull { it.id == currentId }
                    val sourceSubtitles = (addonSubtitles + active?.subtitleTracks.orEmpty())
                        .distinctBy { it.url }
                    val subtitle = active?.let { "${it.addonName}${it.qualityTag?.let { q -> " Â· $q" } ?: ""}" }
                    val refreshScope = rememberCoroutineScope()
                    var sourceProviderNames by remember(initial) {
                        mutableStateOf<List<String>>(emptyList())
                    }
                    var playerSourceDiscoveryAttempted by remember(initial) { mutableStateOf(false) }

                    fun refreshPlayerSources() {
                        val tmdbId = com.streamcloud.app.player.MoviePlayerSession.tmdbId
                        if (tmdbId <= 0L) return
                        val sessionKey = com.streamcloud.app.player.MoviePlayerSession.progressKey
                        val searchTitle = sessionKey?.showTitle?.takeIf { it.isNotBlank() }
                            ?: sessionKey?.title
                                ?.replace(Regex("\\s+S\\d+E\\d+.*$"), "")
                                ?.substringBefore(" · ")
                                ?.takeIf { it.isNotBlank() }
                            ?: title
                        com.streamcloud.app.player.MoviePlayerSession.setSourceScanning(true)
                        refreshScope.launch {
                            try {
                                discoverPlayerSources(
                                    context = context.applicationContext,
                                    services = sl,
                                    tmdbId = tmdbId,
                                    mediaType = com.streamcloud.app.player.MoviePlayerSession.mediaType,
                                    title = searchTitle,
                                    season = com.streamcloud.app.player.MoviePlayerSession.seasonNumber,
                                    episode = com.streamcloud.app.player.MoviePlayerSession.episodeNumber,
                                    onProviderNames = { names ->
                                        withContext(Dispatchers.Main.immediate) {
                                            sourceProviderNames = names
                                        }
                                    },
                                    onProviderResult = { providerName, streams, error, removeIfEmpty ->
                                        withContext(Dispatchers.Main.immediate) {
                                            if (streams.isNotEmpty()) {
                                                com.streamcloud.app.player.MoviePlayerSession.clearSourceError(providerName)
                                                com.streamcloud.app.player.MoviePlayerSession.mergeSources(streams)
                                            } else if (!error.isNullOrBlank()) {
                                                com.streamcloud.app.player.MoviePlayerSession.setSourceError(
                                                    providerName,
                                                    error,
                                                )
                                            } else {
                                                com.streamcloud.app.player.MoviePlayerSession.clearSourceError(providerName)
                                            }
                                            if (removeIfEmpty) {
                                                sourceProviderNames = sourceProviderNames.filterNot {
                                                    it == providerName
                                                }
                                            }
                                        }
                                    },
                                    onPartialCloudStreamSources = { partial ->
                                        withContext(Dispatchers.Main.immediate) {
                                            com.streamcloud.app.player.MoviePlayerSession.mergeSources(partial)
                                        }
                                    },
                                    preferredSourceRoute = sessionKey?.sourceRoute,
                                )
                            } catch (error: Throwable) {
                                if (error is kotlinx.coroutines.CancellationException) throw error
                                withContext(Dispatchers.Main.immediate) {
                                    com.streamcloud.app.player.MoviePlayerSession.setSourceError(
                                        "Sources",
                                        error.message ?: "Provider scan failed.",
                                    )
                                }
                            } finally {
                                withContext(Dispatchers.Main.immediate) {
                                    com.streamcloud.app.player.MoviePlayerSession.setSourceScanning(false)
                                }
                            }
                        }
                    }

                    LaunchedEffect(initial) {
                        val continueSourceDiscovery =
                            com.streamcloud.app.player.MoviePlayerSession.consumeAutoDiscoverSourcesOnStart()
                        if (continueSourceDiscovery) {
                            playerSourceDiscoveryAttempted = true
                            refreshPlayerSources()
                        }
                    }

                    var switchKey by remember(initial) { mutableStateOf(0) }
                    com.streamcloud.app.ui.theme.SelectedAppPaletteTheme {
                    NativePlayerScreen(
                        streamUrl = currentUrl,
                        onOpenRecommendation = { mediaType, tmdbId ->
                            nav.navigate("$mediaType/$tmdbId")
                        },
                        onWatchPartyMedia = { media ->
                            nav.navigate("${media.mediaType}/${media.tmdbId}?openSources=true&season=${media.season}&episode=${media.episode}")
                        },
                        title = title,
                        subtitle = subtitle,
                        headers = active?.headers ?: emptyMap(),
                        sources = sources,
                        selectedSourceId = currentId,
                        restartKey = switchKey,
                        sourceScanning = sourceScanning,
                        sourceProviderNames = sourceProviderNames,
                        forceDirectPlay = true,
                        artworkUrl = com.streamcloud.app.player.MoviePlayerSession.progressKey?.posterUrl,
                        pauseOverlayMetadata =
                            com.streamcloud.app.player.MoviePlayerSession.pauseOverlayMetadata,
                        onSwitchSource = { src ->
                            com.streamcloud.app.player.MoviePlayerSession.prioritizeSource(src)
                            currentUrl = src.url
                            currentId = src.id
                            switchKey++
                        },
                        progressKey = com.streamcloud.app.player.MoviePlayerSession.progressKey,
                        onBack = { nav.popBackStack() },
                        // ââ Series / binge ââââââââââââââââââââââââââââââââââââ
                        seasonNumber      = com.streamcloud.app.player.MoviePlayerSession.seasonNumber,
                        episodeNumber     = com.streamcloud.app.player.MoviePlayerSession.episodeNumber,
                        episodeTitle      = com.streamcloud.app.player.MoviePlayerSession.episodeTitle,
                        bingeEpisodes     = bingeEpisodes,
                        currentBingeIndex = com.streamcloud.app.player.MoviePlayerSession.currentBingeIndex,
                        onPlayBingeEpisode = { ep ->
                            val autoPlayQuery = if (isTvFormFactor) "&autoPlayResume=true" else ""
                            val route =
                                "tv/${ep.tmdbId}?openSources=true" +
                                    "&season=${ep.seasonNumber}&episode=${ep.episodeNumber}" +
                                    autoPlayQuery
                            val currentPlayerDestinationId = nav.currentDestination?.id
                            nav.navigate(route) {
                                currentPlayerDestinationId?.let { destinationId ->
                                    popUpTo(destinationId) { inclusive = true }
                                }
                            }
                        },
                        // ââ Addon subtitles âââââââââââââââââââââââââââââââââââ
                        addonSubtitles = sourceSubtitles,
                        // ââ Per-provider errors âââââââââââââââââââââââââââââââ
                        sourceErrors   = sourceErrors,
                        onSourcesOpened = {
                            if (!playerSourceDiscoveryAttempted) {
                                playerSourceDiscoveryAttempted = true
                                refreshPlayerSources()
                            }
                        },
                        onRefresh = {
                            playerSourceDiscoveryAttempted = true
                            refreshPlayerSources()
                        },
                        onRetryCloudStreamSource = { failedSource ->
                            val refreshedSource = withContext(Dispatchers.IO) {
                                com.streamcloud.app.ui.screens.refreshCloudStreamPlayerSource(
                                    context = context.applicationContext,
                                    services = sl,
                                    progressKey = com.streamcloud.app.player.MoviePlayerSession.progressKey,
                                    failedSource = failedSource,
                                )
                            }
                            refreshedSource?.let {
                                com.streamcloud.app.player.MoviePlayerSession.mergeSources(listOf(it))
                            }
                            refreshedSource
                        },
                    )
                    }
                }
                composable(Tab.Settings.route) {
                    com.streamcloud.app.ui.theme.StaticAppTheme {
                        SettingsHubScreen(
                            onOpenPlugins     = { nav.navigate("plugins") },
                            onOpenCollections = { nav.navigate("collections") },
                            onWatchPartyMedia = { media ->
                                nav.navigate("${media.mediaType}/${media.tmdbId}?openSources=true&season=${media.season}&episode=${media.episode}")
                            },
                            onSwitchProfile   = { showProfilePicker = true },
                            onOpenRedditLogin = { nav.navigate("reddit-login") },
                            onOpenPornhubLogin = { nav.navigate("pornhub-login") },
                            onOpenXHamsterLogin = { nav.navigate("xhamster-login") },
                            onOpenXnxxLogin = { nav.navigate("xnxx-login") },
                            onOpenXFreeLogin = { nav.navigate("xfree-login") },
                            onSubPageChanged  = { settingsHasSubPage = it },
                            backRequest       = settingsBackRequest,
                            focusRequest      = settingsFocusRequest,
                            tvNavFocusRequester = tvNavHeroFocus,
                            openSystemUpdateRequest = settingsUpdateRequest,
                            onSystemUpdateRequestHandled = { request ->
                                if (settingsUpdateRequest == request) settingsUpdateRequest = 0
                            },
                        )
                    }
                }
                composable("plugins") {
                    com.streamcloud.app.ui.theme.StaticAppTheme {
                        PluginsScreen(onBack = { nav.popBackStack() })
                    }
                }
                composable("reddit-login") {
                    val loginScope = rememberCoroutineScope()
                    com.streamcloud.app.ui.screens.adult.RedditLoginScreen(
                        onLoginSuccess = { username ->
                            loginScope.launch {
                                sl.settings.setRedditUsername(username)
                                nav.popBackStack()
                            }
                        },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable("pornhub-login") {
                    val loginScope = rememberCoroutineScope()
                    com.streamcloud.app.ui.screens.adult.PornhubLoginScreen(
                        onLoginSuccess = {
                            loginScope.launch {
                                // Force a fresh account transition even when an
                                // older build already left the local flag true.
                                sl.settings.setPornhubSignedIn(false)
                                sl.settings.setPornhubSignedIn(true)
                                nav.popBackStack()
                            }
                        },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable("xhamster-login") {
                    val loginScope = rememberCoroutineScope()
                    com.streamcloud.app.ui.screens.adult.XHamsterLoginScreen(
                        onLoginSuccess = {
                            loginScope.launch {
                                sl.settings.setXHamsterSignedIn(true)
                                nav.popBackStack()
                            }
                        },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable("xnxx-login") {
                    val loginScope = rememberCoroutineScope()
                    com.streamcloud.app.ui.screens.adult.XnxxLoginScreen(
                        onSessionSaved = {
                            loginScope.launch {
                                sl.settings.setXnxxSessionSaved(true)
                                nav.popBackStack()
                            }
                        },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable("xfree-login") {
                    val loginScope = rememberCoroutineScope()
                    com.streamcloud.app.ui.screens.adult.XFreeLoginScreen(
                        onLoginAttemptStarted = {
                            loginScope.launch {
                                sl.settings.setXFreeSignedIn(false)
                            }
                        },
                        onLoginSuccess = {
                            loginScope.launch {
                                sl.settings.setXFreeSignedIn(true)
                                nav.popBackStack()
                            }
                        },
                        onBack = { nav.popBackStack() },
                    )
                }
            }
                         }
                         }
                    }



                    if (
                        showRail &&
                        !isTv &&
                        currentRoute != Tab.Music.route &&
                        !isMusicSearchRoute &&
                        !isMediaRoute &&
                        !isSettingsOrAdult
                    ) {
                        com.streamcloud.app.ui.player.GlobalMiniPlayer(
                            playerSurfaceState = playerSurfaceState,
                            forceSpotifyStyle = false,
                            onExpand = {
                                com.streamcloud.app.ui.player.PlayerExpandBus.requestExpand()
                            },
                            onDismiss = { dismissedMiniPlayerId = miniNowPlayingId },
                        )
                    }
                }

                // Keep TV navigation visible on every non-player screen.
                if (isTv && showRail) {
                    if (showMiniPlayer && navExpanded && !tvNavHasFocus) {
                        com.streamcloud.app.ui.player.TvMiniPlayer(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(end = TvOverscanPadding, top = 76.dp),
                            onExpand = {
                                com.streamcloud.app.ui.player.PlayerExpandBus.requestExpand()
                            },
                        )
                    }
                    if (
                        currentRoute != "movie-search" &&
                        currentRoute?.startsWith("movie/") != true &&
                        currentRoute?.startsWith("tv/") != true &&
                        currentRoute?.startsWith("cs-detail/") != true &&
                        currentRoute?.startsWith("stremio-detail/") != true
                    ) TvPeacockTopNav(
                        tabs = navigationTabs,
                        currentRoute = currentRoute,
                        firstTabFocus = firstTvNavFocus,
                        searchFocusRequester = tvNavSearchFocus,
                        contentFocusRequester = tvNavHeroFocus,
                        contentFocusReceived = !tvNavHasFocus,
                        adultTabEnabled = nsfwEnabled,
                        accentColor = navAccentColor,
                        profileAvatarSeed = activeProfile?.avatarSeed.orEmpty().ifBlank {
                            activeProfile?.name.orEmpty()
                        },
                        profileAvatarUrl = activeProfile?.avatarUrl.orEmpty(),
                        profileName = activeProfile?.name.orEmpty(),
                        onNavFocusChanged = { tvNavHasFocus = it },
                        onDownFocusHandoffRequested = {
                            tvNavDownFocusHandoffVersion++
                        },
                        onProfileClick = {
                            showProfilePicker = true
                        },
                        onTabSelected = { route ->
                            selectStreamCloudNavTab(context, nav, route, isTvFormFactor)
                        },
                        onSearchClick = {
                            if (
                                currentRoute == Tab.Music.route ||
                                currentRoute?.startsWith("music-") == true ||
                                currentRoute?.startsWith("spotify-") == true ||
                                currentRoute?.startsWith("artist/") == true
                            ) {
                                nav.navigate("music-search")
                            } else {
                                nav.navigate("movie-search")
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth(),
                    )
                }

                val showBottomBar = currentRoute == null ||
                    (
                        tabs.any { it.route == currentRoute } &&
                            currentRoute != Tab.Settings.route &&
                            (currentRoute != Tab.Adult.route || adultHomeNavigationVisible)
                    )
                val dockFoldProgress by animateFloatAsState(
                    targetValue = if (bottomDockCollapsed && showBottomBar) 1f else 0f,
                    animationSpec = tween(
                        durationMillis = if (bottomDockCollapsed && showBottomBar) 220 else 130,
                    ),
                    label = "mobileDockFoldProgress",
                )
                val dockConstraintSet = remember(
                    bottomDockCollapsed,
                    showBottomBar,
                    showMiniPlayer,
                ) {
                    mobileBottomDockConstraintSet(
                        collapsed = bottomDockCollapsed && showBottomBar,
                        showBottomBar = showBottomBar,
                        showMiniPlayer = showMiniPlayer,
                    )
                }

                if (
                    !useRail &&
                    currentRoute != Tab.YouTube.route &&
                    (showMiniPlayer || showBottomBar)
                ) {
                    Column(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(bottom = 12.dp),
                    ) {
                        if (isLibraryModeSelectorVisible) {
                            LibraryModeBottomSelector(
                                selectedMode = librarySectionMode,
                                navPillColor = animatedNavPillColor,
                                movieAccentColor = navAccentColor,
                                musicAccentColor = musicNavAccentColor,
                                onSelect = {
                                    hapticView.performSystemClickHaptic()
                                    librarySectionMode = it
                                },
                            )
                        }
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            ConstraintLayout(
                                constraintSet = dockConstraintSet,
                                modifier = Modifier.fillMaxWidth(),
                                animateChangesSpec = tween(
                                    durationMillis = if (bottomDockCollapsed && showBottomBar) 220 else 140,
                                ),
                            ) {
                                if (showBottomBar) {
                                    val selectedTab = navigationTabs.firstOrNull {
                                        it.route == currentRoute
                                    } ?: navigationTabs.firstOrNull()
                                    val selectedTabAccent = if (isMusicRoute) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        youtubeNavAccentColor
                                    }
                                    Box(
                                        modifier = Modifier
                                            .layoutId("mobileToolbar")
                                            .widthIn(max = 480.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .fillMaxHeight()
                                                .graphicsLayer {
                                                    alpha = 1f - dockFoldProgress
                                                }
                                                .padding(6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .shadow(6.dp, RoundedCornerShape(50))
                                                    .clip(RoundedCornerShape(50))
                                                    .graphicsLayer {
                                                        val wobble = navJellyWobble(navJellyProgress.value)
                                                        translationX = navJellyDirection * 4.dp.toPx() * wobble
                                                        scaleX = 1f + 0.03f * wobble
                                                        scaleY = 1f - 0.02f * wobble
                                                        transformOrigin = if (navJellyDirection > 0f) {
                                                            TransformOrigin(0f, 0.5f)
                                                        } else {
                                                            TransformOrigin(1f, 0.5f)
                                                        }
                                                    },
                                            ) {
                                                // Keep blur and tint in separate siblings so the translucent
                                                // tint reliably sits above the captured backdrop.
                                                if (navLiquidGlass) {
                                                    Box(
                                                        Modifier
                                                            .matchParentSize()
                                                            .hazeEffect(state = hazeState) {
                                                                blurRadius = 8.dp
                                                                backgroundColor = Color.Transparent
                                                            },
                                                    )
                                                }
                                                Box(
                                                    Modifier
                                                        .matchParentSize()
                                                        .background(youtubeNavSurfaceColor),
                                                )
                                                MobileNavTabScroller(
                                                    tabs = navigationTabs,
                                                    navOrderCsv = navOrderCsv,
                                                    currentRoute = currentRoute,
                                                    showLabel = showNavLabels,
                                                    accentColor = selectedTabAccent,
                                                    inactiveColor = youtubeNavInactiveColor,
                                                    navPillVPad = navPillVPad,
                                                    onOpenPlugins = { nav.navigate("plugins") },
                                                    onTabSelected = { route ->
                                                        selectStreamCloudNavTab(context, nav, route, isTvFormFactor)
                                                    },
                                                )
                                            }
                                            if (mobileSearchEnabled) {
                                                MobileSearchNavButton(
                                                    surfaceColor = youtubeNavSurfaceColor,
                                                    inactiveColor = youtubeNavInactiveColor,
                                                    hazeState = hazeState,
                                                    liquidGlass = navLiquidGlass,
                                                    onClick = openContextualSearch,
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.CenterStart)
                                                .size(48.dp)
                                                .graphicsLayer {
                                                    alpha = dockFoldProgress
                                                }
                                                .clip(CircleShape)
                                                .clickable(
                                                    enabled = bottomDockCollapsed &&
                                                        dockFoldProgress > 0.9f,
                                                ) {
                                                    hapticView.performSystemClickHaptic()
                                                    navExpanded = true
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (navLiquidGlass) {
                                                Box(
                                                    Modifier
                                                        .matchParentSize()
                                                        .hazeEffect(state = hazeState) {
                                                            blurRadius = 8.dp
                                                            backgroundColor = Color.Transparent
                                                        },
                                                )
                                            }
                                            Box(
                                                Modifier
                                                    .matchParentSize()
                                                    .background(youtubeNavSurfaceColor),
                                            )
                                            Icon(
                                                imageVector = selectedTab?.icon ?: Tab.Movies.icon,
                                                contentDescription = selectedTab?.label ?: "Navigation",
                                                tint = selectedTabAccent,
                                                modifier = Modifier.size(24.dp),
                                            )
                                        }
                                    }
                                }
                                if (showMiniPlayer) {
                                    com.streamcloud.app.ui.player.GlobalMiniPlayer(
                                        modifier = Modifier
                                            .layoutId("mobileMiniPlayer")
                                            .height(64.dp),
                                        playerSurfaceState = playerSurfaceState,
                                        forceSpotifyStyle = false,
                                        compactDocked = bottomDockCollapsed && showBottomBar,
                                        fillDockHeight = true,
                                        onExpand = {
                                            com.streamcloud.app.ui.player.PlayerExpandBus.requestExpand()
                                        },
                                        onDismiss = { dismissedMiniPlayerId = miniNowPlayingId },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }


        com.streamcloud.app.ui.player.GlobalNowPlayingSheet(
            playerSurfaceState = playerSurfaceState,
            onOpenSettings = { navigateToTab(nav, Tab.Settings.route) },
            onOpenArtistSearch = { artistName ->



                val q = java.net.URLEncoder.encode(artistName, "UTF-8")
                val searchUrl = "https://www.youtube.com/results?search_query=$q"
                val encoded = URLEncoder.encode(searchUrl, "UTF-8")
                nav.navigate("artist/$encoded")
            },
        )

        val miniSession = youtubeMiniPlayerSession
        if (
            miniSession != null &&
            !isTvFormFactor &&
            currentRoute?.startsWith("player/youtube/") != true &&
            playerSurfaceState.progress < 0.02f
        ) {
            com.streamcloud.app.ui.screens.YouTubeMiniPlayerOverlay(
                session = miniSession,
                onExpand = {
                    val encodedUrl = URLEncoder.encode(miniSession.watchUrl, "UTF-8")
                    val encodedTitle = URLEncoder.encode(miniSession.title, "UTF-8")
                    val encodedUploader = URLEncoder.encode(miniSession.uploader, "UTF-8")
                    nav.navigate(
                        "player/youtube/$encodedUrl/$encodedTitle?uploader=$encodedUploader",
                    )
                },
                onDismissed = {
                    if (youtubeMiniPlayerSession?.player === miniSession.player) {
                        youtubeMiniPlayerSession = null
                    }
                },
            )
        }
    }
    }

    }
    StartupUpdatePrompt(
        enabled = !showProfilePicker,
        onOpenUpdateScreen = {
            settingsUpdateRequest += 1
            if (currentRoute != Tab.Settings.route) {
                nav.navigate(Tab.Settings.route) {
                    launchSingleTop = true
                }
            }
        },
    )
    } // end outer Box
}

// ââ Prime-style TV navigation rail âââââââââââââââââââââââââââââââââââââââââââ

@Composable
private fun TvPrimeSideNav(
    tabs: List<Tab>,
    currentRoute: String?,
    referencePurpleStyle: Boolean = false,
    firstTabFocus: FocusRequester,
    searchFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    contentFocusReceived: Boolean,
    onNavFocusChanged: (Boolean) -> Unit = {},
    onNavFocusGained: () -> Unit = {},
    onDownFocusHandoffRequested: () -> Unit = {},
    onTabSelected: (String) -> Unit,
    onSearchClick: () -> Unit,
    adultTabEnabled: Boolean = false,
    onProfileClick: () -> Unit = {},
    profileAvatarSeed: String = "",
    profileAvatarUrl: String = "",
    profileName: String = "",
    modifier: Modifier = Modifier,
) {
    val destinations = tabs.filter {
        adultTabEnabled || it.route != Tab.Adult.route
    }
    val route = currentRoute.orEmpty()
    val searchDestinationSelected =
        route == "movie-search" || route.startsWith("ai-search")
    fun tabIsSelected(tab: Tab): Boolean =
        route == tab.route || when (tab.route) {
            Tab.Movies.route ->
                route.startsWith("movie/") ||
                    route.startsWith("tv/") ||
                    route.startsWith("catalog/") ||
                    route.startsWith("cloudstream/") ||
                    route.startsWith("cs-") ||
                    route.startsWith("stremio-")
            Tab.Music.route ->
                route.startsWith("music-") ||
                    route.startsWith("spotify-") ||
                    route.startsWith("artist/")
            Tab.Library.route -> route.startsWith("library-") || route.startsWith("collection")
            Tab.Adult.route -> route.startsWith("adult-")
            else -> false
        }

    var railHasFocus by remember { mutableStateOf(false) }
    var profileFocused by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    var focusedDestinationKey by remember { mutableStateOf<String?>(null) }
    var pendingContentHandoff by remember { mutableStateOf(false) }
    var contentHandoffAttempt by remember { mutableIntStateOf(0) }
    val focusManager = LocalFocusManager.current
    val railWidth by animateDpAsState(
        targetValue = if (railHasFocus) 216.dp else 72.dp,
        animationSpec = spring(
            dampingRatio = 0.88f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "tvSideRailWidth",
    )
    val railScrimAlpha by animateFloatAsState(
        targetValue = if (referencePurpleStyle) 0.98f else if (railHasFocus) 0.76f else 0.28f,
        animationSpec = tween(durationMillis = 280),
        label = "tvSideRailScrim",
    )
    val focusedDestinationIndex = destinations.indexOfFirst {
        it.route == focusedDestinationKey
    }.takeIf { it >= 0 }
    val focusIndicatorTop = when {
        profileFocused -> 0.dp
        searchFocused -> 72.dp
        focusedDestinationIndex != null -> 120.dp + 48.dp * focusedDestinationIndex
        else -> null
    }
    val animatedFocusIndicatorTop by animateDpAsState(
        targetValue = focusIndicatorTop ?: 72.dp,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "tvSideRailFocusPosition",
    )
    val focusIndicatorColor by animateColorAsState(
        targetValue = if (railHasFocus && focusIndicatorTop != null) {
            if (referencePurpleStyle) Color(0xFF8F35C7) else Color.White
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 120),
        label = "tvSideRailFocusIndicator",
    )

    LaunchedEffect(
        contentHandoffAttempt,
        pendingContentHandoff,
        railHasFocus,
        currentRoute,
        contentFocusReceived,
    ) {
        if (!pendingContentHandoff) return@LaunchedEffect
        val screenOwnsHandoff =
            currentRoute == Tab.Movies.route ||
                currentRoute == "movie-search" ||
                currentRoute?.startsWith("movie/") == true ||
                currentRoute?.startsWith("tv/") == true
        if (screenOwnsHandoff) {
            repeat(12) {
                kotlinx.coroutines.delay(50L)
                if (!pendingContentHandoff || !railHasFocus) {
                    pendingContentHandoff = false
                    return@LaunchedEffect
                }
            }
            pendingContentHandoff = false
            return@LaunchedEffect
        }

        repeat(16) {
            kotlinx.coroutines.delay(160L)
            if (!pendingContentHandoff) return@LaunchedEffect
            runCatching { contentFocusRequester.requestFocus() }
            kotlinx.coroutines.delay(60L)
            if (!railHasFocus) {
                pendingContentHandoff = false
                return@LaunchedEffect
            }
            if (contentFocusReceived) {
                val moved = runCatching {
                    focusManager.moveFocus(FocusDirection.Right)
                }.getOrDefault(false)
                if (moved) {
                    pendingContentHandoff = false
                    return@LaunchedEffect
                }
            }
        }
        pendingContentHandoff = false
    }

    Box(
        modifier = modifier
            .tvFocusGroup()
            .onFocusChanged {
                val gainedFocus = it.hasFocus && !railHasFocus
                railHasFocus = it.hasFocus
                onNavFocusChanged(it.hasFocus)
                if (gainedFocus) onNavFocusGained()
                if (!it.hasFocus) pendingContentHandoff = false
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionRight -> {
                        if (!pendingContentHandoff) {
                            pendingContentHandoff = true
                            // Browsing the rail only changes its focus highlight.
                            // Commit a different page when Right enters the content.
                            val focusedDestination =
                                destinations.firstOrNull { it.route == focusedDestinationKey }
                            if (
                                focusedDestination != null &&
                                !tabIsSelected(focusedDestination)
                            ) {
                                onTabSelected(focusedDestination.route)
                            }
                            contentHandoffAttempt++
                            onDownFocusHandoffRequested()
                        }
                        true
                    }
                    Key.DirectionLeft -> true
                    Key.DirectionUp -> profileFocused
                    else -> {
                        if (event.key != Key.DirectionDown) {
                            pendingContentHandoff = false
                        }
                        false
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxHeight()
                .width(railWidth)
                .background(
                    if (referencePurpleStyle) {
                        Color(0xFF0C0711).copy(alpha = railScrimAlpha)
                    } else {
                        Color.Black.copy(alpha = railScrimAlpha)
                    },
                ),
        ) {
            if (focusIndicatorColor != Color.Transparent) {
                Box(
                    modifier = Modifier
                        .padding(
                            start = 18.dp,
                            top = 22.dp + animatedFocusIndicatorTop,
                        )
                        .width(railWidth - 28.dp)
                        .height(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(focusIndicatorColor),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 18.dp, top = 22.dp, end = 10.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Transparent)
                        .onFocusChanged { profileFocused = it.isFocused }
                        .tvFocusBorder(RoundedCornerShape(12.dp), showOutline = false)
                        .focusProperties { down = searchFocusRequester }
                        .clickable(onClick = onProfileClick),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (profileFocused && profileAvatarUrl.isNotBlank()) 2.dp else 0.dp,
                                color = Color.White,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            profileAvatarUrl.isNotBlank() -> AsyncImage(
                                model = profileAvatarUrl,
                                contentDescription = "Choose profile",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            profileAvatarSeed.isNotBlank() -> Image(
                                painter = painterResource(profileAvatarDrawable(profileAvatarSeed)),
                                contentDescription = "Choose profile",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            else -> Icon(
                                MaterialIcons.Filled.AccountCircle,
                                contentDescription = "Choose profile",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = railHasFocus,
                        enter = expandHorizontally(
                            expandFrom = Alignment.Start,
                            animationSpec = tween(220),
                        ) + slideInHorizontally(
                            initialOffsetX = { -it / 6 },
                            animationSpec = tween(220),
                        ) + fadeIn(tween(170)),
                        exit = shrinkHorizontally(
                            shrinkTowards = Alignment.Start,
                            animationSpec = tween(160),
                        ) + slideOutHorizontally(
                            targetOffsetX = { -it / 8 },
                            animationSpec = tween(160),
                        ) + fadeOut(tween(120)),
                    ) {
                        Text(
                            text = profileName.ifBlank { "Profile" },
                            modifier = Modifier.padding(start = 12.dp, end = 8.dp),
                            color = if (referencePurpleStyle || !profileFocused) {
                                Color.White
                            } else {
                                Color(0xFF111216)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (profileFocused) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                RailAction(
                    icon = MaterialIcons.Filled.Search,
                    label = "Search",
                    selected = searchDestinationSelected,
                    focused = searchFocused,
                    expanded = railHasFocus,
                    focusRequester = searchFocusRequester,
                    onFocusChanged = { searchFocused = it },
                    onClick = onSearchClick,
                    referencePurpleStyle = referencePurpleStyle,
                )

                destinations.forEach { tab ->
                    val selected = tabIsSelected(tab)
                    RailAction(
                        icon = if (selected) tab.icon else tab.outlinedIcon,
                        iconResource = tab.navigationIconResource,
                        label = tab.label,
                        selected = selected,
                        focused = focusedDestinationKey == tab.route,
                        expanded = railHasFocus,
                        focusRequester = firstTabFocus.takeIf { selected },
                        onFocusChanged = { focused ->
                            if (focused) {
                                focusedDestinationKey = tab.route
                            } else if (focusedDestinationKey == tab.route) {
                                focusedDestinationKey = null
                            }
                        },
                        onClick = { onTabSelected(tab.route) },
                    referencePurpleStyle = referencePurpleStyle,
                    )
                }
            }
        }
    }
}

@Composable
private fun RailAction(
    icon: ImageVector,
    iconResource: Int? = null,
    label: String,
    selected: Boolean,
    focused: Boolean,
    expanded: Boolean,
    focusRequester: FocusRequester? = null,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
    referencePurpleStyle: Boolean = false,
) {
    val shape = RoundedCornerShape(12.dp)
    val backgroundColor by animateColorAsState(
        targetValue = when {
            selected && !focused && referencePurpleStyle -> Color(0xFF8F35C7).copy(alpha = 0.20f)
            selected && !focused -> Color.White.copy(alpha = 0.16f)
            else -> Color.Transparent
        },
        animationSpec = tween(150),
        label = "tvRailSelection",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .clip(shape)
            .background(backgroundColor)
            .onFocusChanged { onFocusChanged(it.isFocused) }
            .clickable(onClick = onClick),
        contentAlignment = if (expanded) Alignment.CenterStart else Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (expanded) 12.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (expanded) 12.dp else 0.dp),
        ) {
            val iconTint = if (referencePurpleStyle) {
                    when {
                        focused -> Color.White
                        selected -> Color(0xFFC06DE5)
                        else -> Color.White.copy(alpha = 0.78f)
                    }
                } else if (focused) {
                    Color(0xFF111216)
                } else {
                    Color.White.copy(alpha = 0.88f)
                }
            if (iconResource != null) {
                Icon(
                    painter = painterResource(iconResource),
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp),
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp),
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandHorizontally(
                    expandFrom = Alignment.Start,
                    animationSpec = tween(220),
                ) +
                    slideInHorizontally(
                        initialOffsetX = { -it / 6 },
                        animationSpec = tween(220),
                    ) +
                    fadeIn(tween(170)),
                exit = shrinkHorizontally(
                    shrinkTowards = Alignment.Start,
                    animationSpec = tween(160),
                ) +
                    slideOutHorizontally(
                        targetOffsetX = { -it / 8 },
                        animationSpec = tween(160),
                    ) +
                    fadeOut(tween(120)),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (referencePurpleStyle) {
                        if (focused || selected) Color.White else Color.White.copy(alpha = 0.84f)
                    } else if (focused) {
                        Color(0xFF111216)
                    } else {
                        Color.White.copy(alpha = 0.94f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ââ Prime-style compact TV navigation ââââââââââââââââââââââââââââââââââââââââ

private data class TvTopNavigationDestination(
    val key: String,
    val label: String,
    val selected: Boolean,
    val route: String? = null,
)

internal fun resolveTvNavigationFocusIndex(
    navHasFocus: Boolean,
    searchFocused: Boolean,
    profileFocused: Boolean,
    destinationHasFocus: Boolean,
    focusedDestinationIndex: Int,
): Int = if (
    navHasFocus &&
    destinationHasFocus &&
    !searchFocused &&
    !profileFocused
) {
    focusedDestinationIndex
} else {
    -1
}

@Composable
private fun TvPrimeTopNav(
    tabs: List<Tab>,
    currentRoute: String?,
    firstTabFocus: FocusRequester,
    contentFocusRequester: FocusRequester,
    contentFocusReceived: Boolean,
    onNavFocusChanged: (Boolean) -> Unit = {},
    onNavFocusGained: () -> Unit = {},
    onDownFocusHandoffRequested: () -> Unit = {},
    onTabSelected: (String) -> Unit,
    onSearchClick: () -> Unit,
    adultTabEnabled: Boolean = false,
    onProfileClick: () -> Unit = {},
    profileAvatarSeed: String = "",
    profileAvatarUrl: String = "",
    showBranding: Boolean = true,
    showMiniPlayer: Boolean = false,
    miniPlayer: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var navHasFocus by remember { mutableStateOf(false) }
    var pendingDownFocusHandoff by remember { mutableStateOf(false) }
    var downFocusAttempt by remember { mutableIntStateOf(0) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var profileActionFocused by remember { mutableStateOf(false) }
    var searchActionFocused by remember { mutableStateOf(false) }
    val clockFormatter = remember {
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
    }
    var clockText by remember {
        mutableStateOf(clockFormatter.format(java.util.Date()))
    }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(clockFormatter) {
        while (true) {
            val millisUntilNextMinute = 60_000L - (System.currentTimeMillis() % 60_000L)
            kotlinx.coroutines.delay(millisUntilNextMinute)
            clockText = clockFormatter.format(java.util.Date())
        }
    }
    LaunchedEffect(
        downFocusAttempt,
        pendingDownFocusHandoff,
        navHasFocus,
        currentRoute,
        contentFocusReceived,
    ) {
        if (!pendingDownFocusHandoff) return@LaunchedEffect
        val screenOwnsDownHandoff =
            currentRoute == Tab.Movies.route ||
                currentRoute == "movie-search" ||
                currentRoute?.startsWith("movie/") == true ||
                currentRoute?.startsWith("tv/") == true
        if (screenOwnsDownHandoff) {
            repeat(12) {
                kotlinx.coroutines.delay(50L)
                if (!pendingDownFocusHandoff || !navHasFocus) {
                    pendingDownFocusHandoff = false
                    return@LaunchedEffect
                }
            }
            pendingDownFocusHandoff = false
            return@LaunchedEffect
        }

        repeat(16) {
            kotlinx.coroutines.delay(160L)
            if (!pendingDownFocusHandoff) return@LaunchedEffect

            // The destination requester is exact. Try it before spatial search,
            // which can otherwise focus a stale row while Movies is returning to top.
            runCatching { contentFocusRequester.requestFocus() }
            kotlinx.coroutines.delay(60L)
            if (currentRoute == Tab.Movies.route && contentFocusReceived) {
                pendingDownFocusHandoff = false
                return@LaunchedEffect
            }
            if (currentRoute != Tab.Movies.route && !navHasFocus) {
                pendingDownFocusHandoff = false
                return@LaunchedEffect
            }

            // Movies must land on its hero, not whichever card happens to be
            // nearest while the lazy list is being reset. Other screens can use
            // spatial search as a fallback when their direct target is unavailable.
            if (currentRoute != Tab.Movies.route) {
                val movedSpatially = runCatching {
                    focusManager.moveFocus(FocusDirection.Down)
                }.getOrDefault(false)
                if (movedSpatially) {
                    kotlinx.coroutines.delay(60L)
                    if (currentRoute != Tab.Movies.route && !navHasFocus) {
                        pendingDownFocusHandoff = false
                        return@LaunchedEffect
                    }
                }
            }
        }
        // A Movies hero may be disabled or unavailable. Preserve navigation to
        // other visible content, but only after the exact target had time to attach.
        if (pendingDownFocusHandoff) {
            runCatching { focusManager.moveFocus(FocusDirection.Down) }
            kotlinx.coroutines.delay(60L)
        }
        pendingDownFocusHandoff = false
    }
    val route = currentRoute.orEmpty()
    val visibleTabs = tabs.filter {
        adultTabEnabled || it.route != Tab.Adult.route
    }
    val destinations = visibleTabs.map { tab ->
        val selected = route == tab.route || when (tab.route) {
            Tab.Movies.route ->
                route == "movie-search" ||
                    route.startsWith("movie/") ||
                    route.startsWith("tv/") ||
                    route.startsWith("catalog/") ||
                    route.startsWith("cloudstream/") ||
                    route.startsWith("cs-") ||
                    route.startsWith("stremio-")
            Tab.Music.route ->
                route.startsWith("music-") ||
                    route.startsWith("spotify-") ||
                    route.startsWith("artist/")
            Tab.Library.route ->
                route.startsWith("library-") ||
                    route.startsWith("collection")
            Tab.Adult.route -> route.startsWith("adult-")
            else -> false
        }
        TvTopNavigationDestination(
            key = tab.route,
            label = tab.label,
            selected = selected,
            route = tab.route,
        )
    }
    val selectedDestinationIndex = destinations.indexOfFirst { it.selected }
    val selectedDestinationKey = destinations.getOrNull(selectedDestinationIndex)?.key
    var focusedDestinationKey by remember { mutableStateOf<String?>(null) }
    val profileFocusRequester = remember { FocusRequester() }
    val searchFocusRequester = remember { FocusRequester() }
    val lastDestinationFocusRequester = remember { FocusRequester() }
    LaunchedEffect(currentRoute, navHasFocus, selectedDestinationKey) {
        if (!navHasFocus) focusedDestinationKey = selectedDestinationKey
    }
    val activeDestinationIndex = destinations.indexOfFirst {
        it.key == (if (navHasFocus) focusedDestinationKey else selectedDestinationKey)
    }.takeIf { it >= 0 }
        ?: selectedDestinationIndex.takeIf { it >= 0 }
        ?: 0
    val focusRequesterIndex = selectedDestinationIndex.takeIf { it >= 0 } ?: 0

    fun selectDestination(destination: TvTopNavigationDestination) {
        focusedDestinationKey = destination.key
        destination.route?.let(onTabSelected)
    }
    Box(
        modifier = modifier
            .tvFocusGroup()
            .onFocusChanged {
                val gainedFocus = it.hasFocus && !navHasFocus
                navHasFocus = it.hasFocus
                onNavFocusChanged(it.hasFocus)
                if (gainedFocus) onNavFocusGained()
                if (!it.hasFocus) pendingDownFocusHandoff = false
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

                if (event.key != Key.DirectionDown) {
                    pendingDownFocusHandoff = false
                }
                when (event.key) {
                    Key.DirectionDown -> {
                        if (!pendingDownFocusHandoff) {
                            pendingDownFocusHandoff = true
                            downFocusAttempt++
                            onDownFocusHandoffRequested()
                        }
                        // Use the bounded handoff below for every route. Compose's
                        // native focus search can crash when this target is not
                        // attached yet (for example, while the Movies hero loads).
                        true
                    }
                    // Nothing focusable above the nav bar â consume Up.
                    Key.DirectionUp -> true
                    else -> false
                }
            },
    ) {
        // Keep profile, compact destinations, and Search together in the top row.
        Box(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                    .padding(horizontal = TvOverscanPadding + 10.dp, vertical = 4.dp),
        ) {
            Row(
                modifier = Modifier.align(Alignment.CenterStart),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showBranding) {
                    val overflowTabs = tabs.filter { it.route == Tab.LocalFiles.route }
                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                            modifier = Modifier
                                .then(
                                    if (overflowTabs.isNotEmpty()) {
                                        Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .focusProperties { down = contentFocusRequester }
                                            .tvFocusBorder(RoundedCornerShape(10.dp), showOutline = false)
                                            .clickable { overflowExpanded = true }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(horizontal = 3.dp, vertical = 2.dp),
                        ) {
                            Image(
                                painter = painterResource(com.streamcloud.app.R.drawable.ic_streamcloud_brand),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(width = 28.dp, height = 24.dp),
                            )
                            Text(
                                text = "Stream",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                            )
                            Text(
                                text = "Cloud",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF9B6BFF),
                            )
                        }
                        if (overflowTabs.isNotEmpty()) {
                            androidx.compose.material3.DropdownMenu(
                                expanded = overflowExpanded,
                                onDismissRequest = { overflowExpanded = false },
                            ) {
                                overflowTabs.forEach { tab ->
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text(tab.label) },
                                        leadingIcon = { Icon(tab.icon, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            onTabSelected(tab.route)
                                        },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .focusRequester(profileFocusRequester)
                            .focusProperties {
                                right = firstTabFocus
                            }
                            .clip(CircleShape)
                            .background(
                                if (profileActionFocused) Color.White.copy(alpha = 0.16f)
                                else Color.Transparent,
                            )
                            .onFocusChanged { profileActionFocused = it.isFocused }
                            .tvFocusBorder(CircleShape, showOutline = false)
                            .clickable(onClick = onProfileClick),
                    ) {
                        when {
                            profileAvatarUrl.isNotBlank() -> AsyncImage(
                                model = profileAvatarUrl,
                                contentDescription = "Choose profile",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            profileAvatarSeed.isNotBlank() -> Image(
                                painter = painterResource(profileAvatarDrawable(profileAvatarSeed)),
                                contentDescription = "Choose profile",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            else -> Icon(
                                MaterialIcons.Filled.AccountCircle,
                                contentDescription = "Choose profile",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                if (showMiniPlayer) {
                    miniPlayer?.invoke()
                }
            }

            if (destinations.isNotEmpty()) {
                BoxWithConstraints(
                    Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .padding(horizontal = 112.dp)
                        .height(40.dp),
                ) {
                    val slotWidth = (maxWidth / destinations.size).coerceAtMost(92.dp)
                    val navRowWidth = slotWidth * destinations.size
                    val navRowOffset = (maxWidth - navRowWidth) / 2
                    val activeTabOffset by animateDpAsState(
                        targetValue = navRowOffset + slotWidth * activeDestinationIndex,
                        animationSpec = tween(durationMillis = 240),
                        label = "tvTopNavigationSelection",
                    )
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .offset(x = activeTabOffset)
                            .width(slotWidth)
                            .height(29.dp)
                            .padding(horizontal = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White),
                    )
                    Row(
                        Modifier
                            .align(Alignment.Center)
                            .width(navRowWidth)
                            .height(38.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        destinations.forEachIndexed { index, destination ->
                            val active = index == activeDestinationIndex
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .then(
                                        if (index == focusRequesterIndex) {
                                            Modifier.focusRequester(firstTabFocus)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .then(
                                        if (index == 0 || index == destinations.lastIndex) {
                                            Modifier.focusProperties {
                                                if (index == 0 && !showBranding) {
                                                    left = profileFocusRequester
                                                }
                                                if (index == destinations.lastIndex) {
                                                    right = searchFocusRequester
                                                }
                                            }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .then(
                                        if (index == destinations.lastIndex) {
                                            Modifier.focusRequester(lastDestinationFocusRequester)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .onFocusChanged { focusState ->
                                        if (focusState.isFocused) {
                                            focusedDestinationKey = destination.key
                                            if (!destination.selected) {
                                                selectDestination(destination)
                                            }
                                        }
                                    }
                                    .clickable { selectDestination(destination) },
                            ) {
                                Text(
                                    text = destination.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) {
                                        FontWeight.SemiBold
                                    } else {
                                        FontWeight.Medium
                                    },
                                    color = if (active) {
                                        Color(0xFF111216)
                                    } else {
                                        Color.White.copy(alpha = 0.9f)
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .focusRequester(searchFocusRequester)
                        .focusProperties { left = lastDestinationFocusRequester }
                        .onFocusChanged { searchActionFocused = it.isFocused }
                        .clip(CircleShape)
                        .background(
                            if (searchActionFocused) Color.White
                            else Color.Transparent,
                        )
                        .tvFocusBorder(CircleShape, showOutline = false)
                        .clickable(onClick = onSearchClick),
                ) {
                    Icon(
                        imageVector = MaterialIcons.Filled.Search,
                        contentDescription = "Search",
                        tint = if (searchActionFocused) {
                            Color(0xFF111216)
                        } else {
                            Color.White.copy(alpha = 0.94f)
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
                if (showBranding) Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(
                            if (profileActionFocused) Color.White.copy(alpha = 0.16f)
                            else Color.Transparent,
                        )
                        .onFocusChanged { profileActionFocused = it.isFocused }
                        .tvFocusBorder(CircleShape, showOutline = false)
                        .clickable(onClick = onProfileClick),
                ) {
                    if (profileAvatarUrl.isNotBlank()) {
                        AsyncImage(
                            model = profileAvatarUrl,
                            contentDescription = "Profile",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (profileAvatarSeed.isNotBlank()) {
                        Image(
                            painter = painterResource(profileAvatarDrawable(profileAvatarSeed)),
                            contentDescription = "Profile",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            MaterialIcons.Filled.AccountCircle,
                            contentDescription = "Profile",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                if (showBranding) Text(
                    text = clockText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }

    }
}

@Composable
private fun TvPeacockTopNav(
    tabs: List<Tab>,
    currentRoute: String?,
    firstTabFocus: FocusRequester,
    searchFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    contentFocusReceived: Boolean,
    onNavFocusChanged: (Boolean) -> Unit,
    onDownFocusHandoffRequested: () -> Unit,
    onTabSelected: (String) -> Unit,
    onSearchClick: () -> Unit,
    adultTabEnabled: Boolean,
    accentColor: Color,
    onProfileClick: () -> Unit,
    profileAvatarSeed: String,
    profileAvatarUrl: String,
    profileName: String,
    modifier: Modifier = Modifier,
) {
    val route = currentRoute.orEmpty()
    val profileContentDescription = profileName
        .takeIf { it.isNotBlank() }
        ?.let { "Choose profile for $it" }
        ?: "Choose profile"
    val destinations = tabs
        .filter { adultTabEnabled || it.route != Tab.Adult.route }
        .map { tab ->
            val selected = route == tab.route || when (tab.route) {
                Tab.Movies.route ->
                    route == "movie-search" ||
                        route.startsWith("movie/") ||
                        route.startsWith("tv/") ||
                        route.startsWith("catalog/") ||
                        route.startsWith("cloudstream/") ||
                        route.startsWith("cs-") ||
                        route.startsWith("stremio-")
                Tab.Music.route ->
                    route.startsWith("music-") ||
                        route.startsWith("spotify-") ||
                        route.startsWith("artist/")
                Tab.Library.route ->
                    route.startsWith("library-") || route.startsWith("collection")
                Tab.Adult.route -> route.startsWith("adult-")
                else -> false
            }
            TvTopNavigationDestination(
                key = tab.route,
                label = tab.label,
                selected = selected,
                route = tab.route,
            )
        }
    val selectedIndex = destinations.indexOfFirst { it.selected }
    val selectedKey = destinations.getOrNull(selectedIndex)?.key
    var navHasFocus by remember { mutableStateOf(false) }
    var focusedDestinationKey by remember { mutableStateOf<String?>(null) }
    var searchFocused by remember { mutableStateOf(false) }
    var profileFocused by remember { mutableStateOf(false) }
    var destinationHasFocus by remember { mutableStateOf(false) }
    var pendingDownFocusHandoff by remember { mutableStateOf(false) }
    var downFocusAttempt by remember { mutableIntStateOf(0) }
    val focusManager = LocalFocusManager.current
    var now by remember { mutableStateOf(java.util.Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000L - (System.currentTimeMillis() % 60_000L))
            now = java.util.Date()
        }
    }
    val firstDestinationFocusRequester = remember { FocusRequester() }
    val profileFocusRequester = remember { FocusRequester() }

    LaunchedEffect(currentRoute, navHasFocus, selectedKey) {
        if (!navHasFocus) {
            focusedDestinationKey = selectedKey
            destinationHasFocus = false
        }
    }

    LaunchedEffect(
        downFocusAttempt,
        pendingDownFocusHandoff,
        navHasFocus,
        currentRoute,
        contentFocusReceived,
    ) {
        if (!pendingDownFocusHandoff) return@LaunchedEffect
        val screenOwnsDownHandoff =
            currentRoute == Tab.Movies.route ||
                currentRoute == "movie-search" ||
                currentRoute?.startsWith("movie/") == true ||
                currentRoute?.startsWith("tv/") == true
        if (screenOwnsDownHandoff) {
            repeat(12) {
                kotlinx.coroutines.delay(50L)
                if (!pendingDownFocusHandoff || !navHasFocus) {
                    pendingDownFocusHandoff = false
                    return@LaunchedEffect
                }
            }
            pendingDownFocusHandoff = false
            return@LaunchedEffect
        }

        repeat(16) {
            kotlinx.coroutines.delay(160L)
            if (!pendingDownFocusHandoff) return@LaunchedEffect
            runCatching { contentFocusRequester.requestFocus() }
            kotlinx.coroutines.delay(60L)
            if (!navHasFocus) {
                pendingDownFocusHandoff = false
                return@LaunchedEffect
            }
            if (contentFocusReceived) {
                val moved = runCatching {
                    focusManager.moveFocus(FocusDirection.Down)
                }.getOrDefault(false)
                if (moved) {
                    pendingDownFocusHandoff = false
                    return@LaunchedEffect
                }
            }
        }
        if (pendingDownFocusHandoff) {
            runCatching { focusManager.moveFocus(FocusDirection.Down) }
            kotlinx.coroutines.delay(60L)
        }
        pendingDownFocusHandoff = false
    }

    fun commitFocusedDestination() {
        destinations
            .firstOrNull { it.key == focusedDestinationKey }
            ?.takeIf { !it.selected }
            ?.route
            ?.let(onTabSelected)
    }

    fun requestDownHandoff() {
        if (pendingDownFocusHandoff) return
        pendingDownFocusHandoff = true
        commitFocusedDestination()
        downFocusAttempt++
        onDownFocusHandoffRequested()
    }

    // The moving highlight indicates the remote's current navigation focus,
    // while the selected route stays marked with the app's accent color.
    val activeDestinationIndex = resolveTvNavigationFocusIndex(
        navHasFocus = navHasFocus,
        searchFocused = searchFocused,
        profileFocused = profileFocused,
        destinationHasFocus = destinationHasFocus,
        focusedDestinationIndex = destinations.indexOfFirst {
            it.key == focusedDestinationKey
        },
    )
    val focusRequesterIndex = selectedIndex.takeIf { it >= 0 } ?: 0

    Box(
        modifier = modifier
            .tvFocusGroup()
            .onFocusChanged {
                navHasFocus = it.hasFocus
                onNavFocusChanged(it.hasFocus)
                if (!it.hasFocus) {
                    destinationHasFocus = false
                    pendingDownFocusHandoff = false
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionDown -> {
                        requestDownHandoff()
                        true
                    }
                    Key.DirectionUp -> true
                    else -> {
                        if (event.key != Key.DirectionDown) {
                            pendingDownFocusHandoff = false
                        }
                        false
                    }
                }
            },
    ) {
        // Laid out as streamcloudYTTV's top row: profile, one glass capsule holding
        // Search and the destinations, then the time and date.
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = TvOverscanPadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Balance the clock on the right so the profile and tab capsule
            // read as one centred group rather than leaning left.
            Spacer(Modifier.width(88.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .focusRequester(profileFocusRequester)
                    .focusProperties { right = searchFocusRequester }
                    .onFocusChanged {
                        profileFocused = it.isFocused
                        if (it.isFocused) {
                            destinationHasFocus = false
                            focusedDestinationKey = null
                        }
                    }
                    .clip(CircleShape)
                    .border(
                        width = if (profileFocused) 2.dp else 0.dp,
                        color = if (profileFocused) accentColor else Color.Transparent,
                        shape = CircleShape,
                    )
                    .clickable(onClick = onProfileClick),
            ) {
                when {
                    profileAvatarUrl.isNotBlank() -> AsyncImage(
                        model = profileAvatarUrl,
                        contentDescription = profileContentDescription,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    profileAvatarSeed.isNotBlank() -> Image(
                        painter = painterResource(profileAvatarDrawable(profileAvatarSeed)),
                        contentDescription = profileContentDescription,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> Icon(
                        MaterialIcons.Filled.AccountCircle,
                        contentDescription = profileContentDescription,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Box(Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .height(40.dp)
                        .tvGlassSurface(RoundedCornerShape(20.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .focusRequester(searchFocusRequester)
                            .focusProperties {
                                left = profileFocusRequester
                                right = firstDestinationFocusRequester
                            }
                            .onFocusChanged {
                                searchFocused = it.isFocused
                                if (it.isFocused) {
                                    destinationHasFocus = false
                                    focusedDestinationKey = null
                                }
                            }
                            .tvGlassPill(focused = searchFocused, chosen = false)
                            .clickable(onClick = onSearchClick),
                    ) {
                        Icon(
                            imageVector = MaterialIcons.Filled.Search,
                            contentDescription = "Search",
                            tint = if (searchFocused) TvGlassDarkText else Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    destinations.forEachIndexed { index, destination ->
                        val active = index == activeDestinationIndex
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(30.dp)
                                .then(
                                    if (index == 0) {
                                        Modifier
                                            .focusRequester(firstDestinationFocusRequester)
                                            .focusProperties { left = searchFocusRequester }
                                    } else {
                                        Modifier
                                    },
                                )
                                .then(
                                    if (index == focusRequesterIndex) {
                                        Modifier.focusRequester(firstTabFocus)
                                    } else {
                                        Modifier
                                    },
                                )
                                .onFocusChanged { focus ->
                                    if (focus.isFocused) {
                                        focusedDestinationKey = destination.key
                                        destinationHasFocus = true
                                    }
                                }
                                .tvGlassPill(focused = active, chosen = destination.selected)
                                .clickable {
                                    focusedDestinationKey = destination.key
                                    destination.route?.let(onTabSelected)
                                }
                                .padding(horizontal = 14.dp),
                        ) {
                            Text(
                                text = destination.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active || destination.selected) {
                                    TvGlassDarkText
                                } else {
                                    Color.White.copy(alpha = 0.94f)
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .tvGlassSurface(RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 3.dp),
            ) {
                val context = LocalContext.current
                Text(
                    text = android.text.format.DateFormat.getTimeFormat(context).format(now),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
                Text(
                    text = java.text.SimpleDateFormat("EEE MMM d", java.util.Locale.getDefault())
                        .format(now),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
    }
}

private val TvGlassDarkText = Color(0xFF14171C)

/**
 * streamcloudYTTV's glass (ui/theme.ts GLASS_FILL and GLASS_EDGE): a see-through white
 * fill lit from above with a fine light edge and no blur. The dark base underneath is
 * ours, so the labels stay readable over bright film artwork.
 */
private fun Modifier.tvGlassSurface(shape: androidx.compose.ui.graphics.Shape): Modifier =
    shadow(6.dp, shape, clip = false)
        .clip(shape)
        .background(Color.Black.copy(alpha = 0.32f))
        .background(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.30f),
                0.5f to Color.White.copy(alpha = 0.12f),
                1f to Color.White.copy(alpha = 0.19f),
            ),
        )
        .border(1.dp, Color.White.copy(alpha = 0.28f), shape)

/** The capsule's pills: focused is white, ringed and 6% larger; the open tab is pale. */
private fun Modifier.tvGlassPill(focused: Boolean, chosen: Boolean): Modifier =
    graphicsLayer {
        scaleX = if (focused) 1.06f else 1f
        scaleY = if (focused) 1.06f else 1f
    }
        .then(
            if (focused) {
                Modifier.border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape).padding(1.5.dp)
            } else {
                Modifier
            },
        )
        .clip(CircleShape)
        .background(
            when {
                focused -> Color.White
                chosen -> Color(0xFFE3E8F1)
                else -> Color.Transparent
            },
        )

@Composable
private fun TvSideNavigationDrawer(
    isOpen: Boolean,
    tabs: List<Tab>,
    currentRoute: String?,
    firstItemFocus: FocusRequester,
    selectedTabColor: Color,
    profileName: String,
    profileAvatarSeed: String,
    profileAvatarUrl: String,
    onProfileClick: () -> Unit,
    onNavFocusChanged: (Boolean) -> Unit,
    onTabSelected: (String) -> Unit,
    onSearchClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(
        visible = isOpen,
        enter = slideInHorizontally(
            initialOffsetX = { -it / 4 },
            animationSpec = tween(170),
        ) + fadeIn(animationSpec = tween(130)),
        exit = slideOutHorizontally(
            targetOffsetX = { -it / 4 },
            animationSpec = tween(140),
        ) + fadeOut(animationSpec = tween(120)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.14f))
                .clickable(onClick = onDismiss)
                .focusable(false),
        ) {
            val shape = RoundedCornerShape(28.dp)
            val mainTabs = tabs.filter { it.route != Tab.Settings.route }
            val firstTab = mainTabs.firstOrNull { it.route == Tab.Movies.route }
                ?: mainTabs.firstOrNull()
            val remainingTabs = mainTabs.filterNot { it.route == firstTab?.route }
            val settingsTab = tabs.firstOrNull { it.route == Tab.Settings.route } ?: Tab.Settings

            Surface(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = TvOverscanPadding, top = TvOverscanPadding, bottom = TvOverscanPadding)
                    .fillMaxHeight(0.9f)
                    .width(282.dp)
                    .tvFocusGroup()
                    .onFocusChanged { onNavFocusChanged(it.hasFocus) },
                shape = shape,
                color = Color(0xCC101B38),
                shadowElevation = 18.dp,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    var profileFocused by remember { mutableStateOf(false) }
                    val profileShape = RoundedCornerShape(22.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(profileShape)
                            .background(
                                if (profileFocused) Color.White.copy(alpha = 0.1f)
                                else Color.Transparent,
                                profileShape,
                            )
                            .onFocusChanged { profileFocused = it.isFocused }
                            .tvFocusBorder(
                                profileShape,
                                borderWidth = 2.dp,
                                color = selectedTabColor,
                                showOutline = false,
                                showFocusFill = false,
                            )
                            .onKeyEvent { event ->
                                event.type == KeyEventType.KeyDown &&
                                    event.key == Key.DirectionUp
                            }
                            .clickable(onClick = onProfileClick)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val avatar = profileAvatarUrl.takeIf { it.isNotBlank() }
                        if (avatar != null) {
                            AsyncImage(
                                model = avatar,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f)),
                            )
                        } else if (profileAvatarSeed.isNotBlank()) {
                            Image(
                                painter = painterResource(profileAvatarDrawable(profileAvatarSeed)),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape),
                            )
                        } else {
                            Icon(
                                imageVector = MaterialIcons.Filled.AccountCircle,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(40.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = profileName.ifBlank { "Profile" },
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(Modifier.height(48.dp))

                    var isFirstRow = true
                    if (firstTab != null) {
                        TvNavRow(
                            icon = firstTab.icon,
                            iconResource = firstTab.navigationIconResource,
                            label = if (firstTab.route == Tab.Movies.route) "Home" else firstTab.label,
                            selected = currentRoute == firstTab.route,
                            selectedColor = selectedTabColor,
                            modifier = Modifier.focusRequester(firstItemFocus),
                            onClick = { onTabSelected(firstTab.route) },
                        )
                        isFirstRow = false
                    }
                    TvNavRow(
                        icon = MaterialIcons.Filled.Search,
                        label = "Search",
                        selected = currentRoute?.contains("search", ignoreCase = true) == true,
                        selectedColor = selectedTabColor,
                        modifier = if (isFirstRow) {
                            Modifier.focusRequester(firstItemFocus)
                        } else {
                            Modifier
                        },
                        onClick = onSearchClick,
                    )
                    remainingTabs.forEach { tab ->
                        TvNavRow(
                            icon = tab.icon,
                            iconResource = tab.navigationIconResource,
                            label = tab.label,
                            selected = currentRoute == tab.route,
                            selectedColor = selectedTabColor,
                            onClick = { onTabSelected(tab.route) },
                        )
                    }
                    TvNavRow(
                        icon = settingsTab.icon,
                        label = settingsTab.label,
                        selected = currentRoute == settingsTab.route,
                        selectedColor = selectedTabColor,
                        trapDown = true,
                        onClick = { onTabSelected(settingsTab.route) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvNavRow(
    icon: ImageVector,
    iconResource: Int? = null,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    trapUp: Boolean = false,
    trapDown: Boolean = false,
    selectedColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val rowShape = CircleShape
    val tint = if (selected) Color.White else Color.White.copy(alpha = 0.84f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(
                when {
                    selected -> selectedColor
                    focused -> Color.White.copy(alpha = 0.1f)
                    else -> Color.Transparent
                },
                rowShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .tvFocusBorder(
                rowShape,
                borderWidth = 2.dp,
                color = selectedColor,
                showOutline = false,
                showFocusFill = false,
            )
            .onPreviewKeyEvent { event ->
                if (
                    event.type == KeyEventType.KeyDown &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .onKeyEvent { event ->
                event.type == KeyEventType.KeyDown && (
                    (trapUp && event.key == Key.DirectionUp) ||
                    (trapDown && event.key == Key.DirectionDown)
                )
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (iconResource != null) {
            Icon(
                painter = painterResource(iconResource),
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(24.dp),
            )
        } else {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(16.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = tint,
        )
    }
}

private fun navJellyWobble(progress: Float): Float =
    if (progress >= 1f) {
        0f
    } else {
        (1.57 * exp(-4.0 * progress) * sin(4.0 * PI * progress)).toFloat()
    }

private fun selectStreamCloudNavTab(
    context: android.content.Context,
    nav: NavHostController,
    route: String,
    isTv: Boolean,
) {
    if (route == Tab.Music.route) {
        val musicActivity = if (isTv) {
            "com.nuvio.tv.MainActivity"
        } else {
            "com.newtube.mobile.ui.meetune.MeeTuneActivity"
        }
        try {
            context.startActivity(
                android.content.Intent().setClassName(
                    context.packageName,
                    musicActivity,
                ),
            )
        } catch (failure: android.content.ActivityNotFoundException) {
            android.util.Log.e("StreamCloud", "MeeTune is not available in this app build.", failure)
            android.widget.Toast.makeText(
                context,
                "MeeTune is not available in this build.",
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
        return
    }
    navigateToTab(nav, route)
}

private fun navigateToTab(nav: NavHostController, route: String) {
    nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun MobileSearchNavButton(
    surfaceColor: Color,
    inactiveColor: Color,
    hazeState: HazeState,
    liquidGlass: Boolean,
    onClick: () -> Unit,
) {
    val hapticView = LocalView.current
    val buttonShape = CircleShape
    Box(
        modifier = Modifier
            .size(60.dp)
            .shadow(6.dp, buttonShape)
            .clip(buttonShape)
            .clickable {
                hapticView.performSystemClickHaptic()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (liquidGlass) {
            Box(
                Modifier
                    .matchParentSize()
                    .hazeEffect(state = hazeState) {
                        blurRadius = 8.dp
                        backgroundColor = Color.Transparent
                    },
            )
        }
        Box(
            Modifier
                .matchParentSize()
                .background(surfaceColor),
        )
        Icon(
            imageVector = MaterialIcons.Filled.Search,
            contentDescription = "Search",
            tint = inactiveColor,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun MobileNavTabScroller(
    tabs: List<Tab>,
    navOrderCsv: String?,
    currentRoute: String?,
    showLabel: Boolean,
    accentColor: Color,
    inactiveColor: Color,
    navPillVPad: androidx.compose.ui.unit.Dp,
    onOpenPlugins: () -> Unit,
    onTabSelected: (String) -> Unit,
) {
    val hapticView = LocalView.current
    val listState = rememberLazyListState()
    val entries = remember(tabs, navOrderCsv) {
        val tabsByRoute = tabs.associateBy { it.route }
        val savedOrder = navOrderCsv
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() && it != Tab.Settings.route }
            ?.distinct()
            .orEmpty()
        val orderedIds = (savedOrder.ifEmpty {
            tabs.filterNot { it.route == Tab.Settings.route }.map { it.route }
        }).toMutableList()
        val orderedEntries = orderedIds.mapNotNull { id ->
            tabsByRoute[id]?.let { MobileNavEntry.Destination(it) }
        }.distinctBy { it.key }.toMutableList()
        val representedKeys = orderedEntries.mapTo(mutableSetOf()) { it.key }
        tabs.filter { it.route != Tab.Settings.route && it.route !in representedKeys }
            .forEach { orderedEntries += MobileNavEntry.Destination(it) }
        tabs.firstOrNull { it.route == Tab.Settings.route }?.let { settingsTab ->
            if (settingsTab.route !in representedKeys) {
                orderedEntries += MobileNavEntry.Destination(settingsTab)
            }
        }
        orderedEntries
    }
    val selectedIndex = entries.indexOfFirst {
        (it as? MobileNavEntry.Destination)?.tab?.route == currentRoute
    }.takeIf { it >= 0 } ?: 0
    val spotlightCenter = remember { Animatable(0f) }
    val spotlightMotion = remember { Animatable(0f) }
    var hasSpotlightCenter by remember { mutableStateOf(false) }
    LaunchedEffect(entries, currentRoute) {
        if (entries.isNotEmpty()) {
            listState.animateScrollToItem(selectedIndex)
            val targetCenter = snapshotFlow {
                listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == selectedIndex }
                    ?.let { it.offset + it.size / 2f }
            }.filterNotNull().first()
            if (hasSpotlightCenter) {
                spotlightMotion.snapTo(0f)
                val motion = launch {
                    spotlightMotion.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 280, easing = LinearEasing),
                    )
                    spotlightMotion.snapTo(0f)
                }
                spotlightCenter.animateTo(
                    targetValue = targetCenter,
                    animationSpec = tween(
                        durationMillis = 280,
                        easing = CubicBezierEasing(1f / 3f, 0f, 2f / 3f, 1f),
                    ),
                )
                motion.join()
            } else {
                spotlightCenter.snapTo(targetCenter)
            }
            hasSpotlightCenter = true
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxVisibleSlots = if (maxWidth >= 280.dp) 4 else 3
        val visibleSlots = entries.size.coerceAtMost(maxVisibleSlots).coerceAtLeast(1)
        val expandedItemWidth = (maxWidth - 8.dp) / visibleSlots
        val spotlightColor =
            if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color.White else accentColor
        LazyRow(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    // The list may draw once before constraints arrive; avoid a zero-radius shader.
                    if (hasSpotlightCenter && size.width > 0f && size.height > 0f) {
                        val motion = spotlightMotion.value
                        val squish = sin(PI.toFloat() * motion)
                        val radiusX = expandedItemWidth.toPx() * 0.65f * (1f + 0.15f * squish)
                        val radiusY = size.height * 0.46f * (1f - 0.15f * squish)
                        if (radiusX > 0f && radiusY > 0f) {
                            val center = Offset(spotlightCenter.value, size.height / 2f)
                            scale(
                                scaleX = 1f,
                                scaleY = radiusY / radiusX,
                                pivot = center,
                            ) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(0x38, 0x31, 0x1A, 0x07, 0x00)
                                            .map { spotlightColor.copy(alpha = it / 255f) },
                                        center = center,
                                        radius = radiusX,
                                    ),
                                    radius = radiusX,
                                    center = center,
                                )
                            }
                        }
                    }
                },
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = navPillVPad),
            userScrollEnabled = entries.size > visibleSlots,
        ) {
            itemsIndexed(
                items = entries,
                key = { _, entry -> entry.key },
            ) { _, entry ->
                when (entry) {
                    is MobileNavEntry.Destination -> {
                        val tab = entry.tab
                        val selected = currentRoute == tab.route
                        if (tab.route == Tab.Settings.route) {
                            ProfileNavItem(
                                selected = selected,
                                showLabel = showLabel,
                                accentColor = accentColor,
                                inactiveColor = inactiveColor,
                                modifier = Modifier.width(expandedItemWidth),
                                onOpenPlugins = onOpenPlugins,
                                onClick = {
                                    hapticView.performSystemClickHaptic()
                                    onTabSelected(tab.route)
                                },
                            )
                        } else {
                            NuvioNavItem(
                                icon = if (selected) tab.icon else tab.outlinedIcon,
                                iconResource = tab.navigationIconResource,
                                label = tab.label,
                                selected = selected,
                                showLabel = showLabel,
                                accentColor = accentColor,
                                inactiveColor = inactiveColor,
                                modifier = Modifier.width(expandedItemWidth),
                                onClick = {
                                    hapticView.performSystemClickHaptic()
                                    onTabSelected(tab.route)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun mobileBottomDockConstraintSet(
    collapsed: Boolean,
    showBottomBar: Boolean,
    showMiniPlayer: Boolean,
): ConstraintSet = ConstraintSet {
    if (showBottomBar) {
        val toolbar = createRefFor("mobileToolbar")
        constrain(toolbar) {
            start.linkTo(parent.start, margin = 16.dp)
            bottom.linkTo(parent.bottom)
            if (collapsed) {
                width = Dimension.value(48.dp)
                height = Dimension.value(48.dp)
            } else {
                end.linkTo(parent.end, margin = 16.dp)
                width = Dimension.fillToConstraints
                height = Dimension.value(76.dp)
            }
        }
        if (showMiniPlayer) {
            val miniPlayer = createRefFor("mobileMiniPlayer")
            constrain(miniPlayer) {
                height = Dimension.value(64.dp)
                width = Dimension.fillToConstraints
                if (collapsed) {
                    start.linkTo(toolbar.start, margin = 40.dp)
                    end.linkTo(parent.end)
                    top.linkTo(toolbar.top)
                    bottom.linkTo(toolbar.bottom)
                } else {
                    start.linkTo(parent.start)
                    end.linkTo(parent.end)
                    bottom.linkTo(toolbar.top, margin = 8.dp)
                }
            }
        }
    } else if (showMiniPlayer) {
        val miniPlayer = createRefFor("mobileMiniPlayer")
        constrain(miniPlayer) {
            start.linkTo(parent.start)
            end.linkTo(parent.end)
            bottom.linkTo(parent.bottom)
            width = Dimension.fillToConstraints
            height = Dimension.value(64.dp)
        }
    }
}

@Composable
private fun LibraryModeBottomSelector(
    selectedMode: String,
    navPillColor: Color,
    movieAccentColor: Color,
    musicAccentColor: Color,
    onSelect: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            Triple("Music", Tab.Music.icon, musicAccentColor),
            Triple("Movies", Tab.Movies.icon, movieAccentColor),
        ).forEachIndexed { index, (label, icon, accentColor) ->
            if (index > 0) Spacer(Modifier.width(10.dp))
            val selected = selectedMode == label
            val shape = RoundedCornerShape(50)
            val contentColor = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface
            Row(
                modifier = Modifier
                    .width(124.dp)
                    .clip(shape)
                    .background(if (selected) accentColor else navPillColor)
                    .border(
                        width = 1.dp,
                        color = if (selected) accentColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                        shape = shape,
                    )
                    .clickable { onSelect(label) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = label,
                    color = contentColor,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun NuvioNavItem(
    icon: ImageVector,
    iconResource: Int? = null,
    label: String,
    selected: Boolean,
    showLabel: Boolean = true,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val iconTint by animateColorAsState(
        targetValue = if (selected) {
            accentColor
        } else {
            inactiveColor
        },
        label = "navIconTint",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            )
            .clip(RoundedCornerShape(50))
            .tvFocusBorder(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        if (iconResource != null) {
            Icon(
                painter = painterResource(iconResource),
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(28.dp),
            )
        } else {
            Icon(
                icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(28.dp),
            )
        }
        if (showLabel) {
            Spacer(Modifier.height(3.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = iconTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ProfileNavItem(
    selected: Boolean,
    showLabel: Boolean,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = Color(0xFFB1B1B7),
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onOpenPlugins: () -> Unit = onClick,
) {
    val context = LocalContext.current
    val sl = remember(context) { ServiceLocator.get(context) }
    val ytAvatar by sl.settings.ytMusicUserAvatar.collectAsState(initial = "")
    val savedDeviceAvatar by sl.settings.googleDeviceAvatar.collectAsState(initial = "")
    val ytCookie by sl.settings.ytMusicCookie.collectAsState(initial = "")
    val ytName by sl.settings.ytMusicUserName.collectAsState(initial = "")
    val ytAccounts by sl.settings.ytMusicAccounts.collectAsState(initial = emptyList())
    val activeYtAccountId by sl.settings.activeYtMusicAccountId.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var showAccountMenu by remember { mutableStateOf(false) }

    // When ytMusicUserAvatar is blank (JS scraping during login didn't capture it),
    // try the YouTube Music account/account_menu API with the stored cookie.
    // Fall back to the device Google
    // account via AccountManager as a last resort.
    var deviceAvatar by remember(savedDeviceAvatar) { mutableStateOf(savedDeviceAvatar) }
    LaunchedEffect(ytAvatar, ytCookie) {
        if (ytAvatar.isNotBlank()) return@LaunchedEffect
        val photoUrl = when {
            ytCookie.isNotBlank() ->
                GoogleAccountHelper.fetchFromYtMusicApi(ytCookie)
                    ?: GoogleAccountHelper.getPhotoUrl(context)
            else ->
                GoogleAccountHelper.getPhotoUrl(context)
        }
        if (!photoUrl.isNullOrBlank()) {
            if (ytCookie.isNotBlank()) {
                // Persist so subsequent launches show the photo instantly
                sl.settings.setYtMusicUserAvatar(photoUrl)
                // ytAvatar will update via DataStore flow â no need to set deviceAvatar
            } else {
                deviceAvatar = photoUrl
                sl.settings.setGoogleDeviceAvatar(photoUrl)
            }
        }
    }
    val avatar = if (ytAvatar.isNotBlank()) ytAvatar else deviceAvatar

    val iconTint by animateColorAsState(
        targetValue = if (selected) accentColor else inactiveColor,
        label = "profileNavIconTint",
    )
    val itemLabel = if (avatar.isNotBlank()) "Profile" else "Settings"

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .tvFocusBorder(RoundedCornerShape(50))
            .clickable { showAccountMenu = true }
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        ProfileAvatarCircle(avatar = avatar, size = 28.dp, tint = iconTint, selected = selected)
        if (showLabel) {
            Spacer(Modifier.height(3.dp))
            Text(
                itemLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = iconTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    if (showAccountMenu) {
        YtMusicAccountSheet(
            userName = ytName,
            avatarUrl = avatar,
            signedIn = ytCookie.isNotBlank(),
            accounts = ytAccounts,
            activeAccountId = activeYtAccountId,
            onDismiss = { showAccountMenu = false },
            onSignIn = {
                showAccountMenu = false
                context.startActivity(
                    android.content.Intent(
                        context,
                        com.streamcloud.app.ui.account.YtMusicLoginActivity::class.java,
                    ),
                )
            },
            onSwitchAccount = {
                showAccountMenu = false
                context.startActivity(
                    android.content.Intent(
                        context,
                        com.streamcloud.app.ui.account.YtMusicLoginActivity::class.java,
                    ),
                )
            },
            onSelectAccount = { accountId ->
                val account = ytAccounts.firstOrNull { it.id == accountId }
                if (account != null &&
                    com.streamcloud.app.ui.account.selectSharedYouTubeAccount(context, account.authUser)
                ) {
                    showAccountMenu = false
                } else {
                    scope.launch {
                        sl.settings.setActiveYtMusicAccount(accountId)
                        showAccountMenu = false
                    }
                }
            },
            onSignOut = {
                if (com.streamcloud.app.ui.account.openSharedYouTubeAccountManager(context)) {
                    showAccountMenu = false
                } else {
                    scope.launch {
                        sl.settings.clearYtMusicAccount()
                        com.streamcloud.app.data.newpipe.NewPipeDownloader.instance.ytMusicCookie = ""
                        runCatching {
                            android.webkit.CookieManager.getInstance().removeAllCookies(null)
                        }
                        showAccountMenu = false
                    }
                }
            },
            onOpenSettings = {
                showAccountMenu = false
                onClick()
            },
            onOpenPlugins = {
                showAccountMenu = false
                onOpenPlugins()
            },
        )
    }
}

@Composable
private fun ProfileAvatarCircle(
    avatar: String,
    size: androidx.compose.ui.unit.Dp,
    tint: Color,
    selected: Boolean = false,
) {
    val context = LocalContext.current
    if (avatar.isNotBlank()) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(avatar)
                .crossfade(true)
                .allowHardware(false)
                .build(),
            contentDescription = "Profile",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape),
        )
    } else {
        Icon(
            if (selected) Icons.Filled.Person else Icons.Outlined.Person,
            contentDescription = "Profile",
            tint = tint,
            modifier = Modifier.size(size),
        )
    }
}

private fun nuvioQualityTag(q: String?): String? {
    if (q.isNullOrBlank()) return null
    val s = q.trim()
    return when {
        s.equals("4K", ignoreCase = true) || s.contains("2160") || s.contains("uhd", ignoreCase = true) -> "4K"
        s.contains("1440") || s.equals("2K", ignoreCase = true) -> "1440p"
        s.contains("1080") || s.equals("fhd", ignoreCase = true) || s.equals("fullhd", ignoreCase = true) -> "1080p"
        s.contains("720")  || s.equals("hd",  ignoreCase = true) -> "720p"
        s.contains("480")  || s.equals("sd",  ignoreCase = true) -> "480p"
        s.contains("360") -> "360p"
        else -> s
    }
}
