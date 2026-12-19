package com.streamcloud.app.player

import android.content.Context
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.nuvio.NuvioAccountScopeStore
import com.streamcloud.app.data.nuvio.NuvioStorageScope
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Continue-Watching link reuse adapted from NuvioMedia/NuvioTV PR #5263 (GPL-3.0).
 * StreamCloud stores a short-lived, local copy of the selected link and resolves fresh providers
 * in the background when that link is resumed.
 */
internal object LastPlaybackSourceCache {
    const val MAX_AGE_MS = 24L * 60L * 60L * 1000L

    private const val DIRECTORY_NAME = "last_playback_source_cache"
    private const val ENTRY_PREFIX = "source_"
    private const val SAVED_AT = "savedAt"
    private const val SOURCE = "source"

    fun cacheKey(
        key: WatchProgressKey,
        scope: NuvioStorageScope = NuvioStorageScope("", "default"),
    ): String? {
        if (key.tmdbId <= 0L) return null
        val type = key.mediaType.trim().lowercase()
        if (type != "movie" && type != "tv") return null
        return "$ENTRY_PREFIX${scope.storageKey}_${type}_${key.tmdbId}_" +
            "${key.seasonNumber ?: 0}_${key.episodeNumber ?: 0}"
    }

    fun isFresh(savedAtMs: Long, nowMs: Long, maxAgeMs: Long = MAX_AGE_MS): Boolean =
        savedAtMs > 0L && nowMs >= savedAtMs && nowMs - savedAtMs <= maxAgeMs

    fun canCache(source: PlayerSource): Boolean =
        (source.isMagnet && source.url.startsWith("magnet:", ignoreCase = true)) ||
            source.url.startsWith("https://", ignoreCase = true) ||
            source.url.startsWith("http://", ignoreCase = true)

    @Synchronized
    fun save(
        context: Context,
        key: WatchProgressKey,
        source: PlayerSource,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val cacheKey = cacheKey(key, storageScope(context)) ?: return
        if (!canCache(source)) return
        val entry = JSONObject()
            .put(SAVED_AT, nowMs)
            .put(SOURCE, source.toJson())
        val directory = cacheDirectory(context)
        if (!directory.exists() && !directory.mkdirs()) return
        pruneExpired(directory, nowMs)
        val destination = File(directory, "$cacheKey.json")
        val temporary = File(directory, "$cacheKey.tmp")
        runCatching {
            temporary.writeText(entry.toString())
            if (!temporary.renameTo(destination)) {
                temporary.copyTo(destination, overwrite = true)
                temporary.delete()
            }
        }.onFailure { temporary.delete() }
    }

    @Synchronized
    fun get(
        context: Context,
        key: WatchProgressKey,
        nowMs: Long = System.currentTimeMillis(),
    ): PlayerSource? {
        val cacheKey = cacheKey(key, storageScope(context)) ?: return null
        val file = File(cacheDirectory(context), "$cacheKey.json")
        if (!file.isFile) return null
        val raw = runCatching { file.readText() }.getOrNull() ?: run {
            file.delete()
            return null
        }
        val entry = runCatching { JSONObject(raw) }.getOrNull() ?: run {
            file.delete()
            return null
        }
        val savedAtMs = entry.optLong(SAVED_AT, 0L)
        if (!isFresh(savedAtMs, nowMs)) {
            file.delete()
            return null
        }
        val source = runCatching {
            PlayerSource.fromJson(entry.getJSONObject(SOURCE)).takeIf(::canCache)
                ?.copy(isCachedPlaybackLink = true)
        }.getOrNull()
        if (source == null) file.delete()
        return source
    }

    @Synchronized
    fun clear(context: Context, key: WatchProgressKey) {
        cacheKey(key, storageScope(context))?.let { File(cacheDirectory(context), "$it.json").delete() }
    }

    private fun cacheDirectory(context: Context): File =
        File(context.applicationContext.noBackupFilesDir, DIRECTORY_NAME)

    private fun storageScope(context: Context): NuvioStorageScope {
        val appContext = context.applicationContext
        val profiles = ServiceLocator.get(appContext).profiles
        val profileId = profiles.currentActiveId()
            ?: profiles.currentProfiles().firstOrNull()?.id
            ?: "default"
        return NuvioStorageScope(
            userId = NuvioAccountScopeStore.currentUserId(appContext),
            localProfileId = profileId,
        )
    }

