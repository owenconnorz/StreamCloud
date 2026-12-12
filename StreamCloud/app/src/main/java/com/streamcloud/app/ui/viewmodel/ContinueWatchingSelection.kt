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
    val mediaType = routeParts.firstOrNull()
        ?.removePrefix("sources:")
        ?.takeIf { it.equals("movie", ignoreCase = true) || it.equals("tv", ignoreCase = true) }
        ?.lowercase()
        ?: entry.mediaType.lowercase()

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
    return item.continueWatchingEntry ?: entries.firstOrNull { entry ->
        entry.tmdbId == item.tmdbId &&
            entry.mediaType.equals(item.mediaType, ignoreCase = true)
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
