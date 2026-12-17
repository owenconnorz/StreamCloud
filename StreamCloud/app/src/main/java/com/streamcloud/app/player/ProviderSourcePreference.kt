package com.streamcloud.app.player

internal fun prioritizeProviderSource(
    sources: List<PlayerSource>,
    preferredSourceName: String?,
): List<PlayerSource> {
    val preferred = preferredSourceName
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let(::normalizeSourceName)
        ?: return sources
    val (matching, remaining) = sources.partition { source ->
        source.sourceName
            ?.takeIf { it.isNotBlank() }
            ?.let(::normalizeSourceName) == preferred
    }
    return matching + remaining
}

internal fun prioritizeSelectedProviderSource(
    sources: List<PlayerSource>,
    selectedSource: PlayerSource,
): List<PlayerSource> {
    val selected = sources.firstOrNull { it.id == selectedSource.id }
        ?: sources.firstOrNull { it.url == selectedSource.url }
        ?: selectedSource
    val remaining = sources.filterNot { it.id == selected.id }
    val sameProvider = selected.providerKey
        ?.let { providerKey -> remaining.filter { it.providerKey == providerKey } }
        .orEmpty()
    val otherProviders = if (selected.providerKey == null) {
        remaining
    } else {
        remaining.filterNot { it.providerKey == selected.providerKey }
    }
    return listOf(selected) + sameProvider + otherProviders
}

internal fun firstReadyProviderSource(
    providerOrder: List<String>,
    sourcesByProvider: Map<String, List<PlayerSource>>,
    loadingProviders: Set<String>,
    preferredSourceNames: Map<String, String>,
): PlayerSource? {
    for (providerKey in providerOrder) {
        val sources = sourcesByProvider[providerKey].orEmpty()
        val preferred = preferredSourceNames[providerKey]
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let(::normalizeSourceName)
        if (preferred != null) {
            sources.firstOrNull { source ->
                source.sourceName
                    ?.takeIf { it.isNotBlank() }
                    ?.let(::normalizeSourceName) == preferred
            }?.let { return it }
        }
        sources.firstOrNull()?.let { return it }
        if (providerKey in loadingProviders) return null
    }
    return null
}

internal fun firstAvailableProviderSource(
    providerOrder: List<String>,
    sourcesByProvider: Map<String, List<PlayerSource>>,
    preferredSourceNames: Map<String, String>,
): PlayerSource? {
    for (providerKey in providerOrder) {
        val sources = sourcesByProvider[providerKey].orEmpty()
        val preferred = preferredSourceNames[providerKey]
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let(::normalizeSourceName)
        if (preferred != null) {
            sources.firstOrNull { source ->
                source.sourceName
                    ?.takeIf { it.isNotBlank() }
                    ?.let(::normalizeSourceName) == preferred
            }?.let { return it }
        }
        sources.firstOrNull()?.let { return it }
    }
    return null
}

private fun normalizeSourceName(name: String): String =
    name.filter(Char::isLetterOrDigit).lowercase()
