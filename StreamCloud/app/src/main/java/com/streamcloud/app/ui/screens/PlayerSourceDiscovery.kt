package com.streamcloud.app.ui.screens

import android.content.Context
import android.util.Log
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.buildStreamProviderPriorityEntries
import com.streamcloud.app.data.orderStreamProviderEntries
import com.streamcloud.app.data.plugins.CloudStreamContentKind
import com.streamcloud.app.data.plugins.detectCloudStreamContentKind
import com.streamcloud.app.data.plugins.supportsPickerContent
import com.streamcloud.app.data.streamPickerTabLabel
import com.streamcloud.app.data.shouldPreserveFirstCloudStreamLinkOrder
import com.streamcloud.app.player.PlayerSource
import com.streamcloud.app.player.WatchProgressKey
import com.streamcloud.app.player.extractorPriorityRank
import com.streamcloud.app.player.observedExtractorNamesForPriorityPicker
import com.streamcloud.app.player.prioritizeExtractorSources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class CloudStreamPlaybackRoute(
    val pluginInternalName: String,
    val resultUrl: String,
    val resultName: String,
    val apiName: String?,
)

internal fun parseCloudStreamPlaybackRoute(sourceRoute: String?): CloudStreamPlaybackRoute? {
    val parts = sourceRoute?.split("|||", limit = 4) ?: return null
    val pluginInternalName = parts.getOrNull(0)
        ?.takeIf { it.startsWith("cs:") }
        ?.removePrefix("cs:")
        ?.takeIf { it.isNotBlank() }
        ?: return null
    val resultUrl = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null
    val apiName = parts.getOrNull(3)
        ?.takeIf { it.startsWith("api=") }
        ?.removePrefix("api=")
        ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
        ?.takeIf { it.isNotBlank() }
    return CloudStreamPlaybackRoute(
        pluginInternalName = pluginInternalName,
        resultUrl = resultUrl,
        resultName = parts.getOrNull(2).orEmpty(),
        apiName = apiName,
    )
}

internal fun selectRefreshedCloudStreamSource(
    failedSource: PlayerSource,
    refreshedSources: List<PlayerSource>,
    extractorPriorityOrder: List<String> = emptyList(),
): PlayerSource? {
    if (!failedSource.id.startsWith("cs::")) return null

    val candidates = refreshedSources
        .asSequence()
        .filter { it.id.startsWith("cs::") && it.url.isNotBlank() && it.url != failedSource.url }
        .toList()
    val prioritizedCandidate = prioritizeExtractorSources(candidates, extractorPriorityOrder)
        .firstOrNull { candidate ->
            extractorPriorityRank(candidate.sourceName ?: candidate.label, extractorPriorityOrder) != null
        }
    return prioritizedCandidate ?: candidates
        .asSequence()
        .maxByOrNull { candidate ->
            (if (candidate.label.equals(failedSource.label, ignoreCase = true)) 4 else 0) +
                (if (candidate.qualityTag.equals(failedSource.qualityTag, ignoreCase = true)) 2 else 0) +
                (if (candidate.addonName.equals(failedSource.addonName, ignoreCase = true)) 1 else 0)
        }
}

internal suspend fun refreshCloudStreamPlayerSource(
    context: Context,
    services: ServiceLocator,
    progressKey: WatchProgressKey?,
    failedSource: PlayerSource,
): PlayerSource? {
    val key = progressKey ?: return null
    val route = parseCloudStreamPlaybackRoute(key.sourceRoute) ?: return null
    val plugin = services.plugins.installed.first()
        .firstOrNull { it.internalName == route.pluginInternalName }
        ?: return null
    val mediaType = key.mediaType
    val contentKind = if (mediaType.equals("tv", ignoreCase = true)) {
        CloudStreamContentKind.TV_SERIES
    } else {
        CloudStreamContentKind.MOVIE
    }
    val result = withTimeoutOrNull(45_000L) {
        resolveCsForPicker(
            context = context.applicationContext,
            plugin = plugin,
            title = route.resultName.ifBlank { key.title },
            year = null,
            mediaType = mediaType,
            contentKind = contentKind,
            season = key.seasonNumber,
            episode = key.episodeNumber,
            preferredResultUrl = route.resultUrl,
            preferredResultName = route.resultName,
            preferredApiName = route.apiName,
            prioritizeFirstLink = shouldPreserveFirstCloudStreamLinkOrder(
                "cs:${plugin.internalName}",
                plugin.name,
            ),
        )
    } ?: return null

    val extractorPriorityOrder = runCatching {
        services.settings.streamExtractorPriorityOrder.first()
    }.getOrDefault(emptyList())
    return selectRefreshedCloudStreamSource(
        failedSource,
        result.streams,
        extractorPriorityOrder,
    )
}

/**
 * Refreshes player sources through the same installed-provider discovery paths as the
 * movie details picker. Results are reported provider-by-provider so the player can
 * display streams as soon as each provider finishes.
 */
