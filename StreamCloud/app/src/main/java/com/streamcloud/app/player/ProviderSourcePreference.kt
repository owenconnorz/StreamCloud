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
): PlayerSource? {
    for (providerKey in providerOrder) {
        val sources = sourcesByProvider[providerKey].orEmpty()
        if (sources.isNotEmpty()) return sources.first()
        if (providerKey in loadingProviders) return null
    }
    return null
}

internal fun firstAvailableProviderSource(
    providerOrder: List<String>,
    sourcesByProvider: Map<String, List<PlayerSource>>,
): PlayerSource? {
    for (providerKey in providerOrder) {
        val sources = sourcesByProvider[providerKey].orEmpty()
        if (sources.isNotEmpty()) return sources.first()
    }
    return null
}

internal fun firstArrivedProviderSource(
    arrivalOrder: List<String>,
    sourcesByProvider: Map<String, List<PlayerSource>>,
): PlayerSource? {
    for (providerKey in arrivalOrder) {
        val sources = sourcesByProvider[providerKey].orEmpty()
        if (sources.isNotEmpty()) return sources.first()
    }
    return null
}
