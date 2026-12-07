package com.streamcloud.app.player

object SourceLanguageFilter {
    val options = listOf(
        "English", "Spanish", "French", "German", "Italian", "Portuguese",
        "Japanese", "Korean", "Chinese", "Russian", "Arabic", "Hindi",
        "Turkish", "Polish", "Dutch", "Thai", "Multi", "Unknown",
    )
    val defaultSelected = setOf("English")

    private val previousDefaultSelected = setOf("English", "Multi", "Unknown")

    private val aliases = linkedMapOf(
        "English" to setOf("english", "eng", "en"),
        "Spanish" to setOf("spanish", "espanol", "spa", "es"),
        "French" to setOf("french", "francais", "fra", "fre", "fr"),
        "German" to setOf("german", "deutsch", "ger", "deu", "de"),
        "Italian" to setOf("italian", "ita", "it"),
        "Portuguese" to setOf("portuguese", "por", "pt"),
        "Japanese" to setOf("japanese", "jpn", "ja", "jp"),
        "Korean" to setOf("korean", "kor", "ko", "kr"),
        "Chinese" to setOf("chinese", "zho", "chi", "cmn", "zh"),
        "Russian" to setOf("russian", "rus", "ru"),
        "Arabic" to setOf("arabic", "ara", "ar"),
        "Hindi" to setOf("hindi", "hin", "hi"),
        "Turkish" to setOf("turkish", "tur", "tr"),
        "Polish" to setOf("polish", "pol", "pl"),
        "Dutch" to setOf("dutch", "nld", "dut", "nl"),
        "Thai" to setOf("thai", "tha", "th"),
    )

    fun bucket(source: PlayerSource): String =
        detectFromMetadata(source.languageTag, source.label) ?: "Unknown"

    fun matches(source: PlayerSource, selectedLanguages: Set<String>): Boolean =
        bucket(source) in selectedLanguages

    fun matchesTrack(
        selectedLanguages: Set<String>,
        vararg languageOrLabel: String?,
    ): Boolean =
        (detectFromMetadata(*languageOrLabel) ?: "Unknown") in selectedLanguages

    fun filter(
        sources: List<PlayerSource>,
        enabled: Boolean,
        selectedLanguages: Set<String>,
    ): List<PlayerSource> =
        if (!enabled) sources else sources.filter { matches(it, selectedLanguages) }

    internal fun normalizeSavedSelection(selectedLanguages: Set<String>?): Set<String> =
        when (selectedLanguages) {
            null, previousDefaultSelected -> defaultSelected
            else -> selectedLanguages
        }

    internal fun detectFromMetadata(vararg values: String?): String? {
        val detected = values.mapNotNull(::bucketValue).distinct()
        return when {
            detected.isEmpty() -> null
            detected.size > 1 || detected.any { it == "Multi" } -> "Multi"
            else -> detected.single()
        }
    }

    private fun bucketValue(value: String?): String? {
        val words = value
            ?.lowercase()
            ?.replace(Regex("[^a-z0-9]+"), " ")
            ?.trim()
            ?.split(Regex("\\s+"))
            ?.toSet()
            .orEmpty()
        if (words.isEmpty()) return null
        if ("multi" in words || "dual" in words || "multilingual" in words) return "Multi"
        val matches = aliases.entries.filter { (_, names) -> names.any(words::contains) }
        if (matches.size > 1) return "Multi"
        return matches.singleOrNull()?.key
    }
}
