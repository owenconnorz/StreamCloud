package com.streamcloud.app.player

import com.streamcloud.app.data.nuvio.InstalledNuvioProvider
import com.streamcloud.app.data.nuvio.NuvioStream

data class PlayerSource(
    val id: String,
    val url: String,
    val label: String,
    val addonName: String,
    val qualityTag: String? = null,
    val isMagnet: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    val providerKey: String? = null,
    val sourceName: String? = null,
    // ── New fields ────────────────────────────────────────────────────────
    val fileSizeBytes: Long? = null,
    val debridHost: String? = null,
    val skipIntervals: List<SkipInterval> = emptyList(),
    val sourceRoute: String? = null,
    val subtitleTracks: List<AddonSubtitle> = emptyList(),
    val languageTag: String? = null,
    val isCachedPlaybackLink: Boolean = false,
) {
    companion object {
        private val KNOWN_DEBRID_HOSTS = setOf(
            "real-debrid.com", "realdebrid.com", "rd.", "alldebrid.com",
            "debrid-link.fr", "premiumize.me", "put.io", "offcloud.com",
        )

        fun detectDebridHost(url: String): String? {
            val lower = url.lowercase()
            return KNOWN_DEBRID_HOSTS.firstOrNull { lower.contains(it) }
        }

        fun formatFileSize(bytes: Long): String = when {
            bytes >= 1_073_741_824L -> "%.1f GB".format(bytes / 1_073_741_824.0)
            bytes >= 1_048_576L     -> "%.0f MB".format(bytes / 1_048_576.0)
            bytes >= 1_024L         -> "%.0f KB".format(bytes / 1_024.0)
            else                    -> "$bytes B"
        }
    }
}

data class SkipInterval(
    val startMs: Long,
    val endMs: Long,
    val type: String = "intro", // "intro" | "outro" | "recap" | "credits"
)

// Shared conversion — used from MovieDetailScreen, StremioDetailScreen, and
// StreamCloudApp so there is a single authoritative NuvioStream → PlayerSource path.
fun NuvioStream.toPlayerSource(provider: InstalledNuvioProvider): PlayerSource {
    val label = title?.takeIf { it.isNotBlank() }
        ?: name?.takeIf { it.isNotBlank() }
        ?: "Stream"
    return PlayerSource(
        id = "nuvio::${provider.id}::${url.hashCode()}::${label.hashCode()}",
        url = url,
        label = label,
        addonName = provider.name,
        qualityTag = normaliseNuvioQuality(quality),
        isMagnet = url.startsWith("magnet:"),
        headers = headers ?: emptyMap(),
        providerKey = "nuvio:${provider.id}",
        sourceName = this.provider?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() }
            ?: title?.takeIf { it.isNotBlank() },
        debridHost = PlayerSource.detectDebridHost(url),
        subtitleTracks = toAddonSubtitles(provider.name),
        languageTag = language,
    )
}

fun NuvioStream.toAddonSubtitles(providerName: String): List<AddonSubtitle> =
    subtitles.orEmpty().mapNotNull { subtitle ->
        subtitle.url.takeIf { it.isNotBlank() }?.let { subtitleUrl ->
            val language = subtitle.language.ifBlank { "und" }
            AddonSubtitle(
                url = subtitleUrl, lang = language,
                label = subtitle.name?.takeIf { it.isNotBlank() } ?: language,
                addonName = providerName, headers = subtitle.headers.orEmpty(),
            )
        }
    }

fun normaliseNuvioQuality(q: String?): String? {
    if (q.isNullOrBlank()) return null
    return SourceQualityFilter.normalizeQualityTag(q) ?: q.trim()
}
