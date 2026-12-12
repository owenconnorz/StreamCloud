package com.streamcloud.app.data.stremio

import android.content.Context
import android.system.Os
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.streamcloud.app.data.SettingsRepository
import com.streamcloud.app.data.library.CollectionFolderEntity
import com.streamcloud.app.data.library.LibraryDb
import com.streamcloud.app.data.library.UserCollectionEntity
import com.streamcloud.app.data.network.Net
import com.streamcloud.app.data.nuvio.NuvioStorageScope
import com.streamcloud.app.data.nuvio.stableKey
import com.streamcloud.app.data.profiles.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import com.streamcloud.app.data.network.BrowserCookieJar
import com.streamcloud.app.data.network.BrowserHeaders
import com.streamcloud.app.data.network.CloudflareKiller
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import okio.Buffer
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private val Context.stremioStore by preferencesDataStore("streamcloud_stremio")
private val KEY_ADDONS = stringPreferencesKey("addons_json")
private val KEY_SAVED_REPOS = stringPreferencesKey("saved_repos_json")
private val KEY_LEGACY_SCOPE_OWNER = stringPreferencesKey("legacy_scope_owner")
private const val STREMIO_MANIFEST_CACHE_TTL_MS = 10 * 60 * 1000L
private const val STREMIO_HOME_CATALOG_TIMEOUT_MS = 12_000L
private const val STREMIO_HOME_CATALOG_CACHE_TTL_MS = 12L * 60 * 60 * 1000L
private const val STREMIO_HOME_CACHE_VERSION = 1
private const val STREMIO_HOME_CACHE_TAG = "StremioHomeCache"

private data class CachedStremioManifest(
    val savedAtMillis: Long,
    val manifest: StremioManifest,
)

@Serializable
private data class PersistedStremioHomeRows(
    val version: Int = STREMIO_HOME_CACHE_VERSION,
    val savedAtMillis: Long = 0L,
    val addonIds: List<String> = emptyList(),
    val rows: List<StremioHomeRow> = emptyList(),
    val failedAddonIds: List<String> = emptyList(),
    val failedCatalogKeys: List<String> = emptyList(),
    val disabledCatalogKeys: List<String> = emptyList(),
)

data class CachedStremioHomeRows(
    val rows: List<StremioHomeRow>,
    val isFresh: Boolean,
    val failedAddonIds: Set<String> = emptySet(),
    val failedCatalogKeys: Set<String> = emptySet(),
    val disabledCatalogKeys: Set<String> = emptySet(),
)

internal fun reorderInstalledStremioAddons(
    installed: List<InstalledStremioAddon>,
    orderedUrls: List<String>,
): List<InstalledStremioAddon> {
    val orderByUrl = linkedMapOf<String, Int>()
    orderedUrls.forEachIndexed { index, url ->
        val key = stremioAddonOrderingKey(url)
        if (key.isNotBlank()) orderByUrl.putIfAbsent(key, index)
    }

    return installed.withIndex()
        .sortedWith(
            compareBy<IndexedValue<InstalledStremioAddon>> {
                orderByUrl[stremioAddonOrderingKey(it.value.manifestUrl)] ?: Int.MAX_VALUE
            }.thenBy { it.index },
        )
        .map { it.value }
}

private fun stremioAddonOrderingKey(url: String): String {
    val trimmed = url.trim().trimEnd('/')
    val queryStart = trimmed.indexOf('?')
    val path = if (queryStart >= 0) trimmed.substring(0, queryStart) else trimmed
    val query = if (queryStart >= 0) trimmed.substring(queryStart) else ""
    val basePath = if (path.endsWith("/manifest.json", ignoreCase = true)) {
        path.dropLast("/manifest.json".length).trimEnd('/')
    } else {
        path.trimEnd('/')
    }
    return (basePath + query).lowercase()
}

private fun StremioManifest.allCatalogs(): List<StremioCatalogDef> =
    (
        catalogs +
            catalogGroups.orEmpty().flatMap { group ->
                group.catalogs.map { catalog ->
                    if (catalog.group.isNullOrBlank()) catalog.copy(group = group.name)
                    else catalog
                }
            }
        ).distinctBy { "${it.type}:${it.id}" }

