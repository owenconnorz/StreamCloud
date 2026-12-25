package com.streamcloud.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.streamcloud.app.ui.icons.AppIcons as Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.streamcloud.app.ui.theme.MoviesThemePicker
import com.streamcloud.app.ui.theme.DynamicThemePaletteStyle
import com.streamcloud.app.ui.theme.normalizeAppColorPaletteId
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamcloud.app.BuildConfig
import com.streamcloud.app.data.AppLogger
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.MovieAudioPreferences
import com.streamcloud.app.data.AndroidAutoPinnedPlaylist
import com.streamcloud.app.data.AndroidAutoPlaylistSource
import com.streamcloud.app.data.AndroidAutoPlaylistPlaybackMode
import com.streamcloud.app.data.AndroidAutoSongPlaybackMode
import com.streamcloud.app.data.AndroidAutoVoiceSearchConflict
import com.streamcloud.app.data.MAX_ANDROID_AUTO_PINNED_PLAYLISTS
import com.streamcloud.app.data.downloads.DownloadCaches
import com.streamcloud.app.data.util.ThumbnailCache
import com.streamcloud.app.data.collections.HomeCollections
import com.streamcloud.app.data.plugins.InstalledPlugin
import com.streamcloud.app.data.stremio.StremioCatalogMeta
import com.streamcloud.app.data.plugins.PinnedCsSection
import com.streamcloud.app.data.plugins.PluginRepository
import com.streamcloud.app.data.plugins.PluginRuntime
import com.streamcloud.app.data.updater.UpdateChecker
import com.streamcloud.app.data.updater.UpdateInfo
import com.streamcloud.app.data.updater.UpdateInstallResult
import com.streamcloud.app.data.updater.UpdateInstaller
import com.streamcloud.app.data.updater.formatReleaseNotes
import com.streamcloud.app.data.ytmusic.YtmPlaylist
import com.streamcloud.app.data.ytmusic.LibraryCache
import com.streamcloud.app.data.ytmusic.YtMusicLibraryRepository
import com.streamcloud.app.audio.car.StreamCloudCarAppService
import com.streamcloud.app.player.SourceLanguageFilter
import com.streamcloud.app.player.SourceQualityFilter
import com.streamcloud.app.ui.theme.tvFocusBorder
import com.streamcloud.app.ui.theme.tvFocusGroup
import com.streamcloud.app.ui.theme.LocalUiFormFactor
import com.streamcloud.app.ui.theme.UiFormFactor
import com.streamcloud.app.ui.theme.SelectedAppPaletteTheme
import kotlinx.coroutines.flow.first
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.streamcloud.app.data.nuvio.NuvioAccountService
import com.streamcloud.app.data.nuvio.NuvioPullResult
import androidx.compose.ui.window.Dialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.streamcloud.app.data.discord.DiscordRpcService
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.material.icons.filled.Dashboard

private val ColourAccount    = Color(0xFF4CAF88)
private val ColourPlayer     = Color(0xFFB49BFF)
private val ColourAi         = Color(0xFFFFD479)
private val ColourContent    = Color(0xFFFF9B5E)
private val ColourPrivacy    = Color(0xFFF2AFBC)
private val ColourStorage    = Color(0xFFA9C96C)
private val ColourSystem     = Color(0xFF8E9CBE)
private val ColourSonos      = Color(0xFF56C8D8)
private val ColourYouTube    = Color(0xFFFF0033)

private enum class SettingsPage {
    SystemUpdate, SystemUpdateDetails, Appearance, Playback, PlayerAudio, MusicSettings, YouTube, Account,
    ListenTogether, WatchParty, Content, Privacy, Adult,
    Storage, BackupRestore, About, Logs, HomeLayout, AndroidAuto
}

private data class TvSettingsNavEntry(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val page: SettingsPage? = null,
    val opensProfiles: Boolean = false,
    val opensPlugins: Boolean = false,
)

private val tvSettingsNavEntries = listOf(
    TvSettingsNavEntry("account", "Account", Icons.Default.Person, SettingsPage.Account),
    TvSettingsNavEntry("profiles", "Profiles", Icons.Default.Group, opensProfiles = true),
    TvSettingsNavEntry("adult", "Adult", Icons.Default.Whatshot, SettingsPage.Adult),
    TvSettingsNavEntry("watch-party", "Watch party", Icons.Default.Group, SettingsPage.WatchParty),
    TvSettingsNavEntry("appearance", "Appearance", Icons.Default.Palette, SettingsPage.Appearance),
    TvSettingsNavEntry("layout", "Layout", Icons.Default.Dashboard, SettingsPage.HomeLayout),
    TvSettingsNavEntry("content", "Content & discovery", Icons.Default.Movie, SettingsPage.Content),
    TvSettingsNavEntry("playback", "Player settings", Icons.Default.PlayArrow, SettingsPage.Playback),
    TvSettingsNavEntry("youtube", "YouTube", Icons.Default.PlayCircle, SettingsPage.YouTube),
    TvSettingsNavEntry("integrations", "Integrations", Icons.Default.Extension, SettingsPage.Account),
    TvSettingsNavEntry("plugins", "Plugins & Addons", Icons.Default.Extension, opensPlugins = true),
    TvSettingsNavEntry("tracking", "Tracking", Icons.Default.History, SettingsPage.Privacy),
    TvSettingsNavEntry("advanced", "Advanced", Icons.Default.Settings, SettingsPage.Storage),
    TvSettingsNavEntry("about", "About", Icons.Default.Info, SettingsPage.About),
)

private data class TvSettingsNavigation(
    val selectedKey: String,
    val onSelect: (TvSettingsNavEntry) -> Unit,
)

