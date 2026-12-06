package com.streamcloud.app.player

object SourceQualityFilter {
    val options = listOf("4K", "1440p", "1080p", "720p", "480p", "360p", "Unknown")
    val defaultSelected = setOf("4K", "1440p", "1080p")

    fun bucket(source: PlayerSource): String {
        return explicitResolutionBucket(source.qualityTag)
            ?: explicitResolutionBucket(source.label)
            ?: textualQualityBucket(source.qualityTag)
            ?: textualQualityBucket(source.label)
            ?: "Unknown"
    }

    internal fun detectQualityTag(value: String?): String? =
        explicitResolutionBucket(value) ?: normalizeQualityTag(value)

    internal fun normalizeQualityTag(value: String?): String? {
        val text = value?.lowercase()?.trim()?.takeIf(String::isNotBlank) ?: return null
        explicitResolutionBucket(text)?.let { return it }
        return when {
            Regex("""\b4k\b""").containsMatchIn(text) || "uhd" in text -> "4K"
            Regex("""\b2k\b""").containsMatchIn(text) -> "1440p"
            "full hd" in text || "fullhd" in text || Regex("""\bfhd\b""").containsMatchIn(text) -> "1080p"
            Regex("""\bhd\b""").containsMatchIn(text) -> "HD"
            Regex("""\bsd\b""").containsMatchIn(text) -> "SD"
            else -> null
        }
    }

    fun filter(
        sources: List<PlayerSource>,
        enabled: Boolean,
        selectedQualities: Set<String>,
    ): List<PlayerSource> =
        if (!enabled) sources else sources.filter { bucket(it) in selectedQualities }

    private fun explicitResolutionBucket(value: String?): String? {
        val text = value?.lowercase()?.takeIf(String::isNotBlank) ?: return null
        return explicitResolutionPattern.findAll(text)
            .mapNotNull { match -> resolutionBuckets[match.groupValues[1]] }
            .minByOrNull { bucket -> resolutionHeights.getValue(bucket) }
    }

    private fun textualQualityBucket(value: String?): String? {
        val text = value?.lowercase()?.takeIf(String::isNotBlank) ?: return null
        return when {
            Regex("""\b4k\b""").containsMatchIn(text) || "uhd" in text -> "4K"
            Regex("""\b2k\b""").containsMatchIn(text) -> "1440p"
            "full hd" in text || "fullhd" in text || Regex("""\bfhd\b""").containsMatchIn(text) -> "1080p"
            Regex("""\bhd\b""").containsMatchIn(text) -> "720p"
            Regex("""\bsd\b""").containsMatchIn(text) -> "480p"
            else -> null
        }
    }

    private val resolutionBuckets = mapOf(
        "2160" to "4K",
        "1440" to "1440p",
        "1080" to "1080p",
        "720" to "720p",
        "480" to "480p",
        "360" to "360p",
    )
    private val resolutionHeights = mapOf(
        "4K" to 2160,
        "1440p" to 1440,
        "1080p" to 1080,
        "720p" to 720,
        "480p" to 480,
        "360p" to 360,
    )
    private val explicitResolutionPattern =
        Regex("""(?<!\d)(2160|1440|1080|720|480|360)(?:p\b|\b)""")
}