internal suspend fun discoverPlayerSources(
    context: Context,
    services: ServiceLocator,
    tmdbId: Long,
    mediaType: String,
    title: String,
    season: Int?,
    episode: Int?,
    onProviderNames: suspend (List<String>) -> Unit,
    onProviderResult: suspend (
        providerName: String,
        streams: List<PlayerSource>,
        error: String?,
        removeIfEmpty: Boolean,
    ) -> Unit,
    onPartialCloudStreamSources: suspend (List<PlayerSource>) -> Unit,
    preferredSourceRoute: String? = null,
) = coroutineScope {
    val metadataTask = async(Dispatchers.IO) {
        val movie = try {
            if (mediaType.equals("tv", ignoreCase = true)) {
                services.tmdb.tvDetails(tmdbId, services.tmdbApiKey)
            } else {
                services.tmdb.details(tmdbId, services.tmdbApiKey)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            null
        }
        val imdbId = try {
            if (mediaType.equals("tv", ignoreCase = true)) {
                services.tmdb.tvExternalIds(tmdbId, services.tmdbApiKey).imdbId
            } else {
                services.tmdb.externalIds(tmdbId, services.tmdbApiKey).imdbId
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            null
        }
        movie to imdbId
    }
    val addonsTask = async {
        try {
            services.stremio.addons.first()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            emptyList()
        }
    }
    val nuvioTask = async {
        try {
            services.nuvio.installed.first()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            emptyList()
        }
    }
    val pluginsTask = async {
        try {
            services.plugins.installed.first()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            emptyList()
        }
    }

    val plugins = pluginsTask.await()
    val extractorPriorityOrder = runCatching {
        services.settings.streamExtractorPriorityOrder.first()
    }.getOrDefault(emptyList())
    fun scheduleObservedExtractorNames(streams: List<PlayerSource>) {
        val names = streams.observedExtractorNamesForPriorityPicker()
        if (names.isEmpty()) return
        launch(Dispatchers.IO) {
            try {
                services.settings.rememberObservedStreamExtractorNames(names)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("PlayerSourceDiscovery", "Could not save observed extractor names", error)
            }
        }
    }
    suspend fun reportProviderResult(
        providerName: String,
        streams: List<PlayerSource>,
        error: String?,
        removeIfEmpty: Boolean,
    ) {
        scheduleObservedExtractorNames(streams)
        onProviderResult(
            providerName,
            prioritizeExtractorSources(streams, extractorPriorityOrder),
            error,
            removeIfEmpty,
        )
    }
    suspend fun reportPartialCloudStreamSources(streams: List<PlayerSource>) {
        scheduleObservedExtractorNames(streams)
        onPartialCloudStreamSources(prioritizeExtractorSources(streams, extractorPriorityOrder))
    }
    val preferredRoute = parseCloudStreamPlaybackRoute(preferredSourceRoute)
    val preferredPlugin = preferredRoute?.let { route ->
        plugins.firstOrNull { it.internalName == route.pluginInternalName }
    }
    val preferredPluginJob = if (preferredRoute != null && preferredPlugin != null) {
        async(Dispatchers.IO) {
            val routeContentKind = if (mediaType.equals("tv", ignoreCase = true)) {
                CloudStreamContentKind.TV_SERIES
            } else {
                CloudStreamContentKind.MOVIE
            }
            suspend fun resolve(useSelectedRoute: Boolean): CloudStreamPickerResult =
                withTimeoutOrNull(120_000L) {
                    try {
                        resolveCsForPicker(
                            context = context,
                            plugin = preferredPlugin,
                            title = title,
                            year = null,
                            mediaType = mediaType,
                            contentKind = routeContentKind,
                            season = season,
                            episode = episode,
                            onPartialStreams = { streams -> reportPartialCloudStreamSources(streams) },
                            preferredResultUrl =
                                preferredRoute.resultUrl.takeIf { useSelectedRoute },
                            preferredResultName =
                                preferredRoute.resultName.takeIf { useSelectedRoute },
                            preferredApiName =
                                preferredRoute.apiName.takeIf { useSelectedRoute },
                            prioritizeFirstLink = shouldPreserveFirstCloudStreamLinkOrder(
                                "cs:${preferredPlugin.internalName}",
                                preferredPlugin.name,
                            ),
                        )
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Throwable) {
                        CloudStreamPickerResult(
                            streams = emptyList(),
                            error = "CloudStream plugin failed: ${error.message ?: "unknown error"}",
                        )
                    }
                } ?: CloudStreamPickerResult(
                    streams = emptyList(),
                    error = "CloudStream plugin timed out after 120 seconds.",
                )
            val directResult = resolve(useSelectedRoute = true)
            val result = if (directResult.streams.isEmpty()) {
                resolve(useSelectedRoute = false)
            } else {
                directResult
            }
            reportProviderResult(
                streamPickerTabLabel("cs:${preferredPlugin.internalName}", preferredPlugin.name),
                result.streams,
                result.error,
                result.emptyResultConfirmed,
            )
        }
    } else {
        null
    }
    val (metadata, imdbId) = metadataTask.await()
    val addons = addonsTask.await()
    val nuvioProviders = nuvioTask.await()
    val contentKind = metadata?.let {
        detectCloudStreamContentKind(
            mediaType = mediaType,
            isAdult = it.adult,
            genreIds = it.genreIds,
            genreNames = it.genres.map { genre -> genre.name },
            originalLanguage = it.originalLanguage,
            originCountries = it.originCountry,
            title = it.displayTitle,
        )
    } ?: if (mediaType.equals("tv", ignoreCase = true)) {
        CloudStreamContentKind.TV_SERIES
    } else {
        CloudStreamContentKind.MOVIE
    }
    val searchTitle = metadata?.displayTitle?.takeIf { it.isNotBlank() } ?: title
    val year = (metadata?.releaseDate ?: metadata?.firstAirDate)
        ?.substringBefore('-')
        ?.toIntOrNull()
    val eligiblePlugins = plugins.filter { it.supportsPickerContent(contentKind) }
    val pluginsToScan = buildList {
        preferredPlugin?.let { add(it) }
        eligiblePlugins
            .filterNot { it.internalName == preferredPlugin?.internalName }
            .forEach { add(it) }
    }
    val entries = buildStreamProviderPriorityEntries(addons, nuvioProviders, pluginsToScan)
    val savedOrder = runCatching { services.settings.streamProviderPriorityOrder.first() }
        .getOrDefault(emptyList())
    val orderedEntries = orderStreamProviderEntries(entries, savedOrder)
    onProviderNames(orderedEntries.map { entry -> streamPickerTabLabel(entry.key, entry.name) })

    coroutineScope {
        val jobs = buildList {
            preferredPluginJob?.let { add(it) }
            addons.forEach { addon ->
                add(async {
                    val sources = withContext(Dispatchers.IO) {
                        withTimeoutOrNull(20_000L) {
                            try {
                                val ids = buildList {
                                    if (!imdbId.isNullOrBlank()) add(imdbId)
                                    if (!imdbId.orEmpty().startsWith("tmdb:")) add("tmdb:$tmdbId")
                                }
                                val seen = mutableSetOf<String>()
                                ids.flatMap { id ->
                                    withTimeoutOrNull(20_000L) {
                                        services.stremio.fetchStreams(
                                            addon,
                                            if (mediaType.equals("tv", true)) "series" else "movie",
                                            id,
                                        ).mapNotNull { it.pickerToPlayerSource(addon) }
                                    }.orEmpty()
                                }.filter { seen.add(it.url) }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Throwable) {
                                emptyList()
                            }
                        }.orEmpty()
                    }
                    reportProviderResult(addon.name, sources, null, sources.isEmpty())
                })
            }

            nuvioProviders.forEach { provider ->
                add(async {
                    val streams = withTimeoutOrNull(30_000L) {
                        try {
                            services.nuvio.resolveSingle(
                                provider = provider,
                                tmdbId = tmdbId.toString(),
                                mediaType = mediaType,
                                season = season,
                                episode = episode,
                                imdbId = imdbId,
                            ).map { it.pickerToPlayerSource(provider) }.distinctBy { it.url }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Throwable) {
                            emptyList()
                        }
                    }.orEmpty()
                    val error = if (streams.isEmpty()) {
                        com.streamcloud.app.data.nuvio.NuvioRuntime.lastError(provider.id)
                    } else {
                        null
                    }
                    reportProviderResult(provider.name, streams, error, streams.isEmpty())
                })
            }

            pluginsToScan
                .filterNot {
                    preferredPluginJob != null &&
                        it.internalName == preferredPlugin?.internalName
                }
                .forEach { plugin ->
                    add(async {
                        val result = withTimeoutOrNull(120_000L) {
                            try {
                                resolveCsForPicker(
                                    context = context,
                                    plugin = plugin,
                                    title = searchTitle,
                                    year = year,
                                    mediaType = mediaType,
                                    contentKind = contentKind,
                                    season = season,
                                    episode = episode,
                                    prioritizeFirstLink = shouldPreserveFirstCloudStreamLinkOrder(
                                        "cs:${plugin.internalName}",
                                        plugin.name,
                                    ),
                                    onPartialStreams = { streams ->
                                        reportPartialCloudStreamSources(streams)
                                    },
                                )
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Throwable) {
                                CloudStreamPickerResult(
                                    streams = emptyList(),
                                    error = "CloudStream plugin failed: ${error.message ?: "unknown error"}",
                                )
                            }
                        } ?: CloudStreamPickerResult(
                            streams = emptyList(),
                            error = "CloudStream plugin timed out after 120 seconds.",
                        )
                        val providerName = streamPickerTabLabel("cs:${plugin.internalName}", plugin.name)
                        reportProviderResult(
                            providerName,
                            result.streams,
                            result.error,
                            result.emptyResultConfirmed,
                        )
                    })
                }
        }
        jobs.awaitAll()
    }
}
