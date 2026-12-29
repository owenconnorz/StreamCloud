package com.streamcloud.app.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.streamcloud.app.BuildConfig
import com.streamcloud.app.data.nuvio.HomeCatalogSyncPolicy
import com.streamcloud.app.data.nuvio.NuvioAccountScopeStore
import com.streamcloud.app.data.nuvio.NuvioStorageScope
import com.streamcloud.app.data.plugins.PinnedCsSection
import com.streamcloud.app.data.plugins.csHomeSectionsJson
import com.streamcloud.app.data.music.MusicProvider
import com.streamcloud.app.data.ytmusic.YtmSong
import com.streamcloud.app.player.SourceLanguageFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.URLDecoder
import java.net.URLEncoder

private val Context.dataStore by preferencesDataStore("streamcloud_settings")

private const val MAX_MUSIC_SPEED_DIAL_ITEMS = 27

private fun decodeMusicProviderOrder(raw: String?): List<MusicProvider> {
    val saved = raw.orEmpty()
        .split(',')
        .mapNotNull { id -> MusicProvider.entries.firstOrNull { it.id == id } }
        .distinct()
    return saved + MusicProvider.entries.filterNot { it in saved }
}

data class YtMusicAccountInfo(
    val id: String,
    val name: String,
    val avatar: String,
    val authUser: Int = 0,
)

internal fun preserveYtMusicAvatar(candidate: String, existing: String?): String =
    candidate.takeIf(String::isNotBlank) ?: existing.orEmpty()

@Serializable
private data class StoredYtMusicAccount(
    val id: String,
    val name: String,
    val avatar: String,
    val cookie: String,
    val authUser: Int = 0,
)

private val ytMusicAccountsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private fun encodeMusicSpeedDial(songs: List<YtmSong>): String =
    songs.joinToString("\n") { song ->
        listOf(
            song.videoId,
            song.title,
            song.artist,
            song.album.orEmpty(),
            song.thumbnail.orEmpty(),
            song.durationSeconds?.toString().orEmpty(),
            song.isVideo.toString(),
        ).joinToString("|") { URLEncoder.encode(it, "UTF-8") }
    }

private fun decodeMusicSpeedDial(raw: String): List<YtmSong> =
    raw.lineSequence()
        .mapNotNull { line ->
            val fields = line.split("|")
            if (fields.size != 7) return@mapNotNull null
            val videoId = runCatching { URLDecoder.decode(fields[0], "UTF-8") }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            fun decode(index: Int): String =
                runCatching { URLDecoder.decode(fields[index], "UTF-8") }.getOrDefault("")
            YtmSong(
                videoId = videoId,
                title = decode(1),
                artist = decode(2),
                album = decode(3).takeIf { it.isNotBlank() },
                thumbnail = decode(4).takeIf { it.isNotBlank() },
                durationSeconds = decode(5).toLongOrNull(),
                isVideo = decode(6).toBoolean(),
            )
        }
        .distinctBy { it.videoId }
        .take(MAX_MUSIC_SPEED_DIAL_ITEMS)
        .toList()

object SettingsKeys {
    val BACKEND_URL = stringPreferencesKey("backend_url")
    val AI_PROVIDER = stringPreferencesKey("ai_provider")
    val AI_MODEL = stringPreferencesKey("ai_model")
    val NSFW_ENABLED = booleanPreferencesKey("nsfw_enabled")
    val VIDEO_QUALITY = stringPreferencesKey("video_quality")
    val SOURCE_QUALITY_FILTER_ENABLED = booleanPreferencesKey("source_quality_filter_enabled")
    val SOURCE_QUALITY_FILTER_QUALITIES = stringPreferencesKey("source_quality_filter_qualities")
    val SOURCE_LANGUAGE_FILTER_ENABLED = booleanPreferencesKey("source_language_filter_enabled")
    val SOURCE_LANGUAGE_FILTER_LANGUAGES = stringPreferencesKey("source_language_filter_languages")
    val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
    val EXTERNAL_LINKS_IN_BROWSER = booleanPreferencesKey("ext_links_in_browser")
    val AUTOPLAY_NEXT = booleanPreferencesKey("autoplay_next")
    val SUBTITLES_ENABLED = booleanPreferencesKey("subs_enabled")
    val DOWNLOAD_OVER_WIFI_ONLY = booleanPreferencesKey("dl_wifi_only")
    val SAFE_MODE_PIN = stringPreferencesKey("safe_mode_pin")
    val THEME = stringPreferencesKey("theme")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val DYNAMIC_THEME_PALETTE_STYLE = stringPreferencesKey("dynamic_theme_palette_style")
    val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
    val EQ_PRESET = stringPreferencesKey("eq_preset")
    val BASS_BOOST = booleanPreferencesKey("bass_boost")
    val HF_TOKEN = stringPreferencesKey("hf_token")
    val HOME_COLLECTIONS = stringPreferencesKey("home_collections")
    val YT_MUSIC_COOKIE = stringPreferencesKey("yt_music_cookie")
    val YT_MUSIC_USER_NAME = stringPreferencesKey("yt_music_user_name")
    val YT_MUSIC_USER_AVATAR = stringPreferencesKey("yt_music_user_avatar")
    val GOOGLE_DEVICE_AVATAR = stringPreferencesKey("google_device_avatar")
    val YT_MUSIC_ACCOUNTS = stringPreferencesKey("yt_music_accounts")
    val YT_MUSIC_ACTIVE_ACCOUNT_ID = stringPreferencesKey("yt_music_active_account_id")
    val NAV_TAB_ORDER = stringPreferencesKey("nav_tab_order")
    val PLAYLIST_THUMBS = stringPreferencesKey("playlist_thumbs")
    val UI_MODE = stringPreferencesKey("ui_mode")
    val ADULT_REDDIT_SUBS = stringPreferencesKey("adult_reddit_subs")
    val COLOR_PALETTE = stringPreferencesKey("color_palette")


    val NEW_PLAYER_DESIGN       = booleanPreferencesKey("new_player_design")


    val SKIP_SILENCE            = booleanPreferencesKey("skip_silence")
    val KEEP_SCREEN_ON          = booleanPreferencesKey("keep_screen_on")
    val PERSISTENT_QUEUE        = booleanPreferencesKey("persistent_queue")
    val CROSSFADE_DURATION      = stringPreferencesKey("crossfade_duration")


    val LISTEN_HISTORY_ENABLED  = booleanPreferencesKey("listen_history_enabled")
    val PAUSE_LISTEN_HISTORY    = booleanPreferencesKey("pause_listen_history")


    val SAFE_SEARCH             = booleanPreferencesKey("safe_search")
    val EXPLICIT_CONTENT        = booleanPreferencesKey("explicit_content")
    val CONTENT_LANGUAGE        = stringPreferencesKey("content_language")
    val CONTENT_COUNTRY         = stringPreferencesKey("content_country")


    val LYRICS_SOURCE           = stringPreferencesKey("lyrics_source")
    val SYNCED_LYRICS           = booleanPreferencesKey("synced_lyrics")


    val LOUDNESS_NORMALIZATION  = booleanPreferencesKey("loudness_normalization")


    val CANVAS_ENABLED = booleanPreferencesKey("canvas_enabled")
    val YT_MUSIC_CANVAS_ENABLED = booleanPreferencesKey("yt_music_canvas_enabled")
    val POSTER_STYLE = stringPreferencesKey("poster_style")

    val DYNAMIC_MINI_PLAYER_THEME = booleanPreferencesKey("dynamic_mini_player_theme")
    val NAV_LABELS                = booleanPreferencesKey("nav_labels")

    val SPOTIFY_COOKIE    = stringPreferencesKey("spotify_cookie")
    val SPOTIFY_USER_NAME = stringPreferencesKey("spotify_user_name")

    val CS_HOME_SECTIONS  = stringPreferencesKey("cs_home_sections")
    val STREMIO_HOME_CATALOGS = stringPreferencesKey("stremio_home_catalogs")
    val STREMIO_CATALOG_ORDER = stringPreferencesKey("stremio_catalog_order")
    val DELETED_MANAGED_COLLECTIONS = stringPreferencesKey("deleted_managed_collections")

    // Home Layout
    val HOME_SHOW_HERO       = booleanPreferencesKey("home_show_hero")
    val HOME_HIDE_UNRELEASED = booleanPreferencesKey("home_hide_unreleased")
    val HOME_HIDE_UNDERLINE  = booleanPreferencesKey("home_hide_underline")
    val HOME_CARD_STYLE      = stringPreferencesKey("home_card_style")

    val SMART_TRIMMER          = booleanPreferencesKey("smart_trimmer")
    val VIDEO_CACHE_MAX_MB     = stringPreferencesKey("video_cache_max_mb")
    val IMAGE_CACHE_MAX_MB     = stringPreferencesKey("image_cache_max_mb")
    val POSTER_CACHE_MAX_COUNT = stringPreferencesKey("poster_cache_max_count")

    val NUVIO_ACCESS_TOKEN  = stringPreferencesKey("nuvio_access_token")
    val NUVIO_REFRESH_TOKEN = stringPreferencesKey("nuvio_refresh_token")
    val NUVIO_EMAIL         = stringPreferencesKey("nuvio_email")
    val NUVIO_USER_ID       = stringPreferencesKey("nuvio_user_id")

    val MUSIC_SEARCH_HISTORY  = stringPreferencesKey("music_search_history")
    val MOVIE_SEARCH_HISTORY  = stringPreferencesKey("movie_search_history")
    val YOUTUBE_SEARCH_HISTORY = stringPreferencesKey("youtube_search_history")
    val YOUTUBE_START_PAGE = stringPreferencesKey("youtube_start_page")
    val YOUTUBE_SEARCH_FILTER = stringPreferencesKey("youtube_search_filter")
    val YOUTUBE_FEED_PREVIEWS = booleanPreferencesKey("youtube_feed_previews")
    val YOUTUBE_SAVE_SEARCH_HISTORY = booleanPreferencesKey("youtube_save_search_history")
    val YOUTUBE_PLAYBACK_SPEED = stringPreferencesKey("youtube_playback_speed")
    val DJ_VOICE_PRESET       = stringPreferencesKey("dj_voice_preset")
    val MUSIC_SPEED_DIAL      = stringPreferencesKey("music_speed_dial")

    // Movies / video
    val INTRO_DB_API_KEY      = stringPreferencesKey("intro_db_api_key")
    val SUBTITLE_SOURCE       = stringPreferencesKey("subtitle_source")
    val PARENTAL_GUIDE        = booleanPreferencesKey("parental_guide_enabled")
    val HOLD_TO_SPEED_ENABLED = booleanPreferencesKey("hold_to_speed_enabled")
    val HOLD_TO_SPEED_VALUE   = stringPreferencesKey("hold_to_speed_value")
    val ADULT_LOCK_ENABLED    = booleanPreferencesKey("adult_lock_enabled")
    val MOVIE_AUDIO_FORMATS   = stringPreferencesKey("movie_audio_formats")