    private fun pruneExpired(directory: File, nowMs: Long) {
        directory.listFiles()
            .orEmpty()
            .filter { it.isFile && nowMs >= it.lastModified() && nowMs - it.lastModified() > MAX_AGE_MS }
            .forEach(File::delete)
    }

    private fun PlayerSource.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("url", url)
        .put("label", label)
        .put("addonName", addonName)
        .put("qualityTag", qualityTag.jsonValue())
        .put("isMagnet", isMagnet)
        .put("headers", JSONObject().also { json ->
            headers.forEach { (key, value) -> json.put(key, value) }
        })
        .put("providerKey", providerKey.jsonValue())
        .put("sourceName", sourceName.jsonValue())
        .put("fileSizeBytes", fileSizeBytes ?: JSONObject.NULL)
        .put("debridHost", debridHost.jsonValue())
        .put("sourceRoute", sourceRoute.jsonValue())
        .put("languageTag", languageTag.jsonValue())
        .put("subtitleTracks", JSONArray().also { array ->
            subtitleTracks.forEach { subtitle ->
                array.put(
                    JSONObject()
                        .put("url", subtitle.url)
                        .put("lang", subtitle.lang)
                        .put("label", subtitle.label)
                        .put("addonName", subtitle.addonName)
                        .put("headers", JSONObject().also { headersJson ->
                            subtitle.headers.forEach { (key, value) -> headersJson.put(key, value) }
                        }),
                )
            }
        })
        .put("skipIntervals", JSONArray().also { array ->
            skipIntervals.forEach { interval ->
                array.put(
                    JSONObject()
                        .put("startMs", interval.startMs)
                        .put("endMs", interval.endMs)
                        .put("type", interval.type),
                )
            }
        })

    private fun PlayerSource.Companion.fromJson(json: JSONObject): PlayerSource {
        val headersJson = json.optJSONObject("headers")
        val subtitlesJson = json.optJSONArray("subtitleTracks") ?: JSONArray()
        val intervalsJson = json.optJSONArray("skipIntervals") ?: JSONArray()
        return PlayerSource(
            id = json.optString("id"),
            url = json.optString("url"),
            label = json.optString("label"),
            addonName = json.optString("addonName"),
            qualityTag = json.nullableString("qualityTag"),
            isMagnet = json.optBoolean("isMagnet"),
            headers = headersJson.toStringMap(),
            providerKey = json.nullableString("providerKey"),
            sourceName = json.nullableString("sourceName"),
            fileSizeBytes = json.nullableLong("fileSizeBytes"),
            debridHost = json.nullableString("debridHost"),
            sourceRoute = json.nullableString("sourceRoute"),
            languageTag = json.nullableString("languageTag"),
            subtitleTracks = buildList {
                for (index in 0 until subtitlesJson.length()) {
                    val subtitle = subtitlesJson.optJSONObject(index) ?: continue
                    add(
                        AddonSubtitle(
                            url = subtitle.optString("url"),
                            lang = subtitle.optString("lang"),
                            label = subtitle.optString("label"),
                            addonName = subtitle.optString("addonName"),
                            headers = subtitle.optJSONObject("headers").toStringMap(),
                        ),
                    )
                }
            },
            skipIntervals = buildList {
                for (index in 0 until intervalsJson.length()) {
                    val interval = intervalsJson.optJSONObject(index) ?: continue
                    add(
                        SkipInterval(
                            startMs = interval.optLong("startMs"),
                            endMs = interval.optLong("endMs"),
                            type = interval.optString("type", "intro"),
                        ),
                    )
                }
            },
            isCachedPlaybackLink = true,
        )
    }

    private fun String?.jsonValue(): Any = this ?: JSONObject.NULL

    private fun JSONObject?.toStringMap(): Map<String, String> {
        if (this == null) return emptyMap()
        return buildMap {
            val keys = keys()
            while (keys.hasNext()) {
                val key = keys.next()
                put(key, optString(key))
            }
        }
    }

    private fun JSONObject.nullableString(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf(String::isNotBlank)

    private fun JSONObject.nullableLong(key: String): Long? =
        if (isNull(key) || !has(key)) null else optLong(key).takeIf { it > 0L }
}
