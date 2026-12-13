package com.streamcloud.app.ui.viewmodel

import com.streamcloud.app.data.library.WatchProgressEntity

internal data class ContinueWatchingResumeTarget(
    val mediaType: String,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
)

internal data class ContinueWatchingCloudStreamTarget(
    val pluginInternalName: String,
    val url: String,
    val name: String,
    val poster: String?,
)

internal fun normalizeContinueWatchingMediaType(value: String?): String? {
    val normalized = value
        ?.trim()
        ?.lowercase()
        ?.filter(Char::isLetterOrDigit)
        ?: return null

    return when (normalized) {
        "movie", "film", "movies", "films" -> "movie"
        "tv", "series", "show", "shows", "tvshow", "tvshows", "tvseries" -> "tv"
        else -> null
    }
}

internal fun continueWatchingCloudStreamTarget(
    entry: WatchProgressEntity,
): ContinueWatchingCloudStreamTarget? {
    val route = entry.sourceRoute
        ?.takeIf { it.startsWith("cs:", ignoreCase = true) }
        ?: return null
    val parts = route.substringAfter(':').split("|||", limit = 4)
    val plugin = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return null
    val url = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null

    return ContinueWatchingCloudStreamTarget(
        pluginInternalName = plugin,
        url = url,
        name = parts.getOrNull(2)?.takeIf { it.isNotBlank() } ?: entry.title,
        poster = parts.getOrNull(3)?.takeIf { it.isNotBlank() },
    )
}

internal fun continueWatchingResumeTarget(
    entry: WatchProgressEntity,
): ContinueWatchingResumeTarget {
    val routeParts = entry.sourceRoute
        ?.takeIf { it.startsWith("sources:", ignoreCase = true) }
        ?.split("|||")
        .orEmpty()
    val titleEpisode = Regex(
        """\bS(\d{1,2})\s*E(\d{1,3})\b""",
        RegexOption.IGNORE_CASE,
    ).find(entry.title)
    val season = entry.seasonNumber.takeIf { it > 0 }
        ?: routeParts.getOrNull(1)?.toIntOrNull()
        ?: titleEpisode?.groupValues?.getOrNull(1)?.toIntOrNull()
    val episode = entry.episodeNumber.takeIf { it > 0 }
        ?: routeParts.getOrNull(2)?.toIntOrNull()
        ?: titleEpisode?.groupValues?.getOrNull(2)?.toIntOrNull()
    val routeMediaType = routeParts.firstOrNull()
        ?.substringAfter(':', missingDelimiterValue = routeParts.first())
        ?.let(::normalizeContinueWatchingMediaType)
    val mediaType = routeMediaType
        ?: normalizeContinueWatchingMediaType(entry.mediaType)
        ?: if (season != null || episode != null || titleEpisode != null) "tv" else "movie"

    return ContinueWatchingResumeTarget(
        mediaType = mediaType,
        seasonNumber = season?.takeIf { it > 0 },
        episodeNumber = episode?.takeIf { it > 0 },
    )
}

internal fun continueWatchingEntryForHeroItem(
    item: HeroBannerItem,
    entries: List<WatchProgressEntity>,
): WatchProgressEntity? {
    if (!item.isContinueWatching) return null
    val mediaType = normalizeContinueWatchingMediaType(item.mediaType) ?: return null
    return item.continueWatchingEntry ?: entries.firstOrNull { entry ->
        entry.tmdbId == item.tmdbId &&
            normalizeContinueWatchingMediaType(entry.mediaType) == mediaType
    }
}

internal fun continueWatchingEntryForSearchResult(
    entries: List<WatchProgressEntity>,
    tmdbId: Long,
    mediaType: String,
): WatchProgressEntity? {
    if (tmdbId <= 0L) return null
    val normalizedType = normalizeContinueWatchingMediaType(mediaType) ?: return null
    return latestContinueWatchingByTitle(entries).firstOrNull { entry ->
        entry.tmdbId == tmdbId &&
            normalizeContinueWatchingMediaType(entry.mediaType) == normalizedType
    }
}

internal fun continueWatchingEntryForCloudStreamSearch(
    entries: List<WatchProgressEntity>,
    pluginInternalName: String,
    url: String,
): WatchProgressEntity? {
    if (pluginInternalName.isBlank() || url.isBlank()) return null
    return entries.firstOrNull { entry ->
        val target = continueWatchingCloudStreamTarget(entry) ?: return@firstOrNull false
        target.pluginInternalName.equals(pluginInternalName, ignoreCase = true) &&
            target.url == url
    }
}

/**
 * Keep one Continue Watching card per title. The DAO orders newest progress first, and these
 * tie-breakers match latestInProgressEpisode so Home and the title page choose the same episode.
 */
internal fun latestContinueWatchingByTitle(
    rows: List<WatchProgressEntity>,
): List<WatchProgressEntity> = rows
    .sortedWith(
        compareByDescending<WatchProgressEntity> { it.updatedAt }
            .thenByDescending { it.seasonNumber }
            .thenByDescending { it.episodeNumber },
    )
    .distinctBy { it.tmdbId to it.mediaType }