internal fun stremioHomeLayoutCatalogs(
    addonName: String,
    manifest: StremioManifest,
    defaultLimit: Int = 8,
): List<StremioCatalogDef> {
    val catalogs = manifest.allCatalogs().filter { catalog ->
        catalog.extra?.none { it.isRequired } ?: true
    }
    val addonIsAdult = isAdultStremioLabel(addonName) ||
        isAdultStremioLabel(manifest.name)
    val regular = catalogs.take(defaultLimit)
    val additionalAdult = catalogs.drop(defaultLimit).filter { catalog ->
        addonIsAdult ||
            isAdultStremioLabel(catalog.name) ||
            isAdultStremioLabel(catalog.id) ||
            isAdultStremioLabel(catalog.group)
    }
    return (regular + additionalAdult).distinctBy { "${it.type}:${it.id}" }
}

internal fun normalizeStremioManifestUrl(input: String): String {
    val trimmed = input.trim()
    val queryStart = trimmed.indexOf('?')
    val endpoint = if (queryStart >= 0) trimmed.substring(0, queryStart) else trimmed
    val query = if (queryStart >= 0) trimmed.substring(queryStart) else ""
    val withScheme = when {
        endpoint.startsWith("stremio://", ignoreCase = true) ->
            "https://" + endpoint.substring("stremio://".length)
        endpoint.startsWith("http://", ignoreCase = true) ||
            endpoint.startsWith("https://", ignoreCase = true) -> endpoint
        else -> "https://$endpoint"
    }
    val manifestUrl = if (withScheme.endsWith("/manifest.json", ignoreCase = true)) {
        withScheme
    } else {
        "${withScheme.trimEnd('/')}/manifest.json"
    }
    return manifestUrl + query
}