    // Playback behaviour
    val SEEK_INCREMENT_SECONDS     = stringPreferencesKey("seek_increment_seconds")
    val DEFAULT_PLAYBACK_SPEED     = stringPreferencesKey("default_playback_speed")
    val PREFERRED_AUDIO_LANG       = stringPreferencesKey("preferred_audio_lang")
    val PREFERRED_SUBTITLE_LANG    = stringPreferencesKey("preferred_subtitle_lang")
    val HARDWARE_DECODING          = booleanPreferencesKey("hardware_decoding")
    val DECODER_FALLBACK           = booleanPreferencesKey("decoder_fallback")
    val TUNNELED_PLAYBACK          = booleanPreferencesKey("tunneled_playback")
    val MATCH_DISPLAY_FRAME_RATE   = booleanPreferencesKey("match_display_frame_rate")
    val PIP_ENABLED                = booleanPreferencesKey("pip_enabled")
    val GESTURE_VOLUME_ENABLED     = booleanPreferencesKey("gesture_volume_enabled")
    val GESTURE_BRIGHTNESS_ENABLED = booleanPreferencesKey("gesture_brightness_enabled")
    val RESUME_PLAYBACK            = booleanPreferencesKey("resume_playback")
    val REUSE_LAST_PLAYBACK_SOURCE = booleanPreferencesKey("reuse_last_playback_source")
    val AUTOPLAY_BEST_STREAM       = booleanPreferencesKey("autoplay_best_stream")
    val AUTOPLAY_FASTEST_FIRST     = booleanPreferencesKey("autoplay_fastest_first")
    val STREAM_PROVIDER_PRIORITY_ORDER = stringPreferencesKey("stream_provider_priority_order")
    val STREAM_PROVIDER_PRIORITY_SELECTED_ORDER = stringPreferencesKey("stream_provider_priority_selected_order")

    // Trakt
    val TRAKT_USERNAME  = stringPreferencesKey("trakt_username")
    val TRAKT_CLIENT_ID = stringPreferencesKey("trakt_client_id")
    val TRAKT_TOKEN     = stringPreferencesKey("trakt_token")

    // Simkl
    val SIMKL_ACCESS_TOKEN = stringPreferencesKey("simkl_access_token")
    val SIMKL_CLIENT_ID    = stringPreferencesKey("simkl_client_id")

    // Adult
    val ADULT_SOURCE       = stringPreferencesKey("adult_source")
    val REDDIT_USERNAME    = stringPreferencesKey("reddit_username")
    val PORNHUB_SIGNED_IN  = booleanPreferencesKey("pornhub_signed_in")
    val XHAMSTER_SIGNED_IN = booleanPreferencesKey("xhamster_signed_in")
    val XFREE_SIGNED_IN    = booleanPreferencesKey("xfree_signed_in")
    val XNXX_SESSION_SAVED = booleanPreferencesKey("xnxx_session_saved")
    val XHAMSTER_ORIENTATION = stringPreferencesKey("xhamster_orientation")
    val AGE_GATE_CONFIRMED = booleanPreferencesKey("age_gate_confirmed")

    // Nav
    val NAV_HIDDEN_TABS    = stringPreferencesKey("nav_hidden_tabs")
    val NAV_LIQUID_GLASS   = booleanPreferencesKey("nav_liquid_glass")
    val STARTUP_UPDATE_PROMPT_DISMISSED_TAG = stringPreferencesKey("startup_update_prompt_dismissed_tag")
    val UPDATE_INSTALL_METHOD = stringPreferencesKey("update_install_method")
    val UPDATE_AUTO_CHECK = booleanPreferencesKey("update_auto_check")
    val UPDATE_NIGHTLY_BUILDS = booleanPreferencesKey("update_nightly_builds")
    val UPDATE_AUTO_INSTALL = booleanPreferencesKey("update_auto_install")
    val UPDATE_NOTIFICATIONS = booleanPreferencesKey("update_notifications")

    // Discord RPC
    val DISCORD_RPC_ENABLED     = booleanPreferencesKey("discord_rpc_enabled")
    val DISCORD_TOKEN           = stringPreferencesKey("discord_token")
    val DISCORD_RPC_APP_NAME    = stringPreferencesKey("discord_rpc_app_name")
    val DISCORD_RPC_SHOW_TITLE  = booleanPreferencesKey("discord_rpc_show_title")
    val DISCORD_RPC_SHOW_ARTIST = booleanPreferencesKey("discord_rpc_show_artist")
    val DISCORD_RPC_TIMESTAMPS  = booleanPreferencesKey("discord_rpc_timestamps")
    val DISCORD_RPC_TS_MODE     = stringPreferencesKey("discord_rpc_ts_mode")
    val DISCORD_RPC_SHOW_ART    = booleanPreferencesKey("discord_rpc_show_art")
    val DISCORD_RPC_CLEAR_PAUSE = booleanPreferencesKey("discord_rpc_clear_pause")
    val DISCORD_RPC_SHOW_BUTTON = booleanPreferencesKey("discord_rpc_show_button")
    val DISCORD_RPC_ACT_TYPE    = stringPreferencesKey("discord_rpc_act_type")

    // Android Auto. The section identifiers are intentionally stable service-facing values.
    val ANDROID_AUTO_VISIBLE_SECTIONS = stringPreferencesKey("android_auto_visible_sections")
    val ANDROID_AUTO_SECTION_ORDER    = stringPreferencesKey("android_auto_section_order")
    val ANDROID_AUTO_QUICK_ADD_DESTINATION = stringPreferencesKey("android_auto_quick_add_destination")
    val ANDROID_AUTO_SHOW_YT_SUGGESTIONS = booleanPreferencesKey("android_auto_show_yt_suggestions")
    val ANDROID_AUTO_SONGS_SEARCH_LIMIT = stringPreferencesKey("android_auto_songs_search_limit")
    val ANDROID_AUTO_PINNED_PLAYLISTS = stringPreferencesKey("android_auto_pinned_playlists")
    val ANDROID_AUTO_PLAYLIST_PLAYBACK_MODE = stringPreferencesKey("android_auto_playlist_playback_mode")
    val ANDROID_AUTO_SONG_PLAYBACK_MODE = stringPreferencesKey("android_auto_song_playback_mode")
    val ANDROID_AUTO_VOICE_SEARCH_CONFLICT = stringPreferencesKey("android_auto_voice_search_conflict")
}

class SettingsRepository(private val context: Context) {
    private val musicProviderKey = stringPreferencesKey("music_home_provider")
    private val musicProviderOrderKey = stringPreferencesKey("music_home_provider_order")
    private val spotifyLibraryGridViewKey = booleanPreferencesKey("spotify_library_grid_view")
    val musicHomeProvider: Flow<com.streamcloud.app.data.music.MusicProvider> =
        context.dataStore.data.map {
            com.streamcloud.app.data.music.MusicProvider.fromId(it[musicProviderKey])
        }

    val musicProviderOrder: Flow<List<MusicProvider>> = context.dataStore.data.map { prefs ->
        decodeMusicProviderOrder(prefs[musicProviderOrderKey])
    }

    suspend fun setMusicProviderOrder(order: List<MusicProvider>) {
        val normalized = order.distinct()
        require(
            normalized.size == MusicProvider.entries.size &&
                normalized.toSet() == MusicProvider.entries.toSet(),
        ) { "Music source order must include each built-in source exactly once." }
        context.dataStore.edit { prefs ->
            prefs[musicProviderOrderKey] = normalized.joinToString(",") { it.id }
        }
    }

