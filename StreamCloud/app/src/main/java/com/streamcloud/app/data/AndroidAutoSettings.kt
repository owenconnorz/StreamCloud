package com.streamcloud.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

const val MAX_ANDROID_AUTO_PINNED_PLAYLISTS = 6

@Serializable
enum class AndroidAutoPlaylistSource {
    LOCAL,
    YOUTUBE,
    SMART,
}

@Serializable
data class AndroidAutoPinnedPlaylist(
    val source: AndroidAutoPlaylistSource,
    val id: String,
    val title: String,
    val artworkUrl: String? = null,
)

enum class AndroidAutoPlaylistPlaybackMode {
    IN_ORDER,
    SHUFFLE,
}

enum class AndroidAutoSongPlaybackMode {
    QUEUE,
    SINGLE_SONG,
    RADIO,
}

enum class AndroidAutoVoiceSearchConflict {
    PREFER_SONG,
    PREFER_ARTIST,
}

private val androidAutoSettingsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun normalizeAndroidAutoPinnedPlaylists(
    playlists: List<AndroidAutoPinnedPlaylist>,
): List<AndroidAutoPinnedPlaylist> = playlists
    .filter { it.id.isNotBlank() && it.title.isNotBlank() }
    .distinctBy { it.source to it.id }
    .take(MAX_ANDROID_AUTO_PINNED_PLAYLISTS)

internal fun encodeAndroidAutoPinnedPlaylists(
    playlists: List<AndroidAutoPinnedPlaylist>,
): String = androidAutoSettingsJson.encodeToString(
    normalizeAndroidAutoPinnedPlaylists(playlists),
)

internal fun decodeAndroidAutoPinnedPlaylists(raw: String?): List<AndroidAutoPinnedPlaylist> =
    runCatching {
        androidAutoSettingsJson.decodeFromString<List<AndroidAutoPinnedPlaylist>>(raw.orEmpty())
    }.getOrDefault(emptyList())
        .let(::normalizeAndroidAutoPinnedPlaylists)

internal inline fun <reified T : Enum<T>> parseAndroidAutoMode(
    raw: String?,
    default: T,
): T = raw?.let { value -> enumValues<T>().firstOrNull { it.name == value } } ?: default

internal fun <T> androidAutoSongPlaybackQueue(
    mode: AndroidAutoSongPlaybackMode,
    queueStartingAtSelected: List<T>,
    relatedItems: List<T> = emptyList(),
): List<T> {
    val selected = queueStartingAtSelected.firstOrNull() ?: return emptyList()
    return when (mode) {
        AndroidAutoSongPlaybackMode.QUEUE -> queueStartingAtSelected
        AndroidAutoSongPlaybackMode.SINGLE_SONG -> listOf(selected)
        AndroidAutoSongPlaybackMode.RADIO -> (listOf(selected) + relatedItems).distinct()
    }
}