class StremioRepository(
    private val context: Context,
    private val settings: SettingsRepository,
    private val profiles: ProfileRepository,
) {

    private val legacyMigrationMutex = Mutex()
    private val manifestCache = ConcurrentHashMap<String, CachedStremioManifest>()
    private val homeCatalogFetchSemaphore = kotlinx.coroutines.sync.Semaphore(4)
    private val scopeFlow = combine(
        settings.nuvioUserId,
        profiles.activeProfileId,
        profiles.profiles,
    ) { userId, activeProfileId, currentProfiles ->
        NuvioStorageScope(
            userId = userId.trim(),
            localProfileId = activeProfileId
                ?.takeIf(String::isNotBlank)
                ?: currentProfiles.firstOrNull()?.id
                ?: "default",
        )
    }.distinctUntilChanged()

    private val http = OkHttpClient.Builder()
        .cookieJar(BrowserCookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun addonsKey(scope: NuvioStorageScope) =
        if (scope.userId.isBlank()) KEY_ADDONS
        else stringPreferencesKey("addons_${scope.storageKey}")

    private fun savedReposKey(scope: NuvioStorageScope) =
        if (scope.userId.isBlank()) KEY_SAVED_REPOS
        else stringPreferencesKey("saved_repos_${scope.storageKey}")

    val addons: Flow<List<InstalledStremioAddon>> =
        scopeFlow.flatMapLatest(::addonsFor).distinctUntilChanged()

    val savedRepos: Flow<List<StremioSavedRepo>> =
        scopeFlow.flatMapLatest(::savedReposFor).distinctUntilChanged()

    suspend fun addonsFor(scope: NuvioStorageScope): Flow<List<InstalledStremioAddon>> = flow {
        migrateLegacyAddons(scope)
        emitAll(
            context.stremioStore.data.map { prefs ->
                prefs[addonsKey(scope)]?.let {
                    runCatching {
                        Net.json.decodeFromString(ListSerializer(InstalledStremioAddon.serializer()), it)
                    }.getOrDefault(emptyList())
                } ?: emptyList()
            },
        )
    }

    suspend fun savedReposFor(scope: NuvioStorageScope): Flow<List<StremioSavedRepo>> = flow {
        migrateLegacyAddons(scope)
        emitAll(
            context.stremioStore.data.map { prefs ->
                prefs[savedReposKey(scope)]?.let {
                    runCatching {
                        Net.json.decodeFromString(ListSerializer(StremioSavedRepo.serializer()), it)
                    }.getOrDefault(emptyList())
                } ?: emptyList()
            },
        )
    }

    private suspend fun migrateLegacyAddons(scope: NuvioStorageScope) {
        if (scope.userId.isBlank()) return
        legacyMigrationMutex.withLock {
            val before = context.stremioStore.data.first()
            if (before[KEY_LEGACY_SCOPE_OWNER] != null) return
            val oldAddons = before[KEY_ADDONS]?.let {
                runCatching {
                    Net.json.decodeFromString(ListSerializer(InstalledStremioAddon.serializer()), it)
                }.getOrDefault(emptyList())
            }.orEmpty()
            val mergedByUrl = linkedMapOf<String, InstalledStremioAddon>()
            (oldAddons + decodeScopedAddons(before[addonsKey(scope)])).forEach { addon ->
                mergedByUrl[normalizeStremioManifestUrl(addon.manifestUrl)] = addon
            }
            val mergedAddons = mergedByUrl.values.toList()
            val encoded = Net.json.encodeToString(
                ListSerializer(InstalledStremioAddon.serializer()),
                mergedAddons,
            )
            context.stremioStore.edit { prefs ->
                if (prefs[KEY_LEGACY_SCOPE_OWNER] != null) return@edit
                if (mergedAddons.isNotEmpty()) {
                    prefs[addonsKey(scope)] = encoded
                }
                prefs[KEY_LEGACY_SCOPE_OWNER] = scope.storageKey
                prefs.remove(KEY_ADDONS)
            }
        }
    }

    private fun decodeScopedAddons(raw: String?): List<InstalledStremioAddon> =
        raw?.let {
            runCatching {
                Net.json.decodeFromString(ListSerializer(InstalledStremioAddon.serializer()), it)
            }.getOrDefault(emptyList())
        }.orEmpty()

    private suspend fun saveAddons(list: List<InstalledStremioAddon>, scope: NuvioStorageScope) {
        val text = Net.json.encodeToString(ListSerializer(InstalledStremioAddon.serializer()), list)
        context.stremioStore.edit { it[addonsKey(scope)] = text }
    }

    suspend fun addSavedRepo(
        name: String,
        manifestUrl: String,
        manifest: StremioManifest,
        scope: NuvioStorageScope? = null,
    ): StremioSavedRepo {
        require(name.isNotBlank()) { "Repository name is required" }
        val targetScope = scope ?: scopeFlow.first()
        val normalizedUrl = normalizeStremioManifestUrl(manifestUrl)
        val current = savedReposFor(targetScope).first()
        val saved = StremioSavedRepo(
            id = normalizedUrl.hashCode().toString(),
            name = name.trim(),
            manifestUrl = normalizedUrl,
            logo = manifest.logo ?: manifest.icon,
            version = manifest.version,
            addedAt = current.firstOrNull { it.manifestUrl == normalizedUrl }?.addedAt
                ?: System.currentTimeMillis(),
        )
        val updated = current.filterNot { it.manifestUrl == normalizedUrl } + saved
        context.stremioStore.edit {
            it[savedReposKey(targetScope)] =
                Net.json.encodeToString(ListSerializer(StremioSavedRepo.serializer()), updated)
        }
        return saved
    }

    suspend fun removeSavedRepo(id: String, scope: NuvioStorageScope? = null) {
        val targetScope = scope ?: scopeFlow.first()
        val updated = savedReposFor(targetScope).first().filterNot { it.id == id }
        context.stremioStore.edit {
            it[savedReposKey(targetScope)] =
                Net.json.encodeToString(ListSerializer(StremioSavedRepo.serializer()), updated)
        }
    }

    suspend fun reorderAddons(orderedUrls: List<String>, scope: NuvioStorageScope? = null) {
        val targetScope = scope ?: scopeFlow.first()
        val current = addonsFor(targetScope).first()
        val reordered = reorderInstalledStremioAddons(current, orderedUrls)
        if (reordered != current) saveAddons(reordered, targetScope)
    }

    suspend fun addAddon(
        manifestUrlOrBase: String,
        scope: NuvioStorageScope? = null,
    ): InstalledStremioAddon = withContext(Dispatchers.IO) {
        val targetScope = scope ?: scopeFlow.first()
        val url = normalize(manifestUrlOrBase)
        val baseUrl = url.removeSuffix("/manifest.json").trimEnd('/')
        val mf = fetchManifest(url)
        val addon = InstalledStremioAddon(
            id = mf.id, name = mf.name, manifestUrl = url, baseUrl = baseUrl,
            logo = mf.logo ?: mf.icon, installedAt = System.currentTimeMillis(),
            version = mf.version,
        )
        val list = addonsFor(targetScope).first().filterNot { it.manifestUrl == url } + addon
        saveAddons(list, targetScope)
        addon
    }

    suspend fun updateAddon(updated: InstalledStremioAddon, scope: NuvioStorageScope? = null) {
        val targetScope = scope ?: scopeFlow.first()
        val list = addonsFor(targetScope).first().map {
            if (it.manifestUrl == updated.manifestUrl) updated else it
        }
        saveAddons(list, targetScope)
    }

    suspend fun removeAddon(manifestUrl: String, scope: NuvioStorageScope? = null) {
        val targetScope = scope ?: scopeFlow.first()
        val target = addonsFor(targetScope).first().firstOrNull { it.manifestUrl == manifestUrl }
        saveAddons(
            addonsFor(targetScope).first().filterNot { it.manifestUrl == manifestUrl },
            targetScope,
        )
        if (target != null) {
            runCatching {
                val db = LibraryDb.getForProfile(
                    context,
                    targetScope.localProfileId,
                    targetScope.userId,
                )
                val collectionDao = db.userCollections()
                val folderDao = db.collectionFolders()
                val cols = collectionDao.bySourceAddon(target.id)
                cols.forEach { col ->
                    folderDao.deleteForCollection(col.id)
                    collectionDao.delete(col.id)
                }
            }
        }
    }

    suspend fun fetchManifest(manifestUrl: String): StremioManifest = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        manifestCache[manifestUrl]
            ?.takeIf { now - it.savedAtMillis in 0..STREMIO_MANIFEST_CACHE_TTL_MS }
            ?.manifest
            ?: run {
                val body = httpGet(manifestUrl)
                Net.json.decodeFromString(StremioManifest.serializer(), body).also { manifest ->
                    manifestCache[manifestUrl] = CachedStremioManifest(now, manifest)
                }
            }
    }

    /**
     * Finds adult catalog references without downloading catalog contents.
     * This lets Movies home show its 18+ shortcut before supplementary home rows load.
     */
    suspend fun fetchAdultCatalogReferences(
        addons: List<InstalledStremioAddon>,
    ): List<StremioHomeRow> = withContext(Dispatchers.IO) {
        val semaphore = kotlinx.coroutines.sync.Semaphore(4)
        coroutineScope {
            addons.map { addon ->
                async {
                    semaphore.withPermit {
                        val manifest = withTimeoutOrNull(5_000L) {
                            runCatching { fetchManifest(addon.manifestUrl) }.getOrNull()
                        }
                            ?: return@withPermit emptyList()
                        val addonIsAdult = isAdultStremioLabel(addon.name) ||
                            isAdultStremioLabel(manifest.name)
                        manifest.allCatalogs()
                            .filter { catalog ->
                                catalog.extra?.none { it.isRequired } ?: true
                            }
                            .filter { catalog ->
                                addonIsAdult ||
                                    isAdultStremioLabel(catalog.name) ||
                                    isAdultStremioLabel(catalog.id) ||
                                    isAdultStremioLabel(catalog.group)
                            }
                            .map { catalog ->
                                StremioHomeRow(
                                    addonId = addon.id,
                                    addonName = addon.name,
                                    catalogId = catalog.id,
                                    catalogName = catalog.name?.takeIf(String::isNotBlank) ?: catalog.id,
                                    type = catalog.type,
                                    items = emptyList(),
                                    isAdultCatalog = true,
                                )
                            }
                    }
                }
            }.awaitAll().flatten()
        }
    }

    suspend fun syncAddonCollections(
        addon: InstalledStremioAddon,
        manifest: StremioManifest,
        db: LibraryDb,
    ) = withContext(Dispatchers.IO) {
        val collectionDao = db.userCollections()
        val folderDao = db.collectionFolders()

        // Only exclude catalogs that genuinely need user-typed input (search terms, calendar IDs,
        // etc.).  Genre/skip/offset are "optional filters" — calling the catalog without them
        // returns perfectly usable default results.
        val queryOnlyExtras = setOf("search", "query", "calendarvideosids")
        val needsUserQuery: (StremioCatalogDef) -> Boolean = { c ->
            c.extra?.any { it.isRequired && it.name.lowercase() in queryOnlyExtras } ?: false
        }

        fun typeLabel(raw: String): String = when (raw.lowercase()) {
            "movie"        -> "Movies"
            "series"       -> "Series"
            "anime"        -> "Anime"
            "anime.series" -> "Anime Series"
            "anime.movie"  -> "Anime Movies"
            "all"          -> "All"
            "trakt"        -> "Trakt"
            "collection"   -> "Collections"
            else           -> raw.split(".", "-", "_")
                .joinToString(" ") { it.replaceFirstChar { c -> c.titlecase() } }
        }

        val browsableCatalogs = manifest.catalogs.filter { !needsUserQuery(it) }

        val groups: Map<String, List<StremioCatalogDef>> = when {
            !manifest.catalogGroups.isNullOrEmpty() -> {
                manifest.catalogGroups.associate { g ->
                    g.name to g.catalogs.filter { !needsUserQuery(it) }
                }.filter { it.value.isNotEmpty() }
            }
            manifest.catalogs.any { it.group != null } -> {
                manifest.catalogs
                    .filter { !needsUserQuery(it) }
                    .groupBy { it.group ?: typeLabel(it.type) }
            }
            manifest.catalogs.any { it.name?.contains(" - ") == true } -> {
                // Split by " - " prefix; catalogs without a dash fall back to their type label
                val result = linkedMapOf<String, MutableList<StremioCatalogDef>>()
                manifest.catalogs.filter { !needsUserQuery(it) }.forEach { c ->
                    val key = if (c.name?.contains(" - ") == true)
                        c.name!!.substringBefore(" - ").trim()
                    else
                        typeLabel(c.type)
                    result.getOrPut(key) { mutableListOf() }.add(c)
                }
                result
            }
            browsableCatalogs.isNotEmpty() -> {
                // Group by content type (case-insensitive) → one collection per type
                val byType = browsableCatalogs.groupBy { typeLabel(it.type) }
                if (byType.size > 1) byType else mapOf(addon.name to browsableCatalogs)
            }
            else -> emptyMap()
        }

        if (groups.isEmpty()) return@withContext

        val deletedKeys = SettingsRepository(context).deletedManagedCollections.first()

        val oldCols = collectionDao.bySourceAddon(addon.id)
        oldCols.forEach { col ->
            folderDao.deleteForCollection(col.id)
            collectionDao.delete(col.id)
        }

        groups.entries.forEachIndexed { groupIdx, (groupName, catalogs) ->
            // Skip groups the user has manually deleted
            if ("${addon.id}::$groupName" in deletedKeys) return@forEachIndexed
            val collectionId = collectionDao.upsert(
                UserCollectionEntity(
                    name = groupName,
                    isPinned = true,
                    sortOrder = groupIdx,
                    sourceAddonId = addon.id,
                )
            )
            catalogs.forEachIndexed { catIdx, cat ->
                val displayName = when {
                    cat.name?.contains(" - ") == true -> cat.name.substringAfter(" - ").trim()
                    cat.name?.isNotBlank() == true -> cat.name
                    else -> cat.id
                }
                val coverUrl = cat.poster ?: cat.logo ?: ""
                folderDao.upsert(
                    CollectionFolderEntity(
                        collectionId = collectionId,
                        name = displayName,
                        coverUrl = coverUrl,
                        tileShape = "wide",
                        providerType = "stremio",
                        linkedCategoryId = "${addon.id}|||${cat.type}|||${cat.id}|||$displayName",
                        sortOrder = catIdx,
                    )
                )
            }

            // Backfill cover images in the background — does NOT block the sync so
            // collections appear on the home screen immediately.
            val capturedCollectionId = collectionId
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val blankFolders = folderDao.forCollectionOnce(capturedCollectionId)
                        .filter { it.coverUrl.isBlank() }
                    coroutineScope {
                        blankFolders.map { folder ->
                            async {
                                try {
                                    val parts = folder.linkedCategoryId.split("|||")
                                    val cType = parts.getOrNull(1) ?: return@async
                                    val cId   = parts.getOrNull(2) ?: return@async
                                    val firstPoster = fetchCatalog(addon, cType, cId)
                                        .firstOrNull { !it.poster.isNullOrBlank() }?.poster
                                    if (!firstPoster.isNullOrBlank()) {
                                        folderDao.upsert(folder.copy(coverUrl = firstPoster))
                                    }
                                } catch (_: Throwable) {}
                            }
                        }.awaitAll()
                    }
                } catch (_: Throwable) {}
            }
        }
    }

    suspend fun refreshAddonCollections(manifestUrl: String) = withContext(Dispatchers.IO) {
        val addon = addons.first().firstOrNull { it.manifestUrl == manifestUrl } ?: return@withContext
        val mf = runCatching { fetchManifest(manifestUrl) }.getOrNull() ?: return@withContext
        runCatching { syncAddonCollections(addon, mf, LibraryDb.get(context)) }
    }

    suspend fun fetchHomeCatalog(addon: InstalledStremioAddon): List<StremioMetaPreview> =
        withContext(Dispatchers.IO) {
            val mf = fetchManifest(addon.manifestUrl)
            val first = mf.catalogs.firstOrNull { c ->
                c.extra?.none { it.isRequired && it.name.lowercase() == "search" } != false
            } ?: return@withContext emptyList()
            fetchCatalog(addon, first.type, first.id)
        }


    suspend fun fetchCatalogMetas(addon: InstalledStremioAddon): List<StremioCatalogMeta> =
        withContext(Dispatchers.IO) {
            val mf = runCatching { fetchManifest(addon.manifestUrl) }.getOrNull()
                ?: return@withContext emptyList()
            stremioHomeLayoutCatalogs(addon.name, mf)
                .map { c ->
                    StremioCatalogMeta(
                        addonId = addon.id,
                        addonName = addon.name,
                        catalogId = c.id,
                        catalogName = c.name?.takeIf { it.isNotBlank() } ?: c.id,
                        type = c.type,
                    )
                }
        }

    suspend fun searchAllAddons(
        addons: List<InstalledStremioAddon>,
        query: String,
    ): List<Pair<InstalledStremioAddon, StremioMetaPreview>> = coroutineScope {
        addons.map { addon ->
            async(Dispatchers.IO) {
                runCatching {
                    val mf = fetchManifest(addon.manifestUrl)
                    val searchable = mf.catalogs.filter { c ->
                        c.extra?.any { it.name.lowercase() == "search" } == true
                    }
                    searchable.flatMap { cat ->
                        runCatching {
                            fetchCatalog(addon, cat.type, cat.id, search = query)
                        }.getOrDefault(emptyList()).map { addon to it }
                    }
                }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten()
    }

    suspend fun fetchAllHomeCatalogs(
        addon: InstalledStremioAddon,
        disabledCatalogKeys: Set<String> = emptySet(),
    ): List<StremioHomeRow> =
        withContext(Dispatchers.IO) {
            val mf = runCatching { fetchManifest(addon.manifestUrl) }.getOrNull()
                ?: return@withContext emptyList()
            val homeCatalogs = stremioHomeLayoutCatalogs(addon.name, mf)
                .filterNot { catalog ->
                    "${addon.id}:${catalog.type}:${catalog.id}" in disabledCatalogKeys
                }

            coroutineScope {
                homeCatalogs.map { c ->
                    async {
                        runCatching {
                            homeCatalogFetchSemaphore.withPermit {
                                fetchCatalog(addon, c.type, c.id)
                            }
                        }
                            .getOrDefault(emptyList())
                            .takeIf { it.isNotEmpty() }
                            ?.let {
                                StremioHomeRow(
                                    addonId = addon.id,
                                    addonName = addon.name,
                                    catalogId = c.id,
                                    catalogName = c.name?.takeIf { n -> n.isNotBlank() } ?: c.id,
                                    type = c.type,
                                    items = it.take(18),
                                    isAdultCatalog = isAdultStremioLabel(addon.name) ||
                                        isAdultStremioLabel(mf.name) ||
                                        isAdultStremioLabel(c.name) ||
                                        isAdultStremioLabel(c.id) ||
                                        isAdultStremioLabel(c.group),
                                )
                            }
                    }
                }.awaitAll().filterNotNull()
            }
        }

    /**
     * Emits each catalog result as soon as it finishes. A failed request leaves
     * its previous cached row intact; a successful empty response removes it.
     *
     * Returns null when the add-on manifest could not be loaded, otherwise the
     * set of catalog keys currently declared by that manifest.
     */
    suspend fun fetchHomeCatalogsIncrementally(
        addon: InstalledStremioAddon,
        disabledCatalogKeys: Set<String>,
        catalogKeysToFetch: Set<String>? = null,
        onCatalogUpdate: suspend (StremioHomeCatalogUpdate) -> Unit,
    ): Set<String>? = withContext(Dispatchers.IO) {
        val manifest = try {
            fetchManifest(addon.manifestUrl)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return@withContext null
        }
        val catalogs = stremioHomeLayoutCatalogs(addon.name, manifest)
        val knownCatalogKeys = catalogs.mapTo(linkedSetOf()) { catalog ->
            "${addon.id}:${catalog.type}:${catalog.id}"
        }
        val enabledCatalogs = catalogs.filterNot { catalog ->
            "${addon.id}:${catalog.type}:${catalog.id}" in disabledCatalogKeys
        }
        val catalogsToFetch = catalogKeysToFetch?.let { keys ->
            enabledCatalogs.filter { "${addon.id}:${it.type}:${it.id}" in keys }
        } ?: enabledCatalogs

        coroutineScope {
            catalogsToFetch.map { catalog ->
                async {
                    val rowKey = "${addon.id}:${catalog.type}:${catalog.id}"
                    val items = try {
                        homeCatalogFetchSemaphore.withPermit {
                            withTimeoutOrNull(STREMIO_HOME_CATALOG_TIMEOUT_MS) {
                                fetchCatalog(addon, catalog.type, catalog.id)
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }

                    if (items == null) {
                        onCatalogUpdate(
                            StremioHomeCatalogUpdate(
                                rowKey = rowKey,
                                row = null,
                                succeeded = false,
                            ),
                        )
                    } else {
                        val row = items.take(18).takeIf { it.isNotEmpty() }?.let { metas ->
                            StremioHomeRow(
                                addonId = addon.id,
                                addonName = addon.name,
                                catalogId = catalog.id,
                                catalogName = catalog.name?.takeIf(String::isNotBlank) ?: catalog.id,
                                type = catalog.type,
                                items = metas,
                                isAdultCatalog = isAdultStremioLabel(addon.name) ||
                                    isAdultStremioLabel(manifest.name) ||
                                    isAdultStremioLabel(catalog.name) ||
                                    isAdultStremioLabel(catalog.id) ||
                                    isAdultStremioLabel(catalog.group),
                            )
                        }
                        onCatalogUpdate(
                            StremioHomeCatalogUpdate(
                                rowKey = rowKey,
                                row = row,
                                succeeded = true,
                            ),
                        )
                    }
                }
            }.awaitAll()
        }
        knownCatalogKeys
    }

    suspend fun loadCachedHomeRows(
        addons: List<InstalledStremioAddon>,
    ): CachedStremioHomeRows = withContext(Dispatchers.IO) {
        if (addons.isEmpty()) {
            return@withContext CachedStremioHomeRows(emptyList(), isFresh = false)
        }
        val file = stremioHomeRowsCacheFile()
        if (!file.isFile) {
            return@withContext CachedStremioHomeRows(emptyList(), isFresh = false)
        }

        val snapshot = runCatching {
            Net.json.decodeFromString(PersistedStremioHomeRows.serializer(), file.readText())
        }.getOrNull() ?: return@withContext CachedStremioHomeRows(emptyList(), isFresh = false)
        if (snapshot.version != STREMIO_HOME_CACHE_VERSION) {
            return@withContext CachedStremioHomeRows(emptyList(), isFresh = false)
        }

        val installedAddonIds = addons.mapTo(linkedSetOf()) { it.id }
        val rows = filterStremioHomeRowsForAddons(snapshot.rows, installedAddonIds)
        val installedAddonPrefixes = installedAddonIds.map { "$it:" }
        val failedCatalogKeys = snapshot.failedCatalogKeys.filter { key ->
            installedAddonPrefixes.any(key::startsWith)
        }.toSet()
        val isFresh = isStremioHomeRowsCacheFresh(
            savedAtMillis = snapshot.savedAtMillis,
            cachedAddonIds = snapshot.addonIds.toSet(),
            installedAddonIds = installedAddonIds,
            nowMillis = System.currentTimeMillis(),
            staleAfterMillis = STREMIO_HOME_CATALOG_CACHE_TTL_MS,
        )
        CachedStremioHomeRows(
            rows = rows,
            isFresh = isFresh,
            failedAddonIds = (snapshot.failedAddonIds.toSet() intersect installedAddonIds),
            failedCatalogKeys = failedCatalogKeys,
            disabledCatalogKeys = snapshot.disabledCatalogKeys.toSet(),
        )
    }

    suspend fun persistCachedHomeRows(
        addons: List<InstalledStremioAddon>,
        rows: List<StremioHomeRow>,
        disabledCatalogKeys: Set<String>,
        failedAddonIds: Set<String>,
        failedCatalogKeys: Set<String>,
    ) = withContext(Dispatchers.IO) {
        val file = try {
            stremioHomeRowsCacheFile()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(STREMIO_HOME_CACHE_TAG, "Could not locate Stremio home cache", failure)
            return@withContext
        }
        val temporaryFile = try {
            File.createTempFile("stremio-home-", ".tmp", file.parentFile)
        } catch (failure: Exception) {
            Log.w(STREMIO_HOME_CACHE_TAG, "Could not create a temporary cache file", failure)
            return@withContext
        }
        try {
            val snapshot = PersistedStremioHomeRows(
                savedAtMillis = System.currentTimeMillis(),
                addonIds = addons.map { it.id }.distinct().sorted(),
                rows = filterStremioHomeRowsForAddons(
                    rows = rows,
                    installedAddonIds = addons.mapTo(linkedSetOf()) { it.id },
                ),
                failedAddonIds = failedAddonIds.toList().sorted(),
                failedCatalogKeys = failedCatalogKeys.toList().sorted(),
                disabledCatalogKeys = disabledCatalogKeys.toList().sorted(),
            )
            temporaryFile.writeText(
                Net.json.encodeToString(PersistedStremioHomeRows.serializer(), snapshot),
            )
            Os.rename(temporaryFile.absolutePath, file.absolutePath)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(STREMIO_HOME_CACHE_TAG, "Could not persist Stremio home rows", failure)
        } finally {
            if (temporaryFile.exists()) temporaryFile.delete()
        }
    }

    private suspend fun stremioHomeRowsCacheFile(): File {
        val scope = scopeFlow.first()
        val directory = File(context.filesDir, "stremio-home-cache")
        if (!directory.exists() && !directory.mkdirs()) {
            error("Could not create the Stremio home cache directory.")
        }
        return File(directory, "${scope.storageKey}.json")
    }

    suspend fun fetchCatalog(
        addon: InstalledStremioAddon,
        type: String,
        catalogId: String,
        search: String? = null,
        skip: Int? = null,
    ): List<StremioMetaPreview> = withContext(Dispatchers.IO) {
        val extra = buildList {
            if (search != null) add("search=${java.net.URLEncoder.encode(search, "UTF-8")}")
            if (skip != null) add("skip=$skip")
        }.joinToString("&")
        val tail = if (extra.isNotBlank()) "/$extra" else ""
        val url = "${addon.baseUrl}/catalog/$type/$catalogId$tail.json"
        val body = httpGet(url)
        Net.json.decodeFromString(StremioCatalogResponse.serializer(), body).metas
    }

    suspend fun fetchStreams(
        addon: InstalledStremioAddon,
        type: String,
        id: String,
    ): List<StremioStream> = withContext(Dispatchers.IO) {
        val url = "${addon.baseUrl}/stream/$type/$id.json"
        val body = httpGet(url, MAX_STREAM_RESPONSE_BYTES)
        Net.json.decodeFromString(StremioStreamResponse.serializer(), body).streams
    }

    suspend fun fetchMeta(
        addon: InstalledStremioAddon,
        type: String,
        id: String,
    ): StremioMeta? = withContext(Dispatchers.IO) {
        val url = "${addon.baseUrl}/meta/$type/$id.json"
        runCatching {
            val body = httpGet(url)
            Net.json.decodeFromString(StremioMetaResponse.serializer(), body).meta
        }.getOrNull()
    }

    private suspend fun httpGet(url: String, maxResponseBytes: Long? = null): String {
        val req = Request.Builder().url(url)
            .header("User-Agent", BrowserHeaders.USER_AGENT)
            .header("Accept", BrowserHeaders.ACCEPT_JSON)
            .header("Accept-Language", BrowserHeaders.ACCEPT_LANGUAGE)
            .build()
        var code: Int
        var body: String
        var hdrs: Map<String, List<String>>
        http.newCall(req).execute().use { resp ->
            code = resp.code
            body = resp.body?.readResponseText(maxResponseBytes).orEmpty()
            hdrs = resp.headers.toMultimap()
        }
        if (CloudflareKiller.isCfChallenge(code, hdrs, body)) {
            val bypassed = CloudflareKiller.bypass(context, url, BrowserHeaders.USER_AGENT, BrowserCookieJar)
            if (bypassed) {
                http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) error("HTTP ${r.code} from $url (after CF bypass)")
                    return r.body?.readResponseText(maxResponseBytes).orEmpty()
                }
            }
            error("Cloudflare challenge unresolved for $url")
        }
        if (code !in 200..299) error("HTTP $code from $url")
        return body
    }

    private fun ResponseBody.readResponseText(maxBytes: Long?): String {
        if (maxBytes == null) return string()
        if (contentLength() > maxBytes) {
            throw IOException("Stream provider response exceeded the 2 MB limit.")
        }
        val buffer = Buffer()
        val responseSource = source()
        while (true) {
            val remainingWithLimitCheck = maxBytes - buffer.size + 1L
            val read = responseSource.read(buffer, minOf(remainingWithLimitCheck, 8_192L))
            if (read == -1L) break
            if (buffer.size > maxBytes) {
                throw IOException("Stream provider response exceeded the 2 MB limit.")
            }
        }
        return buffer.readUtf8()
    }

    private companion object {
        const val MAX_STREAM_RESPONSE_BYTES = 2L * 1024L * 1024L
    }

    private fun normalize(input: String): String = normalizeStremioManifestUrl(input)
}