    val spotifyLibraryGridView: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[spotifyLibraryGridViewKey] ?: false
    }

    suspend fun setSpotifyLibraryGridView(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[spotifyLibraryGridViewKey] = enabled }
    }

    suspend fun setMusicHomeProvider(provider: com.streamcloud.app.data.music.MusicProvider) {
        context.dataStore.edit { it[musicProviderKey] = provider.id }
    }
    private val installedMusicProvidersKey = stringPreferencesKey("installed_music_providers")
    private val musicProviderRepositoriesKey = stringPreferencesKey("music_provider_repositories")
    val installedMusicProviders: Flow<Map<String, Int>> = context.dataStore.data.map { prefs ->
        prefs[installedMusicProvidersKey].orEmpty().split(',').mapNotNull { item ->
            val p = item.split(':', limit = 2); val v = p.getOrNull(1)?.toIntOrNull()
            if (p.size == 2 && p[0].matches(Regex("[a-z0-9_-]{1,40}")) && v != null && v > 0) p[0] to v else null
        }.toMap()
    }
    suspend fun setInstalledMusicProvider(id: String, version: Int?) = context.dataStore.edit { prefs ->
        val values = prefs[installedMusicProvidersKey].orEmpty().split(',').mapNotNull { item ->
            val p = item.split(':', limit = 2); p.getOrNull(1)?.toIntOrNull()?.let { p[0] to it }
        }.toMap().toMutableMap()
        if (version == null) values.remove(id) else values[id] = version
        if (values.isEmpty()) prefs.remove(installedMusicProvidersKey)
        else prefs[installedMusicProvidersKey] = values.toSortedMap().entries.joinToString(",") { "${it.key}:${it.value}" }
        if (version == null && prefs[musicProviderKey] == id) prefs[musicProviderKey] = com.streamcloud.app.data.music.MusicProvider.YouTubeMusic.id
    }

    val musicProviderRepositories: Flow<List<String>> = context.dataStore.data.map { prefs ->
        prefs[musicProviderRepositoriesKey].orEmpty().split('\n').filter(String::isNotBlank).distinct()
    }
    suspend fun addMusicProviderRepository(url: String) {
        val normalized = com.streamcloud.app.data.music.MusicProviderCatalogRepository.normalizeRepositoryUrl(url)
        context.dataStore.edit { prefs ->
            val existing = prefs[musicProviderRepositoriesKey].orEmpty().split('\n').filter(String::isNotBlank).toMutableList()
            require(normalized in existing || existing.size < 10) { "You can add up to 10 provider repositories." }
            if (normalized !in existing) { existing += normalized; prefs[musicProviderRepositoriesKey] = existing.joinToString("\n") }
        }
    }
    suspend fun removeMusicProviderRepository(url: String) {
        val normalized = com.streamcloud.app.data.music.MusicProviderCatalogRepository.normalizeRepositoryUrl(url)
        context.dataStore.edit { prefs ->
            val remaining = prefs[musicProviderRepositoriesKey].orEmpty().split('\n').filter { it.isNotBlank() && it != normalized }
            if (remaining.isEmpty()) prefs.remove(musicProviderRepositoriesKey) else prefs[musicProviderRepositoriesKey] = remaining.joinToString("\n")
            if (remaining.isEmpty() && prefs[musicProviderKey] == com.streamcloud.app.data.music.MusicProvider.Spotify.id) {
                prefs[musicProviderKey] = com.streamcloud.app.data.music.MusicProvider.YouTubeMusic.id
            }
        }
    }

    val backendUrl: Flow<String> = context.dataStore.data.map {
        it[SettingsKeys.BACKEND_URL] ?: BuildConfig.DEFAULT_BACKEND_URL
    }
    val aiProvider: Flow<String> = context.dataStore.data.map { it[SettingsKeys.AI_PROVIDER] ?: "openai" }
    val aiModel: Flow<String> = context.dataStore.data.map { it[SettingsKeys.AI_MODEL] ?: "gpt-5.1" }
    val nsfwEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.NSFW_ENABLED] ?: false }
    val videoQuality: Flow<String> = context.dataStore.data.map { it[SettingsKeys.VIDEO_QUALITY] ?: "auto" }
    val sourceQualityFilterEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[SettingsKeys.SOURCE_QUALITY_FILTER_ENABLED] ?: false }
    val sourceQualityFilterQualities: Flow<Set<String>> = context.dataStore.data.map {
        it[SettingsKeys.SOURCE_QUALITY_FILTER_QUALITIES]
            ?.split(',')
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            ?.toSet()
            ?: "4K,1440p,1080p".split(',').toSet()
    }
    val sourceLanguageFilterEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[SettingsKeys.SOURCE_LANGUAGE_FILTER_ENABLED] ?: false }
    val sourceLanguageFilterLanguages: Flow<Set<String>> = context.dataStore.data.map { preferences ->
        val savedSelection = preferences[SettingsKeys.SOURCE_LANGUAGE_FILTER_LANGUAGES]
            ?.split(',')
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            ?.toSet()
        SourceLanguageFilter.normalizeSavedSelection(savedSelection)
    }
    val audioQuality: Flow<String> = context.dataStore.data.map { it[SettingsKeys.AUDIO_QUALITY] ?: "high" }
    val externalLinksInBrowser: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.EXTERNAL_LINKS_IN_BROWSER] ?: true }
    val autoplayNext: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.AUTOPLAY_NEXT] ?: true }
    val subtitlesEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.SUBTITLES_ENABLED] ?: true }
    val downloadOverWifiOnly: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.DOWNLOAD_OVER_WIFI_ONLY] ?: true }
    val safeModePin: Flow<String> = context.dataStore.data.map { it[SettingsKeys.SAFE_MODE_PIN] ?: "" }
    val theme: Flow<String> = context.dataStore.data.map { it[SettingsKeys.THEME] ?: "dark" }
    val dynamicColor: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.DYNAMIC_COLOR] ?: false }
    val dynamicThemePaletteStyle: Flow<String> =
        context.dataStore.data.map { it[SettingsKeys.DYNAMIC_THEME_PALETTE_STYLE] ?: "dynamic" }
    val eqEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.EQ_ENABLED] ?: false }
    val eqPreset: Flow<String> = context.dataStore.data.map { it[SettingsKeys.EQ_PRESET] ?: "flat" }
    val bassBoost: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.BASS_BOOST] ?: false }
    val falApiKey: Flow<String> = context.dataStore.data.map { it[SettingsKeys.HF_TOKEN] ?: "" }
    val hfToken: Flow<String> = context.dataStore.data.map { it[SettingsKeys.HF_TOKEN] ?: "" }


    val homeCollectionsCsv: Flow<String?> = context.dataStore.data.map { it[SettingsKeys.HOME_COLLECTIONS] }

    val stremioDisabledCatalogsCsv: Flow<String?> = context.dataStore.data.map { it[SettingsKeys.STREMIO_HOME_CATALOGS] }
    val stremioCatalogOrderCsv:    Flow<String?> = context.dataStore.data.map { it[SettingsKeys.STREMIO_CATALOG_ORDER] }

    suspend fun setStremioCatalogOrder(keys: List<String>) =
        updateHomeCatalogSetting {
            it[SettingsKeys.STREMIO_CATALOG_ORDER] = keys.joinToString(",")
        }

    // Home Layout toggles
    val showHeroSection:       Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.HOME_SHOW_HERO]       ?: true  }
    val hideUnreleasedContent: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.HOME_HIDE_UNRELEASED] ?: false }
    val hideCatalogUnderline:  Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.HOME_HIDE_UNDERLINE]  ?: false }
    val homeCardStyle: Flow<String> = context.dataStore.data.map {
        it[SettingsKeys.HOME_CARD_STYLE]?.takeIf { style ->
            style in setOf("portrait", "landscape", "expanding")
        } ?: "expanding"
    }

    suspend fun setShowHeroSection(v: Boolean) =
        updateHomeCatalogSetting { it[SettingsKeys.HOME_SHOW_HERO] = v }

    suspend fun setHideUnreleasedContent(v: Boolean) =
        updateHomeCatalogSetting { it[SettingsKeys.HOME_HIDE_UNRELEASED] = v }

    suspend fun setHideCatalogUnderline(v: Boolean) =
        updateHomeCatalogSetting { it[SettingsKeys.HOME_HIDE_UNDERLINE] = v }

    suspend fun setHomeCardStyle(style: String) {
        require(style in setOf("portrait", "landscape", "expanding")) {
            "Home card style must be portrait, landscape, or expanding."
        }
        context.dataStore.edit { it[SettingsKeys.HOME_CARD_STYLE] = style }
    }

    private fun homeCatalogSyncBaselineKey(scope: NuvioStorageScope) =
        stringPreferencesKey("home_catalog_sync_baseline_v1_${scope.storageKey}")

    private fun homeCatalogSyncDirtyKey(scope: NuvioStorageScope) =
        longPreferencesKey("home_catalog_sync_dirty_v1_${scope.storageKey}")

    private suspend fun currentHomeCatalogSyncScope(): NuvioStorageScope {
        val services = ServiceLocator.get(context.applicationContext)
        val userId = services.settings.nuvioUserId.first().trim()
        val localProfileId = services.profiles.currentActiveId()
            ?.takeIf { it.isNotBlank() }
            ?: services.profiles.currentProfiles().firstOrNull()?.id
            ?: "default"
        return NuvioStorageScope(userId, localProfileId)
    }

    private suspend fun updateHomeCatalogSetting(update: (MutablePreferences) -> Unit) {
        val scope = currentHomeCatalogSyncScope()
        val dirtyKey = homeCatalogSyncDirtyKey(scope)
        context.dataStore.edit { prefs ->
            update(prefs)
            prefs[dirtyKey] = (prefs[dirtyKey] ?: 0L) + 1L
        }
        com.streamcloud.app.data.nuvio.NuvioAutoSync.request(context)
    }

    suspend fun homeCatalogSyncSnapshot(): JsonObject =
        homeCatalogSyncSnapshot(context.dataStore.data.first())

    private fun homeCatalogSyncSnapshot(prefs: Preferences): JsonObject {
        val sections = prefs[SettingsKeys.CS_HOME_SECTIONS]?.let { raw ->
            val parsed = runCatching { Json.parseToJsonElement(raw) }
                .getOrElse { error("Could not read the local CloudStream home layout") }
            parsed as? JsonArray
                ?: error("The local CloudStream home layout is not a list")
        } ?: JsonArray(emptyList())
        return buildJsonObject {
            put("schema_version", 1)
            put("home_collections_csv", prefs[SettingsKeys.HOME_COLLECTIONS]?.let { JsonPrimitive(it) } ?: JsonNull)
            put("show_hero_section", prefs[SettingsKeys.HOME_SHOW_HERO] ?: true)
            put("hide_unreleased_content", prefs[SettingsKeys.HOME_HIDE_UNRELEASED] ?: false)
            put("hide_catalog_underline", prefs[SettingsKeys.HOME_HIDE_UNDERLINE] ?: false)
            put("stremio_disabled_catalogs_csv", prefs[SettingsKeys.STREMIO_HOME_CATALOGS]?.let { JsonPrimitive(it) } ?: JsonNull)
            put("stremio_catalog_order_csv", prefs[SettingsKeys.STREMIO_CATALOG_ORDER]?.let { JsonPrimitive(it) } ?: JsonNull)
            put("cs_home_sections", sections)
        }
    }

    suspend fun applyHomeCatalogSyncSnapshotIfUnchanged(
        snapshot: JsonObject,
        userId: String,
        localProfileId: String,
    ): Boolean {
        require(userId.isNotBlank()) { "Cannot apply home settings without a Nuvio account ID" }
        require(localProfileId.isNotBlank()) { "Cannot apply home settings without a local profile ID" }

        val scope = NuvioStorageScope(userId.trim(), localProfileId.trim())
        val signedInDirtyKey = homeCatalogSyncDirtyKey(scope)
        val signedOutDirtyKey = homeCatalogSyncDirtyKey(NuvioStorageScope("", scope.localProfileId))
        val baselineKey = homeCatalogSyncBaselineKey(scope)
        var applied = false

        context.dataStore.edit { prefs ->
            val localSnapshot = homeCatalogSyncSnapshot(prefs)
            val mayApply = HomeCatalogSyncPolicy.shouldApplyRemoteSnapshot(
                localSnapshot = localSnapshot,
                lastAcknowledgedSnapshot = prefs[baselineKey],
                hasPendingLocalChanges =
                    prefs[signedInDirtyKey] != null || prefs[signedOutDirtyKey] != null,
                hasLegacyExplicitLocalValues = hasExplicitHomeCatalogValues(prefs),
            )
            if (mayApply) {
                applyHomeCatalogSyncSnapshot(prefs, snapshot)
                prefs[baselineKey] =
                    HomeCatalogSyncPolicy.canonicalSnapshot(homeCatalogSyncSnapshot(prefs))
                applied = true
            }
        }
        return applied
    }

    suspend fun acknowledgeHomeCatalogSyncSnapshot(
        userId: String,
        localProfileId: String,
        sentSnapshot: JsonObject,
    ) {
        require(userId.isNotBlank()) { "Cannot acknowledge home settings without a Nuvio account ID" }
        require(localProfileId.isNotBlank()) { "Cannot acknowledge home settings without a local profile ID" }

        val scope = NuvioStorageScope(userId.trim(), localProfileId.trim())
        val baselineKey = homeCatalogSyncBaselineKey(scope)
        val signedInDirtyKey = homeCatalogSyncDirtyKey(scope)
        val signedOutDirtyKey = homeCatalogSyncDirtyKey(NuvioStorageScope("", scope.localProfileId))
        val sentCanonical = HomeCatalogSyncPolicy.canonicalSnapshot(sentSnapshot)
        if (currentHomeCatalogSyncScope() != scope) return

        context.dataStore.edit { prefs ->
            prefs[baselineKey] = sentCanonical
            if (
                HomeCatalogSyncPolicy.isSentSnapshotStillCurrent(
                    currentLocalSnapshot = homeCatalogSyncSnapshot(prefs),
                    sentSnapshot = sentSnapshot,
                )
            ) {
                prefs.remove(signedInDirtyKey)
                prefs.remove(signedOutDirtyKey)
            } else if (prefs[signedInDirtyKey] == null) {
                // A setting changed while the request was in flight. Keep it pending
                // so the next sync pushes the newer value instead of pulling over it.
                prefs[signedInDirtyKey] = 1L
            }
        }
    }

    private fun hasExplicitHomeCatalogValues(prefs: Preferences): Boolean =
        prefs[SettingsKeys.HOME_COLLECTIONS] != null ||
            prefs[SettingsKeys.STREMIO_HOME_CATALOGS] != null ||
            prefs[SettingsKeys.STREMIO_CATALOG_ORDER] != null ||
            prefs[SettingsKeys.CS_HOME_SECTIONS] != null ||
            prefs[SettingsKeys.HOME_SHOW_HERO]?.let { !it } == true ||
            prefs[SettingsKeys.HOME_HIDE_UNRELEASED] == true ||
            prefs[SettingsKeys.HOME_HIDE_UNDERLINE] == true

    private fun applyHomeCatalogSyncSnapshot(
        prefs: MutablePreferences,
        snapshot: JsonObject,
    ) {
        snapshot["home_collections_csv"]?.let { value ->
            val raw = if (value == JsonNull) null else value.jsonPrimitive.contentOrNull
            if (raw == null) prefs.remove(SettingsKeys.HOME_COLLECTIONS)
            else prefs[SettingsKeys.HOME_COLLECTIONS] = raw
        }
        snapshot["show_hero_section"]?.jsonPrimitive?.booleanOrNull?.let {
            prefs[SettingsKeys.HOME_SHOW_HERO] = it
        }
        snapshot["hide_unreleased_content"]?.jsonPrimitive?.booleanOrNull?.let {
            prefs[SettingsKeys.HOME_HIDE_UNRELEASED] = it
        }
        snapshot["hide_catalog_underline"]?.jsonPrimitive?.booleanOrNull?.let {
            prefs[SettingsKeys.HOME_HIDE_UNDERLINE] = it
        }
        snapshot["stremio_disabled_catalogs_csv"]?.let { value ->
            val raw = if (value == JsonNull) null else value.jsonPrimitive.contentOrNull
            if (raw == null) prefs.remove(SettingsKeys.STREMIO_HOME_CATALOGS)
            else prefs[SettingsKeys.STREMIO_HOME_CATALOGS] = raw
        }
        snapshot["stremio_catalog_order_csv"]?.let { value ->
            val raw = if (value == JsonNull) null else value.jsonPrimitive.contentOrNull
            if (raw == null) prefs.remove(SettingsKeys.STREMIO_CATALOG_ORDER)
            else prefs[SettingsKeys.STREMIO_CATALOG_ORDER] = raw
        }
        snapshot["cs_home_sections"]?.let { sections ->
            val raw = sections.toString()
            val decoded = runCatching {
                csHomeSectionsJson.decodeFromString<List<PinnedCsSection>>(raw)
            }.getOrElse { error("Invalid CloudStream home settings received from Nuvio") }
            prefs[SettingsKeys.CS_HOME_SECTIONS] = csHomeSectionsJson.encodeToString(decoded)
        }
    }

    /** Set of "sourceAddonId::collectionName" keys the user has manually deleted. */
    val deletedManagedCollections: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[SettingsKeys.DELETED_MANAGED_COLLECTIONS]
            ?.split("||")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()
    }

    suspend fun addDeletedManagedCollection(key: String) = context.dataStore.edit { prefs ->
        val current = prefs[SettingsKeys.DELETED_MANAGED_COLLECTIONS]
            ?.split("||")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toMutableSet() ?: mutableSetOf()
        current.add(key)
        prefs[SettingsKeys.DELETED_MANAGED_COLLECTIONS] = current.joinToString("||")
    }


    private fun storedYtMusicAccounts(prefs: androidx.datastore.preferences.core.Preferences): List<StoredYtMusicAccount> {
        val encoded = prefs[SettingsKeys.YT_MUSIC_ACCOUNTS]
        val saved = encoded
            ?.let { runCatching { ytMusicAccountsJson.decodeFromString<List<StoredYtMusicAccount>>(it) }.getOrNull() }
            .orEmpty()
        if (saved.isNotEmpty()) return saved

        val legacyCookie = prefs[SettingsKeys.YT_MUSIC_COOKIE].orEmpty()
        if (legacyCookie.isBlank()) return emptyList()
        return listOf(
            StoredYtMusicAccount(
                id = "legacy",
                name = prefs[SettingsKeys.YT_MUSIC_USER_NAME].orEmpty(),
                avatar = prefs[SettingsKeys.YT_MUSIC_USER_AVATAR].orEmpty(),
                cookie = legacyCookie,
            ),
        )
    }

    private fun activeStoredYtMusicAccount(
        prefs: androidx.datastore.preferences.core.Preferences,
    ): StoredYtMusicAccount? {
        val accounts = storedYtMusicAccounts(prefs)
        val activeId = prefs[SettingsKeys.YT_MUSIC_ACTIVE_ACCOUNT_ID]
        return accounts.firstOrNull { it.id == activeId } ?: accounts.firstOrNull()
    }

    val ytMusicAccounts: Flow<List<YtMusicAccountInfo>> = context.dataStore.data.map { prefs ->
        storedYtMusicAccounts(prefs).map {
            YtMusicAccountInfo(id = it.id, name = it.name, avatar = it.avatar, authUser = it.authUser)
        }
    }
    val activeYtMusicAccountId: Flow<String?> = context.dataStore.data.map {
        activeStoredYtMusicAccount(it)?.id
    }
    val ytMusicCookie: Flow<String> = context.dataStore.data.map {
        activeStoredYtMusicAccount(it)?.cookie.orEmpty()
    }.distinctUntilChanged()
    val activeYtMusicAuthUser: Flow<Int> = context.dataStore.data.map {
        activeStoredYtMusicAccount(it)?.authUser ?: 0
    }.distinctUntilChanged()
    val ytMusicUserName: Flow<String> = context.dataStore.data.map {
        activeStoredYtMusicAccount(it)?.name.orEmpty()
    }
    val ytMusicUserAvatar: Flow<String> = context.dataStore.data.map {
        activeStoredYtMusicAccount(it)?.avatar.orEmpty()
    }
    val googleDeviceAvatar: Flow<String> = context.dataStore.data.map {
        it[SettingsKeys.GOOGLE_DEVICE_AVATAR].orEmpty()
    }


    val navTabOrderCsv: Flow<String?> = context.dataStore.data.map { it[SettingsKeys.NAV_TAB_ORDER] }


    val playlistThumbsJson: Flow<String> = context.dataStore.data.map {
        it[SettingsKeys.PLAYLIST_THUMBS] ?: "{}"
    }


    val uiMode: Flow<String> = context.dataStore.data.map {
        it[SettingsKeys.UI_MODE] ?: "Auto"
    }

    suspend fun setBackendUrl(url: String) = context.dataStore.edit { it[SettingsKeys.BACKEND_URL] = url }
    suspend fun setAiProvider(p: String) = context.dataStore.edit { it[SettingsKeys.AI_PROVIDER] = p }
    suspend fun setAiModel(m: String) = context.dataStore.edit { it[SettingsKeys.AI_MODEL] = m }
    suspend fun setNsfwEnabled(b: Boolean) = context.dataStore.edit { it[SettingsKeys.NSFW_ENABLED] = b }
    suspend fun setVideoQuality(q: String) = context.dataStore.edit { it[SettingsKeys.VIDEO_QUALITY] = q }
    suspend fun setSourceQualityFilterEnabled(enabled: Boolean) =
        context.dataStore.edit { it[SettingsKeys.SOURCE_QUALITY_FILTER_ENABLED] = enabled }
    suspend fun setSourceQualityFilterQualities(qualities: Set<String>) =
        context.dataStore.edit { it[SettingsKeys.SOURCE_QUALITY_FILTER_QUALITIES] = qualities.joinToString(",") }
    suspend fun setSourceLanguageFilterEnabled(enabled: Boolean) =
        context.dataStore.edit { it[SettingsKeys.SOURCE_LANGUAGE_FILTER_ENABLED] = enabled }
    suspend fun setSourceLanguageFilterLanguages(languages: Set<String>) =
        context.dataStore.edit { it[SettingsKeys.SOURCE_LANGUAGE_FILTER_LANGUAGES] = languages.joinToString(",") }
    suspend fun setAudioQuality(q: String) = context.dataStore.edit { it[SettingsKeys.AUDIO_QUALITY] = q }
    suspend fun setExternalLinksInBrowser(b: Boolean) = context.dataStore.edit { it[SettingsKeys.EXTERNAL_LINKS_IN_BROWSER] = b }
    suspend fun setAutoplayNext(b: Boolean) = context.dataStore.edit { it[SettingsKeys.AUTOPLAY_NEXT] = b }
    suspend fun setSubtitlesEnabled(b: Boolean) = context.dataStore.edit { it[SettingsKeys.SUBTITLES_ENABLED] = b }
    suspend fun setDownloadOverWifiOnly(b: Boolean) = context.dataStore.edit { it[SettingsKeys.DOWNLOAD_OVER_WIFI_ONLY] = b }
    suspend fun setSafeModePin(p: String) = context.dataStore.edit { it[SettingsKeys.SAFE_MODE_PIN] = p }
    suspend fun setTheme(t: String) = context.dataStore.edit { it[SettingsKeys.THEME] = t }
    suspend fun setDynamicColor(b: Boolean) = context.dataStore.edit { it[SettingsKeys.DYNAMIC_COLOR] = b }
    suspend fun setDynamicThemePaletteStyle(style: String) =
        context.dataStore.edit { it[SettingsKeys.DYNAMIC_THEME_PALETTE_STYLE] = style }
    suspend fun setEqEnabled(b: Boolean) = context.dataStore.edit { it[SettingsKeys.EQ_ENABLED] = b }
    suspend fun setEqPreset(p: String) = context.dataStore.edit { it[SettingsKeys.EQ_PRESET] = p }
    suspend fun setBassBoost(b: Boolean) = context.dataStore.edit { it[SettingsKeys.BASS_BOOST] = b }
    suspend fun setFalApiKey(k: String) = context.dataStore.edit { it[SettingsKeys.HF_TOKEN] = k }
    suspend fun setHfToken(k: String) = context.dataStore.edit { it[SettingsKeys.HF_TOKEN] = k }

    suspend fun setHomeCollections(ids: List<String>) =
        updateHomeCatalogSetting {
            it[SettingsKeys.HOME_COLLECTIONS] =
                if (ids.isEmpty()) "_none_" else ids.joinToString(",")
        }

    suspend fun setStremioDisabledCatalogs(keys: Set<String>) =
        updateHomeCatalogSetting {
            it[SettingsKeys.STREMIO_HOME_CATALOGS] = keys.joinToString(",")
        }

    suspend fun setNavTabOrder(ids: List<String>) =
        context.dataStore.edit { it[SettingsKeys.NAV_TAB_ORDER] = ids.joinToString(",") }

    suspend fun setUiMode(mode: String) =
        context.dataStore.edit { it[SettingsKeys.UI_MODE] = mode }

    suspend fun setPlaylistThumb(playlistId: String, uri: String?) =
        context.dataStore.edit { prefs ->
            val current = prefs[SettingsKeys.PLAYLIST_THUMBS] ?: "{}"


            val map = current
                .removePrefix("{").removeSuffix("}")
                .split(",").filter { it.isNotBlank() }
                .mapNotNull {
                    val parts = it.split(":", limit = 2)
                    if (parts.size != 2) return@mapNotNull null
                    parts[0].trim().trim('"') to parts[1].trim().trim('"')
                }
                .toMap()
                .toMutableMap()
            if (uri.isNullOrBlank()) map.remove(playlistId) else map[playlistId] = uri
            prefs[SettingsKeys.PLAYLIST_THUMBS] = map.entries.joinToString(",", "{", "}") {
                "\"${it.key}\":\"${it.value}\""
            }
        }

    suspend fun setYtMusicCookie(cookie: String) =
        context.dataStore.edit { it[SettingsKeys.YT_MUSIC_COOKIE] = cookie }
    suspend fun setYtMusicUser(name: String, avatar: String) = context.dataStore.edit {
        it[SettingsKeys.YT_MUSIC_USER_NAME] = name
        it[SettingsKeys.YT_MUSIC_USER_AVATAR] = avatar
    }
    suspend fun setYtMusicUserAvatar(avatar: String) =
        context.dataStore.edit { prefs ->
            val accounts = storedYtMusicAccounts(prefs)
            val active = activeStoredYtMusicAccount(prefs)
            if (active != null && accounts.isNotEmpty()) {
                val updated = accounts.map { account ->
                    if (account.id == active.id) account.copy(avatar = avatar) else account
                }
                prefs[SettingsKeys.YT_MUSIC_ACCOUNTS] =
                    ytMusicAccountsJson.encodeToString(updated)
            } else {
                prefs[SettingsKeys.YT_MUSIC_USER_AVATAR] = avatar
            }
        }
    suspend fun setGoogleDeviceAvatar(avatar: String) =
        context.dataStore.edit { it[SettingsKeys.GOOGLE_DEVICE_AVATAR] = avatar }

    suspend fun saveYtMusicAccount(cookie: String, name: String, avatar: String, authUser: Int = 0) =
        context.dataStore.edit { prefs ->
            if (cookie.isBlank()) return@edit
            val accounts = storedYtMusicAccounts(prefs).toMutableList()
            val normalizedAuthUser = authUser.coerceAtLeast(0)
            val existing = accounts.firstOrNull {
                it.cookie == cookie && it.authUser == normalizedAuthUser
            }
            val account = StoredYtMusicAccount(
                id = existing?.id
                    ?: "yt-${(cookie + "|" + normalizedAuthUser).hashCode().toUInt().toString(16)}",
                name = name,
                avatar = preserveYtMusicAvatar(avatar, existing?.avatar),
                cookie = cookie,
                authUser = normalizedAuthUser,
            )
            accounts.removeAll { it.id == account.id }
            accounts.add(account)
            prefs[SettingsKeys.YT_MUSIC_ACCOUNTS] = ytMusicAccountsJson.encodeToString(accounts)
            prefs[SettingsKeys.YT_MUSIC_ACTIVE_ACCOUNT_ID] = account.id
            prefs.remove(SettingsKeys.YT_MUSIC_COOKIE)
            prefs.remove(SettingsKeys.YT_MUSIC_USER_NAME)
            prefs.remove(SettingsKeys.YT_MUSIC_USER_AVATAR)
        }

    suspend fun setActiveYtMusicAccount(accountId: String) =
        context.dataStore.edit { prefs ->
            if (storedYtMusicAccounts(prefs).any { it.id == accountId }) {
                prefs[SettingsKeys.YT_MUSIC_ACTIVE_ACCOUNT_ID] = accountId
            }
        }

    suspend fun clearYtMusicAccount() = context.dataStore.edit { prefs ->
        val accounts = storedYtMusicAccounts(prefs)
        val active = activeStoredYtMusicAccount(prefs)
        val remaining = accounts.filterNot { it.id == active?.id }
        if (remaining.isEmpty()) {
            prefs.remove(SettingsKeys.YT_MUSIC_ACCOUNTS)
            prefs.remove(SettingsKeys.YT_MUSIC_ACTIVE_ACCOUNT_ID)
            prefs.remove(SettingsKeys.YT_MUSIC_COOKIE)
            prefs.remove(SettingsKeys.YT_MUSIC_USER_NAME)
            prefs.remove(SettingsKeys.YT_MUSIC_USER_AVATAR)
        } else {
            prefs[SettingsKeys.YT_MUSIC_ACCOUNTS] = ytMusicAccountsJson.encodeToString(remaining)
            prefs[SettingsKeys.YT_MUSIC_ACTIVE_ACCOUNT_ID] = remaining.first().id
        }
    }

    suspend fun clearYtMusicAccountForAuthUser(authUser: Int) = context.dataStore.edit { prefs ->
        val accounts = storedYtMusicAccounts(prefs)
        val active = activeStoredYtMusicAccount(prefs)
        val user = authUser.coerceAtLeast(0)
        val remaining = accounts.filterNot { it.authUser == user }
        if (remaining.isEmpty()) {
            prefs.remove(SettingsKeys.YT_MUSIC_ACCOUNTS)
            prefs.remove(SettingsKeys.YT_MUSIC_ACTIVE_ACCOUNT_ID)
            prefs.remove(SettingsKeys.YT_MUSIC_COOKIE)
            prefs.remove(SettingsKeys.YT_MUSIC_USER_NAME)
            prefs.remove(SettingsKeys.YT_MUSIC_USER_AVATAR)
        } else {
            prefs[SettingsKeys.YT_MUSIC_ACCOUNTS] = ytMusicAccountsJson.encodeToString(remaining)
            if (active?.authUser == user) {
                prefs[SettingsKeys.YT_MUSIC_ACTIVE_ACCOUNT_ID] = remaining.first().id
            }
        }
    }

    val colorPalette: Flow<String> = context.dataStore.data.map {
        it[SettingsKeys.COLOR_PALETTE] ?: "modern_blue"
    }
    suspend fun setColorPalette(s: String) = context.dataStore.edit { it[SettingsKeys.COLOR_PALETTE] = s }


    val adultRedditSubsCsv: Flow<String> = context.dataStore.data.map {
        it[SettingsKeys.ADULT_REDDIT_SUBS] ?: ""
    }
    suspend fun setAdultRedditSubs(csv: String) =
        context.dataStore.edit { it[SettingsKeys.ADULT_REDDIT_SUBS] = csv }


    val newPlayerDesign: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.NEW_PLAYER_DESIGN] ?: true }

    suspend fun setNewPlayerDesign(b: Boolean) = context.dataStore.edit { it[SettingsKeys.NEW_PLAYER_DESIGN] = b }


    val musicSearchHistory: Flow<List<String>> = context.dataStore.data.map { prefs ->
        prefs[SettingsKeys.MUSIC_SEARCH_HISTORY]
            ?.takeIf { it.isNotBlank() }
            ?.split("|||")
            ?.filter { it.isNotBlank() }
            ?: emptyList()
    }

    val djVoicePreset: Flow<String> = context.dataStore.data.map {
        it[SettingsKeys.DJ_VOICE_PRESET] ?: "BrightHost"
    }

    suspend fun setDjVoicePreset(preset: String) =
        context.dataStore.edit { it[SettingsKeys.DJ_VOICE_PRESET] = preset }

    suspend fun addMusicSearchHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = prefs[SettingsKeys.MUSIC_SEARCH_HISTORY]
                ?.split("|||")?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
            current.removeIf { it.equals(trimmed, ignoreCase = true) }
            current.add(0, trimmed)
            prefs[SettingsKeys.MUSIC_SEARCH_HISTORY] = current.take(20).joinToString("|||")
        }
    }

    suspend fun removeMusicSearchHistory(query: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[SettingsKeys.MUSIC_SEARCH_HISTORY]
                ?.split("|||")?.filter { it.isNotBlank() && !it.equals(query, ignoreCase = true) }
                ?: emptyList()
            prefs[SettingsKeys.MUSIC_SEARCH_HISTORY] = current.joinToString("|||")
        }
    }

    suspend fun clearMusicSearchHistory() =
        context.dataStore.edit { it.remove(SettingsKeys.MUSIC_SEARCH_HISTORY) }

    val movieSearchHistory: Flow<List<String>> = context.dataStore.data.map { prefs ->
        prefs[SettingsKeys.MOVIE_SEARCH_HISTORY]
            ?.takeIf { it.isNotBlank() }
            ?.split("|||")
            ?.filter { it.isNotBlank() }
            ?: emptyList()
    }

    suspend fun addMovieSearchHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = prefs[SettingsKeys.MOVIE_SEARCH_HISTORY]
                ?.split("|||")?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
            current.removeIf { it.equals(trimmed, ignoreCase = true) }
            current.add(0, trimmed)
            prefs[SettingsKeys.MOVIE_SEARCH_HISTORY] = current.take(15).joinToString("|||")
        }
    }

    suspend fun removeMovieSearchHistory(query: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[SettingsKeys.MOVIE_SEARCH_HISTORY]
                ?.split("|||")?.filter { it.isNotBlank() && !it.equals(query, ignoreCase = true) }
                ?: emptyList()
            prefs[SettingsKeys.MOVIE_SEARCH_HISTORY] = current.joinToString("|||")
        }
    }

    suspend fun clearMovieSearchHistory() =
        context.dataStore.edit { it.remove(SettingsKeys.MOVIE_SEARCH_HISTORY) }

    val youtubeSearchHistory: Flow<List<String>> = context.dataStore.data.map { prefs ->
        prefs[SettingsKeys.YOUTUBE_SEARCH_HISTORY]
            ?.takeIf { it.isNotBlank() }
            ?.split("|||")
            ?.filter { it.isNotBlank() }
            ?: emptyList()
    }

    val youtubeStartPage: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[SettingsKeys.YOUTUBE_START_PAGE]
            ?.takeIf { it in YOUTUBE_START_PAGES }
            ?: "Home"
    }

    val youtubeSearchFilter: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[SettingsKeys.YOUTUBE_SEARCH_FILTER]
            ?.takeIf { it in YOUTUBE_SEARCH_FILTERS }
            ?: "Videos"
    }

    val youtubeFeedPreviews: Flow<Boolean> =
        context.dataStore.data.map { it[SettingsKeys.YOUTUBE_FEED_PREVIEWS] ?: true }

    val youtubeSaveSearchHistory: Flow<Boolean> =
        context.dataStore.data.map { it[SettingsKeys.YOUTUBE_SAVE_SEARCH_HISTORY] ?: true }

    val youtubePlaybackSpeed: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[SettingsKeys.YOUTUBE_PLAYBACK_SPEED]
            ?.takeIf { it in YOUTUBE_PLAYBACK_SPEEDS }
            ?: "1.0"
    }

    suspend fun setYouTubeStartPage(page: String) {
        context.dataStore.edit { prefs ->
            prefs[SettingsKeys.YOUTUBE_START_PAGE] = page.takeIf { it in YOUTUBE_START_PAGES } ?: "Home"
        }
    }

    suspend fun setYouTubeSearchFilter(filter: String) {
        context.dataStore.edit { prefs ->
            prefs[SettingsKeys.YOUTUBE_SEARCH_FILTER] =
                filter.takeIf { it in YOUTUBE_SEARCH_FILTERS } ?: "Videos"
        }
    }

    suspend fun setYouTubeFeedPreviews(enabled: Boolean) =
        context.dataStore.edit { it[SettingsKeys.YOUTUBE_FEED_PREVIEWS] = enabled }

    suspend fun setYouTubeSaveSearchHistory(enabled: Boolean) =
        context.dataStore.edit { it[SettingsKeys.YOUTUBE_SAVE_SEARCH_HISTORY] = enabled }

    suspend fun setYouTubePlaybackSpeed(speed: String) {
        context.dataStore.edit { prefs ->
            prefs[SettingsKeys.YOUTUBE_PLAYBACK_SPEED] =
                speed.takeIf { it in YOUTUBE_PLAYBACK_SPEEDS } ?: "1.0"
        }
    }

    suspend fun addYouTubeSearchHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        context.dataStore.edit { prefs ->
            if (prefs[SettingsKeys.YOUTUBE_SAVE_SEARCH_HISTORY] == false) return@edit
            val current = prefs[SettingsKeys.YOUTUBE_SEARCH_HISTORY]
                ?.split("|||")?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
            current.removeIf { it.equals(trimmed, ignoreCase = true) }
            current.add(0, trimmed)
            prefs[SettingsKeys.YOUTUBE_SEARCH_HISTORY] = current.take(20).joinToString("|||")
        }
    }

    suspend fun clearYouTubeSearchHistory() =
        context.dataStore.edit { it.remove(SettingsKeys.YOUTUBE_SEARCH_HISTORY) }

    private companion object {
        val YOUTUBE_START_PAGES = setOf("Home", "Subs", "Shorts", "You")
        val YOUTUBE_SEARCH_FILTERS = setOf(
            "All",
            "Videos",
            "Channels",
            "Playlists",
            "Movies",
            "Shorts",
            "Live",
            "Recently uploaded",
        )
        val YOUTUBE_PLAYBACK_SPEEDS = setOf("0.5", "0.75", "1.0", "1.25", "1.5", "1.75", "2.0")
    }


    val skipSilence: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.SKIP_SILENCE] ?: false }
    val keepScreenOn: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.KEEP_SCREEN_ON] ?: false }
    val persistentQueue: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.PERSISTENT_QUEUE] ?: true }
    val crossfadeDuration: Flow<String> = context.dataStore.data.map { it[SettingsKeys.CROSSFADE_DURATION] ?: "0" }

    suspend fun setSkipSilence(b: Boolean) = context.dataStore.edit { it[SettingsKeys.SKIP_SILENCE] = b }
    suspend fun setKeepScreenOn(b: Boolean) = context.dataStore.edit { it[SettingsKeys.KEEP_SCREEN_ON] = b }
    suspend fun setPersistentQueue(b: Boolean) = context.dataStore.edit { it[SettingsKeys.PERSISTENT_QUEUE] = b }
    suspend fun setCrossfadeDuration(s: String) = context.dataStore.edit { it[SettingsKeys.CROSSFADE_DURATION] = s }


    val listenHistoryEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.LISTEN_HISTORY_ENABLED] ?: true }
    val pauseListenHistory: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.PAUSE_LISTEN_HISTORY] ?: false }

    suspend fun setListenHistoryEnabled(b: Boolean) = context.dataStore.edit { it[SettingsKeys.LISTEN_HISTORY_ENABLED] = b }
    suspend fun setPauseListenHistory(b: Boolean) = context.dataStore.edit { it[SettingsKeys.PAUSE_LISTEN_HISTORY] = b }


    val safeSearch: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.SAFE_SEARCH] ?: false }
    val explicitContent: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.EXPLICIT_CONTENT] ?: true }
    val contentLanguage: Flow<String> = context.dataStore.data.map { it[SettingsKeys.CONTENT_LANGUAGE] ?: "en" }
    val contentCountry: Flow<String> = context.dataStore.data.map { it[SettingsKeys.CONTENT_COUNTRY] ?: "US" }

    suspend fun setSafeSearch(b: Boolean) = context.dataStore.edit { it[SettingsKeys.SAFE_SEARCH] = b }
    suspend fun setExplicitContent(b: Boolean) = context.dataStore.edit { it[SettingsKeys.EXPLICIT_CONTENT] = b }
    suspend fun setContentLanguage(s: String) = context.dataStore.edit { it[SettingsKeys.CONTENT_LANGUAGE] = s }
    suspend fun setContentCountry(s: String) = context.dataStore.edit { it[SettingsKeys.CONTENT_COUNTRY] = s }


    val lyricsSource: Flow<String> = context.dataStore.data.map { it[SettingsKeys.LYRICS_SOURCE] ?: "lrclib" }
    val syncedLyrics: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.SYNCED_LYRICS] ?: true }

    suspend fun setLyricsSource(s: String) = context.dataStore.edit { it[SettingsKeys.LYRICS_SOURCE] = s }
    suspend fun setSyncedLyrics(b: Boolean) = context.dataStore.edit { it[SettingsKeys.SYNCED_LYRICS] = b }


    val loudnessNormalization: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.LOUDNESS_NORMALIZATION] ?: false }

    suspend fun setLoudnessNormalization(b: Boolean) = context.dataStore.edit { it[SettingsKeys.LOUDNESS_NORMALIZATION] = b }


    val canvasEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.CANVAS_ENABLED] ?: true }

    suspend fun setCanvasEnabled(b: Boolean) = context.dataStore.edit {
        it[SettingsKeys.CANVAS_ENABLED] = b
        if (b) it[SettingsKeys.YT_MUSIC_CANVAS_ENABLED] = false
    }

    val ytMusicCanvasEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[SettingsKeys.YT_MUSIC_CANVAS_ENABLED] ?: false }

    suspend fun setYtMusicCanvasEnabled(b: Boolean) = context.dataStore.edit { prefs ->
        if (b && (prefs[SettingsKeys.CANVAS_ENABLED] ?: true)) {
            prefs[SettingsKeys.YT_MUSIC_CANVAS_ENABLED] = false
        } else {
            prefs[SettingsKeys.YT_MUSIC_CANVAS_ENABLED] = b
        }
    }

    val posterStyle: Flow<String> = context.dataStore.data.map { it[SettingsKeys.POSTER_STYLE] ?: "portrait" }

    suspend fun setPosterStyle(s: String) = context.dataStore.edit { it[SettingsKeys.POSTER_STYLE] = s }

    val dynamicMiniPlayerTheme: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.DYNAMIC_MINI_PLAYER_THEME] ?: true }

    suspend fun setDynamicMiniPlayerTheme(b: Boolean) = context.dataStore.edit { it[SettingsKeys.DYNAMIC_MINI_PLAYER_THEME] = b }

    val musicSpeedDial: Flow<List<YtmSong>> =
        context.dataStore.data.map { decodeMusicSpeedDial(it[SettingsKeys.MUSIC_SPEED_DIAL].orEmpty()) }

    suspend fun pinMusicSpeedDial(song: YtmSong) = context.dataStore.edit { prefs ->
        val updated = buildList {
            add(song)
            addAll(decodeMusicSpeedDial(prefs[SettingsKeys.MUSIC_SPEED_DIAL].orEmpty())
                .filterNot { it.videoId == song.videoId })
        }.take(MAX_MUSIC_SPEED_DIAL_ITEMS)
        prefs[SettingsKeys.MUSIC_SPEED_DIAL] = encodeMusicSpeedDial(updated)
    }

    suspend fun unpinMusicSpeedDial(videoId: String) = context.dataStore.edit { prefs ->
        val updated = decodeMusicSpeedDial(prefs[SettingsKeys.MUSIC_SPEED_DIAL].orEmpty())
            .filterNot { it.videoId == videoId }
        prefs[SettingsKeys.MUSIC_SPEED_DIAL] = encodeMusicSpeedDial(updated)
    }

    val navLabels: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.NAV_LABELS] ?: true }

    suspend fun setNavLabels(b: Boolean) = context.dataStore.edit { it[SettingsKeys.NAV_LABELS] = b }

    val navLiquidGlass: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.NAV_LIQUID_GLASS] ?: true }

    suspend fun setNavLiquidGlass(b: Boolean) = context.dataStore.edit { it[SettingsKeys.NAV_LIQUID_GLASS] = b }

    /**
     * Android Auto browser configuration. Songs is opt-in; the remaining useful browse
     * destinations retain their default visibility on upgrades.
     */
    val androidAutoVisibleSections: Flow<List<String>> = context.dataStore.data.map { prefs ->
        prefs[SettingsKeys.ANDROID_AUTO_VISIBLE_SECTIONS]
            ?.takeIf { it.isNotBlank() }
            ?.split(",")?.map(String::trim)?.filter(String::isNotEmpty)
            ?.distinct()
            ?: listOf(
                "playlists", "artists", "albums", "liked_songs",
                "home", "recently_played", "on_repeat", "downloads",
            )
    }
    val androidAutoSectionOrder: Flow<List<String>> = context.dataStore.data.map { prefs ->
        val stored = prefs[SettingsKeys.ANDROID_AUTO_SECTION_ORDER]
            ?.split(",")?.map(String::trim)?.filter(String::isNotEmpty)
            ?.distinct()
            ?: emptyList()
        val defaults = listOf(
            "playlists", "artists", "albums", "liked_songs", "songs",
            "home", "recently_played", "on_repeat", "downloads",
        )
        (stored.filter { it in defaults } + defaults.filterNot { it in stored }).distinct()
    }
    /** Empty means quick-add has no configured destination. Values are `local:<playlist id>`. */
    val androidAutoQuickAddDestination: Flow<String> = context.dataStore.data.map {
        it[SettingsKeys.ANDROID_AUTO_QUICK_ADD_DESTINATION] ?: ""
    }
    val androidAutoShowYoutubeSuggestions: Flow<Boolean> = context.dataStore.data.map {
        it[SettingsKeys.ANDROID_AUTO_SHOW_YT_SUGGESTIONS] ?: true
    }
    /** One of 25, 50, 75, 100, 250, 500, or `unlimited`; malformed legacy values become 75. */
    val androidAutoSongsSearchLimit: Flow<String> = context.dataStore.data.map {
        it[SettingsKeys.ANDROID_AUTO_SONGS_SEARCH_LIMIT]
            ?.takeIf { value -> value in setOf("25", "50", "75", "100", "250", "500", "unlimited") }
            ?: "75"
    }
    val androidAutoPinnedPlaylists: Flow<List<AndroidAutoPinnedPlaylist>> = context.dataStore.data.map {
        decodeAndroidAutoPinnedPlaylists(it[SettingsKeys.ANDROID_AUTO_PINNED_PLAYLISTS])
    }
    val androidAutoPlaylistPlaybackMode: Flow<AndroidAutoPlaylistPlaybackMode> =
        context.dataStore.data.map {
            parseAndroidAutoMode(
                it[SettingsKeys.ANDROID_AUTO_PLAYLIST_PLAYBACK_MODE],
                AndroidAutoPlaylistPlaybackMode.IN_ORDER,
            )
        }
    val androidAutoSongPlaybackMode: Flow<AndroidAutoSongPlaybackMode> = context.dataStore.data.map {
        parseAndroidAutoMode(
            it[SettingsKeys.ANDROID_AUTO_SONG_PLAYBACK_MODE],
            AndroidAutoSongPlaybackMode.QUEUE,
        )
    }
    val androidAutoVoiceSearchConflict: Flow<AndroidAutoVoiceSearchConflict> = context.dataStore.data.map {
        parseAndroidAutoMode(
            it[SettingsKeys.ANDROID_AUTO_VOICE_SEARCH_CONFLICT],
            AndroidAutoVoiceSearchConflict.PREFER_SONG,
        )
    }

    suspend fun setAndroidAutoVisibleSections(ids: List<String>) =
        context.dataStore.edit { it[SettingsKeys.ANDROID_AUTO_VISIBLE_SECTIONS] = ids.distinct().joinToString(",") }
    suspend fun setAndroidAutoSectionOrder(ids: List<String>) =
        context.dataStore.edit { it[SettingsKeys.ANDROID_AUTO_SECTION_ORDER] = ids.distinct().joinToString(",") }
    suspend fun setAndroidAutoQuickAddDestination(destination: String) =
        context.dataStore.edit { it[SettingsKeys.ANDROID_AUTO_QUICK_ADD_DESTINATION] = destination }
    suspend fun setAndroidAutoShowYoutubeSuggestions(enabled: Boolean) =
        context.dataStore.edit { it[SettingsKeys.ANDROID_AUTO_SHOW_YT_SUGGESTIONS] = enabled }
    suspend fun setAndroidAutoSongsSearchLimit(limit: String) {
        require(limit in setOf("25", "50", "75", "100", "250", "500", "unlimited")) {
            "Unsupported Android Auto songs search limit: $limit"
        }
        context.dataStore.edit { it[SettingsKeys.ANDROID_AUTO_SONGS_SEARCH_LIMIT] = limit }
    }
    suspend fun setAndroidAutoPinnedPlaylists(playlists: List<AndroidAutoPinnedPlaylist>) {
        context.dataStore.edit {
            it[SettingsKeys.ANDROID_AUTO_PINNED_PLAYLISTS] =
                encodeAndroidAutoPinnedPlaylists(playlists)
        }
    }
    suspend fun setAndroidAutoPlaylistPlaybackMode(mode: AndroidAutoPlaylistPlaybackMode) {
        context.dataStore.edit {
            it[SettingsKeys.ANDROID_AUTO_PLAYLIST_PLAYBACK_MODE] = mode.name
        }
    }
    suspend fun setAndroidAutoSongPlaybackMode(mode: AndroidAutoSongPlaybackMode) {
        context.dataStore.edit {
            it[SettingsKeys.ANDROID_AUTO_SONG_PLAYBACK_MODE] = mode.name
        }
    }
    suspend fun setAndroidAutoVoiceSearchConflict(mode: AndroidAutoVoiceSearchConflict) {
        context.dataStore.edit {
            it[SettingsKeys.ANDROID_AUTO_VOICE_SEARCH_CONFLICT] = mode.name
        }
    }


    val spotifyCookie: Flow<String>    = context.dataStore.data.map { it[SettingsKeys.SPOTIFY_COOKIE]    ?: "" }
    val spotifyUserName: Flow<String>  = context.dataStore.data.map { it[SettingsKeys.SPOTIFY_USER_NAME] ?: "" }

    suspend fun setSpotifyCookie(cookie: String) = context.dataStore.edit { it[SettingsKeys.SPOTIFY_COOKIE] = cookie }
    suspend fun setSpotifyUserName(name: String) = context.dataStore.edit { it[SettingsKeys.SPOTIFY_USER_NAME] = name }
    suspend fun clearSpotifyAccount() = context.dataStore.edit {
        it.remove(SettingsKeys.SPOTIFY_COOKIE)
        it.remove(SettingsKeys.SPOTIFY_USER_NAME)
    }

    val csHomeSections: Flow<List<PinnedCsSection>> = context.dataStore.data.map { prefs ->
        val json = prefs[SettingsKeys.CS_HOME_SECTIONS] ?: return@map emptyList()
        try { csHomeSectionsJson.decodeFromString(json) } catch (_: Throwable) { emptyList() }
    }

    suspend fun setCsHomeSections(sections: List<PinnedCsSection>) =
        updateHomeCatalogSetting {
            it[SettingsKeys.CS_HOME_SECTIONS] = csHomeSectionsJson.encodeToString(sections)
        }

    val smartTrimmer: Flow<Boolean>        = context.dataStore.data.map { it[SettingsKeys.SMART_TRIMMER] ?: false }
    val videoCacheMaxMb: Flow<String>      = context.dataStore.data.map { it[SettingsKeys.VIDEO_CACHE_MAX_MB] ?: "unlimited" }
    val imageCacheMaxMb: Flow<String>      = context.dataStore.data.map { it[SettingsKeys.IMAGE_CACHE_MAX_MB] ?: "unlimited" }
    val posterCacheMaxCount: Flow<String>  = context.dataStore.data.map { it[SettingsKeys.POSTER_CACHE_MAX_COUNT] ?: "1024" }

    suspend fun setSmartTrimmer(b: Boolean)        = context.dataStore.edit { it[SettingsKeys.SMART_TRIMMER] = b }
    suspend fun setVideoCacheMaxMb(s: String)      = context.dataStore.edit { it[SettingsKeys.VIDEO_CACHE_MAX_MB] = s }
    suspend fun setImageCacheMaxMb(s: String)      = context.dataStore.edit { it[SettingsKeys.IMAGE_CACHE_MAX_MB] = s }
    suspend fun setPosterCacheMaxCount(s: String)  = context.dataStore.edit { it[SettingsKeys.POSTER_CACHE_MAX_COUNT] = s }

    val nuvioAccessToken: Flow<String>  = context.dataStore.data.map { it[SettingsKeys.NUVIO_ACCESS_TOKEN]  ?: "" }
    val nuvioRefreshToken: Flow<String> = context.dataStore.data.map { it[SettingsKeys.NUVIO_REFRESH_TOKEN] ?: "" }
    val nuvioEmail: Flow<String>        = context.dataStore.data.map { it[SettingsKeys.NUVIO_EMAIL]         ?: "" }
    val nuvioUserId: Flow<String>       = context.dataStore.data.map { it[SettingsKeys.NUVIO_USER_ID]       ?: "" }

    suspend fun setNuvioSession(accessToken: String, refreshToken: String, email: String, userId: String) {
        NuvioAccountScopeStore.setCurrentUserId(context, userId)
        context.dataStore.edit {
            it[SettingsKeys.NUVIO_ACCESS_TOKEN]  = accessToken
            it[SettingsKeys.NUVIO_REFRESH_TOKEN] = refreshToken
            it[SettingsKeys.NUVIO_EMAIL]         = email
            it[SettingsKeys.NUVIO_USER_ID]       = userId
        }
    }

    suspend fun clearNuvioSession() {
        NuvioAccountScopeStore.setCurrentUserId(context, "")
        context.dataStore.edit {
            it.remove(SettingsKeys.NUVIO_ACCESS_TOKEN)
            it.remove(SettingsKeys.NUVIO_REFRESH_TOKEN)
            it.remove(SettingsKeys.NUVIO_EMAIL)
            it.remove(SettingsKeys.NUVIO_USER_ID)
        }
    }

    // ── Movies / video settings ─────────────────────────────────────────────
    val introDbApiKey: Flow<String> = context.dataStore.data.map { it[SettingsKeys.INTRO_DB_API_KEY] ?: "" }
    val subtitleSource: Flow<String> = context.dataStore.data.map { it[SettingsKeys.SUBTITLE_SOURCE] ?: "opensubtitles" }
    val parentalGuideEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.PARENTAL_GUIDE] ?: false }
    val holdToSpeedEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.HOLD_TO_SPEED_ENABLED] ?: false }
    val holdToSpeedValue: Flow<String> = context.dataStore.data.map { it[SettingsKeys.HOLD_TO_SPEED_VALUE] ?: "2.0" }
    val adultLockEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.ADULT_LOCK_ENABLED] ?: false }
    val movieAudioFormats: Flow<String> =
        context.dataStore.data.map { it[SettingsKeys.MOVIE_AUDIO_FORMATS] ?: MovieAudioPreferences.defaultIdsCsv }

    suspend fun setIntroDbApiKey(key: String) = context.dataStore.edit { it[SettingsKeys.INTRO_DB_API_KEY] = key }
    suspend fun setSubtitleSource(src: String) = context.dataStore.edit { it[SettingsKeys.SUBTITLE_SOURCE] = src }
    suspend fun setParentalGuideEnabled(b: Boolean) = context.dataStore.edit { it[SettingsKeys.PARENTAL_GUIDE] = b }
    suspend fun setHoldToSpeedEnabled(b: Boolean) = context.dataStore.edit { it[SettingsKeys.HOLD_TO_SPEED_ENABLED] = b }
    suspend fun setHoldToSpeedValue(v: String) = context.dataStore.edit { it[SettingsKeys.HOLD_TO_SPEED_VALUE] = v }
    suspend fun setAdultLockEnabled(b: Boolean) = context.dataStore.edit { it[SettingsKeys.ADULT_LOCK_ENABLED] = b }
    suspend fun setMovieAudioFormats(csv: String) =
        context.dataStore.edit { it[SettingsKeys.MOVIE_AUDIO_FORMATS] = csv }

    // ── Playback behaviour ──────────────────────────────────────────────────
    val seekIncrementSeconds: Flow<String>     = context.dataStore.data.map { it[SettingsKeys.SEEK_INCREMENT_SECONDS]     ?: "10" }
    val defaultPlaybackSpeed: Flow<String>     = context.dataStore.data.map { it[SettingsKeys.DEFAULT_PLAYBACK_SPEED]     ?: "1.0" }
    val preferredAudioLang: Flow<String>       = context.dataStore.data.map { it[SettingsKeys.PREFERRED_AUDIO_LANG]       ?: "en" }
    val preferredSubtitleLang: Flow<String>    = context.dataStore.data.map { it[SettingsKeys.PREFERRED_SUBTITLE_LANG]    ?: "en" }
    val hardwareDecodingEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.HARDWARE_DECODING]          ?: true }
    val decoderFallbackEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.DECODER_FALLBACK] ?: true }
    val tunneledPlaybackEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.TUNNELED_PLAYBACK] ?: false }
    val matchDisplayFrameRateEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.MATCH_DISPLAY_FRAME_RATE] ?: false }
    val pipEnabled: Flow<Boolean>              = context.dataStore.data.map { it[SettingsKeys.PIP_ENABLED]                ?: true }
    val gestureVolumeEnabled: Flow<Boolean>    = context.dataStore.data.map { it[SettingsKeys.GESTURE_VOLUME_ENABLED]     ?: true }
    val gestureBrightnessEnabled: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.GESTURE_BRIGHTNESS_ENABLED] ?: true }
    val resumePlayback: Flow<Boolean>          = context.dataStore.data.map { it[SettingsKeys.RESUME_PLAYBACK]            ?: true }
    val reuseLastPlaybackSource: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.REUSE_LAST_PLAYBACK_SOURCE] ?: true }
    val autoplayBestStream: Flow<Boolean>      = context.dataStore.data.map { it[SettingsKeys.AUTOPLAY_BEST_STREAM]       ?: false }
    val autoplayFastestFirst: Flow<Boolean>    = context.dataStore.data.map { it[SettingsKeys.AUTOPLAY_FASTEST_FIRST]     ?: true }
    val streamProviderPriorityOrder: Flow<List<String>> = context.dataStore.data.map { preferences ->
        preferences[SettingsKeys.STREAM_PROVIDER_PRIORITY_ORDER]
            ?.lineSequence()
            ?.mapNotNull { encoded ->
                runCatching { URLDecoder.decode(encoded, "UTF-8") }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
            }
            ?.toList()
            .orEmpty()
    }
    val streamProviderPrioritySelectedOrder: Flow<List<String>> = context.dataStore.data.map { preferences ->
        preferences[SettingsKeys.STREAM_PROVIDER_PRIORITY_SELECTED_ORDER]
            ?.lineSequence()
            ?.mapNotNull { encoded ->
                runCatching { URLDecoder.decode(encoded, "UTF-8") }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
            }
            ?.toList()
            .orEmpty()
    }
    suspend fun setSeekIncrementSeconds(s: String)       = context.dataStore.edit { it[SettingsKeys.SEEK_INCREMENT_SECONDS]     = s }
    suspend fun setDefaultPlaybackSpeed(s: String)       = context.dataStore.edit { it[SettingsKeys.DEFAULT_PLAYBACK_SPEED]     = s }
    suspend fun setPreferredAudioLang(s: String)         = context.dataStore.edit { it[SettingsKeys.PREFERRED_AUDIO_LANG]       = s }
    suspend fun setPreferredSubtitleLang(s: String)      = context.dataStore.edit { it[SettingsKeys.PREFERRED_SUBTITLE_LANG]    = s }
    suspend fun setHardwareDecodingEnabled(b: Boolean)   = context.dataStore.edit { it[SettingsKeys.HARDWARE_DECODING]          = b }
    suspend fun setDecoderFallbackEnabled(b: Boolean) = context.dataStore.edit { it[SettingsKeys.DECODER_FALLBACK] = b }
    suspend fun setTunneledPlaybackEnabled(b: Boolean) = context.dataStore.edit { it[SettingsKeys.TUNNELED_PLAYBACK] = b }
    suspend fun setMatchDisplayFrameRateEnabled(b: Boolean) = context.dataStore.edit { it[SettingsKeys.MATCH_DISPLAY_FRAME_RATE] = b }
    suspend fun setPipEnabled(b: Boolean)                = context.dataStore.edit { it[SettingsKeys.PIP_ENABLED]                = b }
    suspend fun setGestureVolumeEnabled(b: Boolean)      = context.dataStore.edit { it[SettingsKeys.GESTURE_VOLUME_ENABLED]     = b }
    suspend fun setGestureBrightnessEnabled(b: Boolean)  = context.dataStore.edit { it[SettingsKeys.GESTURE_BRIGHTNESS_ENABLED] = b }
    suspend fun setResumePlayback(b: Boolean)            = context.dataStore.edit { it[SettingsKeys.RESUME_PLAYBACK]            = b }
    suspend fun setReuseLastPlaybackSource(b: Boolean)   = context.dataStore.edit { it[SettingsKeys.REUSE_LAST_PLAYBACK_SOURCE] = b }
    suspend fun setAutoplayBestStream(b: Boolean)        = context.dataStore.edit { it[SettingsKeys.AUTOPLAY_BEST_STREAM]       = b }
    suspend fun setAutoplayFastestFirst(b: Boolean)      = context.dataStore.edit { it[SettingsKeys.AUTOPLAY_FASTEST_FIRST]     = b }
    suspend fun setStreamProviderPriorityOrder(keys: List<String>) = context.dataStore.edit {
        it[SettingsKeys.STREAM_PROVIDER_PRIORITY_ORDER] = keys.distinct()
            .joinToString("\n") { key -> URLEncoder.encode(key, "UTF-8") }
    }
    suspend fun setStreamProviderPrioritySelection(
        selectedKeys: List<String>,
        playbackOrder: List<String>,
    ) = context.dataStore.edit {
        it[SettingsKeys.STREAM_PROVIDER_PRIORITY_SELECTED_ORDER] = selectedKeys.distinct()
            .joinToString("\n") { key -> URLEncoder.encode(key, "UTF-8") }
        it[SettingsKeys.STREAM_PROVIDER_PRIORITY_ORDER] = playbackOrder.distinct()
            .joinToString("\n") { key -> URLEncoder.encode(key, "UTF-8") }
    }
    // ── Trakt ───────────────────────────────────────────────────────────────
    val traktUsername: Flow<String> = context.dataStore.data.map { it[SettingsKeys.TRAKT_USERNAME] ?: "" }
    val traktClientId: Flow<String> = context.dataStore.data.map { it[SettingsKeys.TRAKT_CLIENT_ID] ?: "" }
    val traktToken: Flow<String> = context.dataStore.data.map { it[SettingsKeys.TRAKT_TOKEN] ?: "" }

    suspend fun setTraktClientId(id: String) = context.dataStore.edit { it[SettingsKeys.TRAKT_CLIENT_ID] = id }
    suspend fun setTraktSession(username: String, token: String) = context.dataStore.edit {
        it[SettingsKeys.TRAKT_USERNAME] = username
        it[SettingsKeys.TRAKT_TOKEN]    = token
    }
    suspend fun clearTraktSession() = context.dataStore.edit {
        it.remove(SettingsKeys.TRAKT_USERNAME)
        it.remove(SettingsKeys.TRAKT_TOKEN)
        it.remove(SettingsKeys.TRAKT_CLIENT_ID)
    }

    // ── Simkl ───────────────────────────────────────────────────────────────
    val simklAccessToken: Flow<String> = context.dataStore.data.map { it[SettingsKeys.SIMKL_ACCESS_TOKEN] ?: "" }
    val simklClientId: Flow<String> = context.dataStore.data.map { it[SettingsKeys.SIMKL_CLIENT_ID] ?: "" }

    suspend fun setSimklClientId(id: String) = context.dataStore.edit { it[SettingsKeys.SIMKL_CLIENT_ID] = id }
    suspend fun setSimklSession(token: String) = context.dataStore.edit { it[SettingsKeys.SIMKL_ACCESS_TOKEN] = token }
    suspend fun clearSimklSession() = context.dataStore.edit {
        it.remove(SettingsKeys.SIMKL_ACCESS_TOKEN)
        it.remove(SettingsKeys.SIMKL_CLIENT_ID)
    }

    // ── Adult tab ───────────────────────────────────────────────────────────
    val adultSource: Flow<String> = context.dataStore.data.map { it[SettingsKeys.ADULT_SOURCE] ?: "Eporner" }
    val redditUsername: Flow<String> = context.dataStore.data.map { it[SettingsKeys.REDDIT_USERNAME] ?: "" }
    val pornhubSignedIn: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.PORNHUB_SIGNED_IN] ?: false }
    val xhamsterSignedIn: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.XHAMSTER_SIGNED_IN] ?: false }
    val xfreeSignedIn: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.XFREE_SIGNED_IN] ?: false }
    val xnxxSessionSaved: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.XNXX_SESSION_SAVED] ?: false }
    val xhamsterOrientation: Flow<String> =
        context.dataStore.data.map { it[SettingsKeys.XHAMSTER_ORIENTATION] ?: "STRAIGHT" }
    val ageGateConfirmed: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.AGE_GATE_CONFIRMED] ?: false }

    suspend fun setAdultSource(source: String) = context.dataStore.edit { it[SettingsKeys.ADULT_SOURCE] = source }
    suspend fun setRedditUsername(u: String) = context.dataStore.edit { it[SettingsKeys.REDDIT_USERNAME] = u }
    suspend fun clearRedditAccount() = context.dataStore.edit { it.remove(SettingsKeys.REDDIT_USERNAME) }
    suspend fun setPornhubSignedIn(signedIn: Boolean) =
        context.dataStore.edit { it[SettingsKeys.PORNHUB_SIGNED_IN] = signedIn }
    suspend fun clearPornhubAccount() = context.dataStore.edit {
        it.remove(SettingsKeys.PORNHUB_SIGNED_IN)
    }
    suspend fun setXHamsterSignedIn(signedIn: Boolean) =
        context.dataStore.edit { it[SettingsKeys.XHAMSTER_SIGNED_IN] = signedIn }
    suspend fun setXHamsterOrientation(orientation: String) =
        context.dataStore.edit { it[SettingsKeys.XHAMSTER_ORIENTATION] = orientation }
    suspend fun clearXHamsterAccount() = context.dataStore.edit {
        it.remove(SettingsKeys.XHAMSTER_SIGNED_IN)
    }
    suspend fun setXFreeSignedIn(signedIn: Boolean) =
        context.dataStore.edit { it[SettingsKeys.XFREE_SIGNED_IN] = signedIn }
    suspend fun clearXFreeAccount() = context.dataStore.edit {
        it.remove(SettingsKeys.XFREE_SIGNED_IN)
    }
    suspend fun setXnxxSessionSaved(saved: Boolean) =
        context.dataStore.edit { it[SettingsKeys.XNXX_SESSION_SAVED] = saved }
    suspend fun clearXnxxSession() = context.dataStore.edit {
        it.remove(SettingsKeys.XNXX_SESSION_SAVED)
    }
    suspend fun setAgeGateConfirmed(b: Boolean) = context.dataStore.edit { it[SettingsKeys.AGE_GATE_CONFIRMED] = b }

    // ── Nav hidden tabs ─────────────────────────────────────────────────────
    val navHiddenTabsCsv: Flow<String?> = context.dataStore.data.map { it[SettingsKeys.NAV_HIDDEN_TABS] }

    suspend fun setNavHiddenTabs(csv: String) = context.dataStore.edit { it[SettingsKeys.NAV_HIDDEN_TABS] = csv }

    val startupUpdatePromptDismissedTag: Flow<String> =
        context.dataStore.data.map { it[SettingsKeys.STARTUP_UPDATE_PROMPT_DISMISSED_TAG] ?: "" }

    suspend fun setStartupUpdatePromptDismissedTag(tag: String) =
        context.dataStore.edit { it[SettingsKeys.STARTUP_UPDATE_PROMPT_DISMISSED_TAG] = tag }

    val updateInstallMethod: Flow<String> =
        context.dataStore.data.map { it[SettingsKeys.UPDATE_INSTALL_METHOD] ?: "system" }

    suspend fun setUpdateInstallMethod(methodId: String) =
        context.dataStore.edit { it[SettingsKeys.UPDATE_INSTALL_METHOD] = methodId }

    val updateAutoCheck: Flow<Boolean> =
        context.dataStore.data.map { it[SettingsKeys.UPDATE_AUTO_CHECK] ?: true }

    suspend fun setUpdateAutoCheck(enabled: Boolean) =
        context.dataStore.edit { it[SettingsKeys.UPDATE_AUTO_CHECK] = enabled }

    val updateNightlyBuilds: Flow<Boolean> =
        context.dataStore.data.map { it[SettingsKeys.UPDATE_NIGHTLY_BUILDS] ?: false }

    suspend fun setUpdateNightlyBuilds(enabled: Boolean) =
        context.dataStore.edit { it[SettingsKeys.UPDATE_NIGHTLY_BUILDS] = enabled }

    val updateAutoInstall: Flow<Boolean> =
        context.dataStore.data.map { it[SettingsKeys.UPDATE_AUTO_INSTALL] ?: false }

    suspend fun setUpdateAutoInstall(enabled: Boolean) =
        context.dataStore.edit { it[SettingsKeys.UPDATE_AUTO_INSTALL] = enabled }

    val updateNotifications: Flow<Boolean> =
        context.dataStore.data.map { it[SettingsKeys.UPDATE_NOTIFICATIONS] ?: true }

    suspend fun setUpdateNotifications(enabled: Boolean) =
        context.dataStore.edit { it[SettingsKeys.UPDATE_NOTIFICATIONS] = enabled }

    // Discord RPC
    val discordRpcEnabled: Flow<Boolean>  = context.dataStore.data.map { it[SettingsKeys.DISCORD_RPC_ENABLED]     ?: false }
    val discordToken: Flow<String>        = context.dataStore.data.map { it[SettingsKeys.DISCORD_TOKEN]           ?: "" }
    val discordRpcAppName: Flow<String>   = context.dataStore.data.map { it[SettingsKeys.DISCORD_RPC_APP_NAME]    ?: "StreamCloud" }
    val discordRpcShowTitle: Flow<Boolean>  = context.dataStore.data.map { it[SettingsKeys.DISCORD_RPC_SHOW_TITLE]  ?: true }
    val discordRpcShowArtist: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.DISCORD_RPC_SHOW_ARTIST] ?: true }
    val discordRpcShowTimestamps: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.DISCORD_RPC_TIMESTAMPS] ?: true }
    val discordRpcTsMode: Flow<String>    = context.dataStore.data.map { it[SettingsKeys.DISCORD_RPC_TS_MODE]     ?: "elapsed" }
    val discordRpcShowArt: Flow<Boolean>  = context.dataStore.data.map { it[SettingsKeys.DISCORD_RPC_SHOW_ART]    ?: true }
    val discordRpcClearPause: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.DISCORD_RPC_CLEAR_PAUSE] ?: false }
    val discordRpcShowButton: Flow<Boolean> = context.dataStore.data.map { it[SettingsKeys.DISCORD_RPC_SHOW_BUTTON] ?: false }
    val discordRpcActType: Flow<String>   = context.dataStore.data.map { it[SettingsKeys.DISCORD_RPC_ACT_TYPE]    ?: "2" }

    suspend fun setDiscordRpcEnabled(b: Boolean)     = context.dataStore.edit { it[SettingsKeys.DISCORD_RPC_ENABLED]     = b }
    suspend fun setDiscordToken(t: String)           = context.dataStore.edit { it[SettingsKeys.DISCORD_TOKEN]           = t }
    suspend fun setDiscordRpcAppName(s: String)      = context.dataStore.edit { it[SettingsKeys.DISCORD_RPC_APP_NAME]    = s }
    suspend fun setDiscordRpcShowTitle(b: Boolean)   = context.dataStore.edit { it[SettingsKeys.DISCORD_RPC_SHOW_TITLE]  = b }
    suspend fun setDiscordRpcShowArtist(b: Boolean)  = context.dataStore.edit { it[SettingsKeys.DISCORD_RPC_SHOW_ARTIST] = b }
    suspend fun setDiscordRpcShowTimestamps(b: Boolean) = context.dataStore.edit { it[SettingsKeys.DISCORD_RPC_TIMESTAMPS] = b }
    suspend fun setDiscordRpcTsMode(s: String)       = context.dataStore.edit { it[SettingsKeys.DISCORD_RPC_TS_MODE]     = s }
    suspend fun setDiscordRpcShowArt(b: Boolean)     = context.dataStore.edit { it[SettingsKeys.DISCORD_RPC_SHOW_ART]    = b }
    suspend fun setDiscordRpcClearPause(b: Boolean)  = context.dataStore.edit { it[SettingsKeys.DISCORD_RPC_CLEAR_PAUSE] = b }
    suspend fun setDiscordRpcShowButton(b: Boolean)  = context.dataStore.edit { it[SettingsKeys.DISCORD_RPC_SHOW_BUTTON] = b }
    suspend fun setDiscordRpcActType(s: String)      = context.dataStore.edit { it[SettingsKeys.DISCORD_RPC_ACT_TYPE]    = s }
}
