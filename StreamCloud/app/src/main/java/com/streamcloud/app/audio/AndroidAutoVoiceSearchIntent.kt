package com.streamcloud.app.audio

internal const val MEDIA_PLAY_FROM_SEARCH_ACTION =
    "android.media.action.MEDIA_PLAY_FROM_SEARCH"

internal data class AndroidAutoVoiceSearchRequest(
    val action: String?,
    val query: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val playlist: String?,
    val genre: String?,
)

internal fun androidAutoVoiceSearchQuery(
    request: AndroidAutoVoiceSearchRequest,
): String? {
    if (request.action != MEDIA_PLAY_FROM_SEARCH_ACTION) return null

    normalizeVoiceSearchText(request.query)?.let { return it }

    return listOf(
        request.title,
        request.artist,
        request.album,
        request.playlist,
        request.genre,
    )
        .mapNotNull(::normalizeVoiceSearchText)
        .distinctBy(String::lowercase)
        .joinToString(" ")
        .take(MAX_VOICE_SEARCH_QUERY_LENGTH)
        .takeIf(String::isNotBlank)
}

private fun normalizeVoiceSearchText(value: String?): String? =
    value
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.take(MAX_VOICE_SEARCH_QUERY_LENGTH)
        ?.takeIf(String::isNotBlank)

private const val MAX_VOICE_SEARCH_QUERY_LENGTH = 200
