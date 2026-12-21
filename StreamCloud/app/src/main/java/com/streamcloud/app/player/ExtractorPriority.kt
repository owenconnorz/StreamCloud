package com.streamcloud.app.player

internal fun normalizeExtractorPriorityName(name: String?): String =
    name.orEmpty().filter { it.isLetterOrDigit() }.lowercase()

internal fun List<PlayerSource>.observedExtractorNamesForPriorityPicker(): List<String> =
    asSequence()
        .filter { source ->
            source.providerKey?.startsWith("cs:") == true ||
                source.providerKey?.startsWith("nuvio:") == true
        }
        .mapNotNull { source ->
            (source.sourceName?.takeIf { it.isNotBlank() } ?: source.label)
                .trim()
                .takeIf { it.isNotBlank() && !it.equals("Stream", ignoreCase = true) }
        }
        .distinctBy(::normalizeExtractorPriorityName)
        .toList()

internal fun mergeObservedExtractorNames(
    existingNames: List<String>,
    newlyObservedNames: List<String>,
    maxNames: Int = 200,
): List<String> {
    val observed = newlyObservedNames
        .map(String::trim)
        .filter(String::isNotBlank)
        .distinctBy(::normalizeExtractorPriorityName)
    val observedKeys = observed.mapTo(mutableSetOf(), ::normalizeExtractorPriorityName)
    val existing = existingNames
        .map(String::trim)
        .filter(String::isNotBlank)
        .filterNot { normalizeExtractorPriorityName(it) in observedKeys }
        .distinctBy(::normalizeExtractorPriorityName)
    return (existing + observed).takeLast(maxNames.coerceAtLeast(0))
}

internal fun availableExtractorPriorityOptions(
    availableNames: List<String>,
    prioritizedNames: List<String>,
): List<String> {
    val prioritized = prioritizedNames
        .map(::normalizeExtractorPriorityName)
        .filter(String::isNotBlank)
        .toSet()
    return availableNames
        .map(String::trim)
        .filter(String::isNotBlank)
        .distinctBy(::normalizeExtractorPriorityName)
        .filterNot { normalizeExtractorPriorityName(it) in prioritized }
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
}

internal fun extractorPriorityRank(
    name: String?,
    priorityOrder: List<String>,
): Int? {
    val normalizedName = normalizeExtractorPriorityName(name)
    if (normalizedName.isBlank()) return null
    return priorityOrder.indexOfFirst {
        normalizeExtractorPriorityName(it) == normalizedName
    }.takeIf { it >= 0 }
}

internal fun <T> prioritizeExtractorItems(
    items: List<T>,
    priorityOrder: List<String>,
    extractorName: (T) -> String?,
): List<T> {
    if (items.size < 2 || priorityOrder.isEmpty()) return items
    return items.withIndex()
        .sortedWith(
            compareBy<IndexedValue<T>> {
                extractorPriorityRank(extractorName(it.value), priorityOrder) ?: Int.MAX_VALUE
            }.thenBy { it.index },
        )
        .map { it.value }
}

internal fun prioritizeExtractorSources(
    sources: List<PlayerSource>,
    priorityOrder: List<String>,
): List<PlayerSource> = prioritizeExtractorItems(sources, priorityOrder) {
    it.sourceName ?: it.label
}

internal fun prioritizeExtractorSourcesWithinProviders(
    sources: List<PlayerSource>,
    priorityOrder: List<String>,
): List<PlayerSource> {
    if (sources.size < 2 || priorityOrder.isEmpty()) return sources
    val byProvider = linkedMapOf<String, MutableList<PlayerSource>>()
    sources.forEachIndexed { index, source ->
        val groupKey = source.providerKey ?: "unscoped:$index"
        byProvider.getOrPut(groupKey) { mutableListOf() }.add(source)
    }
    return byProvider.values.flatMap { providerSources ->
        prioritizeExtractorSources(providerSources, priorityOrder)
    }
}