private val LocalTvSettingsNavigation = staticCompositionLocalOf<TvSettingsNavigation?> { null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsHubScreen(
    onOpenPlugins: () -> Unit,
    onOpenCollections: () -> Unit = {},
    onSwitchProfile: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onWatchPartyMedia: (com.streamcloud.app.data.watchparty.PartyMedia) -> Unit = {},
    onOpenRedditLogin: () -> Unit = {},
    onOpenPornhubLogin: () -> Unit,
    onOpenXHamsterLogin: () -> Unit,
    onOpenXFreeLogin: () -> Unit,
    onOpenXnxxLogin: () -> Unit = {},
    onSubPageChanged: (Boolean) -> Unit = {},
    backRequest: Int = 0,
    focusRequest: Int = 0,
    tvNavFocusRequester: FocusRequester? = null,
    openSystemUpdateRequest: Int = 0,
    onSystemUpdateRequestHandled: (Int) -> Unit = {},
) {
    val context = LocalContext.current
    val isTv = LocalUiFormFactor.current == UiFormFactor.Tv
    val sl      = remember { ServiceLocator.get(context) }
    val pluginRepo = remember { PluginRepository(context.applicationContext) }
    val scope   = rememberCoroutineScope()
    val localPlaylists by remember {
        com.streamcloud.app.data.library.LibraryDb.get(context.applicationContext)
            .localPlaylists().allPlaylists()
    }.collectAsState(initial = emptyList())


    var backendUrl          by remember { mutableStateOf("") }
    var provider            by remember { mutableStateOf("") }
    var model               by remember { mutableStateOf("") }
    var nsfw                by remember { mutableStateOf(false) }
    var videoQuality        by remember { mutableStateOf("auto") }
    var audioQuality        by remember { mutableStateOf("high") }
    var sourceQualityFilterEnabled by remember { mutableStateOf(false) }
    var sourceQualityFilterQualities by remember {
        mutableStateOf(SourceQualityFilter.defaultSelected)
    }
    var sourceLanguageFilterEnabled by remember { mutableStateOf(false) }
    var sourceLanguageFilterLanguages by remember {
        mutableStateOf(SourceLanguageFilter.defaultSelected)
    }
    var extLinks            by remember { mutableStateOf(true) }
    var autoplay            by remember { mutableStateOf(true) }
    var subs                by remember { mutableStateOf(true) }
    var dlWifi              by remember { mutableStateOf(true) }
    var hfToken             by remember { mutableStateOf("") }
    var dynamicColor        by remember { mutableStateOf(false) }
    var eqEnabled           by remember { mutableStateOf(false) }
    var eqPreset            by remember { mutableStateOf("flat") }
    var bassBoost           by remember { mutableStateOf(false) }
    var enabledCollections  by remember { mutableStateOf<Set<String>>(emptySet()) }
    var themeMode           by remember { mutableStateOf("dark") }
    var colorPalette        by remember { mutableStateOf("modern_blue") }
    var dynamicPaletteStyle by remember { mutableStateOf("dynamic") }
    var dynamicMiniTheme    by remember { mutableStateOf(true) }
    var navLabels           by remember { mutableStateOf(true) }
    var navLiquidGlass      by remember { mutableStateOf(true) }
    var newPlayerDesign     by remember { mutableStateOf(true) }
    var skipSilence         by remember { mutableStateOf(false) }
    var keepScreenOn        by remember { mutableStateOf(false) }
    var persistentQueue     by remember { mutableStateOf(true) }
    var crossfadeDuration   by remember { mutableStateOf("0") }
    var listenHistory       by remember { mutableStateOf(true) }
    var pauseListenHistory  by remember { mutableStateOf(false) }
    var safeSearch          by remember { mutableStateOf(false) }
    var explicitContent     by remember { mutableStateOf(true) }
    var contentLanguage     by remember { mutableStateOf("en") }
    var contentCountry      by remember { mutableStateOf("US") }
    var lyricsSource        by remember { mutableStateOf("lrclib") }
    var syncedLyrics        by remember { mutableStateOf(true) }
    var loudnessNorm        by remember { mutableStateOf(false) }
    var canvasEnabled       by remember { mutableStateOf(false) }
    var ytMusicCanvasEnabled by remember { mutableStateOf(false) }
    var posterStyle         by remember { mutableStateOf("portrait") }
    var pluginsCacheBytes   by remember { mutableStateOf(0L) }
    var smartTrimmer        by remember { mutableStateOf(false) }
    var videoCacheMaxMb     by remember { mutableStateOf("unlimited") }
    var imageCacheMaxMb     by remember { mutableStateOf("unlimited") }
    var posterCacheMaxCount by remember { mutableStateOf("1024") }
    var videoCacheSizeBytes by remember { mutableStateOf(0L) }
    var imageCacheSizeBytes by remember { mutableStateOf(0L) }
    var dlContentSizeBytes  by remember { mutableStateOf(0L) }
    var introDbApiKey       by remember { mutableStateOf("") }
    var subtitleSource      by remember { mutableStateOf("any") }
    var parentalGuideOn     by remember { mutableStateOf(true) }
    var holdToSpeedOn       by remember { mutableStateOf(false) }
    var holdToSpeedVal      by remember { mutableStateOf("2.0") }
    var movieAudioFormats   by remember { mutableStateOf(MovieAudioPreferences.defaultIdsCsv) }
    var showIntroKeyDialog  by remember { mutableStateOf(false) }
    var showSubSourceDialog by remember { mutableStateOf(false) }
    var showHoldSpeedDialog by remember { mutableStateOf(false) }
    var showMovieAudioDialog by remember { mutableStateOf(false) }
    var adultLockEnabled    by remember { mutableStateOf(false) }
    var traktUsername       by remember { mutableStateOf("") }
    var traktClientId       by remember { mutableStateOf("") }
    var simklToken          by remember { mutableStateOf("") }
    var simklClientId       by remember { mutableStateOf("") }
    var showTraktDialog     by remember { mutableStateOf(false) }
    var showSimklDialog     by remember { mutableStateOf(false) }
    var showDiscordDialog   by remember { mutableStateOf(false) }

    var discordToken          by remember { mutableStateOf("") }
    var discordRpcEnabled     by remember { mutableStateOf(false) }
    var discordAppName        by remember { mutableStateOf("StreamCloud") }
    var discordShowTitle      by remember { mutableStateOf(true) }
    var discordShowArtist     by remember { mutableStateOf(true) }
    var discordShowTimestamps  by remember { mutableStateOf(true) }
    var discordTsMode         by remember { mutableStateOf("elapsed") }
    var discordShowArt        by remember { mutableStateOf(true) }
    var discordClearPause     by remember { mutableStateOf(false) }
    var discordShowButton     by remember { mutableStateOf(false) }
    var discordActType        by remember { mutableStateOf("2") }

    val discordLoginLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        // Refresh token from DataStore after the WebView login activity closes.
        scope.launch {
            discordToken = sl.settings.discordToken.first()
        }
    }


    var showQualityVideoDialog  by remember { mutableStateOf(false) }
    var showQualityAudioDialog  by remember { mutableStateOf(false) }
    var showEqDialog            by remember { mutableStateOf(false) }
    var showCollectionsDialog   by remember { mutableStateOf(false) }
    var showNavOrderDialog      by remember { mutableStateOf(false) }
    var showAboutDialog         by remember { mutableStateOf(false) }
    var showOpenSourceLicensesDialog by remember { mutableStateOf(false) }
    var showAiDialog            by remember { mutableStateOf(false) }
    var showBackendDialog       by remember { mutableStateOf(false) }
    var showCrossfadeDialog     by remember { mutableStateOf(false) }
    var showLanguageDialog      by remember { mutableStateOf(false) }
    var showCountryDialog       by remember { mutableStateOf(false) }
    var showLyricsSourceDialog  by remember { mutableStateOf(false) }
    var showVideoCachePicker  by remember { mutableStateOf(false) }
    var showImageCachePicker  by remember { mutableStateOf(false) }
    var showPosterCachePicker by remember { mutableStateOf(false) }
    var showAutoDestinationDialog by remember { mutableStateOf(false) }

    var seekIncrement          by remember { mutableStateOf("10") }
    var defaultSpeed           by remember { mutableStateOf("1.0") }
    var preferredAudioLang     by remember { mutableStateOf("en") }
    var preferredSubtitleLang  by remember { mutableStateOf("en") }
    var hwDecoding             by remember { mutableStateOf(true) }
    var decoderFallback        by remember { mutableStateOf(true) }
    var tunneledPlayback       by remember { mutableStateOf(false) }
    var matchDisplayFrameRate  by remember { mutableStateOf(false) }
    var pipEnabled             by remember { mutableStateOf(true) }
    var gestureVolume          by remember { mutableStateOf(true) }
    var gestureBrightness      by remember { mutableStateOf(true) }
    var resumePlayback         by remember { mutableStateOf(true) }
    var autoplayBestStream     by remember { mutableStateOf(false) }
    var autoplayFastestFirst   by remember { mutableStateOf(true) }
    var androidAutoVisibleSections by remember { mutableStateOf<List<String>>(emptyList()) }
    var androidAutoSectionOrder by remember {
        mutableStateOf(listOf(
            "playlists", "artists", "albums", "liked_songs", "songs",
            "home", "recently_played", "on_repeat", "downloads",
        ))
    }
    var androidAutoQuickAddDestination by remember { mutableStateOf("") }
    var androidAutoShowYoutubeSuggestions by remember { mutableStateOf(true) }
    var androidAutoSongsSearchLimit by remember { mutableStateOf("75") }
    var androidAutoPinnedPlaylists by remember { mutableStateOf<List<AndroidAutoPinnedPlaylist>>(emptyList()) }
    var androidAutoPlaylistPlaybackMode by remember {
        mutableStateOf(AndroidAutoPlaylistPlaybackMode.IN_ORDER)
    }
    var androidAutoSongPlaybackMode by remember {
        mutableStateOf(AndroidAutoSongPlaybackMode.QUEUE)
    }
    var androidAutoVoiceSearchConflict by remember {
        mutableStateOf(AndroidAutoVoiceSearchConflict.PREFER_SONG)
    }
    var showSeekDialog         by remember { mutableStateOf(false) }
    var showDefaultSpeedDialog by remember { mutableStateOf(false) }
    var showAudioLangDialog    by remember { mutableStateOf(false) }
    var showSubtitleLangDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        backendUrl          = sl.settings.backendUrl.first()
        provider            = sl.settings.aiProvider.first()
        model               = sl.settings.aiModel.first()
        nsfw                = sl.settings.nsfwEnabled.first()
        videoQuality        = sl.settings.videoQuality.first()
        audioQuality        = sl.settings.audioQuality.first()
        sourceQualityFilterEnabled = sl.settings.sourceQualityFilterEnabled.first()
        sourceQualityFilterQualities = sl.settings.sourceQualityFilterQualities.first()
        sourceLanguageFilterEnabled = sl.settings.sourceLanguageFilterEnabled.first()
        sourceLanguageFilterLanguages = sl.settings.sourceLanguageFilterLanguages.first()
        extLinks            = sl.settings.externalLinksInBrowser.first()
        autoplay            = sl.settings.autoplayNext.first()
        subs                = sl.settings.subtitlesEnabled.first()
        dlWifi              = sl.settings.downloadOverWifiOnly.first()
        hfToken             = sl.settings.hfToken.first()
        dynamicColor        = sl.settings.dynamicColor.first()
        eqEnabled           = sl.settings.eqEnabled.first()
        eqPreset            = sl.settings.eqPreset.first()
        bassBoost           = sl.settings.bassBoost.first()
        themeMode           = sl.settings.theme.first()
        colorPalette        = normalizeAppColorPaletteId(sl.settings.colorPalette.first())
        dynamicPaletteStyle = DynamicThemePaletteStyle.fromId(
            sl.settings.dynamicThemePaletteStyle.first(),
        ).id
        dynamicMiniTheme    = sl.settings.dynamicMiniPlayerTheme.first()
        navLabels           = sl.settings.navLabels.first()
        navLiquidGlass      = sl.settings.navLiquidGlass.first()
        newPlayerDesign     = sl.settings.newPlayerDesign.first()
        skipSilence         = sl.settings.skipSilence.first()
        keepScreenOn        = sl.settings.keepScreenOn.first()
        persistentQueue     = sl.settings.persistentQueue.first()
        crossfadeDuration   = sl.settings.crossfadeDuration.first()
        listenHistory       = sl.settings.listenHistoryEnabled.first()
        pauseListenHistory  = sl.settings.pauseListenHistory.first()
        lyricsSource        = sl.settings.lyricsSource.first()
        syncedLyrics        = sl.settings.syncedLyrics.first()
        loudnessNorm        = sl.settings.loudnessNormalization.first()
        canvasEnabled       = sl.settings.canvasEnabled.first()
        ytMusicCanvasEnabled = sl.settings.ytMusicCanvasEnabled.first()
        posterStyle         = sl.settings.posterStyle.first()
        safeSearch          = sl.settings.safeSearch.first()
        explicitContent     = sl.settings.explicitContent.first()
        contentLanguage     = sl.settings.contentLanguage.first()
        contentCountry      = sl.settings.contentCountry.first()
        val csv = sl.settings.homeCollectionsCsv.first()
        enabledCollections  = when {
            csv == "_none_"     -> emptySet()
            csv.isNullOrBlank() -> HomeCollections.ALL.filter { it.defaultEnabled }.map { it.id }.toSet()
            else                -> csv.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
        }
        pluginsCacheBytes   = pluginRepo.pluginsCacheSize()
        smartTrimmer        = sl.settings.smartTrimmer.first()
        videoCacheMaxMb     = sl.settings.videoCacheMaxMb.first()
        imageCacheMaxMb     = sl.settings.imageCacheMaxMb.first()
        posterCacheMaxCount = sl.settings.posterCacheMaxCount.first()
        introDbApiKey       = sl.settings.introDbApiKey.first()
        subtitleSource      = sl.settings.subtitleSource.first()
        parentalGuideOn     = sl.settings.parentalGuideEnabled.first()
        holdToSpeedOn       = sl.settings.holdToSpeedEnabled.first()
        holdToSpeedVal      = sl.settings.holdToSpeedValue.first()
        movieAudioFormats   = sl.settings.movieAudioFormats.first()
        adultLockEnabled    = sl.settings.adultLockEnabled.first()
        traktUsername       = sl.settings.traktUsername.first()
        traktClientId       = sl.settings.traktClientId.first()
        simklToken          = sl.settings.simklAccessToken.first()
        simklClientId       = sl.settings.simklClientId.first()
        discordToken        = sl.settings.discordToken.first()
        discordRpcEnabled   = sl.settings.discordRpcEnabled.first()
        discordAppName      = sl.settings.discordRpcAppName.first()
        discordShowTitle    = sl.settings.discordRpcShowTitle.first()
        discordShowArtist   = sl.settings.discordRpcShowArtist.first()
        discordShowTimestamps = sl.settings.discordRpcShowTimestamps.first()
        discordTsMode       = sl.settings.discordRpcTsMode.first()
        discordShowArt      = sl.settings.discordRpcShowArt.first()
        discordClearPause   = sl.settings.discordRpcClearPause.first()
        discordShowButton   = sl.settings.discordRpcShowButton.first()
        discordActType        = sl.settings.discordRpcActType.first()
        seekIncrement         = sl.settings.seekIncrementSeconds.first()
        defaultSpeed          = sl.settings.defaultPlaybackSpeed.first()
        preferredAudioLang    = sl.settings.preferredAudioLang.first()
        preferredSubtitleLang = sl.settings.preferredSubtitleLang.first()
        hwDecoding            = sl.settings.hardwareDecodingEnabled.first()
        decoderFallback       = sl.settings.decoderFallbackEnabled.first()
        tunneledPlayback      = sl.settings.tunneledPlaybackEnabled.first()
        matchDisplayFrameRate = sl.settings.matchDisplayFrameRateEnabled.first()
        pipEnabled            = sl.settings.pipEnabled.first()
        gestureVolume         = sl.settings.gestureVolumeEnabled.first()
        gestureBrightness     = sl.settings.gestureBrightnessEnabled.first()
        resumePlayback        = sl.settings.resumePlayback.first()
        autoplayBestStream    = sl.settings.autoplayBestStream.first()
        autoplayFastestFirst  = sl.settings.autoplayFastestFirst.first()
        androidAutoVisibleSections = sl.settings.androidAutoVisibleSections.first()
        androidAutoSectionOrder = sl.settings.androidAutoSectionOrder.first()
        androidAutoQuickAddDestination = sl.settings.androidAutoQuickAddDestination.first()
        androidAutoShowYoutubeSuggestions = sl.settings.androidAutoShowYoutubeSuggestions.first()
        androidAutoSongsSearchLimit = sl.settings.androidAutoSongsSearchLimit.first()
        androidAutoPinnedPlaylists = sl.settings.androidAutoPinnedPlaylists.first()
        androidAutoPlaylistPlaybackMode = sl.settings.androidAutoPlaylistPlaybackMode.first()
        androidAutoSongPlaybackMode = sl.settings.androidAutoSongPlaybackMode.first()
        androidAutoVoiceSearchConflict = sl.settings.androidAutoVoiceSearchConflict.first()
    }


    val discordRpcStatus by DiscordRpcService.status.collectAsState()
    val discordRpcError  by DiscordRpcService.errorMessage.collectAsState()

    var currentPage by remember(isTv) {
        mutableStateOf(if (isTv) SettingsPage.Account else null)
    }
    var handledSystemUpdateRequest by remember { mutableStateOf(0) }
    var tvSelectedNavKey by remember(isTv) { mutableStateOf("account") }
    var handledBackRequest by remember { mutableStateOf(backRequest) }

    fun returnFromSettingsPage() {
        currentPage = when {
            currentPage == SettingsPage.SystemUpdateDetails && !isTv -> SettingsPage.SystemUpdate
            isTv -> SettingsPage.Account
            else -> null
        }
    }
    LaunchedEffect(openSystemUpdateRequest) {
        if (openSystemUpdateRequest == 0) {
            handledSystemUpdateRequest = 0
        } else if (openSystemUpdateRequest != handledSystemUpdateRequest) {
            handledSystemUpdateRequest = openSystemUpdateRequest
            currentPage = if (isTv) SettingsPage.SystemUpdate else SettingsPage.SystemUpdateDetails
            if (isTv) tvSelectedNavKey = "about"
            onSystemUpdateRequestHandled(openSystemUpdateRequest)
        }
    }
    BackHandler(
        enabled = currentPage != null && (!isTv || currentPage != SettingsPage.Account),
    ) {
        returnFromSettingsPage()
    }
    LaunchedEffect(currentPage) {
        onSubPageChanged(currentPage != null && (!isTv || currentPage != SettingsPage.Account))
    }
    LaunchedEffect(currentPage, isTv) {
        if (!isTv || currentPage == null) return@LaunchedEffect
        if (currentPage == SettingsPage.Account && tvSelectedNavKey in setOf("integrations", "plugins")) {
            return@LaunchedEffect
        }
        tvSettingsNavEntries.firstOrNull { it.page == currentPage && !it.opensProfiles }
            ?.let { tvSelectedNavKey = it.key }
    }
    LaunchedEffect(currentPage, focusRequest) {
        if (!isTv || currentPage != null || tvNavFocusRequester == null) return@LaunchedEffect
        repeat(10) {
            val focused = runCatching {
                tvNavFocusRequester.requestFocus()
                true
            }.getOrDefault(false)
            if (focused) return@LaunchedEffect
            delay(100)
        }
    }
    LaunchedEffect(backRequest) {
        if (backRequest != handledBackRequest) {
            handledBackRequest = backRequest
            returnFromSettingsPage()
        }
    }


    CompositionLocalProvider(
        LocalTvSettingsNavigation provides TvSettingsNavigation(
            selectedKey = tvSelectedNavKey,
            onSelect = { entry ->
                tvSelectedNavKey = entry.key
                if (entry.opensProfiles) {
                    onSwitchProfile()
                } else if (entry.opensPlugins) {
                    onOpenPlugins()
                } else {
                    entry.page?.let { destination ->
                        currentPage = destination
                    }
                }
            },
        ),
    ) {
        AnimatedContent(
            targetState = currentPage,
            transitionSpec = {
                if (targetState != null) {
                    slideInHorizontally { it } togetherWith slideOutHorizontally { -it }
                } else {
                    slideInHorizontally { -it } togetherWith slideOutHorizontally { it }
                }
            },
            label = "settings_page",
        ) { page ->
        when (page) {


            null -> SettingsHubList(
                onNavigate          = { page ->
                    currentPage = page
                },
                onOpenPlugins       = onOpenPlugins,
                onOpenCollections   = onOpenCollections,
                onSwitchProfile     = onSwitchProfile,
                onOpenDownloads     = onOpenDownloads,
                tvNavFocusRequester = tvNavFocusRequester,
            )

            SettingsPage.Playback -> SubPageScaffold(
                title = "Player settings",
                onBack = { currentPage = null },
            ) {
                SettingsGroup {
                    SubSectionLabel("Playback defaults")
                    SettingNav(
                        icon = Icons.Default.HighQuality, tint = ColourPlayer,
                        title = "Default video quality",
                        value = videoQuality.replaceFirstChar { it.uppercase() } +
                            if (videoQuality.matches(Regex("\\d+"))) "p" else "",
                        onClick = { showQualityVideoDialog = true },
                    )
                    SettingDivider()
                    SubSectionLabel("Source filters")
                    SourceQualityFilterSettings(
                        enabled = sourceQualityFilterEnabled,
                        selected = sourceQualityFilterQualities,
                        onEnabledChange = { enabled ->
                            sourceQualityFilterEnabled = enabled
                            scope.launch { sl.settings.setSourceQualityFilterEnabled(enabled) }
                        },
                        onSelectedChange = { selected ->
                            sourceQualityFilterQualities = selected
                            scope.launch { sl.settings.setSourceQualityFilterQualities(selected) }
                        },
                    )
                    SettingDivider()
                    SourceLanguageFilterSettings(
                        enabled = sourceLanguageFilterEnabled,
                        selected = sourceLanguageFilterLanguages,
                        onEnabledChange = { enabled ->
                            sourceLanguageFilterEnabled = enabled
                            scope.launch { sl.settings.setSourceLanguageFilterEnabled(enabled) }
                        },
                        onSelectedChange = { selected ->
                            sourceLanguageFilterLanguages = selected
                            scope.launch { sl.settings.setSourceLanguageFilterLanguages(selected) }
                        },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.PlayCircle, tint = ColourPlayer,
                        title = "Autoplay next",
                        subtitle = "Continue with the next song or episode automatically",
                        checked = autoplay,
                        onChange = { autoplay = it; scope.launch { sl.settings.setAutoplayNext(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.BrightnessHigh, tint = ColourPlayer,
                        title = "Keep screen on",
                        subtitle = "Prevent the display from turning off while playing",
                        checked = keepScreenOn,
                        onChange = { keepScreenOn = it; scope.launch { sl.settings.setKeepScreenOn(it) } },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Video player")
                    SettingNav(
                        icon = Icons.Default.FastForward, tint = ColourPlayer,
                        title = "Seek increment",
                        value = "${seekIncrement}s",
                        onClick = { showSeekDialog = true },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.Speed, tint = ColourPlayer,
                        title = "Default playback speed",
                        value = "${defaultSpeed}×",
                        onClick = { showDefaultSpeedDialog = true },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Restore, tint = ColourPlayer,
                        title = "Resume from last position",
                        checked = resumePlayback,
                        onChange = { resumePlayback = it; scope.launch { sl.settings.setResumePlayback(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Bolt, tint = ColourPlayer,
                        title = "Hardware video decoding",
                        checked = hwDecoding,
                        onChange = { hwDecoding = it; scope.launch { sl.settings.setHardwareDecodingEnabled(it) } },
                    )
                    if (!isTv) {
                        SettingDivider()
                        SettingToggle(
                            icon = Icons.Default.FitScreen, tint = ColourPlayer,
                            title = "Picture in Picture",
                            checked = pipEnabled,
                            onChange = { pipEnabled = it; scope.launch { sl.settings.setPipEnabled(it) } },
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Advanced playback")
                    SettingToggle(
                        icon = Icons.Default.Bolt, tint = ColourPlayer,
                        title = "Decoder fallback",
                        subtitle = "Let ExoPlayer retry with another available decoder if playback fails",
                        checked = decoderFallback,
                        onChange = {
                            decoderFallback = it
                            scope.launch { sl.settings.setDecoderFallbackEnabled(it) }
                        },
                    )
                    if (isTv) {
                        SettingDivider()
                        SettingToggle(
                            icon = Icons.Default.LiveTv, tint = ColourPlayer,
                            title = "Match display refresh rate",
                            subtitle = "Match video to a supported refresh-rate multiple, up to 5×",
                            checked = matchDisplayFrameRate,
                            onChange = {
                                matchDisplayFrameRate = it
                                scope.launch { sl.settings.setMatchDisplayFrameRateEnabled(it) }
                            },
                        )
                        SettingDivider()
                        SettingToggle(
                            icon = Icons.Default.LiveTv, tint = ColourPlayer,
                            title = "Tunneled playback",
                            subtitle = "Use the TV’s low-level audio/video path; turn off if playback glitches",
                            checked = tunneledPlayback,
                            onChange = {
                                tunneledPlayback = it
                                scope.launch { sl.settings.setTunneledPlaybackEnabled(it) }
                            },
                        )
                    }
                }
                if (!isTv) {
                    Spacer(Modifier.height(16.dp))
                    SettingsGroup {
                        SubSectionLabel("Gestures")
                        SettingToggle(
                            icon = Icons.Default.VolumeUp, tint = ColourPlayer,
                            title = "Volume gesture",
                            subtitle = "Swipe up or down on the left side of the player",
                            checked = gestureVolume,
                            onChange = { gestureVolume = it; scope.launch { sl.settings.setGestureVolumeEnabled(it) } },
                        )
                        SettingDivider()
                        SettingToggle(
                            icon = Icons.Default.Brightness6, tint = ColourPlayer,
                            title = "Brightness gesture",
                            subtitle = "Swipe up or down on the right side of the player",
                            checked = gestureBrightness,
                            onChange = { gestureBrightness = it; scope.launch { sl.settings.setGestureBrightnessEnabled(it) } },
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Track preferences")
                    SettingNav(
                        icon = Icons.Default.Language, tint = ColourPlayer,
                        title = "Preferred audio language",
                        value = langDisplayName(preferredAudioLang),
                        onClick = { showAudioLangDialog = true },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.Subtitles, tint = ColourPlayer,
                        title = "Preferred subtitle language",
                        value = langDisplayName(preferredSubtitleLang),
                        onClick = { showSubtitleLangDialog = true },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Movies & TV")
                    SettingNav(
                        icon = Icons.Default.Translate, tint = ColourPlayer,
                        title = "Content language",
                        subtitle = "Preferred language for movie and show metadata",
                        value = contentLanguage.uppercase(),
                        onClick = { showLanguageDialog = true },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.Public, tint = ColourPlayer,
                        title = "Content country",
                        subtitle = "Region used for movie availability and metadata",
                        value = contentCountry.uppercase(),
                        onClick = { showCountryDialog = true },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Subtitles, tint = ColourPlayer,
                        title = "Subtitles",
                        subtitle = "Show subtitles when available",
                        checked = subs,
                        onChange = { subs = it; scope.launch { sl.settings.setSubtitlesEnabled(it) } },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.Subtitles, tint = ColourPlayer,
                        title = "Subtitle source preference",
                        value = when (subtitleSource) {
                            "internal" -> "Internal only"
                            "external" -> "External only"
                            else -> "Any"
                        },
                        onClick = { showSubSourceDialog = true },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Movie metadata & safety")
                    SettingNav(
                        icon = Icons.Default.Speed, tint = ColourPlayer,
                        title = "IntroDB API key",
                        subtitle = if (introDbApiKey.isBlank()) "Optional — increases rate limits" else "Key saved",
                        onClick = { showIntroKeyDialog = true },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.VisibilityOff, tint = ColourPlayer,
                        title = "Parental guide overlay",
                        subtitle = "Show content warnings for ~6 s at video start",
                        checked = parentalGuideOn,
                        onChange = { parentalGuideOn = it; scope.launch { sl.settings.setParentalGuideEnabled(it) } },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Movie playback")
                    SettingToggle(
                        icon = Icons.Default.Speed, tint = ColourPlayer,
                        title = "Hold-to-Speed",
                        subtitle = "Hold a button in the player to temporarily boost speed",
                        checked = holdToSpeedOn,
                        onChange = { holdToSpeedOn = it; scope.launch { sl.settings.setHoldToSpeedEnabled(it) } },
                    )
                    if (holdToSpeedOn) {
                        SettingDivider()
                        SettingNav(
                            icon = Icons.Default.Speed, tint = ColourPlayer,
                            title = "Hold speed",
                            value = "${holdToSpeedVal}x",
                            onClick = { showHoldSpeedDialog = true },
                        )
                    }
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.VolumeUp, tint = ColourPlayer,
                        title = "Preferred Dolby audio",
                        subtitle = "Prefer Dolby tracks when a movie provides them",
                        value = MovieAudioPreferences.summary(movieAudioFormats),
                        onClick = { showMovieAudioDialog = true },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Movie appearance")
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
                    ) {
                        Text(
                            "Poster style",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf("portrait" to "Portrait", "landscape" to "Landscape", "auto" to "Auto")
                                .forEach { (id, label) ->
                                    FilterChip(
                                        selected = posterStyle == id,
                                        onClick = {
                                            posterStyle = id
                                            scope.launch { sl.settings.setPosterStyle(id) }
                                        },
                                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                    )
                                }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Stream providers")
                    ProviderPriorityContent()
                }
            }

            SettingsPage.YouTube -> {
                val startPage by sl.settings.youtubeStartPage.collectAsState(initial = "Home")
                val searchFilter by sl.settings.youtubeSearchFilter.collectAsState(initial = "Videos")
                val feedPreviews by sl.settings.youtubeFeedPreviews.collectAsState(initial = true)
                val saveSearchHistory by sl.settings.youtubeSaveSearchHistory.collectAsState(initial = true)
                val playbackSpeed by sl.settings.youtubePlaybackSpeed.collectAsState(initial = "1.0")
                val youtubeSearchHistory by sl.settings.youtubeSearchHistory.collectAsState(initial = emptyList())
                var showClearHistoryDialog by remember { mutableStateOf(false) }
                val selectedStartPage = startPage.takeIf {
                    !isTv || it in setOf("Home", "Subs")
                } ?: "Home"

                SubPageScaffold(
                    title = "YouTube",
                    onBack = { currentPage = null },
                ) {
                    SettingsGroup {
                        SubSectionLabel("Feed")
                        YouTubePreferencePicker(
                            title = "Start page",
                            subtitle = "Choose the first YouTube tab shown when it opens",
                            value = selectedStartPage,
                            label = when (selectedStartPage) {
                                "Subs" -> "Subscriptions"
                                else -> selectedStartPage
                            },
                            options = if (isTv) {
                                listOf("Home" to "Home", "Subs" to "Subscriptions")
                            } else {
                                listOf(
                                    "Home" to "Home",
                                    "Subs" to "Subscriptions",
                                    "Shorts" to "Shorts",
                                    "You" to "You",
                                )
                            },
                            onSelect = { selected ->
                                scope.launch { sl.settings.setYouTubeStartPage(selected) }
                            },
                        )
                        if (!isTv) {
                            SettingDivider()
                            SettingToggle(
                                icon = Icons.Default.PlayCircle,
                                tint = ColourYouTube,
                                title = "Autoplay feed previews",
                                subtitle = "Play muted video previews as you browse the feed",
                                checked = feedPreviews,
                                onChange = { enabled ->
                                    scope.launch { sl.settings.setYouTubeFeedPreviews(enabled) }
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    SettingsGroup {
                        SubSectionLabel("Playback")
                        YouTubePreferencePicker(
                            title = "Default playback speed",
                            subtitle = "New YouTube videos start at this speed",
                            value = playbackSpeed,
                            label = if (playbackSpeed == "1.0") "Normal" else "${playbackSpeed}x",
                            options = listOf(
                                "0.5" to "0.5x",
                                "0.75" to "0.75x",
                                "1.0" to "Normal",
                                "1.25" to "1.25x",
                                "1.5" to "1.5x",
                                "1.75" to "1.75x",
                                "2.0" to "2x",
                            ),
                            icon = Icons.Default.Speed,
                            onSelect = { selected ->
                                scope.launch { sl.settings.setYouTubePlaybackSpeed(selected) }
                            },
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    SettingsGroup {
                        SubSectionLabel("Search and privacy")
                        YouTubePreferencePicker(
                            title = "Default search filter",
                            subtitle = "Choose the quick filter selected when search opens",
                            value = searchFilter,
                            label = searchFilter,
                            options = listOf(
                                "All" to "All",
                                "Videos" to "Videos",
                                "Channels" to "Channels",
                                "Playlists" to "Playlists",
                                "Movies" to "Movies",
                                "Shorts" to "Shorts",
                                "Live" to "Live",
                                "Recently uploaded" to "Recently uploaded",
                            ),
                            icon = Icons.Default.Search,
                            onSelect = { selected ->
                                scope.launch { sl.settings.setYouTubeSearchFilter(selected) }
                            },
                        )
                        SettingDivider()
                        SettingToggle(
                            icon = Icons.Default.History,
                            tint = ColourYouTube,
                            title = "Save search history",
                            subtitle = "Use recent YouTube searches as suggestions",
                            checked = saveSearchHistory,
                            onChange = { enabled ->
                                scope.launch { sl.settings.setYouTubeSaveSearchHistory(enabled) }
                            },
                        )
                        SettingDivider()
                        SettingNav(
                            icon = Icons.Default.DeleteSweep,
                            tint = ColourYouTube,
                            title = "Clear search history",
                            subtitle = "Remove saved YouTube search suggestions",
                            value = if (youtubeSearchHistory.size == 1) "1 search" else "${youtubeSearchHistory.size} searches",
                            onClick = { if (youtubeSearchHistory.isNotEmpty()) showClearHistoryDialog = true },
                        )
                    }
                }

                if (showClearHistoryDialog) {
                    AlertDialog(
                        onDismissRequest = { showClearHistoryDialog = false },
                        title = { Text("Clear YouTube search history?") },
                        text = { Text("Saved YouTube search suggestions will be removed from this device.") },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    showClearHistoryDialog = false
                                    scope.launch { sl.settings.clearYouTubeSearchHistory() }
                                },
                            ) { Text("Clear history") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showClearHistoryDialog = false }) { Text("Cancel") }
                        },
                    )
                }
            }

            SettingsPage.MusicSettings -> SubPageScaffold(
                title = "Music settings",
                onBack = { currentPage = null },
            ) {
                SettingsGroup {
                    SubSectionLabel("Audio")
                    SettingNav(
                        icon = Icons.Default.GraphicEq, tint = ColourPlayer,
                        title = "Audio quality",
                        value = audioQuality.replaceFirstChar { it.uppercase() },
                        onClick = { showQualityAudioDialog = true },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.VolumeOff, tint = ColourPlayer,
                        title = "Skip silence",
                        subtitle = "Automatically skip silent parts in tracks",
                        checked = skipSilence,
                        onChange = { skipSilence = it; scope.launch { sl.settings.setSkipSilence(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.QueueMusic, tint = ColourPlayer,
                        title = "Persistent queue",
                        subtitle = "Restore your queue when you reopen the app",
                        checked = persistentQueue,
                        onChange = { persistentQueue = it; scope.launch { sl.settings.setPersistentQueue(it) } },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.GraphicEq, tint = ColourPlayer,
                        title = "Crossfade",
                        value = if (crossfadeDuration == "0") "Off" else "${crossfadeDuration}s",
                        onClick = { showCrossfadeDialog = true },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Equalizer")
                    SettingToggle(
                        icon = Icons.Default.GraphicEq, tint = ColourPlayer,
                        title = "Equalizer",
                        subtitle = if (eqEnabled) "On · ${eqPreset.replaceFirstChar { it.uppercase() }} preset" else "Off",
                        checked = eqEnabled,
                        onChange = { eqEnabled = it; scope.launch { sl.settings.setEqEnabled(it) } },
                    )
                    if (eqEnabled) {
                        SettingDivider()
                        SettingNav(
                            icon = Icons.Default.GraphicEq, tint = ColourPlayer,
                            title = "EQ preset",
                            value = eqPreset.replaceFirstChar { it.uppercase() },
                            onClick = { showEqDialog = true },
                        )
                    }
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.GraphicEq, tint = ColourPlayer,
                        title = "Loudness normalization",
                        subtitle = "Reduce volume differences between tracks",
                        checked = loudnessNorm,
                        onChange = { loudnessNorm = it; scope.launch { sl.settings.setLoudnessNormalization(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.GraphicEq, tint = ColourPlayer,
                        title = "Bass boost",
                        subtitle = "Adds extra low-end punch",
                        checked = bassBoost,
                        onChange = { bassBoost = it; scope.launch { sl.settings.setBassBoost(it) } },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Lyrics")
                    SettingNav(
                        icon = Icons.Default.Subtitles, tint = ColourPlayer,
                        title = "Lyrics source",
                        value = when (lyricsSource) {
                            "musixmatch" -> "Musixmatch"
                            "genius" -> "Genius"
                            else -> "LRCLib"
                        },
                        onClick = { showLyricsSourceDialog = true },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Subtitles, tint = ColourPlayer,
                        title = "Synchronized lyrics",
                        subtitle = "Show time-synced scrolling lyrics when available",
                        checked = syncedLyrics,
                        onChange = { syncedLyrics = it; scope.launch { sl.settings.setSyncedLyrics(it) } },
                    )
                }
            }

            SettingsPage.AndroidAuto -> AndroidAutoSettingsPage(
                visibleSections = androidAutoVisibleSections,
                sectionOrder = androidAutoSectionOrder,
                quickAddDestination = androidAutoQuickAddDestination,
                localPlaylists = localPlaylists,
                pinnedPlaylists = androidAutoPinnedPlaylists,
                playlistPlaybackMode = androidAutoPlaylistPlaybackMode,
                songPlaybackMode = androidAutoSongPlaybackMode,
                voiceSearchConflict = androidAutoVoiceSearchConflict,
                showYoutubeSuggestions = androidAutoShowYoutubeSuggestions,
                songsSearchLimit = androidAutoSongsSearchLimit,
                onBack = { currentPage = null },
                onVisibleSectionsChange = { ids ->
                    androidAutoVisibleSections = ids
                    scope.launch { sl.settings.setAndroidAutoVisibleSections(ids) }
                },
                onOrderChange = { ids ->
                    androidAutoSectionOrder = ids
                    scope.launch { sl.settings.setAndroidAutoSectionOrder(ids) }
                },
                onQuickAddClick = { showAutoDestinationDialog = true },
                onPinnedPlaylistsChange = { playlists ->
                    androidAutoPinnedPlaylists = playlists
                    scope.launch { sl.settings.setAndroidAutoPinnedPlaylists(playlists) }
                },
                onPlaylistPlaybackModeChange = { mode ->
                    androidAutoPlaylistPlaybackMode = mode
                    scope.launch { sl.settings.setAndroidAutoPlaylistPlaybackMode(mode) }
                },
                onSongPlaybackModeChange = { mode ->
                    androidAutoSongPlaybackMode = mode
                    scope.launch { sl.settings.setAndroidAutoSongPlaybackMode(mode) }
                },
                onVoiceSearchConflictChange = { mode ->
                    androidAutoVoiceSearchConflict = mode
                    scope.launch { sl.settings.setAndroidAutoVoiceSearchConflict(mode) }
                },
                onYoutubeSuggestionsChange = {
                    androidAutoShowYoutubeSuggestions = it
                    scope.launch { sl.settings.setAndroidAutoShowYoutubeSuggestions(it) }
                },
                onSongsSearchLimitChange = {
                    androidAutoSongsSearchLimit = it
                    scope.launch { sl.settings.setAndroidAutoSongsSearchLimit(it) }
                },
            )


            SettingsPage.SystemUpdate -> if (isTv) {
                SelectedAppPaletteTheme {
                    SubPageScaffold(
                        title = "System update",
                        onBack = { returnFromSettingsPage() },
                    ) {
                        SettingsGroup {
                            TvUpdaterRow(autoCheckOnStart = true)
                        }
                    }
                }
            } else {
                SubPageScaffold(
                    title = "Updates",
                    onBack = { currentPage = null },
                    compactHeader = true,
                ) {
                    UpdatesSettingsContent(
                        onOpenDetails = { currentPage = SettingsPage.SystemUpdateDetails },
                    )
                }
            }

            SettingsPage.SystemUpdateDetails -> if (isTv) {
                SelectedAppPaletteTheme {
                    SubPageScaffold(
                        title = "System update",
                        onBack = { returnFromSettingsPage() },
                    ) {
                        SettingsGroup {
                            TvUpdaterRow(autoCheckOnStart = true)
                        }
                    }
                }
            } else {
                SystemUpdateDetailsContent(
                    onBack = { currentPage = SettingsPage.SystemUpdate },
                )
            }


            SettingsPage.Appearance -> SubPageScaffold(
                title = "Appearance",
                onBack = { currentPage = null },
            ) {
                SettingsGroup {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                    ) {
                        Text(
                            "Theme Mode",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            data class TM(val id: String, val label: String, val bg: Color, val useLightIcon: Boolean)
                            listOf(
                                TM("system", "Auto",  Color(0xFF163448), true),
                                TM("light",  "Light", Color(0xFFF0F7FA), false),
                                TM("dark",   "Dark",  Color(0xFF0B1E2C), true),
                                TM("black",  "Black", Color.Black,       true),
                            ).forEach { tm ->
                                ThemeModeItem(
                                    id = tm.id, label = tm.label, bg = tm.bg,
                                    useLightIcon = tm.useLightIcon,
                                    selected = themeMode == tm.id,
                                    accent = MaterialTheme.colorScheme.primary,
                                    onClick = {
                                        themeMode = tm.id
                                        scope.launch { sl.settings.setTheme(tm.id) }
                                    },
                                )
                            }
                        }
                    }
                    SettingDivider()
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
                    ) {
                        Text(
                            "Color Palette",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "The selected palette accents every screen, including Adult. Music keeps its artwork colors.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Spacer(Modifier.height(14.dp))
                        MoviesThemePicker(
                            selected = colorPalette,
                            onSelect = { id ->
                                val paletteId = normalizeAppColorPaletteId(id)
                                colorPalette = paletteId
                                scope.launch {
                                    sl.settings.setColorPalette(paletteId)
                                }
                            },
                        )
                        SettingDivider()
                        SettingToggle(
                            icon = Icons.Default.Palette,
                            tint = MaterialTheme.colorScheme.primary,
                            title = "Dynamic color",
                            subtitle = "Use artwork colors in Music and the mini-player; other screens use the selected palette.",
                            checked = dynamicColor,
                            onChange = {
                                dynamicColor = it
                                scope.launch { sl.settings.setDynamicColor(it) }
                            },
                        )
                        if (dynamicColor || dynamicMiniTheme) {
                            SettingDivider()
                            DynamicPaletteStyleSetting(
                                selected = dynamicPaletteStyle,
                                onSelect = { style ->
                                    dynamicPaletteStyle = style.id
                                    scope.launch {
                                        sl.settings.setDynamicThemePaletteStyle(style.id)
                                    }
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Mini-player")
                    SettingToggle(
                        icon = Icons.Default.Palette, tint = MaterialTheme.colorScheme.primary,
                        title = "Dynamic theme",
                        subtitle = "Tint the mini-player background and progress ring with album art colours",
                        checked = dynamicMiniTheme,
                        onChange = { dynamicMiniTheme = it; scope.launch { sl.settings.setDynamicMiniPlayerTheme(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Visibility, tint = MaterialTheme.colorScheme.primary,
                        title = "Navigation labels",
                        subtitle = "Show text labels below icons in the navigation bar",
                        checked = navLabels,
                        onChange = { navLabels = it; scope.launch { sl.settings.setNavLabels(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Layers, tint = MaterialTheme.colorScheme.primary,
                        title = "Transparent navigation bar",
                        subtitle = "YouTube-style dark frosted glass with a background blur",
                        checked = navLiquidGlass,
                        onChange = { navLiquidGlass = it; scope.launch { sl.settings.setNavLiquidGlass(it) } },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Player")
                    SettingToggle(
                        icon = Icons.Default.Palette, tint = MaterialTheme.colorScheme.primary,
                        title = "New player design",
                        checked = newPlayerDesign,
                        onChange = { newPlayerDesign = it; scope.launch { sl.settings.setNewPlayerDesign(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.PlayCircle, tint = Color(0xFF1ED760),
                        title = "Spotify Canvas",
                        subtitle = "Show a short looping video behind the now-playing screen",
                        checked = canvasEnabled,
                        onChange = {
                            canvasEnabled = it
                            if (it) ytMusicCanvasEnabled = false
                            scope.launch { sl.settings.setCanvasEnabled(it) }
                        },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.PlayCircle,
                        tint = Color(0xFFFF0033),
                        title = "YouTube Music Canvas",
                        subtitle = if (canvasEnabled) {
                            "Turn off Spotify Canvas first"
                        } else {
                            "Show YouTube Music videos full-screen behind the now-playing controls"
                        },
                        checked = ytMusicCanvasEnabled,
                        onChange = { enabled ->
                            if (enabled && canvasEnabled) {
                                android.widget.Toast.makeText(
                                    context,
                                    "Turn off Spotify Canvas first",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                ytMusicCanvasEnabled = enabled
                                scope.launch { sl.settings.setYtMusicCanvasEnabled(enabled) }
                            }
                        },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.Reorder, tint = MaterialTheme.colorScheme.primary,
                        title = "Navigation bar",
                        subtitle = "Reorder tabs",
                        onClick = { showNavOrderDialog = true },
                    )
                }
            }


            SettingsPage.PlayerAudio -> SubPageScaffold(
                title = "Player and audio",
                onBack = { currentPage = null },
            ) {
                SettingsGroup {
                    SettingNav(
                        icon = Icons.Default.HighQuality, tint = ColourPlayer,
                        title = "Default video quality",
                        value = videoQuality.replaceFirstChar { it.uppercase() } +
                            if (videoQuality.matches(Regex("\\d+"))) "p" else "",
                        onClick = { showQualityVideoDialog = true },
                    )
                    SettingDivider()
                    SubSectionLabel("Source filters")
                    SourceQualityFilterSettings(
                        enabled = sourceQualityFilterEnabled,
                        selected = sourceQualityFilterQualities,
                        onEnabledChange = { enabled ->
                            sourceQualityFilterEnabled = enabled
                            scope.launch { sl.settings.setSourceQualityFilterEnabled(enabled) }
                        },
                        onSelectedChange = { selected ->
                            sourceQualityFilterQualities = selected
                            scope.launch { sl.settings.setSourceQualityFilterQualities(selected) }
                        },
                    )
                    SettingDivider()
                    SourceLanguageFilterSettings(
                        enabled = sourceLanguageFilterEnabled,
                        selected = sourceLanguageFilterLanguages,
                        onEnabledChange = { enabled ->
                            sourceLanguageFilterEnabled = enabled
                            scope.launch { sl.settings.setSourceLanguageFilterEnabled(enabled) }
                        },
                        onSelectedChange = { selected ->
                            sourceLanguageFilterLanguages = selected
                            scope.launch { sl.settings.setSourceLanguageFilterLanguages(selected) }
                        },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.GraphicEq, tint = ColourPlayer,
                        title = "Audio quality",
                        value = audioQuality.replaceFirstChar { it.uppercase() },
                        onClick = { showQualityAudioDialog = true },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.PlayCircle, tint = ColourPlayer,
                        title = "Autoplay next",
                        subtitle = "Continue with the next song / episode automatically",
                        checked = autoplay,
                        onChange = { autoplay = it; scope.launch { sl.settings.setAutoplayNext(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Bolt, tint = ColourPlayer,
                        title = "Auto-play best stream",
                        subtitle = "Skip the source picker and start playback automatically",
                        checked = autoplayBestStream,
                        onChange = { autoplayBestStream = it; scope.launch { sl.settings.setAutoplayBestStream(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Bolt, tint = ColourPlayer,
                        title = "Fastest source first",
                        subtitle = "Start with the first usable result and keep searching for backups. Off keeps provider order.",
                        checked = autoplayFastestFirst,
                        onChange = {
                            autoplayFastestFirst = it
                            scope.launch { sl.settings.setAutoplayFastestFirst(it) }
                        },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.VolumeOff, tint = ColourPlayer,
                        title = "Skip silence",
                        subtitle = "Automatically skip silent parts in tracks",
                        checked = skipSilence,
                        onChange = { skipSilence = it; scope.launch { sl.settings.setSkipSilence(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.BrightnessHigh, tint = ColourPlayer,
                        title = "Keep screen on",
                        subtitle = "Prevent screen from turning off while playing",
                        checked = keepScreenOn,
                        onChange = { keepScreenOn = it; scope.launch { sl.settings.setKeepScreenOn(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.QueueMusic, tint = ColourPlayer,
                        title = "Persistent queue",
                        subtitle = "Restore your queue when you reopen the app",
                        checked = persistentQueue,
                        onChange = { persistentQueue = it; scope.launch { sl.settings.setPersistentQueue(it) } },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.GraphicEq, tint = ColourPlayer,
                        title = "Crossfade",
                        value = if (crossfadeDuration == "0") "Off" else "${crossfadeDuration}s",
                        onClick = { showCrossfadeDialog = true },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Subtitles, tint = ColourPlayer,
                        title = "Subtitles",
                        subtitle = "Show subtitles when available",
                        checked = subs,
                        onChange = { subs = it; scope.launch { sl.settings.setSubtitlesEnabled(it) } },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.Subtitles, tint = ColourPlayer,
                        title = "Subtitle source preference",
                        value = when (subtitleSource) {
                            "internal" -> "Internal only"
                            "external" -> "External only"
                            else       -> "Any"
                        },
                        onClick = { showSubSourceDialog = true },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Skip Intro / Outro")
                    SettingNav(
                        icon = Icons.Default.Speed, tint = ColourPlayer,
                        title = "IntroDB API Key",
                        subtitle = if (introDbApiKey.isBlank()) "Optional — increases rate limits" else "Key saved",
                        onClick = { showIntroKeyDialog = true },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.VisibilityOff, tint = ColourPlayer,
                        title = "Parental guide overlay",
                        subtitle = "Show content warnings for ~6 s at video start",
                        checked = parentalGuideOn,
                        onChange = { parentalGuideOn = it; scope.launch { sl.settings.setParentalGuideEnabled(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Speed, tint = ColourPlayer,
                        title = "Hold-to-Speed",
                        subtitle = "Hold a button in the player to temporarily boost speed",
                        checked = holdToSpeedOn,
                        onChange = { holdToSpeedOn = it; scope.launch { sl.settings.setHoldToSpeedEnabled(it) } },
                    )
                    if (holdToSpeedOn) {
                        SettingDivider()
                        SettingNav(
                            icon = Icons.Default.Speed, tint = ColourPlayer,
                            title = "Hold speed",
                            value = "${holdToSpeedVal}x",
                            onClick = { showHoldSpeedDialog = true },
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Equalizer")
                    SettingToggle(
                        icon = Icons.Default.GraphicEq, tint = ColourPlayer,
                        title = "Equalizer",
                        subtitle = if (eqEnabled) "On · ${eqPreset.replaceFirstChar { it.uppercase() }} preset" else "Off",
                        checked = eqEnabled,
                        onChange = { eqEnabled = it; scope.launch { sl.settings.setEqEnabled(it) } },
                    )
                    if (eqEnabled) {
                        SettingDivider()
                        SettingNav(
                            icon = Icons.Default.GraphicEq, tint = ColourPlayer,
                            title = "EQ preset",
                            value = eqPreset.replaceFirstChar { it.uppercase() },
                            onClick = { showEqDialog = true },
                        )
                    }
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.GraphicEq, tint = ColourPlayer,
                        title = "Loudness normalization",
                        subtitle = "Reduce volume differences between tracks",
                        checked = loudnessNorm,
                        onChange = { loudnessNorm = it; scope.launch { sl.settings.setLoudnessNormalization(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.GraphicEq, tint = ColourPlayer,
                        title = "Bass boost",
                        subtitle = "Adds extra low-end punch",
                        checked = bassBoost,
                        onChange = { bassBoost = it; scope.launch { sl.settings.setBassBoost(it) } },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Lyrics")
                    SettingNav(
                        icon = Icons.Default.Subtitles, tint = ColourPlayer,
                        title = "Lyrics source",
                        value = when (lyricsSource) {
                            "musixmatch" -> "Musixmatch"
                            "genius"     -> "Genius"
                            else         -> "LRCLib"
                        },
                        onClick = { showLyricsSourceDialog = true },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Subtitles, tint = ColourPlayer,
                        title = "Synchronized lyrics",
                        subtitle = "Show time-synced scrolling lyrics when available",
                        checked = syncedLyrics,
                        onChange = { syncedLyrics = it; scope.launch { sl.settings.setSyncedLyrics(it) } },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Video Player")
                    SettingNav(
                        icon = Icons.Default.FastForward, tint = ColourPlayer,
                        title = "Seek increment",
                        subtitle = "Seconds skipped by double-tap and seek buttons",
                        value = "${seekIncrement}s",
                        onClick = { showSeekDialog = true },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.Speed, tint = ColourPlayer,
                        title = "Default playback speed",
                        subtitle = "Speed applied when opening a video",
                        value = "${defaultSpeed}×",
                        onClick = { showDefaultSpeedDialog = true },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Restore, tint = ColourPlayer,
                        title = "Resume from last position",
                        subtitle = "Continue where you left off when reopening a video",
                        checked = resumePlayback,
                        onChange = { resumePlayback = it; scope.launch { sl.settings.setResumePlayback(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Bolt, tint = ColourPlayer,
                        title = "Hardware video decoding",
                        subtitle = "Use hardware decoder for smoother playback",
                        checked = hwDecoding,
                        onChange = { hwDecoding = it; scope.launch { sl.settings.setHardwareDecodingEnabled(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.FitScreen, tint = ColourPlayer,
                        title = "Picture in Picture",
                        subtitle = "Float video in a small window when leaving the player",
                        checked = pipEnabled,
                        onChange = { pipEnabled = it; scope.launch { sl.settings.setPipEnabled(it) } },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Gestures")
                    SettingToggle(
                        icon = Icons.Default.VolumeUp, tint = ColourPlayer,
                        title = "Volume gesture",
                        subtitle = "Swipe up/down on the left side of the player",
                        checked = gestureVolume,
                        onChange = { gestureVolume = it; scope.launch { sl.settings.setGestureVolumeEnabled(it) } },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Brightness6, tint = ColourPlayer,
                        title = "Brightness gesture",
                        subtitle = "Swipe up/down on the right side of the player",
                        checked = gestureBrightness,
                        onChange = { gestureBrightness = it; scope.launch { sl.settings.setGestureBrightnessEnabled(it) } },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Track Preferences")
                    SettingNav(
                        icon = Icons.Default.Language, tint = ColourPlayer,
                        title = "Preferred audio language",
                        subtitle = "Auto-select audio track matching this language",
                        value = langDisplayName(preferredAudioLang),
                        onClick = { showAudioLangDialog = true },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.Subtitles, tint = ColourPlayer,
                        title = "Preferred subtitle language",
                        subtitle = "Auto-select subtitle track matching this language",
                        value = langDisplayName(preferredSubtitleLang),
                        onClick = { showSubtitleLangDialog = true },
                    )
                }
            }


            SettingsPage.Adult -> SubPageScaffold(
                title = "Adult",
                onBack = { returnFromSettingsPage() },
            ) {
                SettingsGroup {
                    SubSectionLabel("Provider accounts")
                    RedditAccountRow(onLogin = onOpenRedditLogin)
                    SettingDivider()
                    PornhubAccountRow(onLogin = onOpenPornhubLogin)
                    SettingDivider()
                    XHamsterAccountRow(onLogin = onOpenXHamsterLogin)
                    SettingDivider()
                    XnxxAccountRow(onLogin = onOpenXnxxLogin)
                    SettingDivider()
                    XFreeAccountRow(onLogin = onOpenXFreeLogin)
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SubSectionLabel("Content controls")
                    SettingToggle(
                        icon = Icons.Default.Shield, tint = ColourPrivacy,
                        title = "Safe search",
                        subtitle = "Filter explicit search results",
                        checked = safeSearch,
                        onChange = {
                            safeSearch = it
                            scope.launch { sl.settings.setSafeSearch(it) }
                        },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Lock, tint = ColourPrivacy,
                        title = "Adult tab PIN lock",
                        subtitle = "Require PIN to open the Adult tab (uses your safe-mode PIN)",
                        checked = adultLockEnabled,
                        onChange = {
                            adultLockEnabled = it
                            scope.launch { sl.settings.setAdultLockEnabled(it) }
                        },
                    )
                }
            }

            SettingsPage.Account -> SubPageScaffold(
                title = "Account",
                onBack = { currentPage = null },
            ) {
                if (!isTv) {
                    SettingsGroup {
                        SettingNav(
                            icon = Icons.Default.Group, tint = ColourSystem,
                            title = "Profiles",
                            subtitle = "Switch or manage profiles",
                            onClick = onSwitchProfile,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                } else {
                    SettingsGroup {
                        NuvioAccountRow()
                    }
                    Spacer(Modifier.height(16.dp))
                }

                SettingsGroup {
                    if (!isTv) {
                        NuvioAccountRow()
                        SettingDivider()
                    }
                    YtMusicAccountRow()
                    SettingDivider()
                    SpotifyAccountRow()
                }
                Spacer(Modifier.height(16.dp))
                if (isTv) {
                    SettingsGroup {
                        SettingNav(
                            icon = Icons.Default.Group, tint = ColourSystem,
                            title = "Profiles",
                            subtitle = "Switch or manage profiles",
                            onClick = onSwitchProfile,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
                SettingsGroup {
                    // Trakt.tv
                    if (traktUsername.isNotBlank()) {
                        SettingNav(
                            icon = Icons.Default.Check, tint = Color(0xFFED1C24),
                            title = "Trakt.tv",
                            subtitle = "Signed in as @$traktUsername",
                            onClick = { showTraktDialog = true },
                        )
                    } else {
                        SettingNav(
                            icon = Icons.Default.Login, tint = Color(0xFFED1C24),
                            title = "Connect Trakt.tv",
                            subtitle = "Sync watch history and scrobble movies/shows",
                            onClick = { showTraktDialog = true },
                        )
                    }
                    SettingDivider()
                    // Simkl
                    if (simklToken.isNotBlank()) {
                        SettingNav(
                            icon = Icons.Default.Check, tint = Color(0xFF0087D7),
                            title = "Simkl",
                            subtitle = "Connected",
                            onClick = { showSimklDialog = true },
                        )
                    } else {
                        SettingNav(
                            icon = Icons.Default.Login, tint = Color(0xFF0087D7),
                            title = "Connect Simkl",
                            subtitle = "Track watched movies and TV shows",
                            onClick = { showSimklDialog = true },
                        )
                    }
                }
                if (!isTv) {
                    Spacer(Modifier.height(16.dp))
                    SettingsGroup {
                        val rpcSubtitle = when {
                            discordToken.isBlank() -> "Not configured"
                            !discordRpcEnabled -> "Disabled"
                            discordRpcStatus == DiscordRpcService.RpcStatus.CONNECTED -> "Connected"
                            discordRpcStatus == DiscordRpcService.RpcStatus.CONNECTING -> "Connecting…"
                            discordRpcStatus == DiscordRpcService.RpcStatus.ERROR ->
                                discordRpcError.ifBlank { "Connection error" }
                            else -> "Disconnected"
                        }
                        SettingNav(
                            icon = Icons.Default.Chat,
                            tint = Color(0xFF5865F2),
                            title = "Discord Rich Presence",
                            subtitle = rpcSubtitle,
                            onClick = { showDiscordDialog = true },
                        )
                    }
                }

                // ── Trakt.tv dialog ──────────────────────────────────────────────────────
                if (showTraktDialog) {
                    AlertDialog(
                        onDismissRequest = { showTraktDialog = false },
                        title = { Text("Trakt.tv") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (traktUsername.isNotBlank()) {
                                    Text("Signed in as @$traktUsername")
                                } else {
                                    Text("Enter your Trakt client ID (from trakt.tv/oauth/applications/new), then follow the device auth steps.")
                                    OutlinedTextField(
                                        value = traktClientId,
                                        onValueChange = { traktClientId = it },
                                        label = { Text("Client ID") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            if (traktUsername.isNotBlank()) {
                                TextButton(onClick = {
                                    scope.launch {
                                        sl.settings.clearTraktSession()
                                        traktUsername = ""
                                    }
                                    showTraktDialog = false
                                }) { Text("Sign out") }
                            } else {
                                TextButton(onClick = {
                                    scope.launch {
                                        sl.settings.setTraktClientId(traktClientId)
                                        android.widget.Toast.makeText(
                                            context,
                                            "Client ID saved. Device auth will be available in a future update.",
                                            android.widget.Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                    showTraktDialog = false
                                }) { Text("Save") }
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showTraktDialog = false }) { Text("Cancel") }
                        },
                    )
                }

                // ── Simkl dialog ─────────────────────────────────────────────────────────
                if (showSimklDialog) {
                    AlertDialog(
                        onDismissRequest = { showSimklDialog = false },
                        title = { Text("Simkl") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (simklToken.isNotBlank()) {
                                    Text("Connected to Simkl.")
                                } else {
                                    Text("Enter your Simkl client ID (from simkl.com/settings/developer).")
                                    OutlinedTextField(
                                        value = simklClientId,
                                        onValueChange = { simklClientId = it },
                                        label = { Text("Client ID") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            if (simklToken.isNotBlank()) {
                                TextButton(onClick = {
                                    scope.launch {
                                        sl.settings.clearSimklSession()
                                        simklToken = ""
                                    }
                                    showSimklDialog = false
                                }) { Text("Disconnect") }
                            } else {
                                TextButton(onClick = {
                                    scope.launch {
                                        sl.settings.setSimklClientId(simklClientId)
                                        android.widget.Toast.makeText(
                                            context,
                                            "Client ID saved.",
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                    showSimklDialog = false
                                }) { Text("Save") }
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showSimklDialog = false }) { Text("Cancel") }
                        },
                    )
                }

                // ── Discord Rich Presence dialog ──────────────────────────────────────────
                if (showDiscordDialog) {
                    Dialog(onDismissRequest = { showDiscordDialog = false }) {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 6.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    "Discord Rich Presence",
                                    style = MaterialTheme.typography.headlineSmall,
                                )

                                // ── Account row ───────────────────────────────────────────
                                if (discordToken.isBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            discordLoginLauncher.launch(
                                                Intent(context, com.streamcloud.app.ui.account.DiscordLoginActivity::class.java),
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Icon(Icons.Default.Login, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Login with Discord")
                                    }
                                } else {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                "Account connected",
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                            Text(
                                                "Tap to switch accounts",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        TextButton(
                                            onClick = {
                                                discordToken = ""
                                                scope.launch { sl.settings.setDiscordToken("") }
                                                DiscordRpcService.stop()
                                            },
                                        ) { Text("Log out") }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            discordLoginLauncher.launch(
                                                Intent(context, com.streamcloud.app.ui.account.DiscordLoginActivity::class.java),
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Icon(Icons.Default.Login, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Switch account")
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { discordRpcEnabled = !discordRpcEnabled }
                                        .padding(vertical = 4.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "Enable Discord RPC",
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                        Text(
                                            "Show your music status on your profile",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = discordRpcEnabled,
                                        onCheckedChange = { discordRpcEnabled = it },
                                    )
                                }
                                HorizontalDivider()
                                Text(
                                    "Display",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                OutlinedTextField(
                                    value = discordAppName,
                                    onValueChange = { discordAppName = it },
                                    label = { Text("App name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    "Activity type",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                listOf("2" to "Listening", "0" to "Playing", "3" to "Watching")
                                    .forEach { (value, label) ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { discordActType = value }
                                                .padding(vertical = 2.dp),
                                        ) {
                                            RadioButton(
                                                selected = discordActType == value,
                                                onClick = { discordActType = value },
                                            )
                                            Text(label, Modifier.padding(start = 4.dp))
                                        }
                                    }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { discordShowTitle = !discordShowTitle }
                                        .padding(vertical = 4.dp),
                                ) {
                                    Text("Show song title", Modifier.weight(1f))
                                    Switch(
                                        checked = discordShowTitle,
                                        onCheckedChange = { discordShowTitle = it },
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { discordShowArtist = !discordShowArtist }
                                        .padding(vertical = 4.dp),
                                ) {
                                    Text("Show artist name", Modifier.weight(1f))
                                    Switch(
                                        checked = discordShowArtist,
                                        onCheckedChange = { discordShowArtist = it },
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { discordShowArt = !discordShowArt }
                                        .padding(vertical = 4.dp),
                                ) {
                                    Text("Show album artwork", Modifier.weight(1f))
                                    Switch(
                                        checked = discordShowArt,
                                        onCheckedChange = { discordShowArt = it },
                                    )
                                }
                                HorizontalDivider()
                                Text(
                                    "Timestamps",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { discordShowTimestamps = !discordShowTimestamps }
                                        .padding(vertical = 4.dp),
                                ) {
                                    Text("Show timestamps", Modifier.weight(1f))
                                    Switch(
                                        checked = discordShowTimestamps,
                                        onCheckedChange = { discordShowTimestamps = it },
                                    )
                                }
                                if (discordShowTimestamps) {
                                    listOf(
                                        "elapsed"   to "Elapsed (time since start)",
                                        "remaining" to "Remaining (time until end)",
                                        "bar"       to "Progress bar (start + end)",
                                    ).forEach { (value, label) ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { discordTsMode = value }
                                                .padding(vertical = 2.dp),
                                        ) {
                                            RadioButton(
                                                selected = discordTsMode == value,
                                                onClick = { discordTsMode = value },
                                            )
                                            Text(label, Modifier.padding(start = 4.dp))
                                        }
                                    }
                                }
                                HorizontalDivider()
                                Text(
                                    "Behaviour",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { discordClearPause = !discordClearPause }
                                        .padding(vertical = 4.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Clear status when paused")
                                        Text(
                                            "Remove presence when music stops",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = discordClearPause,
                                        onCheckedChange = { discordClearPause = it },
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { discordShowButton = !discordShowButton }
                                        .padding(vertical = 4.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Show \"Listen on YT Music\" button")
                                        Text(
                                            "Adds a clickable link to your presence",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = discordShowButton,
                                        onCheckedChange = { discordShowButton = it },
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TextButton(onClick = { showDiscordDialog = false }) {
                                        Text("Cancel")
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                sl.settings.setDiscordToken(discordToken)
                                                sl.settings.setDiscordRpcEnabled(discordRpcEnabled)
                                                sl.settings.setDiscordRpcAppName(discordAppName)
                                                sl.settings.setDiscordRpcShowTitle(discordShowTitle)
                                                sl.settings.setDiscordRpcShowArtist(discordShowArtist)
                                                sl.settings.setDiscordRpcShowTimestamps(discordShowTimestamps)
                                                sl.settings.setDiscordRpcTsMode(discordTsMode)
                                                sl.settings.setDiscordRpcShowArt(discordShowArt)
                                                sl.settings.setDiscordRpcClearPause(discordClearPause)
                                                sl.settings.setDiscordRpcShowButton(discordShowButton)
                                                sl.settings.setDiscordRpcActType(discordActType)
                                            }
                                            val cfg = DiscordRpcService.RpcConfig(
                                                appName = discordAppName,
                                                activityType = discordActType.toIntOrNull() ?: 2,
                                                showTitle = discordShowTitle,
                                                showArtist = discordShowArtist,
                                                showArtwork = discordShowArt,
                                                showTimestamps = discordShowTimestamps,
                                                timestampMode = discordTsMode,
                                                clearOnPause = discordClearPause,
                                                showButton = discordShowButton,
                                            )
                                            if (discordRpcEnabled && discordToken.isNotBlank()) {
                                                DiscordRpcService.start(context, discordToken, cfg)
                                            } else {
                                                DiscordRpcService.stop()
                                            }
                                            showDiscordDialog = false
                                        },
                                    ) { Text("Save") }
                                }
                            }
                        }
                    }
                }
            }


            SettingsPage.WatchParty -> SubPageScaffold(
                title = "Watch Party",
                onBack = { currentPage = null },
            ) {
                WatchPartyPage(onWatch = onWatchPartyMedia)
            }

            SettingsPage.ListenTogether -> SubPageScaffold(
                title = "Listen Together",
                onBack = { currentPage = null },
            ) {
                ListenTogetherPage()
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SettingNav(
                        icon = Icons.Default.Group, tint = ColourSonos,
                        title = "Cast to Sonos speaker",
                        subtitle = "Stream the current track to a Sonos device on your network",
                        onClick = {
                            android.widget.Toast.makeText(
                                context,
                                "Open the player then tap the cast icon to choose a Sonos device",
                                android.widget.Toast.LENGTH_LONG,
                            ).show()
                        },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SettingNav(
                        icon = Icons.Default.Chat, tint = Color(0xFF7289DA),
                        title = "Discord community",
                        subtitle = "Join the StreamCloud server",
                        onClick = {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://discord.gg/"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        },
                    )
                }
            }


            SettingsPage.Content -> SubPageScaffold(
                title = "Content",
                onBack = { currentPage = null },
            ) {
                SettingsGroup {
                    SettingNav(
                        icon = Icons.Default.Translate, tint = ColourContent,
                        title = "Content language",
                        value = contentLanguage.uppercase(),
                        onClick = { showLanguageDialog = true },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.Public, tint = ColourContent,
                        title = "Content country",
                        value = contentCountry.uppercase(),
                        onClick = { showCountryDialog = true },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Block, tint = ColourContent,
                        title = "Explicit content",
                        subtitle = "Show songs and videos with explicit lyrics",
                        checked = explicitContent,
                        onChange = { explicitContent = it; scope.launch { sl.settings.setExplicitContent(it) } },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.Language, tint = ColourContent,
                        title = "Backend URL",
                        subtitle = backendUrl.ifBlank { "Not set" },
                        onClick = { showBackendDialog = true },
                    )
                }
            }


            SettingsPage.Privacy -> SubPageScaffold(
                title = "Privacy",
                onBack = { currentPage = null },
            ) {
                SettingsGroup {
                    SettingToggle(
                        icon = Icons.Default.History, tint = ColourPrivacy,
                        title = "Enable listening history",
                        subtitle = "Track the songs you play",
                        checked = listenHistory,
                        onChange = { listenHistory = it; scope.launch { sl.settings.setListenHistoryEnabled(it) } },
                    )
                    if (listenHistory) {
                        SettingDivider()
                        SettingToggle(
                            icon = Icons.Default.History, tint = ColourPrivacy,
                            title = "Pause listening history",
                            subtitle = "Temporarily stop recording new plays",
                            checked = pauseListenHistory,
                            onChange = { pauseListenHistory = it; scope.launch { sl.settings.setPauseListenHistory(it) } },
                        )
                        SettingDivider()
                        SettingNav(
                            icon = Icons.Default.DeleteSweep, tint = ColourPrivacy,
                            title = "Clear listening history",
                            subtitle = "Remove all recently played tracks",
                            onClick = {
                                scope.launch {
                                    com.streamcloud.app.data.library.LibraryDb.get(context).tracks().clearRecent()
                                    android.widget.Toast.makeText(context, "Listening history cleared", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                    }
                    if (!isTv) {
                        SettingDivider()
                        SettingToggle(
                            icon = Icons.Default.OpenInBrowser, tint = ColourPrivacy,
                            title = "Open external links in browser",
                            subtitle = "Otherwise opens inside an in-app webview",
                            checked = extLinks,
                            onChange = { extLinks = it; scope.launch { sl.settings.setExternalLinksInBrowser(it) } },
                        )
                    }
                }
            }


            SettingsPage.Storage -> SubPageScaffold(
                title = "Storage",
                onBack = { currentPage = null },
            ) {
                LaunchedEffect(Unit) {
                    withContext(Dispatchers.IO) {
                        videoCacheSizeBytes = DownloadCaches.playerCacheSizeBytes(context)
                        imageCacheSizeBytes = ThumbnailCache.cacheSizeBytes(context)
                        dlContentSizeBytes  = DownloadCaches.downloadCacheSizeBytes(context)
                    }
                }

                // ── Smart Trimmer ────────────────────────────────────────────
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable {
                            smartTrimmer = !smartTrimmer
                            scope.launch { sl.settings.setSmartTrimmer(smartTrimmer) }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Smart Trimmer",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = smartTrimmer,
                            onCheckedChange = {
                                smartTrimmer = it
                                scope.launch { sl.settings.setSmartTrimmer(it) }
                            },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Smart trimmer dynamically manages the image cache and video cache, pruning old entries to save disk space.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))

                // ── Downloaded content ────────────────────────────────────────
                SettingsGroup {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconBox(Icons.Default.Download, ColourStorage)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Downloaded content", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
                            Text(formatBytes(dlContentSizeBytes) + " used", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    SettingDivider()
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                scope.launch(Dispatchers.IO) {
                                    DownloadCaches.clearDownloadCache(context)
                                    dlContentSizeBytes = DownloadCaches.downloadCacheSizeBytes(context)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                        Text("Clear all downloads", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.height(16.dp))

                // ── Video Cache ───────────────────────────────────────────────
                SettingsGroup {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconBox(Icons.Default.PlayCircle, ColourStorage)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Video Cache", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
                            Text(formatBytes(videoCacheSizeBytes) + " used", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    SettingDivider()
                    Row(
                        Modifier.fillMaxWidth().clickable { showVideoCachePicker = true }.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Max cache size", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(4.dp))
                            CacheChip(cacheMbToLabel(videoCacheMaxMb))
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
                    }
                    SettingDivider()
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                scope.launch(Dispatchers.IO) {
                                    DownloadCaches.releasePlayerCache()
                                    File(context.cacheDir, "exoplayer").walkTopDown().filter { it.isFile }.forEach { it.delete() }
                                    videoCacheSizeBytes = DownloadCaches.playerCacheSizeBytes(context)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                        Text("Clear video cache", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.height(16.dp))

                // ── Image Cache ───────────────────────────────────────────────
                val imgMaxBytes = cacheMbToBytes(imageCacheMaxMb)
                SettingsGroup {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconBox(Icons.Default.Image, ColourStorage)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Image Cache", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                if (imgMaxBytes > 0) formatBytes(imageCacheSizeBytes) + " / " + cacheMbToLabel(imageCacheMaxMb)
                                else formatBytes(imageCacheSizeBytes) + " used",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (imgMaxBytes > 0) {
                        val progress = (imageCacheSizeBytes.toFloat() / imgMaxBytes).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(3.dp).clip(RoundedCornerShape(2.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                    }
                    SettingDivider()
                    Row(
                        Modifier.fillMaxWidth().clickable { showImageCachePicker = true }.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Max cache size", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(4.dp))
                            CacheChip(cacheMbToLabel(imageCacheMaxMb))
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
                    }
                    SettingDivider()
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                scope.launch(Dispatchers.IO) {
                                    ThumbnailCache.clear(context)
                                    imageCacheSizeBytes = ThumbnailCache.cacheSizeBytes(context)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                        Text("Clear image cache", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.height(16.dp))

                // ── Poster Cache ──────────────────────────────────────────────
                SettingsGroup {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconBox(Icons.Default.Layers, ColourStorage)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Poster Cache", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
                            val posterMax = posterCacheMaxCount.toLongOrNull() ?: 0L
                            Text(
                                if (posterMax > 0) "/ $posterMax items" else "In-memory",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    SettingDivider()
                    Row(
                        Modifier.fillMaxWidth().clickable { showPosterCachePicker = true }.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Max cache size", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(4.dp))
                            CacheChip(posterCountToLabel(posterCacheMaxCount))
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
                    }
                    SettingDivider()
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                scope.launch(Dispatchers.IO) {
                                    ThumbnailCache.clear(context)
                                    imageCacheSizeBytes = ThumbnailCache.cacheSizeBytes(context)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                        Text("Clear poster cache", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.height(16.dp))

                // ── App cache & Wi-Fi toggle ──────────────────────────────────
                SettingsGroup {
                    SettingNav(
                        icon = Icons.Default.DeleteSweep, tint = ColourStorage,
                        title = "Clear app cache",
                        subtitle = "Free up temporary files",
                        onClick = {
                            scope.launch {
                                pluginRepo.clearAppCache()
                                pluginsCacheBytes = pluginRepo.pluginsCacheSize()
                            }
                        },
                    )
                    SettingDivider()
                    SettingToggle(
                        icon = Icons.Default.Wifi, tint = ColourStorage,
                        title = "Download over Wi-Fi only",
                        subtitle = "Avoid using mobile data for downloads",
                        checked = dlWifi,
                        onChange = { dlWifi = it; scope.launch { sl.settings.setDownloadOverWifiOnly(it) } },
                    )
                }
            }


            SettingsPage.BackupRestore -> SubPageScaffold(
                title = "Backup and restore",
                onBack = { currentPage = null },
            ) {
                SettingsGroup {
                    SettingNav(
                        icon = Icons.Default.CloudUpload, tint = ColourStorage,
                        title = "Export library",
                        subtitle = "Save your liked songs, playlists and settings to a file",
                        onClick = {
                            android.widget.Toast.makeText(context, "Backup & restore coming soon", android.widget.Toast.LENGTH_SHORT).show()
                        },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.Download, tint = ColourStorage,
                        title = "Import library",
                        subtitle = "Restore from a previously exported backup file",
                        onClick = {
                            android.widget.Toast.makeText(context, "Backup & restore coming soon", android.widget.Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }


            SettingsPage.About -> SubPageScaffold(
                title = "About",
                onBack = { currentPage = null },
            ) {
                if (isTv) {
                    SettingsGroup {
                        TvAboutBrandCard()
                    }
                    Spacer(Modifier.height(14.dp))
                }
                SettingsGroup {
                    if (isTv) {
                        TvUpdaterRow()
                        SettingDivider()
                    }
                    SettingNav(
                        icon = Icons.Default.Link, tint = ColourSystem,
                        title = "Open supported links",
                        subtitle = "Set StreamCloud as default for supported URLs",
                        onClick = {
                            runCatching {
                                val intent = Intent(android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }
                        },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.Info,
                        tint = ColourSystem,
                        title = "Open-source licenses",
                        subtitle = "GPL-3.0-or-later · SC Engine and bundled libraries",
                        onClick = { showOpenSourceLicensesDialog = true },
                    )
                    if (!isTv) {
                        SettingDivider()
                        SettingNav(
                            icon = Icons.Default.Bolt,
                            tint = ColourSystem,
                            title = "Android battery settings",
                            subtitle = "Manage StreamCloud's battery and background limits",
                            onClick = {
                                val appSettingsIntent = Intent(
                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}"),
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                val openedAppSettings = runCatching {
                                    context.startActivity(appSettingsIntent)
                                }.isSuccess
                                if (!openedAppSettings) {
                                    val openedBatterySettings = runCatching {
                                        context.startActivity(
                                            Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }.isSuccess
                                    if (!openedBatterySettings) {
                                        android.widget.Toast.makeText(
                                            context,
                                            "Android battery settings are unavailable on this device.",
                                            android.widget.Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                }
                            },
                        )
                    }
                }
                if (!isTv) {
                    Spacer(Modifier.height(16.dp))
                    SettingsGroup {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Default.MusicNote,
                                    null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            Spacer(Modifier.width(16.dp))
                            Column {
                                Text(
                                    "StreamCloud",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    "Version ${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SettingNav(
                        icon = Icons.Default.Favorite,
                        tint = Color(0xFFF96854),
                        title = "Buy me a coffee",
                        subtitle = "buymeacoffee.com/Streamcloudbyowenconnorz",
                        onClick = {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW,
                                    Uri.parse("https://buymeacoffee.com/Streamcloudbyowenconnorz")),
                            )
                        },
                    )
                }
                Spacer(Modifier.height(16.dp))
                SettingsGroup {
                    SettingNav(
                        icon = Icons.Default.Cloud, tint = ColourSystem,
                        title = "Source code",
                        subtitle = "github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}",
                        onClick = {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW,
                                    Uri.parse("https://github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}")),
                            )
                        },
                    )
                    SettingDivider()
                    SettingNav(
                        icon = Icons.Default.BugReport, tint = ColourSystem,
                        title = "Report a bug",
                        subtitle = "Open a GitHub issue",
                        onClick = {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW,
                                    Uri.parse("https://github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/issues/new")),
                            )
                        },
                    )
                }
            }


            SettingsPage.Logs -> LogsPage(onBack = { currentPage = null })

            SettingsPage.HomeLayout -> SubPageScaffold(
                title = "Home Layout",
                onBack = { currentPage = null },
            ) {
                HomeLayoutPage(sl = sl, pluginRepo = pluginRepo)
            }

        }
    }
    }


    if (showQualityVideoDialog) {
        QualityDialog(
            title = "Default video quality",
            options = listOf(
                "auto" to "Auto (recommended)",
                "1080" to "1080p", "720" to "720p", "480" to "480p",
            ),
            selected = videoQuality,
            onSelect = { videoQuality = it; scope.launch { sl.settings.setVideoQuality(it) }; showQualityVideoDialog = false },
            onDismiss = { showQualityVideoDialog = false },
        )
    }
    if (showQualityAudioDialog) {
        QualityDialog(
            title = "Audio quality",
            options = listOf(
                "high" to "High (best available)", "medium" to "Medium", "low" to "Low (data saver)",
            ),
            selected = audioQuality,
            onSelect = { audioQuality = it; scope.launch { sl.settings.setAudioQuality(it) }; showQualityAudioDialog = false },
            onDismiss = { showQualityAudioDialog = false },
        )
    }
    if (showEqDialog) {
        QualityDialog(
            title = "Equalizer preset",
            options = listOf(
                "flat" to "Flat (no change)", "pop" to "Pop", "rock" to "Rock",
                "jazz" to "Jazz", "bass" to "Bass booster", "vocal" to "Vocal",
            ),
            selected = eqPreset,
            onSelect = { eqPreset = it; scope.launch { sl.settings.setEqPreset(it) }; showEqDialog = false },
            onDismiss = { showEqDialog = false },
        )
    }
    if (showAiDialog) {
        QualityDialog(
            title = "AI provider",
            options = listOf(
                "openai"    to "OpenAI · gpt-5.1",
                "anthropic" to "Anthropic · Claude Sonnet 4.5",
                "gemini"    to "Google · Gemini 2.5 Pro",
            ),
            selected = provider,
            onSelect = { p ->
                provider = p
                model = when (p) {
                    "openai"    -> "gpt-5.1"
                    "anthropic" -> "claude-sonnet-4-5-20250929"
                    else        -> "gemini-2.5-pro"
                }
                scope.launch { sl.settings.setAiProvider(p); sl.settings.setAiModel(model) }
                showAiDialog = false
            },
            onDismiss = { showAiDialog = false },
        )
    }
    if (showBackendDialog) {
        BackendDialog(
            initialUrl = backendUrl, initialToken = hfToken,
            onSave = { url, token ->
                backendUrl = url; hfToken = token
                scope.launch { sl.settings.setBackendUrl(url.trim().trimEnd('/')); sl.settings.setHfToken(token.trim()) }
                showBackendDialog = false
            },
            onDismiss = { showBackendDialog = false },
        )
    }
    if (showCollectionsDialog) {
        CollectionsDialog(
            enabled = enabledCollections,
            onToggle = { id, on -> enabledCollections = if (on) enabledCollections + id else enabledCollections - id },
            onSave = {
                val ordered = HomeCollections.ALL.map { it.id }.filter { it in enabledCollections }
                scope.launch { sl.settings.setHomeCollections(ordered) }
                showCollectionsDialog = false
            },
            onDismiss = { showCollectionsDialog = false },
        )
    }
    if (showNavOrderDialog) {
        NavOrderDialog(onDismiss = { showNavOrderDialog = false })
    }
    if (showAboutDialog) {
        AboutDialog(onDismiss = { showAboutDialog = false })
    }
    if (showOpenSourceLicensesDialog) {
        OpenSourceLicensesDialog(onDismiss = { showOpenSourceLicensesDialog = false })
    }
    if (showCrossfadeDialog) {
        QualityDialog(
            title = "Crossfade duration",
            options = listOf(
                "0" to "Off",
                "3" to "3 seconds",
                "5" to "5 seconds",
                "8" to "8 seconds",
                "10" to "10 seconds",
                "12" to "12 seconds",
            ),
            selected = crossfadeDuration,
            onSelect = { crossfadeDuration = it; scope.launch { sl.settings.setCrossfadeDuration(it) }; showCrossfadeDialog = false },
            onDismiss = { showCrossfadeDialog = false },
        )
    }
    if (showLanguageDialog) {
        QualityDialog(
            title = "Content language",
            options = listOf(
                "en" to "English", "es" to "Spanish", "fr" to "French", "de" to "German",
                "pt" to "Portuguese", "ja" to "Japanese", "ko" to "Korean",
                "zh" to "Chinese", "ar" to "Arabic", "hi" to "Hindi",
            ),
            selected = contentLanguage,
            onSelect = { contentLanguage = it; scope.launch { sl.settings.setContentLanguage(it) }; showLanguageDialog = false },
            onDismiss = { showLanguageDialog = false },
        )
    }
    if (showCountryDialog) {
        QualityDialog(
            title = "Content country",
            options = listOf(
                "US" to "United States", "GB" to "United Kingdom", "AU" to "Australia",
                "CA" to "Canada", "DE" to "Germany", "FR" to "France", "ES" to "Spain",
                "BR" to "Brazil", "IN" to "India", "JP" to "Japan",
                "KR" to "South Korea", "ZA" to "South Africa",
            ),
            selected = contentCountry,
            onSelect = { contentCountry = it; scope.launch { sl.settings.setContentCountry(it) }; showCountryDialog = false },
            onDismiss = { showCountryDialog = false },
        )
    }
    if (showLyricsSourceDialog) {
        QualityDialog(
            title = "Lyrics source",
            options = listOf(
                "lrclib"     to "LRCLib (default, free)",
                "musixmatch" to "Musixmatch",
                "genius"     to "Genius",
            ),
            selected = lyricsSource,
            onSelect = { lyricsSource = it; scope.launch { sl.settings.setLyricsSource(it) }; showLyricsSourceDialog = false },
            onDismiss = { showLyricsSourceDialog = false },
        )
    }
    if (showSeekDialog) {
        QualityDialog(
            title = "Seek increment",
            options = listOf(
                "5"  to "5 seconds",
                "10" to "10 seconds (default)",
                "15" to "15 seconds",
                "30" to "30 seconds",
            ),
            selected = seekIncrement,
            onSelect = { seekIncrement = it; scope.launch { sl.settings.setSeekIncrementSeconds(it) }; showSeekDialog = false },
            onDismiss = { showSeekDialog = false },
        )
    }
    if (showDefaultSpeedDialog) {
        QualityDialog(
            title = "Default playback speed",
            options = listOf(
                "0.5"  to "0.5×",
                "0.75" to "0.75×",
                "1.0"  to "1.0× (normal)",
                "1.25" to "1.25×",
                "1.5"  to "1.5×",
                "1.75" to "1.75×",
                "2.0"  to "2.0×",
            ),
            selected = defaultSpeed,
            onSelect = { defaultSpeed = it; scope.launch { sl.settings.setDefaultPlaybackSpeed(it) }; showDefaultSpeedDialog = false },
            onDismiss = { showDefaultSpeedDialog = false },
        )
    }
    if (showAudioLangDialog) {
        QualityDialog(
            title = "Preferred audio language",
            options = listOf(
                "en" to "English",
                "es" to "Spanish",
                "fr" to "French",
                "de" to "German",
                "pt" to "Portuguese",
                "it" to "Italian",
                "ja" to "Japanese",
                "ko" to "Korean",
                "zh" to "Chinese",
                "ar" to "Arabic",
                "hi" to "Hindi",
                "ru" to "Russian",
            ),
            selected = preferredAudioLang,
            onSelect = { preferredAudioLang = it; scope.launch { sl.settings.setPreferredAudioLang(it) }; showAudioLangDialog = false },
            onDismiss = { showAudioLangDialog = false },
        )
    }
    if (showSubtitleLangDialog) {
        QualityDialog(
            title = "Preferred subtitle language",
            options = listOf(
                "en" to "English",
                "es" to "Spanish",
                "fr" to "French",
                "de" to "German",
                "pt" to "Portuguese",
                "it" to "Italian",
                "ja" to "Japanese",
                "ko" to "Korean",
                "zh" to "Chinese",
                "ar" to "Arabic",
                "hi" to "Hindi",
                "ru" to "Russian",
            ),
            selected = preferredSubtitleLang,
            onSelect = { preferredSubtitleLang = it; scope.launch { sl.settings.setPreferredSubtitleLang(it) }; showSubtitleLangDialog = false },
            onDismiss = { showSubtitleLangDialog = false },
        )
    }
    if (showMovieAudioDialog) {
        MovieAudioFormatsDialog(
            selectedCsv = movieAudioFormats,
            onSave = { selected ->
                movieAudioFormats = selected
                scope.launch { sl.settings.setMovieAudioFormats(selected) }
                showMovieAudioDialog = false
            },
            onDismiss = { showMovieAudioDialog = false },
        )
    }
    if (showVideoCachePicker) {
        CacheSizeSheet(
            title = "Max cache size",
            options = listOf(
                "disable" to "Disable",
                "128" to "128 MB",
                "256" to "256 MB",
                "512" to "512 MB",
                "1024" to "1 GB",
                "2048" to "2 GB",
                "4096" to "4 GB",
                "8192" to "8 GB",
                "unlimited" to "Unlimited",
            ),
            selected = videoCacheMaxMb,
            onSelect = { v ->
                videoCacheMaxMb = v
                scope.launch {
                    sl.settings.setVideoCacheMaxMb(v)
                    val maxBytes = cacheMbToBytes(v).takeIf { it > 0 } ?: (8L * 1024 * 1024 * 1024)
                    DownloadCaches.playerCacheMaxBytes = maxBytes
                    DownloadCaches.releasePlayerCache()
                }
                showVideoCachePicker = false
            },
            onDismiss = { showVideoCachePicker = false },
        )
    }
    if (showImageCachePicker) {
        CacheSizeSheet(
            title = "Max cache size",
            options = listOf(
                "disable" to "Disable",
                "128" to "128 MB",
                "256" to "256 MB",
                "512" to "512 MB",
                "1024" to "1 GB",
                "2048" to "2 GB",
                "4096" to "4 GB",
                "8192" to "8 GB",
                "unlimited" to "Unlimited",
            ),
            selected = imageCacheMaxMb,
            onSelect = { v ->
                imageCacheMaxMb = v
                scope.launch {
                    sl.settings.setImageCacheMaxMb(v)
                    val maxBytes = cacheMbToBytes(v).takeIf { it > 0 } ?: Long.MAX_VALUE
                    withContext(Dispatchers.IO) { ThumbnailCache.setMaxDiskBytes(context, maxBytes) }
                    imageCacheSizeBytes = ThumbnailCache.cacheSizeBytes(context)
                }
                showImageCachePicker = false
            },
            onDismiss = { showImageCachePicker = false },
        )
    }
    if (showPosterCachePicker) {
        CacheSizeSheet(
            title = "Max cache size",
            options = listOf(
                "disable" to "Disable",
                "64" to "64 items",
                "128" to "128 items",
                "256" to "256 items",
                "512" to "512 items",
                "1024" to "1024 items",
            ),
            selected = posterCacheMaxCount,
            onSelect = { v ->
                posterCacheMaxCount = v
                scope.launch { sl.settings.setPosterCacheMaxCount(v) }
                showPosterCachePicker = false
            },
            onDismiss = { showPosterCachePicker = false },
        )
    }
    if (showAutoDestinationDialog) {
        AlertDialog(
            onDismissRequest = { showAutoDestinationDialog = false },
            title = { Text("Quick-add playlist") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Choose the local playlist used by the Add to playlist button in Android Auto.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = {
                            androidAutoQuickAddDestination = ""
                            scope.launch { sl.settings.setAndroidAutoQuickAddDestination("") }
                            showAutoDestinationDialog = false
                        },
                    ) { Text("No destination") }
                    localPlaylists.forEach { playlist ->
                        TextButton(
                            onClick = {
                                androidAutoQuickAddDestination = "local:${playlist.id}"
                                scope.launch {
                                    sl.settings.setAndroidAutoQuickAddDestination("local:${playlist.id}")
                                }
                                showAutoDestinationDialog = false
                            },
                        ) { Text(playlist.name) }
                    }
                    if (localPlaylists.isEmpty()) {
                        Text("Create a local playlist in Library first.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAutoDestinationDialog = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun AndroidAutoSettingsPage(
    visibleSections: List<String>,
    sectionOrder: List<String>,
    quickAddDestination: String,
    localPlaylists: List<com.streamcloud.app.data.library.LocalPlaylistEntity>,
    pinnedPlaylists: List<AndroidAutoPinnedPlaylist>,
    playlistPlaybackMode: AndroidAutoPlaylistPlaybackMode,
    songPlaybackMode: AndroidAutoSongPlaybackMode,
    voiceSearchConflict: AndroidAutoVoiceSearchConflict,
    showYoutubeSuggestions: Boolean,
    songsSearchLimit: String,
    onBack: () -> Unit,
    onVisibleSectionsChange: (List<String>) -> Unit,
    onOrderChange: (List<String>) -> Unit,
    onQuickAddClick: () -> Unit,
    onPinnedPlaylistsChange: (List<AndroidAutoPinnedPlaylist>) -> Unit,
    onPlaylistPlaybackModeChange: (AndroidAutoPlaylistPlaybackMode) -> Unit,
    onSongPlaybackModeChange: (AndroidAutoSongPlaybackMode) -> Unit,
    onVoiceSearchConflictChange: (AndroidAutoVoiceSearchConflict) -> Unit,
    onYoutubeSuggestionsChange: (Boolean) -> Unit,
    onSongsSearchLimitChange: (String) -> Unit,
) {
    val context = LocalContext.current
    val serviceLocator = remember(context) { ServiceLocator.get(context.applicationContext) }
    data class AutoSection(val id: String, val title: String, val icon: ImageVector)
    val sections = listOf(
        AutoSection("playlists", "Playlists", Icons.Default.QueueMusic),
        AutoSection("artists", "Artists", Icons.Default.Person),
        AutoSection("albums", "Albums", Icons.Default.MusicNote),
        AutoSection("liked_songs", "Liked songs", Icons.Default.Favorite),
        AutoSection("songs", "Songs", Icons.Default.MusicNote),
        AutoSection("home", "Home", Icons.Default.Dashboard),
        AutoSection("recently_played", "Recently played", Icons.Default.History),
        AutoSection("on_repeat", "On repeat", Icons.Default.Restore),
        AutoSection("downloads", "Downloads", Icons.Default.Download),
    )
    val sectionsById = remember { sections.associateBy { it.id } }
    val orderedIds = remember(sectionOrder) { sectionOrder.filter { it in sectionsById }.toMutableStateList() }
    var dragIndex by remember { mutableIntStateOf(-1) }
    var dragAccumulator by remember { mutableFloatStateOf(0f) }
    var rowHeightPx by remember { mutableFloatStateOf(0f) }
    val limitOptions = listOf("25", "50", "75", "100", "250", "500", "unlimited")
    val initialLimitIndex = limitOptions.indexOf(songsSearchLimit).coerceAtLeast(0)
    var limitIndex by remember(songsSearchLimit) { mutableFloatStateOf(initialLimitIndex.toFloat()) }
    var templatesEnabled by remember(context) {
        mutableStateOf(StreamCloudCarAppService.isEnabled(context))
    }
    var youtubePlaylists by remember { mutableStateOf<List<YtmPlaylist>>(emptyList()) }
    var showPinnedPlaylistDialog by remember { mutableStateOf(false) }
    var showPlaylistPlaybackDialog by remember { mutableStateOf(false) }
    var showSongPlaybackDialog by remember { mutableStateOf(false) }
    var showVoiceConflictDialog by remember { mutableStateOf(false) }
    var showAdvancedOptions by remember { mutableStateOf(false) }
    var draftPinnedPlaylists by remember(pinnedPlaylists) { mutableStateOf(pinnedPlaylists) }

    LaunchedEffect(serviceLocator) {
        val cached = LibraryCache.read(context)
        val cachedPlaylists = cached?.playlists
            ?.filterNot { it.isAlbum || it.isTrack }
            .orEmpty()
        youtubePlaylists = cachedPlaylists
        val cookie = runCatching { serviceLocator.settings.ytMusicCookie.first() }
            .getOrDefault("")
        if (cachedPlaylists.isEmpty() && cookie.isNotBlank()) {
            val synced = runCatching { YtMusicLibraryRepository.sync(cookie) }.getOrNull()
            if (synced != null) {
                if (synced.failureReason == null) LibraryCache.write(context, synced)
                youtubePlaylists = synced.playlists.filterNot { it.isAlbum || it.isTrack }
            }
        }
    }

    SubPageScaffold(title = "Android Auto", onBack = onBack) {
        AndroidAutoPreferenceCard(
            title = "Car-focused screens [BETA]",
            subtitle = "Show home sections and a full playback screen in Android Auto. Turn off to use the standard media browser. Reconnect your phone to apply.",
            onClick = {
                val enabled = !templatesEnabled
                runCatching { StreamCloudCarAppService.setEnabled(context, enabled) }
                    .onSuccess { templatesEnabled = enabled }
                    .onFailure {
                        android.widget.Toast.makeText(
                            context,
                            "Couldn't update Android Auto screen mode.",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
            },
            trailing = {
                Switch(
                    checked = templatesEnabled,
                    onCheckedChange = { enabled ->
                        runCatching { StreamCloudCarAppService.setEnabled(context, enabled) }
                            .onSuccess { templatesEnabled = enabled }
                            .onFailure {
                                android.widget.Toast.makeText(
                                    context,
                                    "Couldn't update Android Auto screen mode.",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                    },
                )
            },
        )
        Spacer(Modifier.height(8.dp))
        val quickAddName = localPlaylists
            .firstOrNull { quickAddDestination == "local:${it.id}" }
            ?.name
            ?: "Not configured"
        AndroidAutoPreferenceCard(
            title = "Quick-add playlist",
            subtitle = "Playlist for the Add to playlist button in Android Auto",
            value = quickAddName,
            onClick = onQuickAddClick,
        )
        Spacer(Modifier.height(8.dp))
        AndroidAutoPreferenceCard(
            title = "Pinned driving playlists",
            subtitle = "Choose up to six playlists to show first on the car home screen for one-tap playback. Their selection order is preserved. Pinned: ${pinnedPlaylists.size} of 6",
            onClick = { showPinnedPlaylistDialog = true },
        )
        Spacer(Modifier.height(8.dp))
        AndroidAutoPreferenceCard(
            title = "Playlist playback",
            subtitle = "Choose how pinned playlists start",
            value = when (playlistPlaybackMode) {
                AndroidAutoPlaylistPlaybackMode.IN_ORDER -> "In order"
                AndroidAutoPlaylistPlaybackMode.SHUFFLE -> "Shuffle"
            },
            onClick = { showPlaylistPlaybackDialog = true },
        )
        Spacer(Modifier.height(8.dp))
        AndroidAutoPreferenceCard(
            title = "Search song playback",
            subtitle = "Select what plays when choosing a song from search results",
            value = when (songPlaybackMode) {
                AndroidAutoSongPlaybackMode.QUEUE -> "Queue"
                AndroidAutoSongPlaybackMode.SINGLE_SONG -> "Single song"
                AndroidAutoSongPlaybackMode.RADIO -> "Radio"
            },
            onClick = { showSongPlaybackDialog = true },
        )
        Spacer(Modifier.height(8.dp))
        AndroidAutoPreferenceCard(
            title = "Voice search name conflicts",
            subtitle = "Choose whether a name matching both a song and an artist starts the song or the artist's songs",
            value = when (voiceSearchConflict) {
                AndroidAutoVoiceSearchConflict.PREFER_SONG -> "Prefer song"
                AndroidAutoVoiceSearchConflict.PREFER_ARTIST -> "Prefer artist"
            },
            onClick = { showVoiceConflictDialog = true },
        )
        Spacer(Modifier.height(16.dp))
        SettingsGroup {
            SettingNav(
                icon = Icons.Default.Settings,
                tint = ColourPlayer,
                title = "More browsing options",
                subtitle = "Visible sections, YouTube suggestions, and search limits",
                value = if (showAdvancedOptions) "Hide" else "Show",
                onClick = { showAdvancedOptions = !showAdvancedOptions },
            )
        }
        if (showAdvancedOptions) {
        Spacer(Modifier.height(16.dp))
        Text(
            "Visible sections",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        SettingsGroup {
            Text(
                "Tap a section to enable or disable it. Long press the drag handle to reorder. The first visible section is shown by default.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        SettingsGroup {
            orderedIds.forEachIndexed { index, id ->
                val section = sectionsById.getValue(id)
                val enabled = id in visibleSections
                if (index > 0) SettingDivider()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (dragIndex == index) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f) else Color.Transparent)
                        .onGloballyPositioned { if (rowHeightPx == 0f) rowHeightPx = it.size.height.toFloat() }
                        .padding(end = 14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .tvFocusBorder(RoundedCornerShape(12.dp), showOutline = false)
                            .clickable {
                                if (!enabled || visibleSections.size > 1) {
                                    onVisibleSectionsChange(
                                        if (enabled) visibleSections - id else visibleSections + id,
                                    )
                                }
                            }
                            .padding(start = 14.dp, top = 13.dp, bottom = 13.dp, end = 8.dp),
                    ) {
                        IconBox(section.icon, ColourPlayer)
                        Spacer(Modifier.width(14.dp))
                        Text(
                            section.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.weight(1f),
                        )
                        Switch(checked = enabled, onCheckedChange = null)
                    }
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Default.Reorder,
                        contentDescription = "Long press and drag to reorder ${section.title}",
                        tint = if (dragIndex == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f),
                        modifier = Modifier
                            .size(24.dp)
                            .pointerInput(id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        dragIndex = orderedIds.indexOf(id)
                                        dragAccumulator = 0f
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragAccumulator += amount.y
                                        val threshold = rowHeightPx.coerceAtLeast(72f) / 2f
                                        while (dragAccumulator > threshold && dragIndex < orderedIds.lastIndex) {
                                            orderedIds.add(dragIndex + 1, orderedIds.removeAt(dragIndex))
                                            dragIndex++
                                            dragAccumulator -= rowHeightPx.coerceAtLeast(72f)
                                        }
                                        while (dragAccumulator < -threshold && dragIndex > 0) {
                                            orderedIds.add(dragIndex - 1, orderedIds.removeAt(dragIndex))
                                            dragIndex--
                                            dragAccumulator += rowHeightPx.coerceAtLeast(72f)
                                        }
                                    },
                                    onDragEnd = {
                                        onOrderChange(orderedIds.toList())
                                        dragIndex = -1
                                    },
                                    onDragCancel = { dragIndex = -1 },
                                )
                            },
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "Gemini voice search",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        SettingsGroup {
            Text(
                "StreamCloud can handle Android media-search requests when Gemini sends them here. Gemini still chooses the music app, so this does not make StreamCloud the default. For reliable routing, say “play [song] on StreamCloud.”",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Text("Quick-add destination", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        SettingsGroup {
            SettingNav(
                icon = Icons.Default.QueueMusic,
                tint = ColourPlayer,
                title = "Quick-add destination",
                subtitle = when {
                    quickAddDestination.startsWith("local:") -> localPlaylists
                        .firstOrNull { it.id.toString() == quickAddDestination.removePrefix("local:") }
                        ?.name ?: "Selected playlist is unavailable"
                    else -> "Not configured"
                },
                onClick = onQuickAddClick,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text("Mixes", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        SettingsGroup {
            SettingToggle(
                icon = Icons.Default.QueueMusic,
                tint = ColourPlayer,
                title = "Show YouTube suggested playlists",
                subtitle = "Show YouTube Music recommended playlists while browsing Android Auto",
                checked = showYoutubeSuggestions,
                onChange = onYoutubeSuggestionsChange,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text("Search options", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        SettingsGroup {
            Column(Modifier.padding(16.dp)) {
                Text("Songs search limit", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.height(4.dp))
                Text(
                    "Limit the number of local songs shown in search results.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    if (limitOptions[limitIndex.toInt()] == "unlimited") "Unlimited" else "${limitOptions[limitIndex.toInt()]} songs",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Slider(
                    value = limitIndex,
                    onValueChange = { value ->
                        val index = value.toInt().coerceIn(0, limitOptions.lastIndex)
                        limitIndex = index.toFloat()
                    },
                    onValueChangeFinished = {
                        onSongsSearchLimitChange(limitOptions[limitIndex.toInt()])
                    },
                    valueRange = 0f..limitOptions.lastIndex.toFloat(),
                    steps = limitOptions.size - 2,
                )
                if (limitOptions[limitIndex.toInt()] == "unlimited") {
                    Text(
                        "Unlimited search results can use substantial memory and may cause Android Auto to become unstable.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        }
    }

    if (showPinnedPlaylistDialog) {
        val localChoices = localPlaylists.map { playlist ->
            AndroidAutoPinnedPlaylist(
                source = AndroidAutoPlaylistSource.LOCAL,
                id = playlist.id.toString(),
                title = playlist.name,
            )
        }
        val youtubeChoices = youtubePlaylists.map { playlist ->
            AndroidAutoPinnedPlaylist(
                source = AndroidAutoPlaylistSource.YOUTUBE,
                id = playlist.id,
                title = playlist.title,
                artworkUrl = playlist.thumbnail,
            )
        }
        val smartChoices = listOf(
            AndroidAutoPinnedPlaylist(AndroidAutoPlaylistSource.SMART, "liked", "Liked songs"),
            AndroidAutoPinnedPlaylist(AndroidAutoPlaylistSource.SMART, "downloads", "Downloads"),
            AndroidAutoPinnedPlaylist(AndroidAutoPlaylistSource.SMART, "recent", "Recently played"),
            AndroidAutoPinnedPlaylist(AndroidAutoPlaylistSource.SMART, "top", "Most played"),
        )
        val allChoices = localChoices + youtubeChoices + smartChoices
        val choices = draftPinnedPlaylists + allChoices.filterNot { choice ->
            draftPinnedPlaylists.any {
                it.source == choice.source && it.id == choice.id
            }
        }

        AlertDialog(
            onDismissRequest = { showPinnedPlaylistDialog = false },
            title = { Text("Pinned driving playlists") },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        "Choose up to six. Their order here is the order shown in your car.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    if (youtubeChoices.isEmpty()) {
                        Text(
                            "Sign in to YouTube Music to pin its playlists.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                    choices.forEach { choice ->
                        val checked = draftPinnedPlaylists.any {
                            it.source == choice.source && it.id == choice.id
                        }
                        val enabled = checked ||
                            draftPinnedPlaylists.size < MAX_ANDROID_AUTO_PINNED_PLAYLISTS
                        val toggle = {
                            draftPinnedPlaylists = if (checked) {
                                draftPinnedPlaylists.filterNot {
                                    it.source == choice.source && it.id == choice.id
                                }
                            } else if (enabled) {
                                draftPinnedPlaylists + choice
                            } else {
                                draftPinnedPlaylists
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = enabled, onClick = toggle)
                                .padding(vertical = 4.dp),
                        ) {
                            Checkbox(
                                checked = checked,
                                enabled = enabled,
                                onCheckedChange = { toggle() },
                            )
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(choice.title)
                                Text(
                                    when (choice.source) {
                                        AndroidAutoPlaylistSource.LOCAL -> "Local playlist"
                                        AndroidAutoPlaylistSource.YOUTUBE -> "YouTube Music"
                                        AndroidAutoPlaylistSource.SMART -> "StreamCloud"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (choices.isEmpty()) {
                        Text(
                            "Create a playlist first, then return here to pin it.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onPinnedPlaylistsChange(draftPinnedPlaylists.take(MAX_ANDROID_AUTO_PINNED_PLAYLISTS))
                        showPinnedPlaylistDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showPinnedPlaylistDialog = false }) { Text("Cancel") }
            },
        )
    }
    if (showPlaylistPlaybackDialog) {
        AndroidAutoChoiceDialog(
            title = "Playlist playback",
            selected = playlistPlaybackMode.name,
            choices = listOf(
                AndroidAutoPlaylistPlaybackMode.IN_ORDER.name to "In order",
                AndroidAutoPlaylistPlaybackMode.SHUFFLE.name to "Shuffle",
            ),
            onSelect = {
                onPlaylistPlaybackModeChange(AndroidAutoPlaylistPlaybackMode.valueOf(it))
                showPlaylistPlaybackDialog = false
            },
            onDismiss = { showPlaylistPlaybackDialog = false },
        )
    }
    if (showSongPlaybackDialog) {
        AndroidAutoChoiceDialog(
            title = "Search song playback",
            selected = songPlaybackMode.name,
            choices = listOf(
                AndroidAutoSongPlaybackMode.QUEUE.name to "Queue",
                AndroidAutoSongPlaybackMode.SINGLE_SONG.name to "Single song",
                AndroidAutoSongPlaybackMode.RADIO.name to "Radio",
            ),
            onSelect = {
                onSongPlaybackModeChange(AndroidAutoSongPlaybackMode.valueOf(it))
                showSongPlaybackDialog = false
            },
            onDismiss = { showSongPlaybackDialog = false },
        )
    }
    if (showVoiceConflictDialog) {
        AndroidAutoChoiceDialog(
            title = "Voice search name conflicts",
            selected = voiceSearchConflict.name,
            choices = listOf(
                AndroidAutoVoiceSearchConflict.PREFER_SONG.name to "Prefer song",
                AndroidAutoVoiceSearchConflict.PREFER_ARTIST.name to "Prefer artist",
            ),
            onSelect = {
                onVoiceSearchConflictChange(AndroidAutoVoiceSearchConflict.valueOf(it))
                showVoiceConflictDialog = false
            },
            onDismiss = { showVoiceConflictDialog = false },
        )
    }
}

@Composable
private fun AndroidAutoPreferenceCard(
    title: String,
    subtitle: String,
    value: String? = null,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    SettingsGroup {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusBorder(RoundedCornerShape(18.dp), showOutline = false)
                .clickable(onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            } else {
                value?.takeIf(String::isNotBlank)?.let {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AndroidAutoChoiceDialog(
    title: String,
    selected: String,
    choices: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                choices.forEach { (value, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(value) }
                            .padding(vertical = 4.dp),
                    ) {
                        RadioButton(
                            selected = selected == value,
                            onClick = { onSelect(value) },
                        )
                        Text(label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun SettingsHubList(onNavigate: (SettingsPage) -> Unit, onOpenPlugins: () -> Unit, onOpenCollections: () -> Unit = {}, onSwitchProfile: () -> Unit = {}, onOpenDownloads: () -> Unit = {}, tvNavFocusRequester: FocusRequester? = null) {
    val context = LocalContext.current
    val checker = remember { UpdateChecker(context.applicationContext) }
    val settings = remember { ServiceLocator.get(context.applicationContext).settings }
    val autoCheckUpdates by settings.updateAutoCheck.collectAsState(initial = true)
    val nightlyBuilds by settings.updateNightlyBuilds.collectAsState(initial = false)
    var updateLabel by remember { mutableStateOf<String?>(null) }
    val errorCount by AppLogger.errorCount.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    val isTv = LocalUiFormFactor.current == UiFormFactor.Tv

    LaunchedEffect(autoCheckUpdates, nightlyBuilds) {
        if (!autoCheckUpdates) {
            updateLabel = null
            return@LaunchedEffect
        }
        runCatching {
            val info = checker.fetchLatest(includeOlder = false, includePrereleases = nightlyBuilds)
            if (info?.isNewerThanInstalled == true) updateLabel = info.title
            else updateLabel = null
        }
    }

    // ── Section / item model ────────────────────────────────────────────────
    data class HubItem(
        val icon: ImageVector,
        val title: String,
        val subtitle: String,
        val iconTint: Color,
        val badge: String? = null,
        val badgeError: Boolean = false,
        val onClick: () -> Unit,
    )
    data class HubSection(val label: String, val items: List<HubItem>)

    val sections = listOf(
        HubSection("ACCOUNT", listOf(
            HubItem(Icons.Default.Group,  "Switch Profile", "Change to a different profile",       ColourAccount, onClick = onSwitchProfile),
            HubItem(Icons.Default.Person, "Account",        "Account and sync status",             ColourAccount, onClick = { onNavigate(SettingsPage.Account) }),
        )),
        HubSection("MUSIC", listOf(
            HubItem(Icons.Default.MusicNote, "Music settings", "Audio quality, equaliser, lyrics and queue", ColourPlayer, onClick = { onNavigate(SettingsPage.MusicSettings) }),
            HubItem(Icons.Default.Dashboard, "Android Auto", "Configure music browsing and quick-add in your car", ColourPlayer, onClick = { onNavigate(SettingsPage.AndroidAuto) }),
            HubItem(Icons.Default.Group,     "Watch Party", "Watch films and episodes with friends", ColourContent, onClick = { onNavigate(SettingsPage.WatchParty) }),
            HubItem(Icons.Default.Group,     "Listen Together",  "Sync playback with friends",               ColourSonos,  onClick = { onNavigate(SettingsPage.ListenTogether) }),
        )),
        HubSection("YOUTUBE", listOf(
            HubItem(Icons.Default.PlayCircle, "YouTube settings", "Video feed, playback and search preferences", ColourYouTube, onClick = { onNavigate(SettingsPage.YouTube) }),
        )),
        HubSection("PLAYER", listOf(
            HubItem(Icons.Default.PlayArrow, "Player settings", "Playback, movie and TV options, and stream sources", ColourPlayer, onClick = { onNavigate(SettingsPage.Playback) }),
        )),
        HubSection("MOVIES", listOf(
            HubItem(Icons.Default.Extension,  "Plugins & Addons", "Manage stream sources and addons",        ColourAi,      onClick = onOpenPlugins),
            HubItem(Icons.Default.Dashboard,  "Home Layout",        "Reorder and toggle home screen rows",     ColourContent, onClick = { onNavigate(SettingsPage.HomeLayout) }),
            HubItem(Icons.Default.Layers,     "Collections",       "Manage collections and folders",          ColourSystem,  onClick = onOpenCollections),
            HubItem(Icons.Default.Download,   "Downloads",         "Manage downloaded movies and episodes",   ColourStorage, onClick = onOpenDownloads),
        )),
        HubSection("ADULT", listOf(
            HubItem(
                Icons.Default.Whatshot,
                "Adult",
                "Provider accounts and content controls",
                ColourPrivacy,
                onClick = { onNavigate(SettingsPage.Adult) },
            ),
        )),
        HubSection("GENERAL", listOf(
            HubItem(
                Icons.Default.Palette,
                "Appearance",
                "Theme, colours, navigation, display",
                MaterialTheme.colorScheme.primary,
                onClick = { onNavigate(SettingsPage.Appearance) },
            ),
            HubItem(Icons.Default.Shield,      "Privacy",            "Listening history and browsing privacy",     ColourPrivacy,    onClick = { onNavigate(SettingsPage.Privacy) }),
            HubItem(Icons.Default.Storage,     "Storage",            "Cache management and storage usage",        ColourStorage,    onClick = { onNavigate(SettingsPage.Storage) }),
            HubItem(Icons.Default.CloudUpload, "Backup and restore", "Back up or restore your app data",          ColourSystem,     onClick = { onNavigate(SettingsPage.BackupRestore) }),
        )),
        HubSection("ABOUT", listOf(
            HubItem(
                Icons.Default.BugReport, "App logs",
                subtitle    = "Bug reports and error logs",
                iconTint    = ColourSystem,
                badge       = if (errorCount > 0) "$errorCount error${if (errorCount == 1) "" else "s"}" else null,
                badgeError  = errorCount > 0,
                onClick     = { onNavigate(SettingsPage.Logs) },
            ),
            HubItem(Icons.Default.Info,         "About",         "Version info and app details",                         ColourSystem, onClick = { onNavigate(SettingsPage.About) }),
            HubItem(Icons.Default.SystemUpdate, "Updates", updateLabel?.let { "Update available: $it" } ?: "Update settings and changelogs",
                iconTint = ColourSystem,
                badge    = updateLabel?.let { "Update" },
                onClick  = { onNavigate(SettingsPage.SystemUpdate) },
            ),
        )),
    )

    // TV has no car connection, touch gestures, or convenient file/debug workflows.
    // Keep those capabilities available on phones while keeping the TV hub focused
    // on settings that can be used comfortably with a remote.
    val tvHiddenTitles = setOf("Android Auto", "Backup and restore", "App logs")
    val visibleSections = if (isTv) {
        sections.mapNotNull { section ->
            section.copy(items = section.items.filterNot { it.title in tvHiddenTitles })
                .takeIf { it.items.isNotEmpty() }
        }
    } else {
        sections
    }

    val filtered = if (searchQuery.isBlank()) visibleSections else {
        val q = searchQuery.trim().lowercase()
        visibleSections.mapNotNull { section ->
            val matching = section.items.filter {
                it.title.lowercase().contains(q) || it.subtitle.lowercase().contains(q)
            }
            if (matching.isEmpty()) null else section.copy(items = matching)
        }
    }

    if (isTv) {
        var selectedSectionLabel by remember { mutableStateOf(visibleSections.firstOrNull()?.label.orEmpty()) }
        val railState = rememberLazyListState()
        val selectedSection = visibleSections.firstOrNull { it.label == selectedSectionLabel }
            ?: visibleSections.firstOrNull()
        LaunchedEffect(visibleSections.map { it.label }) {
            if (visibleSections.none { it.label == selectedSectionLabel }) {
                selectedSectionLabel = visibleSections.firstOrNull()?.label.orEmpty()
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .tvFocusGroup()
                .padding(horizontal = 34.dp, vertical = 18.dp),
        ) {
            Text(
                "Settings",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(start = 6.dp, bottom = 14.dp),
            )
            LazyRow(
                state = railState,
                modifier = Modifier.fillMaxWidth().tvFocusGroup(),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(visibleSections, key = { _, section -> section.label }) { index, section ->
                    TVSettingsSectionTab(
                        title = section.label,
                        selected = section.label == selectedSectionLabel,
                        onFocused = { selectedSectionLabel = section.label },
                        onClick = { selectedSectionLabel = section.label },
                        modifier = if (index == 0 && tvNavFocusRequester != null) {
                            Modifier.focusRequester(tvNavFocusRequester)
                        } else Modifier,
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(top = 4.dp, bottom = 18.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            )
            AnimatedContent(
                targetState = selectedSection?.label.orEmpty(),
                modifier = Modifier.fillMaxWidth().weight(1f),
                label = "tv_settings_category",
            ) { sectionLabel ->
                val section = visibleSections.firstOrNull { it.label == sectionLabel }
                if (section == null) {
                    Spacer(Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 1050.dp)
                                .fillMaxWidth()
                                .fillMaxHeight(),
                        ) {
                            Text(
                                section.label.lowercase().replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                            )
                            SettingsGroup {
                                section.items.forEachIndexed { index, item ->
                                    HubRow(
                                        icon = item.icon,
                                        title = item.title,
                                        subtitle = item.subtitle,
                                        badge = item.badge,
                                        badgeError = item.badgeError,
                                        iconTint = item.iconTint,
                                        onClick = item.onClick,
                                    )
                                    if (index < section.items.lastIndex) SettingDivider()
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .tvFocusGroup(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 100.dp),
        ) {
            item {
                Text(
                    "Settings",
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 14.dp),
                )
            }
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search settings…", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                )
            }
            filtered.forEach { section ->
                item(key = "lbl:${section.label}") {
                    Text(
                        section.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.9.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
                    )
                }
                item(key = "grp:${section.label}") {
                    SettingsGroup {
                        section.items.forEachIndexed { index, item ->
                            HubRow(
                                icon = item.icon,
                                title = item.title,
                                subtitle = item.subtitle,
                                badge = item.badge,
                                badgeError = item.badgeError,
                                iconTint = item.iconTint,
                                onClick = item.onClick,
                            )
                            if (index < section.items.lastIndex) SettingDivider()
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }
            }
        }
    }
}

@Composable
private fun TVSettingsSectionTab(
    title: String,
    selected: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val icon = when (title) {
        "ACCOUNT" -> Icons.Default.Group
        "MUSIC" -> Icons.Default.MusicNote
        "MOVIES" -> Icons.Default.Movie
        "GENERAL" -> Icons.Default.Settings
        else -> Icons.Default.Info
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        modifier = modifier
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvFocusBorder(RoundedCornerShape(24.dp), showOutline = false)
            .clip(RoundedCornerShape(24.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Text(
            title.lowercase().replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HubRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    badgeError: Boolean = false,
    iconTint: Color? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(14.dp), showOutline = false)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (badgeError && !badge.isNullOrBlank()) MaterialTheme.colorScheme.errorContainer
                    else Color(0xFF2C2C2E)
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (badgeError && !badge.isNullOrBlank()) {
                    MaterialTheme.colorScheme.error
                } else {
                    iconTint ?: MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank() && badge.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!badge.isNullOrBlank()) {
                Text(
                    badge,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (badgeError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        }
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SubPageScaffold(
    title: String,
    onBack: () -> Unit,
    compactHeader: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isTv = LocalUiFormFactor.current == UiFormFactor.Tv
    val tvNavigation = LocalTvSettingsNavigation.current
    if (isTv && tvNavigation != null) {
        val tvColors = MaterialTheme.colorScheme
        val displayTitle = when (tvNavigation.selectedKey) {
            "integrations" -> "Integrations"
            "layout" -> "Layout"
            "advanced" -> "Advanced"
            else -> title
        }
        val description = when (tvNavigation.selectedKey) {
            "account" -> "Account and sync status"
            "integrations" -> "Connected accounts and services"
            "watch-party" -> "Watch films and episodes together"
            "appearance" -> "Make StreamCloud feel like yours"
            "layout" -> "Choose what appears on your home screen"
            "content" -> "Manage sources, addons and discovery"
            "playback" -> "Set player defaults, movie options and stream sources"
            "youtube" -> "Configure YouTube video playback, feed and search"
            "tracking" -> "Control history and content preferences"
            "advanced" -> "Storage, cache and app maintenance"
            "about" -> "App information, updates and legal links"
            else -> null
        }
        MaterialTheme(colorScheme = tvColors) {
            Row(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 34.dp, vertical = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvSettingsSidebar(
                    navigation = tvNavigation,
                    modifier = Modifier.width(238.dp).fillMaxHeight(),
                )
                Spacer(Modifier.width(18.dp))
                Surface(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 28.dp, vertical = 24.dp),
                    ) {
                        Text(
                            displayTitle,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!description.isNullOrBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        content()
                        Spacer(Modifier.height(32.dp))
                    }
                }
            }
        }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.tvFocusBorder(CircleShape, showOutline = false),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            if (compactHeader) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            if (!compactHeader) {
                Text(
                    title,
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp, bottom = 20.dp),
                )
            }
            content()
            Spacer(Modifier.height(if (compactHeader) 104.dp else 48.dp))
        }
    }
}

@Composable
private fun TvAboutBrandCard() {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.linearGradient(
                        listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.PlayCircle,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "StreamCloud",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "Version ${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TvUpdaterRow(autoCheckOnStart: Boolean = false) {
    SelectedAppPaletteTheme {
        TvUpdaterRowContent(autoCheckOnStart)
    }
}

@Composable
private fun TvUpdaterRowContent(autoCheckOnStart: Boolean) {
    val context     = LocalContext.current
    val scope       = rememberCoroutineScope()
    val checker     = remember { UpdateChecker(context.applicationContext) }
    var checking    by remember { mutableStateOf(false) }
    var status      by remember { mutableStateOf<String?>(null) }
    var update      by remember { mutableStateOf<UpdateInfo?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var progress    by remember { mutableStateOf(0f) }

    fun checkNow() {
        if (checking || downloading) return
        checking = true
        status = null
        update = null
        scope.launch {
            try {
                val info = checker.fetchLatest(includeOlder = false)
                update = info
                status = if (info == null) "You're on the latest build."
                else "${info.title} available · ${formatBytes(info.sizeBytes)}"
            } catch (e: Exception) {
                status = "Check failed: ${e.message}"
            } finally {
                checking = false
            }
        }
    }

    LaunchedEffect(autoCheckOnStart) {
        if (autoCheckOnStart) checkNow()
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(18.dp), showOutline = false)
            .clickable(enabled = !checking && !downloading) { checkNow() }
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        IconBox(Icons.Default.SystemUpdate, MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Check for updates",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                status ?: "v${BuildConfig.VERSION_NAME} · Tap to check",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (downloading) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            if (!update?.notes.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "What's new",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    formatReleaseNotes(update?.notes.orEmpty()),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 112.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                            RoundedCornerShape(10.dp),
                        )
                        .padding(10.dp)
                        .verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        when {
            checking || downloading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            update?.isNewerThanInstalled == true -> Button(
                onClick = {
                    val info = update ?: return@Button
                    downloading = true
                    progress = 0f
                    status = "Downloading ${info.tagName}…"
                    scope.launch {
                        try {
                            val apk = checker.downloadApk(info) { progress = it }
                            when (val result = UpdateInstaller.launchSystemInstaller(context, apk)) {
                                is UpdateInstallResult.SessionStarted,
                                UpdateInstallResult.InstalledPrivileged -> {
                                    status = "Launching installer…"
                                }
                                UpdateInstallResult.NeedsInstallPermission -> {
                                    status = "Allow StreamCloud to install updates, then select Install again."
                                    runCatching {
                                        context.startActivity(
                                            UpdateInstaller.installPermissionSettingsIntent(context)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                }
                                is UpdateInstallResult.Failed -> {
                                    status = result.message
                                }
                            }
                        } catch (e: Exception) {
                            status = "Download failed: ${e.message}"
                        } finally {
                            downloading = false
                        }
                    }
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.tvFocusBorder(RoundedCornerShape(10.dp), showOutline = false),
            ) { Text("Install") }
            else -> Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun TvSettingsSidebar(
    navigation: TvSettingsNavigation,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val selectedFocusRequester = remember { FocusRequester() }
    var focusedNavKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(navigation.selectedKey) {
        val selectedIndex = tvSettingsNavEntries.indexOfFirst { it.key == navigation.selectedKey }
        if (selectedIndex >= 0) listState.animateScrollToItem(selectedIndex)
        repeat(10) {
            if (focusedNavKey == navigation.selectedKey) return@LaunchedEffect
            runCatching { selectedFocusRequester.requestFocus() }
            delay(100)
        }
    }

    Column(modifier) {
        Row(
            Modifier.padding(start = 12.dp, bottom = 12.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(
                Icons.Default.Settings,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
            Text(
                "Settings",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.86f),
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().tvFocusGroup(),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            items(tvSettingsNavEntries, key = { it.key }) { entry ->
                val selected = navigation.selectedKey == entry.key
                var focused by remember(entry.key) { mutableStateOf(false) }
                val shape = RoundedCornerShape(18.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (selected) Modifier.focusRequester(selectedFocusRequester)
                            else Modifier
                        )
                        .onFocusChanged {
                            focused = it.isFocused
                            if (it.isFocused) focusedNavKey = entry.key
                        }
                        .tvFocusBorder(shape, showOutline = false, showFocusFill = false)
                        .clip(shape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        )
                        .border(
                            width = if (selected || focused) 1.5.dp else 0.dp,
                            color = when {
                                selected -> MaterialTheme.colorScheme.primary
                                focused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.62f)
                                else -> Color.Transparent
                            },
                            shape = shape,
                        )
                        .clickable { navigation.onSelect(entry) }
                        .padding(horizontal = 13.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        entry.icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(17.dp),
                    )
                    Text(
                        entry.label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.weight(1f))
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeModeItem(
    id: String,
    label: String,
    bg: Color,
    useLightIcon: Boolean,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val iconTint = if (useLightIcon) Color.White else Color(0xFF1A1210)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .tvFocusBorder(RoundedCornerShape(14.dp), showOutline = false)
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(bg)
                .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) accent else Color.White.copy(alpha = 0.18f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (id) {
                "system", "light" -> Icon(Icons.Default.BrightnessHigh, label, tint = iconTint, modifier = Modifier.size(22.dp))
                "dark"            -> Icon(Icons.Default.DarkMode, label, tint = iconTint, modifier = Modifier.size(22.dp))
                else              -> {}
            }
            if (selected) {
                Box(
                    Modifier
                        .size(16.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(10.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PaletteItem(
    topColor: Color,
    bottomColor: Color,
    selected: Boolean,
    accent: Color,
    outline: Color,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(50.dp)
            .clip(CircleShape)
            .tvFocusBorder(CircleShape, showOutline = false)
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) accent else outline.copy(alpha = 0.5f),
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.fillMaxSize().clip(CircleShape)) {
            Box(Modifier.weight(1f).fillMaxWidth().background(topColor))
            Box(Modifier.weight(1f).fillMaxWidth().background(bottomColor))
        }
        if (selected) {
            Box(
                Modifier
                    .size(16.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(10.dp))
            }
        }
    }
}

@Composable
private fun PaletteDynamicItem(
    selected: Boolean,
    accent: Color,
    outline: Color,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(50.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .tvFocusBorder(CircleShape, showOutline = false)
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) accent else outline.copy(alpha = 0.5f),
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.Palette, "Dynamic", tint = accent, modifier = Modifier.size(22.dp))
        if (selected) {
            Box(
                Modifier
                    .size(16.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(10.dp))
            }
        }
    }
}

@Composable
private fun SubSectionLabel(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 2.dp),
    )
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        content = content,
    )
}

@Composable
private fun SettingDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 72.dp)
            .height(0.5.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
    )
}

@Composable
private fun IconBox(icon: ImageVector, tint: Color) {
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun SettingNav(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(18.dp), showOutline = false)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        IconBox(icon, tint)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        if (!value.isNullOrBlank()) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 4.dp),
            )
        }
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun DynamicPaletteStyleSetting(
    selected: String,
    onSelect: (DynamicThemePaletteStyle) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedStyle = DynamicThemePaletteStyle.fromId(selected)
    Box(Modifier.fillMaxWidth()) {
        SettingNav(
            icon = Icons.Default.Palette,
            tint = MaterialTheme.colorScheme.primary,
            title = "Palette style",
            subtitle = "Choose how wallpaper and artwork colors shape the theme",
            value = selectedStyle.label,
            onClick = { expanded = true },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(MaterialTheme.colorScheme.surface),
        ) {
            DynamicThemePaletteStyle.entries.forEach { style ->
                DropdownMenuItem(
                    text = { Text(style.label) },
                    trailingIcon = if (style == selectedStyle) {
                        { Icon(Icons.Default.Check, contentDescription = "Selected") }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelect(style)
                    },
                )
            }
        }
    }
}

@Composable
private fun SettingToggle(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(18.dp), showOutline = false)
            .clickable { onChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        IconBox(icon, tint)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun YouTubePreferencePicker(
    title: String,
    subtitle: String,
    value: String,
    label: String,
    options: List<Pair<String, String>>,
    icon: ImageVector = Icons.Default.PlayCircle,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        SettingNav(
            icon = icon,
            tint = ColourYouTube,
            title = title,
            subtitle = subtitle,
            value = label,
            onClick = { expanded = true },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(MaterialTheme.colorScheme.surface),
        ) {
            options.forEach { (id, optionLabel) ->
                DropdownMenuItem(
                    text = { Text(optionLabel) },
                    trailingIcon = if (value == id) {
                        { Icon(Icons.Default.Check, contentDescription = "Selected") }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelect(id)
                    },
                )
            }
        }
    }
}

@Composable
private fun SourceQualityFilterSettings(
    enabled: Boolean,
    selected: Set<String>,
    onEnabledChange: (Boolean) -> Unit,
    onSelectedChange: (Set<String>) -> Unit,
) {
    SettingToggle(
        icon = Icons.Default.HighQuality,
        tint = ColourPlayer,
        title = "Filter source quality",
        subtitle = "Show only selected resolutions in the source picker",
        checked = enabled,
        onChange = onEnabledChange,
    )
    if (enabled) {
        SourceFilterChoiceRow(
            options = SourceQualityFilter.options,
            selected = selected,
            onSelectedChange = onSelectedChange,
        )
    }
}

@Composable
private fun SourceLanguageFilterSettings(
    enabled: Boolean,
    selected: Set<String>,
    onEnabledChange: (Boolean) -> Unit,
    onSelectedChange: (Set<String>) -> Unit,
) {
    SettingToggle(
        icon = Icons.Default.Language,
        tint = ColourPlayer,
        title = "Filter by language",
        subtitle = "Filter source results and available audio/subtitle tracks",
        checked = enabled,
        onChange = onEnabledChange,
    )
    if (enabled) {
        SourceFilterChoiceRow(
            options = SourceLanguageFilter.options,
            selected = selected,
            onSelectedChange = onSelectedChange,
        )
    }
}

@Composable
private fun SourceFilterChoiceRow(
    options: List<String>,
    selected: Set<String>,
    onSelectedChange: (Set<String>) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 76.dp, end = 12.dp)
            .horizontalScroll(rememberScrollState())
            .tvFocusGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option in selected,
                onClick = {
                    val updated = if (option in selected) selected - option else selected + option
                    onSelectedChange(updated)
                },
                label = { Text(option) },
            )
        }
    }
}

@Composable
private fun SpotifyAccountRow() {
    val context  = LocalContext.current
    val sl       = remember(context) { ServiceLocator.get(context) }
    val cookie   by sl.settings.spotifyCookie.collectAsState(initial = "")
    val userName by sl.settings.spotifyUserName.collectAsState(initial = "")
    val signedIn = cookie.isNotBlank()
    val scope    = rememberCoroutineScope()

    Row(
        Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(18.dp), showOutline = false)
            .clickable(enabled = !signedIn) {
                context.startActivity(
                    Intent(context, com.streamcloud.app.ui.account.SpotifyLoginActivity::class.java),
                )
            }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(if (signedIn) Icons.Default.Logout else Icons.Default.Login, Color(0xFF1ED760))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (signedIn) "Spotify" else "Log in to Spotify",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                if (signedIn) userName.ifBlank { "Logged in" }
                else "Required for Spotify Canvas looping videos",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (signedIn) {
                val status = com.streamcloud.app.data.spotify.SpotifyCanvasRepository.lastStatus
                if (status != "—") {
                    Text(
                        status,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (status.contains("OK")) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                        maxLines = 2,
                    )
                }
            }
        }
        if (signedIn) {
            TextButton(onClick = {
                scope.launch {
                    sl.settings.clearSpotifyAccount()
                    com.streamcloud.app.data.spotify.SpotifyCanvasRepository.setSpotifyCookie(null)
                    runCatching { android.webkit.CookieManager.getInstance().removeAllCookies(null) }
                }
            }) { Text("Log out") }
        } else {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun RedditAccountRow(onLogin: () -> Unit) {
    val context = LocalContext.current
    val sl = remember(context) { ServiceLocator.get(context) }
    val username by sl.settings.redditUsername.collectAsState(initial = "")
    val signedIn = username.isNotBlank()
    val scope = rememberCoroutineScope()

    Row(
        Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(18.dp), showOutline = false)
            .clickable(onClick = onLogin)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(
            if (signedIn) Icons.Default.Logout else Icons.Default.Login,
            Color(0xFFFF4500),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (signedIn) "Reddit" else "Sign in to Reddit",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                if (signedIn) "Signed in as u/$username"
                else "Access Reddit feeds that require an account",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (signedIn) {
            TextButton(
                onClick = {
                    scope.launch {
                        com.streamcloud.app.data.api.RedditAdultRepository.clearSessionCookies()
                        sl.settings.clearRedditAccount()
                    }
                },
            ) { Text("Sign out") }
        } else {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun PornhubAccountRow(onLogin: () -> Unit) {
    val context = LocalContext.current
    val sl = remember(context) { ServiceLocator.get(context) }
    val signedIn by sl.settings.pornhubSignedIn.collectAsState(initial = false)
    val scope = rememberCoroutineScope()

    Row(
        Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(18.dp), showOutline = false)
            .clickable(onClick = onLogin)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(
            if (signedIn) Icons.Default.Logout else Icons.Default.Login,
            Color(0xFFFFA726),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (signedIn) "Pornhub" else "Sign in to Pornhub",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                if (signedIn) "Signed in — tap to continue verification or manage the account"
                else "Use Pornhub’s own page for login and verification",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        if (signedIn) {
            TextButton(
                onClick = {
                    scope.launch {
                        com.streamcloud.app.data.api.PornhubRepository.clearSessionCookies()
                        // CookieManager writes asynchronously. The account
                        // indicator must not remain stuck if its immediate
                        // verification races that write.
                        sl.settings.clearPornhubAccount()
                    }
                },
            ) { Text("Sign out") }
        } else {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun XHamsterAccountRow(onLogin: () -> Unit) {
    val context = LocalContext.current
    val sl = remember(context) { ServiceLocator.get(context) }
    val signedIn by sl.settings.xhamsterSignedIn.collectAsState(initial = false)
    val scope = rememberCoroutineScope()

    Row(
        Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(18.dp), showOutline = false)
            .clickable(onClick = onLogin)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(
            if (signedIn) Icons.Default.Logout else Icons.Default.Login,
            Color(0xFF4F8DFF),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (signedIn) "XHamster" else "Sign in to XHamster",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                if (signedIn) "Signed in — tap to manage the account"
                else "Use XHamster’s official page for login and verification",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        if (signedIn) {
            TextButton(
                onClick = {
                    scope.launch {
                        val cleared = runCatching {
                            com.streamcloud.app.data.api.XHamsterRepository.clearSessionCookies()
                        }.getOrDefault(false)
                        if (cleared) {
                            sl.settings.clearXHamsterAccount()
                        } else {
                            android.widget.Toast.makeText(
                                context,
                                "Could not clear the XHamster session. Try again.",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
            ) { Text("Sign out") }
        } else {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun XnxxAccountRow(onLogin: () -> Unit) {
    val context = LocalContext.current
    val sl = remember(context) { ServiceLocator.get(context) }
    val sessionSaved by sl.settings.xnxxSessionSaved.collectAsState(initial = false)
    val scope = rememberCoroutineScope()

    Row(
        Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(18.dp), showOutline = false)
            .clickable(onClick = onLogin)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(
            if (sessionSaved) Icons.Default.Logout else Icons.Default.Login,
            Color(0xFF4F8DFF),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (sessionSaved) "XNXX session stored" else "Sign in to XNXX",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                if (sessionSaved) "Stored on this device — tap to verify or manage"
                else "Use XNXX’s official sign-in and verification page",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        if (sessionSaved) {
            TextButton(
                onClick = {
                    scope.launch {
                        val cleared = runCatching {
                            com.streamcloud.app.data.api.XnxxRepository.clearSessionCookies()
                        }.getOrDefault(false)
                        if (cleared) {
                            sl.settings.clearXnxxSession()
                        } else {
                            android.widget.Toast.makeText(
                                context,
                                "Could not clear the XNXX session. Try again.",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
            ) { Text("Sign out") }
        } else {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun XFreeAccountRow(onLogin: () -> Unit) {
    val context = LocalContext.current
    val sl = remember(context) { ServiceLocator.get(context) }
    val signedIn by sl.settings.xfreeSignedIn.collectAsState(initial = false)
    val scope = rememberCoroutineScope()

    Row(
        Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(18.dp), showOutline = false)
            .clickable(onClick = onLogin)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(
            if (signedIn) Icons.Default.Logout else Icons.Default.Login,
            Color(0xFF4F8DFF),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (signedIn) "XFree" else "Set up XFree",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                if (signedIn) "Signed in — tap to manage the account"
                else "Open XFree home: verify first, then sign in",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        if (signedIn) {
            TextButton(
                onClick = {
                    scope.launch {
                        val cleared = runCatching {
                            com.streamcloud.app.data.api.XFreeRepository.clearSessionCookies()
                        }.getOrDefault(false)
                        if (cleared) {
                            sl.settings.clearXFreeAccount()
                        } else {
                            android.widget.Toast.makeText(
                                context,
                                "Could not clear the XFree session. Try again.",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
            ) { Text("Sign out") }
        } else {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun YtMusicAccountRow() {
    val context = LocalContext.current
    val sl      = remember(context) { ServiceLocator.get(context) }
    val cookie   by sl.settings.ytMusicCookie.collectAsState(initial = "")
    val userName by sl.settings.ytMusicUserName.collectAsState(initial = "")
    val signedIn = cookie.isNotBlank()
    val scope   = rememberCoroutineScope()

    Row(
        Modifier
            .fillMaxWidth()
            .tvFocusBorder(RoundedCornerShape(18.dp), showOutline = false)
            .clickable(enabled = !signedIn) {
                context.startActivity(
                    Intent(context, com.streamcloud.app.ui.account.YtMusicLoginActivity::class.java),
                )
            }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(if (signedIn) Icons.Default.Logout else Icons.Default.Login, ColourAccount)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (signedIn) "YouTube Music" else "Sign in to YouTube Music",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                if (signedIn) userName.ifBlank { "Signed in" }
                else "Personalised mixes, recommendations and library",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (signedIn) {
            TextButton(onClick = {
                if (!com.streamcloud.app.ui.account.openSharedYouTubeAccountManager(context)) {
                    scope.launch {
                        sl.settings.clearYtMusicAccount()
                        com.streamcloud.app.data.newpipe.NewPipeDownloader.instance.ytMusicCookie = ""
                        runCatching { android.webkit.CookieManager.getInstance().removeAllCookies(null) }
                    }
                }
            }) { Text("Sign out") }
        } else {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun QualityDialog(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(value) }
                            .padding(vertical = 10.dp),
                    ) {
                        RadioButton(selected = selected == value, onClick = { onSelect(value) })
                        Spacer(Modifier.width(8.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun MovieAudioFormatsDialog(
    selectedCsv: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember(selectedCsv) {
        mutableStateOf(MovieAudioPreferences.decodeIds(selectedCsv))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Preferred Dolby audio") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Selected formats are preferred when available. Device and source support still determine what can play.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                MovieAudioPreferences.formats.forEach { format ->
                    val checked = format.id in selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selected = if (checked) selected - format.id else selected + format.id
                            }
                            .padding(vertical = 5.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(format.label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                format.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { enabled ->
                                selected = if (enabled) selected + format.id else selected - format.id
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val csv = MovieAudioPreferences.formats
                        .filter { it.id in selected }
                        .joinToString(",") { it.id }
                    onSave(csv)
                },
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    selected = MovieAudioPreferences.defaultIds
                }) { Text("All") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun BackendDialog(
    initialUrl: String,
    initialToken: String,
    onSave: (url: String, token: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var url   by remember { mutableStateOf(initialUrl) }
    var token by remember { mutableStateOf(initialToken) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Backend & HuggingFace") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { Text("Backend URL") },
                    supportingText = { Text("Your StreamCloud FastAPI deployment.") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    value = token, onValueChange = { token = it },
                    label = { Text("HuggingFace token") },
                    supportingText = { Text("NSFW image gen + image editing.") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(url, token) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CollectionsDialog(
    enabled: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Home collections") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Pick which rows show on the Movies tab.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                HomeCollections.ALL.forEach { c ->
                    val checked = c.id in enabled
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggle(c.id, !checked) }
                            .padding(vertical = 4.dp),
                    ) {
                        Text(c.emoji, modifier = Modifier.padding(horizontal = 4.dp),
                            style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.title, style = MaterialTheme.typography.titleMedium)
                            Text(c.subtitle, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Checkbox(checked = checked, onCheckedChange = { onToggle(c.id, it) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onSave) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NavOrderDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sl      = remember(context) { ServiceLocator.get(context) }
    val scope   = rememberCoroutineScope()

    data class NavItem(
        val id: String,
        val label: String,
        val icon: ImageVector,
        val enabled: Boolean = true,
    )

    // All possible tabs — always shown so the user can enable any of them
    val all = remember {
        listOf(
            NavItem("music",       "Music",       Icons.Default.MusicNote),
            NavItem("library",     "Library",     Icons.Default.FormatListBulleted),
            NavItem("movies",      "Movies",      Icons.Default.PlayArrow),
            NavItem("youtube",     "YouTube",     Icons.Default.PlayCircle),
            NavItem("search",      "Search",      Icons.Default.Search),
            NavItem("local_files", "Local Files", Icons.Default.Folder),
            NavItem("live_tv",     "Live TV",     Icons.Default.LiveTv),
            NavItem("adult",       "Adult",       Icons.Default.Visibility),
        )
    }
    val byId = all.associateBy { it.id }
    var order by remember { mutableStateOf(all) }

    LaunchedEffect(Unit) {
        val csv     = sl.settings.navTabOrderCsv.first()
        val savedHiddenCsv = sl.settings.navHiddenTabsCsv.first()
        // On fresh install (null) default local_files and live_tv to hidden
        val hidden  = if (savedHiddenCsv == null) {
            setOf("local_files", "live_tv")
        } else {
            savedHiddenCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
        }
        val nsfw    = sl.settings.nsfwEnabled.first()
        val adultIds = setOf("adult")
        val savedIds = csv?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        val saved = savedIds.mapNotNull { byId[it] }
        val remaining = all.filter { it.id !in saved.map { s -> s.id } }
        val restoredOrder = (saved + remaining).distinctBy { it.id }
        val searchWasConfigured = savedIds.any { it == "search" }
        val orderWithSearch = if (searchWasConfigured) {
            restoredOrder
        } else {
            val searchItem = restoredOrder.firstOrNull { it.id == "search" }
            val withoutSearch = restoredOrder.filterNot { it.id == "search" }
            val moviesIndex = withoutSearch.indexOfFirst { it.id == "movies" }
            searchItem?.let {
                withoutSearch.toMutableList().apply {
                    add(if (moviesIndex >= 0) moviesIndex + 1 else size, it)
                }
            } ?: restoredOrder
        }
        order = orderWithSearch.map { item ->
            item.copy(
                enabled = item.id !in hidden &&
                          (item.id !in adultIds || nsfw)
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Navigation bar") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Toggle tabs on/off and drag to reorder. Settings is always pinned at the end.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                order.forEachIndexed { index, item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (item.enabled) MaterialTheme.colorScheme.surfaceContainerHigh
                                else MaterialTheme.colorScheme.surfaceContainerLow
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            item.icon, null,
                            tint = if (item.enabled) MaterialTheme.colorScheme.primary
                                   else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            item.label,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                            color = if (item.enabled) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                        )
                        Switch(
                            checked = item.enabled,
                            onCheckedChange = { on ->
                                order = order.map { if (it.id == item.id) it.copy(enabled = on) else it }
                            },
                        )
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = {
                                if (index > 0) order = order.toMutableList().apply {
                                    val t = this[index]; this[index] = this[index - 1]; this[index - 1] = t
                                }
                            },
                            enabled = index > 0,
                            modifier = Modifier.size(36.dp),
                        ) { Icon(Icons.Default.ArrowUpward, "Move up", Modifier.size(18.dp)) }
                        IconButton(
                            onClick = {
                                if (index < order.lastIndex) order = order.toMutableList().apply {
                                    val t = this[index]; this[index] = this[index + 1]; this[index + 1] = t
                                }
                            },
                            enabled = index < order.lastIndex,
                            modifier = Modifier.size(36.dp),
                        ) { Icon(Icons.Default.ArrowDownward, "Move down", Modifier.size(18.dp)) }
                    }
                }
                // Static "Settings" row — always pinned at the end, cannot be moved or disabled
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(
                        Icons.Default.Settings, null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Settings",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        "Always shown",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    val hiddenIds = order.filter { !it.enabled }.map { it.id }
                    val adultOn   = order.any { it.id == "adult" && it.enabled }
                    sl.settings.setNavTabOrder(order.map { it.id })
                    sl.settings.setNavHiddenTabs(hiddenIds.joinToString(","))
                    sl.settings.setNsfwEnabled(adultOn)
                    onDismiss()
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("About StreamCloud") },
        text = {
            Column {
                Text("Version ${BuildConfig.VERSION_NAME} · code ${BuildConfig.VERSION_CODE}", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}")))
                }) { Text("Source code (GitHub)") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun OpenSourceLicensesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val documents = listOf(
        "GPL-3.0-or-later.txt" to "GPL",
        "StreamCloud-THIRD_PARTY_NOTICES.md" to "App notices",
        "NuvioEngine-THIRD_PARTY_NOTICES.md" to "SC Engine notices",
        "NUVIO_ENGINE_LICENSE.txt" to "SC Engine GPL",
        "LIBTORRENT_LICENSE.txt" to "libtorrent",
        "BOOST_LICENSE_1_0.txt" to "Boost",
        "OPENSSL_LICENSE.txt" to "OpenSSL",
        "TRY_SIGNAL_LICENSE.txt" to "try_signal",
    )
    var selectedDocument by remember { mutableStateOf(documents.first().first) }
    val documentText = remember(selectedDocument) {
        runCatching {
            context.assets.open("licenses/$selectedDocument")
                .bufferedReader()
                .use { it.readText() }
        }.getOrElse {
            "The license document is unavailable in this build. See the StreamCloud source repository."
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open-source licenses") },
        text = {
            Column(Modifier.heightIn(max = 560.dp)) {
                Text(
                    "StreamCloud's SC Engine integration is based on Nuvio Engine; both are " +
                        "licensed under GPL-3.0-or-later. " +
                        "This software is provided without warranty.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    documents.forEach { (assetName, label) ->
                        TextButton(onClick = { selectedDocument = assetName }) {
                            Text(
                                label,
                                color = if (selectedDocument == assetName) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
                Text(
                    text = documentText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(
                                    "https://github.com/NuvioMedia/nuvio-engine/tree/" +
                                        "167f8541d2e07212a9cf7034b9ca4a0c3b6be4d3",
                                ),
                            ),
                        )
                    },
                ) {
                    Text("View upstream Nuvio Engine source")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun LogsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val entries by AppLogger.entriesFlow.collectAsState()
    val errorCount by AppLogger.errorCount.collectAsState()

    val errorColor  = MaterialTheme.colorScheme.error
    val warnColor   = Color(0xFFFFB74D)
    val infoColor   = MaterialTheme.colorScheme.onSurfaceVariant

    fun levelColor(level: AppLogger.Level) = when (level) {
        AppLogger.Level.ERROR -> errorColor
        AppLogger.Level.WARN  -> warnColor
        AppLogger.Level.INFO  -> infoColor
    }

    fun levelLabel(level: AppLogger.Level) = when (level) {
        AppLogger.Level.ERROR -> "E"
        AppLogger.Level.WARN  -> "W"
        AppLogger.Level.INFO  -> "I"
    }

    val sdf = remember { java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Spacer(Modifier.weight(1f))
            if (entries.isNotEmpty()) {
                TextButton(onClick = {
                    val text = AppLogger.formatAll()
                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("StreamCloud logs", text))
                    android.widget.Toast.makeText(context, "Copied to clipboard", android.widget.Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy all")
                }
                TextButton(
                    onClick = { AppLogger.clear() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.Default.DeleteSweep, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clear")
                }
            }
        }

        Row(
            Modifier.padding(start = 20.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "App logs",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (errorCount > 0) {
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        "$errorCount",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }

        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.Check,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "No log entries yet",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(entries) { entry ->
                    val lc = levelColor(entry.level)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when (entry.level) {
                                    AppLogger.Level.ERROR -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                                    AppLogger.Level.WARN  -> Color(0xFFFFB74D).copy(alpha = 0.08f)
                                    AppLogger.Level.INFO  -> MaterialTheme.colorScheme.surfaceContainerHigh
                                }
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            levelLabel(entry.level),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = lc,
                            modifier = Modifier.width(14.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    entry.tag,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = lc,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    sdf.format(java.util.Date(entry.timeMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                )
                            }
                            Text(
                                entry.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun cacheMbToBytes(mb: String): Long = when (mb) {
    "disable"   -> -1L
    "unlimited" -> 0L
    else        -> (mb.toLongOrNull() ?: 0L) * 1024L * 1024L
}

private fun cacheMbToLabel(mb: String): String = when (mb) {
    "disable"   -> "Disable"
    "unlimited" -> "Unlimited"
    "128"       -> "128 MB"
    "256"       -> "256 MB"
    "512"       -> "512 MB"
    "1024"      -> "1 GB"
    "2048"      -> "2 GB"
    "4096"      -> "4 GB"
    "8192"      -> "8 GB"
    else        -> mb
}

private fun posterCountToLabel(count: String): String = when (count) {
    "disable" -> "Disable"
    else      -> count.toLongOrNull()?.let { "$it items" } ?: count
}

@Composable
private fun CacheChip(label: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CacheSizeSheet(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)),
                )
            }
        },
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 16.dp),
        )
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.navigationBarsPadding(),
        ) {
            items(options) { (value, label) ->
                val isSelected = value == selected
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                        )
                        .clickable { onSelect(value) }
                        .padding(vertical = 14.dp, horizontal = 20.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            label,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / 1048576.0)
    bytes >= 1024        -> String.format("%.0f KB", bytes / 1024.0)
    else                 -> "$bytes B"
}

@Composable
@Suppress("LocalVariableName")
private fun HomeLayoutPage(sl: ServiceLocator, pluginRepo: PluginRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // ── Layout toggles ─────────────────────────────────────────────────────
    var showHero       by remember { mutableStateOf(true) }
    var hideUnreleased by remember { mutableStateOf(false) }
    var hideUnderline  by remember { mutableStateOf(false) }
    var homeCardStyle  by remember { mutableStateOf("expanding") }
    LaunchedEffect(Unit) {
        showHero       = sl.settings.showHeroSection.first()
        hideUnreleased = sl.settings.hideUnreleasedContent.first()
        hideUnderline  = sl.settings.hideCatalogUnderline.first()
        homeCardStyle  = sl.settings.homeCardStyle.first()
    }

    // ── TMDB reorder state ─────────────────────────────────────────────────
    var tmdbEnabledIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val tmdbOrdered = remember { mutableStateListOf<com.streamcloud.app.data.collections.HomeCollection>() }
    var dragging       by remember { mutableStateOf(false) }
    var dragIdx        by remember { mutableIntStateOf(-1) }
    var accY           by remember { mutableFloatStateOf(0f) }
    var itemHeightPx   by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val csv = sl.settings.homeCollectionsCsv.first()
        val enabledSet = when {
            csv == "_none_"     -> emptySet()
            csv.isNullOrBlank() -> HomeCollections.ALL.filter { it.defaultEnabled }.map { it.id }.toSet()
            else                -> csv.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
        }
        tmdbEnabledIds = enabledSet
        val enabledInOrder = when {
            csv == "_none_"     -> emptyList()
            csv.isNullOrBlank() -> HomeCollections.ALL.filter { it.defaultEnabled }
            else                -> csv.split(",").mapNotNull { id -> HomeCollections.byId(id.trim()) }
        }
        val disabledItems = HomeCollections.ALL.filter { it.id !in enabledSet }
        tmdbOrdered.clear()
        tmdbOrdered.addAll(enabledInOrder + disabledItems)
    }

    fun saveTmdbOrder() {
        val enabledInOrder = tmdbOrdered.filter { it.id in tmdbEnabledIds }.map { it.id }
        scope.launch { sl.settings.setHomeCollections(enabledInOrder) }
    }

    // ── CloudStream state ──────────────────────────────────────────────────
    val installedPlugins by pluginRepo.installed.collectAsState(initial = emptyList())
    var pinnedSections   by remember { mutableStateOf<List<PinnedCsSection>>(emptyList()) }
    var sectionsMap      by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    var csLoadingSet     by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(Unit) { pinnedSections = sl.settings.csHomeSections.first() }
    LaunchedEffect(installedPlugins) {
        installedPlugins.forEach { plugin ->
            if (sectionsMap.containsKey(plugin.internalName)) return@forEach
            csLoadingSet = csLoadingSet + plugin.internalName
            scope.launch {
                val names = runCatching {
                    PluginRuntime.home(context, plugin.filePath)
                }.getOrDefault(emptyList()).map { it.first }
                sectionsMap = sectionsMap + (plugin.internalName to names)
                csLoadingSet = csLoadingSet - plugin.internalName
            }
        }
    }

    fun toggleCsSection(plugin: InstalledPlugin, sectionName: String, enabled: Boolean) {
        val updated = if (enabled)
            pinnedSections + PinnedCsSection(plugin.internalName, plugin.name, sectionName)
        else
            pinnedSections.filterNot { it.pluginInternalName == plugin.internalName && it.sectionName == sectionName }
        pinnedSections = updated
        scope.launch { sl.settings.setCsHomeSections(updated) }
    }

    // ── Stremio state ──────────────────────────────────────────────────────
    val stremioRepo       = remember { sl.stremio }
    val stremioAddons     by sl.stremio.addons.collectAsState(initial = emptyList())
    var stremioDisabledKeys  by remember { mutableStateOf<Set<String>>(emptySet()) }
    var stremioCatalogsMap   by remember { mutableStateOf<Map<String, List<StremioCatalogMeta>>>(emptyMap()) }
    var stremioLoadingSet    by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(Unit) {
        val csv = sl.settings.stremioDisabledCatalogsCsv.first()
        stremioDisabledKeys = csv?.takeIf { it.isNotBlank() }?.split(",")?.map { it.trim() }?.toSet() ?: emptySet()
    }
    LaunchedEffect(stremioAddons) {
        stremioAddons.forEach { addon ->
            if (stremioCatalogsMap.containsKey(addon.id)) return@forEach
            stremioLoadingSet = stremioLoadingSet + addon.id
            scope.launch {
                val metas = runCatching { stremioRepo.fetchCatalogMetas(addon) }.getOrDefault(emptyList())
                stremioCatalogsMap = stremioCatalogsMap + (addon.id to metas)
                stremioLoadingSet = stremioLoadingSet - addon.id
            }
        }
    }

    // ── Stremio flat-list reorder state ───────────────────────────────────
    val stremioFlat    = remember { mutableStateListOf<Pair<String, StremioCatalogMeta>>() }
    var stremioDragging  by remember { mutableStateOf(false) }
    var stremioDragIdx   by remember { mutableIntStateOf(-1) }
    var stremioAccY      by remember { mutableFloatStateOf(0f) }
    var stremioItemH     by remember { mutableFloatStateOf(0f) }

    val stremioAllLoaded = stremioAddons.isNotEmpty() &&
        stremioAddons.all { stremioCatalogsMap.containsKey(it.id) }

    LaunchedEffect(stremioAllLoaded, stremioCatalogsMap.size) {
        if (!stremioAllLoaded || stremioDragging) return@LaunchedEffect
        val csv        = sl.settings.stremioCatalogOrderCsv.first()
        val orderedKeys = csv?.takeIf { it.isNotBlank() }?.split(",")?.map { it.trim() } ?: emptyList()
        val allItems   = stremioAddons.flatMap { addon ->
            (stremioCatalogsMap[addon.id] ?: emptyList()).map { meta -> Pair(addon.name, meta) }
        }
        val sorted = if (orderedKeys.isEmpty()) allItems else {
            val byKey = allItems.associateBy { it.second.rowKey }
            orderedKeys.mapNotNull { byKey[it] } + allItems.filter { it.second.rowKey !in orderedKeys.toSet() }
        }
        stremioFlat.clear()
        stremioFlat.addAll(sorted)
    }

    fun saveStremioOrder() {
        scope.launch { sl.settings.setStremioCatalogOrder(stremioFlat.map { it.second.rowKey }) }
    }

    // ── CS pinned-sections reorder state ──────────────────────────────────
    val csPinnedOrdered = remember { mutableStateListOf<PinnedCsSection>() }
    var csDragging  by remember { mutableStateOf(false) }
    var csDragIdx   by remember { mutableIntStateOf(-1) }
    var csAccY      by remember { mutableFloatStateOf(0f) }
    var csItemH     by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(pinnedSections) {
        if (!csDragging) {
            csPinnedOrdered.clear()
            csPinnedOrdered.addAll(pinnedSections)
        }
    }

    // ── Local section-header helper ────────────────────────────────────────
    @Composable
    fun SectionHeader(label: String, trailingText: String? = null, onTrailing: (() -> Unit)? = null) {
        Row(
            Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            if (trailingText != null && onTrailing != null) {
                Text(
                    trailingText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onTrailing)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }

    // ── Summary card ───────────────────────────────────────────────────────
    val visibleCount = if (tmdbOrdered.isEmpty()) 0 else tmdbOrdered.count { it.id in tmdbEnabledIds }
    val totalCount   = tmdbOrdered.size
    SettingsGroup {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
            Text(
                "Keep Home focused",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "$visibleCount of $totalCount catalogs visible",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Open a catalog only when you need to rename or reorder it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // ══ HOME LAYOUT toggles ════════════════════════════════════════════════
    SectionHeader("HOME LAYOUT")
    SettingsGroup {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(
                "Home card style",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Choose portrait posters, landscape cards, or cards that expand when focused on TV.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "portrait" to "Portrait",
                    "landscape" to "Landscape",
                    "expanding" to "Expanding",
                ).forEach { (id, label) ->
                    FilterChip(
                        selected = homeCardStyle == id,
                        onClick = {
                            homeCardStyle = id
                            scope.launch { sl.settings.setHomeCardStyle(id) }
                        },
                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
        SettingToggle(
            icon     = Icons.Default.PlayCircle,
            tint     = MaterialTheme.colorScheme.secondary,
            title    = "Show Hero Section",
            subtitle = "Display hero carousel at top of home.",
            checked  = showHero,
            onChange = { v -> showHero = v; scope.launch { sl.settings.setShowHeroSection(v) } },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
        SettingToggle(
            icon     = Icons.Default.PlayCircle,
            tint     = MaterialTheme.colorScheme.secondary,
            title    = "Hide Unreleased Content",
            subtitle = "Hide movies and shows that haven't been released yet.",
            checked  = hideUnreleased,
            onChange = { v -> hideUnreleased = v; scope.launch { sl.settings.setHideUnreleasedContent(v) } },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
        SettingToggle(
            icon     = Icons.Default.PlayCircle,
            tint     = MaterialTheme.colorScheme.secondary,
            title    = "Hide Catalog Underline",
            subtitle = "Remove the accent line under catalog and collection titles throughout the app.",
            checked  = hideUnderline,
            onChange = { v -> hideUnderline = v; scope.launch { sl.settings.setHideCatalogUnderline(v) } },
        )
    }

    // ══ CATALOGS & COLLECTIONS ═════════════════════════════════════════════
    SectionHeader(
        label       = "CATALOGS & COLLECTIONS",
        trailingText = "Reset to Default",
        onTrailing  = {
            val defaultSet = HomeCollections.ALL.filter { it.defaultEnabled }.map { it.id }.toSet()
            tmdbEnabledIds = defaultSet
            tmdbOrdered.clear()
            tmdbOrdered.addAll(HomeCollections.ALL)
            scope.launch { sl.settings.setHomeCollections(HomeCollections.ALL.filter { it.defaultEnabled }.map { it.id }) }
        },
    )

    // TMDB rows — toggle + drag-to-reorder
    SettingsGroup {
        tmdbOrdered.forEachIndexed { i, collection ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            val enabled = collection.id in tmdbEnabledIds
            val toggleTmdb: () -> Unit = {
                val updated = if (enabled) tmdbEnabledIds - collection.id else tmdbEnabledIds + collection.id
                tmdbEnabledIds = updated
                scope.launch { sl.settings.setHomeCollections(tmdbOrdered.filter { it.id in updated }.map { it.id }) }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (dragIdx == i) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else Color.Transparent)
                    .onGloballyPositioned { if (itemHeightPx == 0f) itemHeightPx = it.size.height.toFloat() }
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // ── Toggle area: inner row is clickable, isolated from the drag handle ──
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusBorder(RoundedCornerShape(12.dp), showOutline = false)
                        .clickable(onClick = toggleTmdb)
                        .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(collection.title,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface)
                        Text(if (enabled) "TMDB • Visible" else "TMDB • Hidden",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = enabled, onCheckedChange = null,
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                            checkedTrackColor = MaterialTheme.colorScheme.primary, uncheckedThumbColor = Color.White))
                }
                // ── Drag handle: separate from the toggle area ──────────────────────
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Default.Reorder, "Drag to reorder",
                    tint = if (dragIdx == i) MaterialTheme.colorScheme.primary
                           else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(22.dp).pointerInput(collection.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { _ ->
                                val idx = tmdbOrdered.indexOf(collection)
                                if (idx >= 0) { dragging = true; dragIdx = idx; accY = 0f }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume(); accY += dragAmount.y
                                val thr = (itemHeightPx + 10.dp.toPx()).coerceAtLeast(72f)
                                while (accY > thr / 2f && dragIdx < tmdbOrdered.size - 1) {
                                    tmdbOrdered.add(dragIdx + 1, tmdbOrdered.removeAt(dragIdx)); dragIdx++; accY -= thr
                                }
                                while (accY < -thr / 2f && dragIdx > 0) {
                                    tmdbOrdered.add(dragIdx - 1, tmdbOrdered.removeAt(dragIdx)); dragIdx--; accY += thr
                                }
                            },
                            onDragEnd    = { saveTmdbOrder(); dragging = false; dragIdx = -1 },
                            onDragCancel = { dragging = false; dragIdx = -1 },
                        )
                    },
                )
            }
        }
    }

    // ══ Stremio — flat list with toggle + drag-to-reorder ═════════════════
    if (stremioAddons.isNotEmpty()) {
        SectionHeader("STREMIO CATALOGS")
        when {
            stremioAddons.any { it.id in stremioLoadingSet } ->
                Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Loading catalogs…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            stremioFlat.isEmpty() ->
                Text("No home catalogs available.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
            else -> SettingsGroup {
                stremioFlat.forEachIndexed { i, (addonName, meta) ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    val enabled = meta.rowKey !in stremioDisabledKeys
                    val toggleStremio: () -> Unit = {
                        val updated = if (enabled) stremioDisabledKeys + meta.rowKey else stremioDisabledKeys - meta.rowKey
                        stremioDisabledKeys = updated
                        scope.launch { sl.settings.setStremioDisabledCatalogs(updated) }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (stremioDragIdx == i) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else Color.Transparent)
                            .onGloballyPositioned { if (stremioItemH == 0f) stremioItemH = it.size.height.toFloat() }
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .tvFocusBorder(RoundedCornerShape(12.dp), showOutline = false)
                                .clickable(onClick = toggleStremio)
                                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(meta.catalogName,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface)
                                Text("$addonName • ${if (enabled) "Visible" else "Hidden"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = enabled, onCheckedChange = null,
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary, uncheckedThumbColor = Color.White))
                        }
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Default.Reorder, "Drag to reorder",
                            tint = if (stremioDragIdx == i) MaterialTheme.colorScheme.primary
                                   else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(22.dp).pointerInput(meta.rowKey) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { _ ->
                                        val idx = stremioFlat.indexOfFirst { it.second.rowKey == meta.rowKey }
                                        if (idx >= 0) { stremioDragging = true; stremioDragIdx = idx; stremioAccY = 0f }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume(); stremioAccY += dragAmount.y
                                        val thr = (stremioItemH + 10.dp.toPx()).coerceAtLeast(72f)
                                        while (stremioAccY > thr / 2f && stremioDragIdx < stremioFlat.size - 1) {
                                            stremioFlat.add(stremioDragIdx + 1, stremioFlat.removeAt(stremioDragIdx)); stremioDragIdx++; stremioAccY -= thr
                                        }
                                        while (stremioAccY < -thr / 2f && stremioDragIdx > 0) {
                                            stremioFlat.add(stremioDragIdx - 1, stremioFlat.removeAt(stremioDragIdx)); stremioDragIdx--; stremioAccY += thr
                                        }
                                    },
                                    onDragEnd    = { saveStremioOrder(); stremioDragging = false; stremioDragIdx = -1 },
                                    onDragCancel = { stremioDragging = false; stremioDragIdx = -1 },
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    // ══ CloudStream — pinned flat list (drag) + per-plugin toggle ══════════
    if (installedPlugins.isNotEmpty()) {
        SectionHeader("CLOUDSTREAM SECTIONS")

        // Flat reorderable list of enabled (pinned) sections
        if (csPinnedOrdered.isNotEmpty()) {
            SettingsGroup {
                csPinnedOrdered.forEachIndexed { i, pinned ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    val toggleCs: () -> Unit = {
                        val plugin = installedPlugins.firstOrNull { it.internalName == pinned.pluginInternalName }
                        if (plugin != null) toggleCsSection(plugin, pinned.sectionName, false)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (csDragIdx == i) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else Color.Transparent)
                            .onGloballyPositioned { if (csItemH == 0f) csItemH = it.size.height.toFloat() }
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .tvFocusBorder(RoundedCornerShape(12.dp), showOutline = false)
                                .clickable(onClick = toggleCs)
                                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(pinned.sectionName,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface)
                                Text("${pinned.pluginDisplayName} • Visible",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = true, onCheckedChange = null,
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary, uncheckedThumbColor = Color.White))
                        }
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Default.Reorder, "Drag to reorder",
                            tint = if (csDragIdx == i) MaterialTheme.colorScheme.primary
                                   else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(22.dp).pointerInput(pinned.pluginInternalName + pinned.sectionName) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { _ ->
                                        val idx = csPinnedOrdered.indexOfFirst {
                                            it.pluginInternalName == pinned.pluginInternalName && it.sectionName == pinned.sectionName
                                        }
                                        if (idx >= 0) { csDragging = true; csDragIdx = idx; csAccY = 0f }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume(); csAccY += dragAmount.y
                                        val thr = (csItemH + 10.dp.toPx()).coerceAtLeast(72f)
                                        while (csAccY > thr / 2f && csDragIdx < csPinnedOrdered.size - 1) {
                                            csPinnedOrdered.add(csDragIdx + 1, csPinnedOrdered.removeAt(csDragIdx)); csDragIdx++; csAccY -= thr
                                        }
                                        while (csAccY < -thr / 2f && csDragIdx > 0) {
                                            csPinnedOrdered.add(csDragIdx - 1, csPinnedOrdered.removeAt(csDragIdx)); csDragIdx--; csAccY += thr
                                        }
                                    },
                                    onDragEnd = {
                                        pinnedSections = csPinnedOrdered.toList()
                                        scope.launch { sl.settings.setCsHomeSections(pinnedSections) }
                                        csDragging = false; csDragIdx = -1
                                    },
                                    onDragCancel = { csDragging = false; csDragIdx = -1 },
                                )
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // Per-plugin list for toggling un-pinned sections ON
        installedPlugins.forEach { plugin ->
            val sections   = sectionsMap[plugin.internalName]
            val loading    = plugin.internalName in csLoadingSet
            val unpinned   = sections?.filter { sName ->
                pinnedSections.none { it.pluginInternalName == plugin.internalName && it.sectionName == sName }
            } ?: emptyList()
            if (loading || unpinned.isNotEmpty()) {
                SettingsGroup {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Extension, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(plugin.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    when {
                        loading -> Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("Loading sections…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        else -> unpinned.forEachIndexed { idx, sectionName ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                            SettingToggle(
                                icon = Icons.Default.PlayCircle, tint = MaterialTheme.colorScheme.secondary,
                                title = sectionName, checked = false,
                                onChange = { if (it) toggleCsSection(plugin, sectionName, true) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    Spacer(Modifier.height(32.dp))
}

private val ColourNuvio = Color(0xFF6C5CE7)

@Composable
private fun NuvioAccountRow() {
    val context  = LocalContext.current
    val isTv = LocalUiFormFactor.current == UiFormFactor.Tv
    val sl       = remember(context) { ServiceLocator.get(context) }
    val scope    = rememberCoroutineScope()
    val nuvioSvc = remember(context) { NuvioAccountService.get(context) }

    val accessToken by sl.settings.nuvioAccessToken.collectAsState(initial = "")
    val email       by sl.settings.nuvioEmail.collectAsState(initial = "")
    val userId      by sl.settings.nuvioUserId.collectAsState(initial = "")
    val signedIn    = accessToken.isNotBlank()

    var showDialog   by remember { mutableStateOf(false) }
    var emailInput   by remember { mutableStateOf("") }
    var passInput    by remember { mutableStateOf("") }
    var showPass     by remember { mutableStateOf(false) }
    var busy         by remember { mutableStateOf(false) }
    var errorMsg     by remember { mutableStateOf("") }
    var syncStatus   by remember { mutableStateOf("") }

    // Auto-pull from cloud whenever we have a valid token (once per composition lifetime)
    var didAutoSync by remember { mutableStateOf(false) }
    LaunchedEffect(accessToken) {
        if (accessToken.isNotBlank() && !didAutoSync) {
            didAutoSync = true
            syncStatus  = "Syncing from cloud…"
            val r = com.streamcloud.app.data.nuvio.NuvioAutoSync
                .syncNowDetailed(context.applicationContext)
            syncStatus  = r.fold(
                onSuccess = { result ->
                    val p = result.pull
                    val push = result.push
                    val total = p.watchProgress + p.library + p.collections + p.watchedItems +
                        p.profiles + p.addons + p.plugins + push.watchProgress + push.library +
                        push.collections + push.watchedItems + push.profiles + push.addons + push.plugins
                    if (total > 0) {
                        buildString {
                            append("Synced ")
                            if (p.watchProgress + push.watchProgress > 0) append("${p.watchProgress + push.watchProgress} progress · ")
                            if (p.profiles + push.profiles > 0) append("${p.profiles + push.profiles} profiles · ")
                            if (p.library + push.library > 0) append("${p.library + push.library} saved · ")
                            if (p.collections + push.collections > 0) append("${p.collections + push.collections} collections · ")
                            if (p.addons + push.addons > 0) append("${p.addons + push.addons} addons · ")
                            if (p.plugins + push.plugins > 0) append("${p.plugins + push.plugins} plugins · ")
                        }.trimEnd(' ', '·')
                    } else {
                        "Nuvio is up to date"
                    }
                },
                onFailure = { "Error: ${it.message?.take(90) ?: "Nuvio sync failed"}" },
            )
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (isTv) Modifier.tvFocusBorder(RoundedCornerShape(14.dp), showOutline = false)
                else Modifier,
            )
            .clickable { if (signedIn) syncStatus = "Syncing…" else showDialog = true }
            .padding(horizontal = if (isTv) 18.dp else 14.dp, vertical = if (isTv) 16.dp else 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(if (signedIn) Icons.Default.CloudUpload else Icons.Default.Cloud, ColourNuvio)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (isTv && signedIn) "Signed in" else if (signedIn) "Nuvio" else "Sign in to Nuvio",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                if (signedIn) email.ifBlank { "Signed in" }
                else "Sync Nuvio plugins, Stremio addons, watch progress and watchlist",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (syncStatus.isNotBlank()) {
                Text(
                    syncStatus,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (syncStatus.startsWith("Sync")) MaterialTheme.colorScheme.primary
                            else if (syncStatus.startsWith("Error")) MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                            else MaterialTheme.colorScheme.secondary,
                    maxLines = 2,
                )
            }
        }
        if (signedIn) {
            TextButton(onClick = {
                scope.launch {
                    syncStatus = "Syncing…"
                    val sync = com.streamcloud.app.data.nuvio.NuvioAutoSync
                        .syncNowDetailed(context.applicationContext)
                    val pendingDeletes = Result.success(Unit)
                    val pull = sync.map { it.pull }
                    val push = sync.map { it.push }
                    val profiles = sl.profiles.currentProfiles()
                    val activeProfileId = sl.profiles.currentActiveId()
                    val selectedProfile = profiles.firstOrNull { it.id == activeProfileId }
                        ?: profiles.firstOrNull()
                    val targetProfile = selectedProfile?.let { profile ->
                        sl.profiles.nuvioProfileIndex(userId, profile.id)
                            ?.let { "${profile.name} (Nuvio #$it)" }
                            ?: profile.name
                    }
                    syncStatus = when {
                        pendingDeletes.isSuccess && push.isSuccess && pull.isSuccess -> {
                            val up   = push.getOrThrow()
                            val down = pull.getOrThrow()
                            val errors = (up.errors + down.errors).distinct()
                            val warnings = down.warnings.distinct()
                            errors.takeIf { it.isNotEmpty() }?.let {
                                val profileStatus = targetProfile?.let { " on $it" }.orEmpty()
                                val addonStatus = if (up.addons > 0) {
                                    " · verified ${up.addons} addons"
                                } else {
                                    ""
                                }
                                "Partial sync$profileStatus$addonStatus: ${(it + warnings).distinct().joinToString("; ").take(110)}"
                            } ?: warnings.takeIf { it.isNotEmpty() }?.let {
                                val profileStatus = targetProfile?.let { " on $it" }.orEmpty()
                                "Synced with warnings$profileStatus: ${it.joinToString("; ").take(110)}"
                            } ?: buildString {
                                append("Synced ✓  ")
                                append("↑${up.watchProgress} ↓${down.watchProgress} in-progress · ")
                                if (up.profiles + down.profiles > 0) {
                                    append("↑${up.profiles} ↓${down.profiles} profiles · ")
                                }
                                if (up.watchedItems + down.watchedItems > 0) {
                                    append("↑${up.watchedItems} ↓${down.watchedItems} watched · ")
                                }
                                append("↑${up.library} ↓${down.library} saved")
                                if (up.collections + down.collections > 0) {
                                    append(" · ↑${up.collections} ↓${down.collections} collections")
                                }
                                if (up.plugins + down.plugins > 0) append(" · ${up.plugins + down.plugins} plugins")
                                if (up.addons + down.addons > 0) append(" · ${up.addons + down.addons} addons")
                                targetProfile?.let { append(" · target $it") }
                            }
                        }
                        pendingDeletes.isFailure -> "Error: ${
                            pendingDeletes.exceptionOrNull()?.message?.take(90)
                                ?: "library deletion sync failed"
                        }"
                        push.isSuccess -> "Pushed ✓  (pull unavailable)"
                        pull.isSuccess -> {
                            val down = pull.getOrThrow()
                            val issues = (down.errors + down.warnings).distinct()
                            when {
                                down.errors.isNotEmpty() ->
                                    "Partial pull: ${issues.joinToString("; ").take(150)}"
                                !push.isSuccess ->
                                    "Pulled ✓ (upload failed: ${push.exceptionOrNull()?.message?.take(90) ?: "unknown error"})" +
                                        down.warnings.takeIf { it.isNotEmpty() }
                                            ?.let { " · ${it.joinToString("; ").take(100)}" }.orEmpty()
                                down.warnings.isNotEmpty() ->
                                    "Pulled with warnings: ${down.warnings.joinToString("; ").take(150)}"
                                else ->
                                    "Pulled ✓  ${down.profiles} profiles · ${down.watchProgress} watching · ${down.library} saved · ${down.collections} collections"
                            }
                        }
                        else -> "Error: ${
                            (push.exceptionOrNull() ?: pull.exceptionOrNull())
                                ?.message?.take(90) ?: "Nuvio sync failed"
                        }"
                    }
                }
            }) { Text(if (isTv) "Sync now" else "Sync ↕") }
            TextButton(onClick = {
                scope.launch {
                    runCatching { nuvioSvc.signOut(accessToken) }
                    sl.settings.clearNuvioSession()
                    syncStatus = ""
                }
            }) { Text("Sign out") }
        } else {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp),
            )
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { if (!busy) { showDialog = false; errorMsg = "" } },
            title = { Text("Sign in to Nuvio") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Enter your Nuvio account credentials to sync profiles, plugins, addons, and watch history across devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = emailInput,
                        onValueChange = { emailInput = it; errorMsg = "" },
                        label = { Text("Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        ),
                        enabled = !busy,
                    )
                    OutlinedTextField(
                        value = passInput,
                        onValueChange = { passInput = it; errorMsg = "" },
                        label = { Text("Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        trailingIcon = {
                            IconButton(onClick = { showPass = !showPass }) {
                                Icon(
                                    if (showPass) Icons.Default.Visibility else Icons.Default.VolumeOff,
                                    contentDescription = if (showPass) "Hide password" else "Show password",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        enabled = !busy,
                    )
                    if (errorMsg.isNotBlank()) {
                        Text(
                            errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (busy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (emailInput.isBlank() || passInput.isBlank()) {
                            errorMsg = "Email and password are required"
                            return@TextButton
                        }
                        busy = true; errorMsg = ""
                        scope.launch {
                            val result = nuvioSvc.signIn(emailInput.trim(), passInput)
                            busy = false
                            result.fold(
                                onSuccess = { session ->
                                    val userEmail = session.user?.email ?: emailInput.trim()
                                    val userId = session.user?.id ?: ""
                                    didAutoSync = true
                                    sl.settings.setNuvioSession(
                                        session.access_token,
                                        session.refresh_token,
                                        userEmail,
                                        userId,
                                    )
                                    showDialog = false
                                    emailInput = ""; passInput = ""; errorMsg = ""
                                    syncStatus = "Syncing your data…"
                                    // Use the same refresh-aware path as background and manual sync.
                                    scope.launch {
                                        val sync = com.streamcloud.app.data.nuvio.NuvioAutoSync
                                            .syncNowDetailed(context.applicationContext)
                                        syncStatus = sync.fold(
                                            onSuccess = { outcome ->
                                                val down = outcome.pull
                                                val up = outcome.push
                                                val warnings = down.warnings.distinct()
                                                when {
                                                    warnings.isNotEmpty() ->
                                                        "Synced with warnings: ${warnings.joinToString("; ").take(150)}"
                                                    else -> buildString {
                                                        append("Synced ✓  ")
                                                        if (down.profiles + up.profiles > 0) append("${down.profiles + up.profiles} profiles · ")
                                                        if (down.watchProgress + up.watchProgress > 0) append("${down.watchProgress + up.watchProgress} watching · ")
                                                        if (down.watchedItems + up.watchedItems > 0) append("${down.watchedItems + up.watchedItems} watched · ")
                                                        if (down.library + up.library > 0) append("${down.library + up.library} saved · ")
                                                        if (down.collections + up.collections > 0) append("${down.collections + up.collections} collections · ")
                                                        if (down.addons + up.addons > 0) append("${down.addons + up.addons} addons · ")
                                                        if (down.plugins + up.plugins > 0) append("${down.plugins + up.plugins} plugins · ")
                                                    }.trimEnd(' ', '·').ifBlank { "Synced ✓" }
                                                }
                                            },
                                            onFailure = {
                                                "Signed in ✓  (sync failed: ${it.message?.take(90) ?: "unknown error"})"
                                            },
                                        )
                                    }
                                },
                                onFailure = { errorMsg = it.message ?: "Sign in failed" },
                            )
                        }
                    },
                    enabled = !busy,
                ) { Text("Sign in") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false; errorMsg = "" }, enabled = !busy) {
                    Text("Cancel")
                }
            },
        )
    }
}

private fun langDisplayName(code: String): String = when (code) {
    "en" -> "English"
    "es" -> "Spanish"
    "fr" -> "French"
    "de" -> "German"
    "pt" -> "Portuguese"
    "it" -> "Italian"
    "ja" -> "Japanese"
    "ko" -> "Korean"
    "zh" -> "Chinese"
    "ar" -> "Arabic"
    "hi" -> "Hindi"
    "ru" -> "Russian"
    else -> code.uppercase()
}
