package com.streamcloud.app.player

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
    extractorPriorityOrder: List<String> = emptyList(),
): PlayerSource? {
    for (providerKey in providerOrder) {
        val sources = sourcesByProvider[providerKey].orEmpty()
        if (sources.isNotEmpty()) {
            if (
                shouldWaitForPreferredExtractor(
                    providerKey,
                    sources,
                    loadingProviders,
                    extractorPriorityOrder,
                )
            ) {
                return null
            }
            return prioritizeExtractorSources(sources, extractorPriorityOrder).firstOrNull()
        }
        if (providerKey in loadingProviders) return null
    }
    return null
}

internal fun firstAvailableProviderSource(
    providerOrder: List<String>,
    sourcesByProvider: Map<String, List<PlayerSource>>,
    loadingProviders: Set<String> = emptySet(),
    extractorPriorityOrder: List<String> = emptyList(),
): PlayerSource? {
    for (providerKey in providerOrder) {
        val sources = sourcesByProvider[providerKey].orEmpty()
        if (sources.isNotEmpty()) {
            if (
                shouldWaitForPreferredExtractor(
                    providerKey,
                    sources,
                    loadingProviders,
                    extractorPriorityOrder,
                )
            ) {
                return null
            }
            return prioritizeExtractorSources(sources, extractorPriorityOrder).firstOrNull()
        }
    }
    return null
}

internal fun firstArrivedProviderSource(
    arrivalOrder: List<String>,
    sourcesByProvider: Map<String, List<PlayerSource>>,
    loadingProviders: Set<String> = emptySet(),
    extractorPriorityOrder: List<String> = emptyList(),
): PlayerSource? {
    for (providerKey in arrivalOrder) {
        val sources = sourcesByProvider[providerKey].orEmpty()
        if (sources.isEmpty()) continue
        if (
            shouldWaitForPreferredExtractor(
                providerKey,
                sources,
                loadingProviders,
                extractorPriorityOrder,
            )
        ) {
            return null
        }
        return prioritizeExtractorSources(sources, extractorPriorityOrder).firstOrNull()
    }
    return null
}

private fun shouldWaitForPreferredExtractor(
    providerKey: String,
    sources: List<PlayerSource>,
    loadingProviders: Set<String>,
    extractorPriorityOrder: List<String>,
): Boolean {
    if (
        providerKey !in loadingProviders ||
        !providerKey.startsWith("cs:") ||
        extractorPriorityOrder.isEmpty()
    ) {
        return false
    }
    val bestAvailableRank = sources.minOfOrNull { source ->
        extractorPriorityRank(source.sourceName ?: source.label, extractorPriorityOrder) ?: Int.MAX_VALUE
    }
    // A listed extractor may still be resolving. Wait for it while the CloudStream provider
    // is active; if none of the listed names appear, use the first fallback when it finishes.
    return bestAvailableRank == null || bestAvailableRank > 0
}
