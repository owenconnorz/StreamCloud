package com.streamcloud.app.data.nuvio

import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

internal data class NuvioWatchedItemDeleteKey(
    val tmdbId: Long,
    val seasonNumber: Int,
    val episodeNumber: Int,
) {
    val contentId: String
        get() = "tmdb:$tmdbId"

    fun serialize(): String = "$tmdbId|$seasonNumber|$episodeNumber"

    fun matchesLocal(tmdbId: Long, seasonNumber: Int, episodeNumber: Int): Boolean =
        this.tmdbId == tmdbId &&
            this.seasonNumber == seasonNumber.coerceAtLeast(0) &&
            this.episodeNumber == episodeNumber.coerceAtLeast(0)

    fun matchesRemote(
        tmdbId: Long?,
        contentId: String,
        seasonNumber: Int?,
        episodeNumber: Int?,
    ): Boolean =
        (tmdbId != null && matchesLocal(tmdbId, seasonNumber ?: 0, episodeNumber ?: 0)) ||
            (this.contentId == contentId &&
                this.seasonNumber == (seasonNumber ?: 0).coerceAtLeast(0) &&
                this.episodeNumber == (episodeNumber ?: 0).coerceAtLeast(0))

    companion object {
        fun deserialize(serialized: String): NuvioWatchedItemDeleteKey? {
            val parts = serialized.split('|')
            if (parts.size != 3) return null
            val tmdbId = parts[0].toLongOrNull()?.takeIf { it > 0L } ?: return null
            val season = parts[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val episode = parts[2].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            if ((season == 0) != (episode == 0)) return null
            return NuvioWatchedItemDeleteKey(tmdbId, season, episode)
        }
    }
}

internal fun normalizeNuvioWatchedAt(value: Long): Long {
    if (value <= 0L) return value
    if (value in 19_000_101_000_000L..99_991_231_235_959L) {
        val parsed = runCatching {
            LocalDateTime.parse(
                value.toString(),
                DateTimeFormatter.ofPattern("uuuuMMddHHmmss"),
            ).toInstant(ZoneOffset.UTC).toEpochMilli()
        }.getOrNull()
        if (parsed != null) return parsed
    }
    if (value in 1_000_000_000L..9_999_999_999L) return value * 1_000L
    return value
}
