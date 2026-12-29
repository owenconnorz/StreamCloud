package com.streamcloud.app.data.nuvio

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.streamcloud.app.data.api.TmdbMovie
import com.streamcloud.app.data.library.CollectionFolderEntity
import com.streamcloud.app.data.SettingsRepository
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.library.LibraryDb
import com.streamcloud.app.data.library.UserCollectionEntity
import com.streamcloud.app.data.library.WatchedEpisodeEntity
import com.streamcloud.app.data.library.WatchedMovieEntity
import com.streamcloud.app.data.library.WatchlistEntity
import com.streamcloud.app.data.library.WatchProgressEntity
import com.streamcloud.app.data.profiles.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.UUID

private const val TAG = "NuvioAccountService"
private const val NUVIO_OFFICIAL_SERVER = "https://api.nuvio.tv"
private const val NUVIO_DISCOVERY_URL = "$NUVIO_OFFICIAL_SERVER/.well-known/nuvio"
private const val NUVIO_DEVICE_LINK_URL = "https://nuvio.tv/link"
private val JSON_MT = "application/json; charset=utf-8".toMediaType()

private const val NUVIO_CLOUD_SOURCE = "__nuvio__"
private const val STREAMCLOUD_HOME_PLATFORM = "streamcloud"

internal fun extractStreamCloudHomeSettings(response: String): JsonObject? {
    val parser = Json { ignoreUnknownKeys = true; isLenient = true }
    val root = runCatching { parser.parseToJsonElement(response) }.getOrNull() ?: return null
    val candidates = when (root) {
        is JsonArray -> root.toList()
        else -> listOf(root)
    }
    for (candidate in candidates) {
        val row = candidate as? JsonObject ?: continue
        val rawSettings = row["settings_json"] ?: row["settings"] ?: row["data"] ?: candidate
        val settings = when (rawSettings) {
            is JsonObject -> rawSettings
            is JsonPrimitive -> rawSettings.contentOrNull
                ?.let { runCatching { parser.parseToJsonElement(it) }.getOrNull() as? JsonObject }
            else -> null
        } ?: continue
        val streamCloud = settings["streamcloud"] as? JsonObject
        if (streamCloud != null) return streamCloud
    }
    return null
}

@Serializable
data class NuvioUser(
    val id: String,
    val email: String? = null,
)

@Serializable
data class NuvioSession(
    val access_token: String,
    val refresh_token: String,
    val token_type: String? = null,
    val expires_in: Long? = null,
    val user: NuvioUser? = null,
)

class NuvioDeviceLoginSession internal constructor(
    internal val deviceCode: String,
    internal val deviceNonce: String,
    val userCode: String,
    val verificationUriComplete: String,
    val verificationUrl: String,
    val pollIntervalSeconds: Int,
)

internal fun nuvioDeviceLinkUrl(backendUrl: String): String {
    val normalizedBackendUrl = backendUrl.trim().trimEnd('/')
    val backendUri = runCatching { URI(normalizedBackendUrl) }.getOrNull()
        ?: error("Nuvio returned an invalid backend URL")
    require(
        backendUri.scheme.equals("https", ignoreCase = true) &&
            !backendUri.host.isNullOrBlank() &&
            backendUri.rawUserInfo == null,
    ) {
        "Nuvio returned an insecure backend URL"
    }
    val officialBackendUri = URI(NUVIO_OFFICIAL_SERVER)
    val isOfficialBackend =
        backendUri.host.equals(officialBackendUri.host, ignoreCase = true) &&
            backendUri.port == officialBackendUri.port &&
            backendUri.path.orEmpty().trimEnd('/') == officialBackendUri.path.orEmpty().trimEnd('/') &&
            backendUri.rawQuery == null &&
            backendUri.rawFragment == null
    return if (isOfficialBackend) {
        NUVIO_DEVICE_LINK_URL
    } else {
        "$normalizedBackendUrl/link"
    }
}

internal fun isAllowedNuvioVerificationUri(
    verificationUriComplete: String,
    verificationBaseUrl: String,
): Boolean {
    val actual = runCatching { URI(verificationUriComplete) }.getOrNull() ?: return false
    val expected = runCatching { URI(verificationBaseUrl) }.getOrNull() ?: return false
    return actual.scheme.equals("https", ignoreCase = true) &&
        !actual.host.isNullOrBlank() &&
        !expected.host.isNullOrBlank() &&
        actual.host.equals(expected.host, ignoreCase = true) &&
        actual.port == expected.port &&
        actual.path == expected.path &&
        actual.rawUserInfo == null
}

@Serializable
private data class NuvioServerConfiguration(
    @SerialName("backend_url") val backendUrl: String = "",
    @SerialName("publishable_key") val publishableKey: String = "",
)

@Serializable
private data class NuvioDeviceLoginStartResponse(
    @SerialName("device_code") val deviceCode: String = "",
    @SerialName("user_code") val userCode: String = "",
    @SerialName("verification_uri_complete") val verificationUriComplete: String = "",
    @SerialName("poll_interval_seconds") val pollIntervalSeconds: Int = 3,
)

@Serializable
private data class NuvioDeviceLoginPollResponse(
    val status: String = "",
)

data class NuvioSyncResult(
    val plugins: Int = 0,
    val addons: Int = 0,
    val watchProgress: Int = 0,
    val watchedItems: Int = 0,
    val library: Int = 0,
    val collections: Int = 0,
    val collectionError: String? = null,
    val profiles: Int = 0,
    val errors: List<String> = emptyList(),
)

data class NuvioPullResult(
    val watchProgress: Int = 0,
    val watchedItems: Int = 0,
    val library: Int = 0,
    val collections: Int = 0,
    val addons: Int = 0,
    val plugins: Int = 0,
    val profiles: Int = 0,
    val collectionError: String? = null,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val localProfileId: String = "",
)

data class NuvioLibraryDeleteKey(
    val contentId: String,
    val contentType: String,
)

internal fun parseNuvioLibraryTmdbId(contentId: String): Long? {
    val raw = contentId.trim()
    return when {
        raw.matches(Regex("tmdb:(?:(?:movie|series|tv):)?\\d+")) ->
            raw.substringAfterLast(':').toLongOrNull()
        raw.matches(Regex("(?:movie|series|tv):\\d+")) ->
            raw.substringAfterLast(':').toLongOrNull()
        raw.all { it.isDigit() } -> raw.toLongOrNull()
        else -> null
    }
}

internal fun NuvioLibraryDeleteKey.matchesLibraryItem(
    remoteContentId: String,
    remoteContentType: String,
    resolvedTmdbId: Long?,
): Boolean {
    if (isNuvioSeriesType(contentType) != isNuvioSeriesType(remoteContentType)) return false
    val deletedTmdbId = parseNuvioLibraryTmdbId(contentId)
    val remoteTmdbId = resolvedTmdbId ?: parseNuvioLibraryTmdbId(remoteContentId)
    if (deletedTmdbId != null && remoteTmdbId != null) {
        return deletedTmdbId == remoteTmdbId
    }
    return contentId.trim().equals(remoteContentId.trim(), ignoreCase = true)
}

internal fun confirmedNuvioLibraryDeletes(
    pending: Collection<NuvioLibraryDeleteKey>,
    stillPresent: Collection<NuvioLibraryDeleteKey>,
): List<NuvioLibraryDeleteKey> {
    val present = stillPresent.toSet()
    return pending.filterNot { it in present }
}

@Serializable
private data class PullAddon(
    val url: String = "",
    val name: String? = null,
    val enabled: Boolean = true,
    val sort_order: Int = 0,
)

internal data class NuvioAddonSyncEntry(
    val url: String,
    val name: String,
    val enabled: Boolean,
    val sortOrder: Int,
)

private data class NuvioAddonSnapshotRead(
    val addons: List<PullAddon>,
    val isComplete: Boolean,
)

internal fun describeNuvioAddonManifestFailure(url: String, failure: Throwable): String {
    val host = runCatching { URI(url).host }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
    val httpStatus = generateSequence(failure) { it.cause }
        .take(5)
        .mapNotNull { throwable ->
            Regex("""\bHTTP\s+(\d{3})\b""", RegexOption.IGNORE_CASE)
                .find(throwable.message.orEmpty())
                ?.groupValues
                ?.get(1)
        }
        .firstOrNull()
    val source = host?.let { " from $it" }.orEmpty()
    return if (httpStatus != null) {
        "addon$source returned HTTP $httpStatus"
    } else {
        "addon$source could not be installed"
    }
}

internal fun canonicalNuvioAddonUrl(url: String): String {
    val trimmed = url.trim()
    val queryStart = trimmed.indexOf('?')
    val path = if (queryStart >= 0) trimmed.substring(0, queryStart) else trimmed
    val query = if (queryStart >= 0) trimmed.substring(queryStart) else ""
    val cleanPath = if (path.endsWith("/manifest.json", ignoreCase = true)) {
        path.dropLast("/manifest.json".length).trimEnd('/')
    } else {
        path.trimEnd('/')
    }
    return cleanPath + query
}

internal fun isCompleteNuvioAddonSnapshot(contentRange: String?, rowCount: Int): Boolean {
    if (rowCount < 0 || contentRange.isNullOrBlank()) return false
    val parts = contentRange.trim().split('/')
    if (parts.size != 2) return false
    val total = parts[1].trim().toIntOrNull() ?: return false
    if (total != rowCount) return false

    val range = parts[0].trim()
    if (rowCount == 0) return range == "*"
    val bounds = range.split('-')
    if (bounds.size != 2) return false
    return bounds[0].trim().toIntOrNull() == 0 &&
        bounds[1].trim().toIntOrNull() == rowCount - 1
}

/**
 * Nuvio's addon RPC replaces a profile's full addon snapshot. Keep server rows
 * in that snapshot even when the local addon store is stale or incomplete.
 */
internal fun mergeNuvioAddonEntries(
    remote: List<NuvioAddonSyncEntry>,
    local: List<NuvioAddonSyncEntry>,
    excludedUrls: Set<String> = emptySet(),
): List<NuvioAddonSyncEntry> {
    val merged = linkedMapOf<String, NuvioAddonSyncEntry>()
    val excludedKeys = excludedUrls.map(::normalizedNuvioAddonKey).toSet()
    (remote.sortedBy { it.sortOrder } + local.sortedBy { it.sortOrder }).forEach { entry ->
        val key = normalizedNuvioAddonKey(entry.url)
        if (key.isNotBlank() && key !in excludedKeys && key !in merged) {
            merged[key] = entry
        }
    }
    return merged.values.mapIndexed { index, entry -> entry.copy(sortOrder = index) }
}

internal fun normalizedNuvioAddonKey(url: String): String {
    val canonical = canonicalNuvioAddonUrl(url)
    val uri = runCatching { java.net.URI(canonical) }.getOrNull() ?: return canonical
    val host = uri.host ?: return canonical
    val scheme = uri.scheme ?: return canonical
    return buildString {
        append(scheme.lowercase(java.util.Locale.ROOT))
        append("://")
        uri.rawUserInfo?.let { append(it).append('@') }
        append(host.lowercase(java.util.Locale.ROOT))
        if (uri.port >= 0) append(':').append(uri.port)
        append(uri.rawPath.orEmpty())
        uri.rawQuery?.let { append('?').append(it) }
    }
}

internal fun removedNuvioAddonKeys(
    remoteUrls: Iterable<String>,
    previouslySyncedUrls: Set<String>,
    locallyAddedAfterSnapshot: Set<String>,
    snapshotIsComplete: Boolean,
): Set<String> {
    if (!snapshotIsComplete) return emptySet()
    val remoteKeys = remoteUrls.map(::normalizedNuvioAddonKey).toSet()
    val localAddKeys = locallyAddedAfterSnapshot.map(::normalizedNuvioAddonKey).toSet()
    return previouslySyncedUrls
        .map(::normalizedNuvioAddonKey)
        .filter { it.isNotBlank() && it !in remoteKeys && it !in localAddKeys }
        .toSet()
}

/**
 * This fallback reconciliation is additive. Missing URLs are removed only by
 * the separate logic that has a verified complete snapshot or explicit intent.
 */
internal fun reconcileNuvioAddonUrls(
    remote: List<String>,
    local: List<String>,
    lastRemote: Set<String> = emptySet(),
): List<String> {
    val remoteOrdered = remote
        .map(::canonicalNuvioAddonUrl)
        .filter { it.isNotBlank() }
        .distinctBy(::normalizedNuvioAddonKey)
    val localByKey = linkedMapOf<String, String>()
    local.map(::canonicalNuvioAddonUrl)
        .filter { it.isNotBlank() }
        .forEach { localByKey.putIfAbsent(normalizedNuvioAddonKey(it), it) }

    val orderedRemote = remoteOrdered.map { remoteUrl ->
        localByKey[normalizedNuvioAddonKey(remoteUrl)] ?: remoteUrl
    }
    val reconciled = linkedMapOf<String, String>()
    (orderedRemote +
        local.map(::canonicalNuvioAddonUrl) +
        lastRemote.map(::canonicalNuvioAddonUrl)
    ).forEach { url ->
        val key = normalizedNuvioAddonKey(url)
        if (key.isNotBlank()) reconciled.putIfAbsent(key, url)
    }
    return reconciled.values.toList()
}

internal fun canonicalNuvioAddonSnapshotUrls(urls: Iterable<String>): Set<String> {
    val canonicalByKey = linkedMapOf<String, String>()
    urls.map(::canonicalNuvioAddonUrl)
        .filter { it.isNotBlank() }
        .forEach { url -> canonicalByKey.putIfAbsent(normalizedNuvioAddonKey(url), url) }
    return canonicalByKey.values.toSet()
}

internal fun shouldBlockEmptyNuvioAddonReplacement(
    replacement: List<String>,
    lastRemote: Set<String>,
): Boolean =
    replacement.none { normalizedNuvioAddonKey(it).isNotBlank() } &&
        lastRemote.any { normalizedNuvioAddonKey(it).isNotBlank() }

@Serializable
private data class PullPlugin(
    val url: String = "",
    val name: String? = null,
    val enabled: Boolean = true,
    val sort_order: Int = 0,
    val repo_type: String? = null,
)

@Serializable
private data class PullProfile(
    val profile_index: Int = 0,
    val name: String = "",
    val avatar_url: String? = null,
    val avatar_id: String? = null,
)

@Serializable
private data class PullWatchProgress(
    val content_id: String = "",
    val content_type: String = "movie",
    val position: Long = 0L,
    val duration: Long = 0L,
    val last_watched: Long = 0L,
    val name: String? = null,
    val poster: String? = null,
    val video_id: String? = null,
    val progress_key: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val season_number: Int? = null,
    val episode_number: Int? = null,
)

@Serializable
private data class PullWatchedItem(
    val content_id: String = "",
    val content_type: String = "movie",
    val title: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val season_number: Int? = null,
    val episode_number: Int? = null,
    val watched_at: Long = 0L,
)

@Serializable
private data class PullLibraryItem(
    val content_id: String = "",
    val content_type: String = "movie",
    val name: String = "",
    val poster: String? = null,
    val added_at: Long = 0L,
)

@Serializable
private data class PullCollectionFolder(
    val name: String = "",
    val cover_url: String = "",
    val provider_type: String = "tmdb",
    val linked_category_id: String = "",
    val tile_shape: String = "wide",
    val sort_order: Int = 0,
    val hide_title: Boolean = false,
)

@Serializable
private data class PullCollection(
    val name: String = "",
    val cover_url: String = "",
    val is_pinned: Boolean = true,
    val sort_order: Int = 0,
    val view_mode: String = "rows",
    val folders: List<PullCollectionFolder> = emptyList(),
)

class NuvioAccountService(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    @Volatile private var serverConfiguration: NuvioServerConfiguration? = null

    private suspend fun currentServerConfiguration(): NuvioServerConfiguration =
        withContext(Dispatchers.IO) {
            serverConfiguration?.let { return@withContext it }
            val req = Request.Builder()
                .url(NUVIO_DISCOVERY_URL)
                .header("Accept", "application/json")
                .build()
            val resp = http.newCall(req).execute()
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("Nuvio server discovery failed (${resp.code})")
            }
            val discovered = json.decodeFromString<NuvioServerConfiguration>(text)
            val backendUrl = discovered.backendUrl.trim().trimEnd('/')
            require(backendUrl.startsWith("https://")) {
                "Nuvio server returned an insecure backend URL"
            }
            require(discovered.publishableKey.isNotBlank()) {
                "Nuvio server did not provide a publishable key"
            }
            NuvioServerConfiguration(
                backendUrl = backendUrl,
                publishableKey = discovered.publishableKey.trim(),
            ).also { serverConfiguration = it }
        }

    suspend fun signIn(email: String, password: String): Result<NuvioSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                val config = currentServerConfiguration()
                val body = buildJsonObject {
                    put("email", email.trim())
                    put("password", password)
                }.toString()
                val req = Request.Builder()
                    .url("${config.backendUrl}/auth/v1/token?grant_type=password")
                    .post(body.toRequestBody(JSON_MT))
                    .header("apikey", config.publishableKey)
                    .header("Content-Type", "application/json")
                    .build()
                val resp = http.newCall(req).execute()
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching {
                        val obj = json.parseToJsonElement(text) as? JsonObject
                        (obj?.get("msg") ?: obj?.get("message") ?: obj?.get("error_description"))
                            ?.jsonPrimitive?.content
                    }.getOrNull() ?: text.take(200)
                    error(msg.ifBlank { "Sign in failed (${resp.code})" })
                }
                json.decodeFromString<NuvioSession>(text)
            }
        }

    suspend fun startDeviceLoginSession(deviceName: String): Result<NuvioDeviceLoginSession> =
        withContext(Dispatchers.IO) {
            try {
                val config = currentServerConfiguration()
                val nonce = UUID.randomUUID().toString()
                val verificationUrl = nuvioDeviceLinkUrl(config.backendUrl)
                val body = buildJsonObject {
                    put("p_device_nonce", nonce)
                    put("p_redirect_base_url", verificationUrl)
                    put("p_device_name", deviceName.ifBlank { "StreamCloud TV" })
                    put("p_device_type", "tv")
                }.toString()
                val request = Request.Builder()
                    .url("${config.backendUrl}/rest/v1/rpc/start_device_login_session")
                    .post(body.toRequestBody(JSON_MT))
                    .header("apikey", config.publishableKey)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .build()
                val responseText = http.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        error("Could not start Nuvio QR sign-in (${response.code})")
                    }
                    text
                }
                val reply = json.decodeFromString<List<NuvioDeviceLoginStartResponse>>(responseText)
                    .firstOrNull()
                    ?: error("Nuvio did not return a device sign-in session")
                require(
                    reply.deviceCode.isNotBlank() &&
                        reply.userCode.isNotBlank() &&
                        reply.verificationUriComplete.isNotBlank(),
                ) {
                    "Nuvio returned an incomplete device sign-in session"
                }
                require(isAllowedNuvioVerificationUri(reply.verificationUriComplete, verificationUrl)) {
                    "Nuvio returned an unsupported sign-in link"
                }
                Result.success(
                    NuvioDeviceLoginSession(
                        deviceCode = reply.deviceCode,
                        deviceNonce = nonce,
                        userCode = reply.userCode,
                        verificationUriComplete = reply.verificationUriComplete,
                        verificationUrl = verificationUrl,
                        pollIntervalSeconds = reply.pollIntervalSeconds.coerceIn(2, 10),
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
        }

    suspend fun finishDeviceLoginSession(
        session: NuvioDeviceLoginSession,
    ): Result<NuvioSession> = withContext(Dispatchers.IO) {
        try {
            val config = currentServerConfiguration()
            var consecutiveFailures = 0
            for (pollAttempt in 0 until 120) {
                delay(session.pollIntervalSeconds.coerceIn(2, 10) * 1_000L)
                val pollText = try {
                    val body = buildJsonObject {
                        put("p_code", session.deviceCode)
                        put("p_device_nonce", session.deviceNonce)
                    }.toString()
                    val request = Request.Builder()
                        .url("${config.backendUrl}/rest/v1/rpc/poll_tv_login_session")
                        .post(body.toRequestBody(JSON_MT))
                        .header("apikey", config.publishableKey)
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json")
                        .build()
                    http.newCall(request).execute().use { response ->
                        val text = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            error("Nuvio sign-in check failed (${response.code})")
                        }
                        text
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    consecutiveFailures += 1
                    if (consecutiveFailures >= 3) throw error
                    continue
                }
                consecutiveFailures = 0
                val status = json.decodeFromString<List<NuvioDeviceLoginPollResponse>>(pollText)
                    .firstOrNull()?.status?.trim()?.lowercase()
                    ?: error("Nuvio returned an invalid sign-in status")
                when (status) {
                    "pending" -> Unit
                    "approved" -> {
                        return@withContext Result.success(
                            exchangeDeviceLoginSession(config, session),
                        )
                    }
                    else -> error("Nuvio sign-in code expired or was declined")
                }
            }
            error("Nuvio sign-in code expired. Start again to get a new QR.")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    private fun exchangeDeviceLoginSession(
        config: NuvioServerConfiguration,
        session: NuvioDeviceLoginSession,
    ): NuvioSession {
        val body = buildJsonObject {
            put("code", session.deviceCode)
            put("device_nonce", session.deviceNonce)
        }.toString()
        val request = Request.Builder()
            .url("${config.backendUrl}/functions/v1/tv-logins-exchange")
            .post(body.toRequestBody(JSON_MT))
            .header("apikey", config.publishableKey)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .build()
        val responseText = http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("Nuvio could not complete this device sign-in (${response.code})")
            }
            text
        }
        val session = json.decodeFromString<NuvioSession>(responseText).also { result ->
            require(result.access_token.isNotBlank() && result.refresh_token.isNotBlank()) {
                "Nuvio returned an incomplete account session"
            }
        }
        if (session.user != null) return session

        val userRequest = Request.Builder()
            .url("${config.backendUrl}/auth/v1/user")
            .get()
            .header("apikey", config.publishableKey)
            .header("Authorization", "Bearer ${session.access_token}")
            .header("Accept", "application/json")
            .build()
        val userText = http.newCall(userRequest).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("Nuvio could not load the signed-in account (${response.code})")
            }
            text
        }
        return session.copy(user = json.decodeFromString<NuvioUser>(userText))
    }

    suspend fun refreshToken(refreshToken: String): Result<NuvioSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                val config = currentServerConfiguration()
                val body = buildJsonObject { put("refresh_token", refreshToken) }.toString()
                val req = Request.Builder()
                    .url("${config.backendUrl}/auth/v1/token?grant_type=refresh_token")
                    .post(body.toRequestBody(JSON_MT))
                    .header("apikey", config.publishableKey)
                    .header("Content-Type", "application/json")
                    .build()
                val resp = http.newCall(req).execute()
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Token refresh failed (${resp.code})")
                json.decodeFromString<NuvioSession>(text)
            }
        }

    suspend fun signOut(accessToken: String) = withContext(Dispatchers.IO) {
        runCatching {
            val config = currentServerConfiguration()
            val req = Request.Builder()
                .url("${config.backendUrl}/auth/v1/logout")
                .post("{}".toRequestBody(JSON_MT))
                .header("apikey", config.publishableKey)
                .header("Authorization", "Bearer $accessToken")
                .build()
            http.newCall(req).execute().close()
        }
    }

    private suspend fun rpc(
        function: String,
        params: JsonObject,
        accessToken: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val config = currentServerConfiguration()
            val req = Request.Builder()
                .url("${config.backendUrl}/rest/v1/rpc/$function")
                .post(params.toString().toRequestBody(JSON_MT))
                .header("apikey", config.publishableKey)
                .header("Authorization", "Bearer $accessToken")
                .header("Content-Type", "application/json")
                .build()
            val resp = http.newCall(req).execute()
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                Log.w(TAG, "RPC $function ${resp.code}: $text")
                error("RPC $function failed (${resp.code})")
            }
            text
        }.also { if (it.isFailure) Log.e(TAG, "rpc $function", it.exceptionOrNull()) }
    }

    private suspend fun selectProfileRows(
        table: String,
        profileIndex: Int,
        accessToken: String,
        select: String,
    ): String = withContext(Dispatchers.IO) {
        val config = currentServerConfiguration()
        val req = Request.Builder()
            .url(
                "${config.backendUrl}/rest/v1/$table" +
                    "?profile_id=eq.$profileIndex&select=$select&order=sort_order.asc",
            )
            .get()
            .header("apikey", config.publishableKey)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .build()
        val resp = http.newCall(req).execute()
        val text = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
            Log.w(TAG, "Table $table ${resp.code}: $text")
            error("Nuvio $table read failed (${resp.code})")
        }
        text
    }

    private suspend fun selectAddonRows(
        profileIndex: Int,
        accessToken: String,
    ): NuvioAddonSnapshotRead = withContext(Dispatchers.IO) {
        val config = currentServerConfiguration()
        val request = Request.Builder()
            .url(
                "${config.backendUrl}/rest/v1/addons" +
                    "?profile_id=eq.$profileIndex&select=url,name,enabled,sort_order&order=sort_order.asc",
            )
            .get()
            .header("apikey", config.publishableKey)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .header("Prefer", "count=exact")
            .header("Range", "0-9999")
            .build()
        val response = http.newCall(request).execute()
        val text = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            Log.w(TAG, "Table addons ${response.code}: $text")
            error("Nuvio addons read failed (${response.code})")
        }
        val addons = json.decodeFromString(ListSerializer(PullAddon.serializer()), text)
        NuvioAddonSnapshotRead(
            addons = addons,
            isComplete = isCompleteNuvioAddonSnapshot(
                response.header("Content-Range"),
                addons.size,
            ),
        )
    }

    private fun syncOriginClientId(userId: String, profileIndex: Int): String {
        val prefs = context.getSharedPreferences("nuvio_sync", Context.MODE_PRIVATE)
        val key = "origin_client_id_${stableKey("$userId:$profileIndex").take(16)}"
        return prefs.getString(key, null) ?: UUID.randomUUID().toString().also {
            // The identity must survive an immediate process stop after the
            // first local mutation; otherwise later deletes can use a new
            // client identity than the preceding push.
            prefs.edit().putString(key, it).commit()
        }
    }

    private fun addonSnapshotPreferenceKey(userId: String, profileIndex: Int): String =
        "addon_snapshot_${userId}_$profileIndex"

    private fun addonSnapshotTimestampPreferenceKey(userId: String, profileIndex: Int): String =
        "addon_snapshot_at_${userId}_$profileIndex"

    private fun lastRemoteAddonUrls(userId: String, profileIndex: Int): Set<String> {
        if (userId.isBlank()) return emptySet()
        val prefs = context.getSharedPreferences("nuvio_sync", Context.MODE_PRIVATE)
        return canonicalNuvioAddonSnapshotUrls(
            prefs.getStringSet(addonSnapshotPreferenceKey(userId, profileIndex), emptySet())
                .orEmpty(),
        )
    }

    private fun lastRemoteAddonSnapshotAt(userId: String, profileIndex: Int): Long {
        if (userId.isBlank()) return 0L
        return context.getSharedPreferences("nuvio_sync", Context.MODE_PRIVATE)
            .getLong(addonSnapshotTimestampPreferenceKey(userId, profileIndex), 0L)
    }

    private fun saveRemoteAddonUrls(userId: String, profileIndex: Int, urls: List<String>) {
        if (userId.isBlank()) return
        val prefs = context.getSharedPreferences("nuvio_sync", Context.MODE_PRIVATE)
        val snapshotUrls = canonicalNuvioAddonSnapshotUrls(urls)
        check(
            prefs.edit()
                .putStringSet(addonSnapshotPreferenceKey(userId, profileIndex), snapshotUrls)
                .putLong(addonSnapshotTimestampPreferenceKey(userId, profileIndex), System.currentTimeMillis())
                .commit(),
        ) {
            "Could not persist the Nuvio addon snapshot for profile $profileIndex"
        }
    }

    suspend fun syncPull(
        accessToken: String,
        userId: String? = null,
        localProfileId: String? = null,
    ): NuvioPullResult = withContext(Dispatchers.IO) {
        val services = ServiceLocator.get(context)
        val stremioRepo = services.stremio
        val nuvioRepo = services.nuvio
        val syncUserId = userId?.trim()?.takeIf { it.isNotBlank() }
            ?: services.settings.nuvioUserId.first().trim()
        val preferredLocalProfileId = localProfileId?.takeIf { it.isNotBlank() }
            ?: services.profiles.currentActiveId()
                ?.takeIf { it.isNotBlank() }
            ?: services.profiles.currentProfiles().firstOrNull()?.id
            ?: "default"
        if (syncUserId.isBlank()) error("No Nuvio account is signed in")
        val resolvedTmdbIds = mutableMapOf<String, Long?>()
        val metadataCache = mutableMapOf<String, TmdbMovie?>()

        suspend fun resolveTmdbId(contentId: String, contentType: String): Long? {
            val cacheKey = "${contentType.lowercase()}|${contentId.trim()}"
            if (cacheKey in resolvedTmdbIds) return resolvedTmdbIds[cacheKey]
            val resolved = resolveTmdbIdFromNuvio(contentId, contentType)
            resolvedTmdbIds[cacheKey] = resolved
            return resolved
        }

        suspend fun resolveMetadata(tmdbId: Long, contentType: String): TmdbMovie? {
            val cacheKey = "${contentType.lowercase()}|$tmdbId"
            if (cacheKey in metadataCache) return metadataCache[cacheKey]
            val sl = ServiceLocator.get(context)
            val metadata = runCatching {
                if (contentType.equals("series", ignoreCase = true) ||
                    contentType.equals("tv", ignoreCase = true)
                ) {
                    sl.tmdb.tvDetails(tmdbId, sl.tmdbApiKey)
                } else {
                    sl.tmdb.details(tmdbId, sl.tmdbApiKey)
                }
            }.onFailure {
                Log.w(TAG, "resolve Nuvio metadata $tmdbId: ${it.message}")
            }.getOrNull()
            metadataCache[cacheKey] = metadata
            return metadata
        }

        var pulledAddons = 0
        var pulledPlugins = 0
        var pulledProgress = 0
        var pulledWatched = 0
        var pulledLibrary = 0
        var pulledCollections = 0
        var pulledProfiles = 0
        var collectionError: String? = null
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        // ── Profiles ─────────────────────────────────────────────────────────
        runCatching {
            pulledProfiles = pullProfiles(
                accessToken = accessToken,
                userId = syncUserId,
                preferredLocalProfileId = preferredLocalProfileId,
            )
        }.onFailure {
            errors += "profiles pull: ${it.message ?: "unknown error"}"
            Log.w(TAG, "pull profiles: ${it.message}")
        }

        val syncLocalProfileId = if (
            services.profiles.nuvioProfileIndex(syncUserId, preferredLocalProfileId) != null
        ) {
            preferredLocalProfileId
        } else {
            services.profiles.currentActiveId()
                ?.takeIf { services.profiles.nuvioProfileIndex(syncUserId, it) != null }
                ?: services.profiles.currentProfiles()
                    .firstOrNull { services.profiles.nuvioProfileIndex(syncUserId, it.id) != null }
                    ?.id
                ?: error("The selected StreamCloud profile is not linked to a Nuvio profile")
        }
        val storageScope = nuvioRepo.scopeFor(syncUserId, syncLocalProfileId)
        val db = LibraryDb.getForProfile(context, syncLocalProfileId, syncUserId)
        val profileIndex = activeCloudProfileIndex(syncUserId, syncLocalProfileId)
            ?: error("The selected StreamCloud profile is not linked to a Nuvio profile")
        NuvioAutoSync.pushPendingLibraryDeletes(
            context = context,
            accessToken = accessToken,
            userId = syncUserId,
            localProfileId = syncLocalProfileId,
        )
        val pendingWatchProgressDeletes = NuvioAutoSync.pushPendingWatchProgressDeletes(
            context = context,
            accessToken = accessToken,
            userId = syncUserId,
            localProfileId = syncLocalProfileId,
        )
        val pendingWatchedItemDeletes = NuvioAutoSync.pendingWatchedItemDeleteKeys(
            context = context,
            userId = syncUserId,
            localProfileId = syncLocalProfileId,
        )
        runCatching {
            NuvioAutoSync.pushPendingWatchedItemDeletes(
                context = context,
                accessToken = accessToken,
                userId = syncUserId,
                localProfileId = syncLocalProfileId,
            )
        }.onFailure {
            errors += "watched items delete: ${it.message ?: "unknown error"}"
            Log.w(TAG, "delete watched items: ${it.message}")
        }
        Log.i(
            TAG,
            "Pulling Nuvio data for profile_index=$profileIndex active_profile_id=$syncLocalProfileId",
        )

        runCatching {
            val text = rpc(
                "sync_pull_home_catalog_settings",
                buildJsonObject {
                    put("p_profile_id", profileIndex)
                    put("p_platform", STREAMCLOUD_HOME_PLATFORM)
                },
                accessToken,
            ).getOrThrow()
            extractStreamCloudHomeSettings(text)?.let { snapshot ->
                val currentUserId = services.settings.nuvioUserId.first().trim()
                val currentLocalProfileId = services.profiles.currentActiveId()
                    ?.takeIf { it.isNotBlank() }
                    ?: services.profiles.currentProfiles().firstOrNull()?.id
                    ?: "default"
                if (currentUserId != syncUserId || currentLocalProfileId != syncLocalProfileId) {
                    Log.i(TAG, "Skipping home layout pull because the active Nuvio profile changed")
                } else if (
                    !services.settings.applyHomeCatalogSyncSnapshotIfUnchanged(
                        snapshot = snapshot,
                        userId = syncUserId,
                        localProfileId = syncLocalProfileId,
                    )
                ) {
                    Log.i(TAG, "Keeping locally changed home layout ahead of the cloud snapshot")
                }
            }
        }.onFailure {
            errors += "home layout pull: ${it.message ?: "unknown error"}"
            Log.w(TAG, "pull home layout: ${it.message}")
        }

        // ── Stremio addons ──────────────────────────────────────────────────
        runCatching {
            val remoteSnapshot = selectAddonRows(profileIndex, accessToken)
            val orderedRemoteUrls = remoteSnapshot.addons.sortedBy { it.sort_order }
                .map { it.url.trim() }
                .filter { it.isNotBlank() }
            val localBeforePull = stremioRepo.addonsFor(storageScope).first()
            val previousRemoteUrls = lastRemoteAddonUrls(syncUserId, profileIndex)
            val lastSnapshotAt = lastRemoteAddonSnapshotAt(syncUserId, profileIndex)
            val localAddedAfterSnapshot = localBeforePull
                .filter { it.installedAt >= lastSnapshotAt }
                .map { it.manifestUrl }
                .toSet()
            val remotelyRemovedKeys = removedNuvioAddonKeys(
                remoteUrls = orderedRemoteUrls,
                previouslySyncedUrls = previousRemoteUrls,
                locallyAddedAfterSnapshot = localAddedAfterSnapshot,
                snapshotIsComplete = remoteSnapshot.isComplete,
            )
            val pendingAddonDeletes = NuvioAutoSync.pendingAddonDeletes(
                context,
                syncUserId,
                profileIndex,
            )
            val pendingDeleteKeys = pendingAddonDeletes.map(::normalizedNuvioAddonKey).toSet()
            val removedKeys = remotelyRemovedKeys + pendingDeleteKeys

            // Only delete previously synced local addons when the REST response
            // confirms the complete server snapshot. Explicit local tombstones
            // are safe to apply even if the remote read is incomplete.
            localBeforePull
                .filter { normalizedNuvioAddonKey(it.manifestUrl) in removedKeys }
                .forEach { stremioRepo.removeAddon(it.manifestUrl, storageScope) }
            val localAfterPull = stremioRepo.addonsFor(storageScope).first()
            val targetUrls = reconcileNuvioAddonUrls(
                remote = orderedRemoteUrls,
                local = localAfterPull.map { it.manifestUrl },
                lastRemote = if (remoteSnapshot.isComplete) orderedRemoteUrls.toSet() else previousRemoteUrls,
            ).filterNot { normalizedNuvioAddonKey(it) in removedKeys }
            val knownKeys = localAfterPull
                .map { normalizedNuvioAddonKey(it.manifestUrl) }
                .filter { it.isNotBlank() }
                .toMutableSet()

            // Fetch missing addons before reordering. If Nuvio did not return a
            // verified complete snapshot, retain the previous additive behavior.
            targetUrls.forEach { url ->
                val key = normalizedNuvioAddonKey(url)
                if (key.isNotBlank() && knownKeys.add(key)) {
                    try {
                        val added = stremioRepo.addAddon(url, storageScope)
                        knownKeys += normalizedNuvioAddonKey(added.manifestUrl)
                        pulledAddons++
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        val warning = describeNuvioAddonManifestFailure(url, failure)
                        warnings += warning
                        Log.w(TAG, "pull addon manifest: $warning")
                    }
                }
            }
            stremioRepo.reorderAddons(targetUrls, storageScope)
            if (remoteSnapshot.isComplete) {
                saveRemoteAddonUrls(syncUserId, profileIndex, orderedRemoteUrls)
            } else {
                Log.w(TAG, "Addon pull profile=$profileIndex was incomplete; remote removals were not applied")
            }
        }.onFailure {
            errors += "addons pull: ${it.message ?: "unknown error"}"
            Log.w(TAG, "pull addons: ${it.message}")
        }

        // ── Nuvio plugin repositories ───────────────────────────────────────
        runCatching {
            val text = selectProfileRows(
                table = "plugins",
                profileIndex = profileIndex,
                accessToken = accessToken,
                select = "url,name,enabled,sort_order,repo_type",
            )
            val plugins = json.decodeFromString(ListSerializer(PullPlugin.serializer()), text)
            val existingRepos = nuvioRepo.savedReposFor(storageScope).first()
            val remoteUrls = plugins.map { it.url.trim() }.filter { it.isNotBlank() }.toSet()
            existingRepos
                .filter { it.url !in remoteUrls }
                .forEach { nuvioRepo.removeSavedRepo(it.id, storageScope) }
            plugins.forEach { pulled ->
                val url = pulled.url.trim()
                if (url.isNotBlank() && existingRepos.none { it.url == url }) {
                    val name = pulled.name?.takeIf { it.isNotBlank() } ?: url.substringAfterLast("/").substringBefore(".")
                    nuvioRepo.addSavedRepo(url, name, storageScope)
                    pulledPlugins++
                }
            }
        }.onFailure {
            errors += "plugins pull: ${it.message ?: "unknown error"}"
            Log.w(TAG, "pull plugins: ${it.message}")
        }

        // ── Watch progress ──────────────────────────────────────────────────
        runCatching {
            val text = rpc(
                "sync_pull_watch_progress",
                buildJsonObject {
                    put("p_profile_id", profileIndex)
                    put("p_limit", 500)
                },
                accessToken,
            ).getOrThrow()
            val entries = json.decodeFromString(ListSerializer(PullWatchProgress.serializer()), text)
            val progressDao = db.watchProgress()
            val progressAcknowledgements = NuvioProgressAcknowledgements(
                context, syncUserId, syncLocalProfileId,
            )
            val remoteIdentities = mutableListOf<NuvioWatchProgressDeleteKey>()
            val stillPresentDeletes = mutableSetOf<NuvioWatchProgressDeleteKey>()
            var progressSnapshotComplete = entries.size < 500
            entries.forEach { e ->
                val isSeries = isNuvioSeriesType(e.content_type)
                val episodeNumbers = if (isSeries) {
                    nuvioEpisodeNumbers(
                        e.season,
                        e.season_number,
                        e.episode,
                        e.episode_number,
                        e.progress_key,
                        e.video_id,
                        e.content_id,
                        e.name,
                    )
                } else {
                    NuvioEpisodeNumbers(0, 0)
                }
                val seasonNumber = episodeNumbers.seasonNumber
                val episodeNumber = episodeNumbers.episodeNumber
                val season = seasonNumber.takeIf { it > 0 }
                val episode = episodeNumber.takeIf { it > 0 }
                if (!hasValidNuvioEpisodeIdentity(isSeries, seasonNumber, episodeNumber)) {
                    progressSnapshotComplete = false
                    return@forEach
                }
                val mediaType = if (isSeries) "tv" else "movie"
                val normalizedContentId = normaliseNuvioContentId(
                    e.content_id,
                    season,
                    episode,
                ) ?: e.content_id
                val tmdbId = resolveTmdbId(
                    normalizedContentId,
                    if (isSeries) "series" else e.content_type,
                )
                if (tmdbId == null) progressSnapshotComplete = false
                val remoteIdentity = tmdbId?.let {
                    NuvioWatchProgressDeleteKey(
                        tmdbId = it,
                        mediaType = mediaType,
                        seasonNumber = seasonNumber,
                        episodeNumber = episodeNumber,
                        remoteContentId = e.content_id,
                        remoteContentType = e.content_type,
                        remoteVideoId = e.video_id,
                        remoteProgressKey = e.progress_key,
                    )
                }
                if (remoteIdentity != null) remoteIdentities += remoteIdentity
                val matchingDeletes = pendingWatchProgressDeletes.filter { delete ->
                    delete.matchesRemoteProgress(
                        tmdbId = tmdbId,
                        mediaType = mediaType,
                        seasonNumber = seasonNumber,
                        episodeNumber = episodeNumber,
                        remoteContentId = e.content_id,
                    )
                }
                if (matchingDeletes.isNotEmpty()) {
                    // A successful delete RPC can still be followed by a stale pull.
                    // Do not restore or re-upload that row; retry its tombstone later.
                    stillPresentDeletes += matchingDeletes
                    return@forEach
                }
                if (tmdbId == null) return@forEach
                val existing = progressDao.byKey(tmdbId, mediaType, seasonNumber, episodeNumber)
                val times = normalizeNuvioProgressTimes(e.position, e.duration, e.last_watched)
                val updatedAt = times.updatedAtMs ?: existing?.updatedAt ?: 0L
                val shouldUseProgress = shouldUseNuvioProgress(
                    existingUpdatedAt = existing?.updatedAt,
                    existingDurationMs = existing?.durationMs,
                    incomingUpdatedAtMs = updatedAt,
                    incomingRawDuration = e.duration,
                    incomingDurationMs = times.durationMs,
                    existingPositionMs = existing?.positionMs,
                    incomingPositionMs = times.positionMs,
                    hasPendingLocalEdit = existing?.let(progressAcknowledgements::hasPendingLocalEdit) ?: false,
                )
                val needsMetadata = existing == null ||
                    existing.title.isBlank() ||
                    existing.title == "Movie" ||
                    existing.title == "Series" ||
                    existing.posterUrl.isNullOrBlank()
                val needsSourceRoute = existing?.sourceRoute.isNullOrBlank()
                if (shouldUseProgress || needsMetadata || needsSourceRoute) {
                    val metadata = if (needsMetadata) {
                        resolveMetadata(tmdbId, if (isSeries) "series" else e.content_type)
                    } else {
                        null
                    }
                    val importedProgress = WatchProgressEntity(
                            tmdbId = tmdbId,
                            title = e.name?.takeIf { it.isNotBlank() }
                                ?: existing?.title?.takeIf { it.isNotBlank() && it != "Movie" && it != "Series" }
                                ?: metadata?.displayTitle
                                ?: if (mediaType == "tv") "Series" else "Movie",
                            posterUrl = e.poster?.takeIf { it.isNotBlank() }
                                ?: existing?.posterUrl
                                ?: metadata?.posterUrl,
                            mediaType = mediaType,
                            positionMs = if (shouldUseProgress) times.positionMs else existing!!.positionMs,
                            durationMs = if (shouldUseProgress) times.durationMs else existing!!.durationMs,
                            updatedAt = if (shouldUseProgress) updatedAt else existing!!.updatedAt,
                            sourceRoute = existing?.sourceRoute?.takeIf { it.isNotBlank() }
                                ?: if (seasonNumber > 0 && episodeNumber > 0) {
                                    "sources:$mediaType|||$seasonNumber|||$episodeNumber"
                                } else {
                                    "sources:$mediaType"
                                },
                            seasonNumber = seasonNumber,
                            episodeNumber = episodeNumber,
                    )
                    if (!progressDao.upsertRemoteIfUnchanged(existing, importedProgress)) {
                        return@forEach
                    }
                    if (shouldUseProgress) {
                        progressAcknowledgements.acknowledge(listOf(importedProgress))
                    }
                    if (shouldUseProgress) {
                        val pct = if (e.duration > 0) e.position.toDouble() / e.duration else 0.0
                        if (pct < 0.95) pulledProgress++
                    }
                } else if (existing != null &&
                    existing.positionMs == times.positionMs &&
                    existing.durationMs == times.durationMs &&
                    existing.updatedAt == updatedAt
                ) {
                    progressAcknowledgements.acknowledge(listOf(existing))
                }
            }
            NuvioAutoSync.clearConfirmedWatchProgressDeletes(
                context = context,
                userId = syncUserId,
                localProfileId = syncLocalProfileId,
                deletes = pendingWatchProgressDeletes.filterNot { it in stillPresentDeletes },
            )
            NuvioAutoSync.recordWatchProgressRemoteIdentities(
                context = context,
                userId = syncUserId,
                localProfileId = syncLocalProfileId,
                identities = remoteIdentities,
            )
            if (progressSnapshotComplete) {
                NuvioAutoSync.reconcileWatchProgressSnapshot(
                    context = context,
                    userId = syncUserId,
                    localProfileId = syncLocalProfileId,
                    remoteItems = remoteIdentities,
                    dao = progressDao,
                )
            }
        }.onFailure {
            errors += "watch progress pull: ${it.message ?: "unknown error"}"
            Log.w(TAG, "pull watch progress: ${it.message}")
        }

        // ── Library / watchlist ─────────────────────────────────────────────
        runCatching {
            val watchlistDao = db.watchlist()
            val pendingDeletes = NuvioAutoSync.pendingLibraryDeleteKeys(
                context,
                syncUserId,
                syncLocalProfileId,
            )
            pendingDeletes.forEach { deletion ->
                val tmdbId = parseTmdbId(deletion.contentId) ?: return@forEach
                val local = watchlistDao.byId(tmdbId) ?: return@forEach
                if (isNuvioSeriesType(local.mediaType) == isNuvioSeriesType(deletion.contentType)) {
                    watchlistDao.remove(tmdbId)
                }
            }
            val existingIds = watchlistDao.all().first().map { it.tmdbId }.toMutableSet()
            val stillPresentDeletes = linkedSetOf<NuvioLibraryDeleteKey>()
            val pageSize = 500
            var offset = 0
            var page: List<PullLibraryItem>
            do {
                val text = rpc(
                    "sync_pull_library",
                    buildJsonObject {
                        put("p_profile_id", profileIndex)
                        put("p_limit", pageSize)
                        put("p_offset", offset)
                    },
                    accessToken,
                ).getOrThrow()
                page = json.decodeFromString(ListSerializer(PullLibraryItem.serializer()), text)
                page.forEach { item ->
                    val tmdbId = resolveTmdbId(item.content_id, item.content_type)
                    val matchingDeletes = pendingDeletes.filter {
                        it.matchesLibraryItem(
                            remoteContentId = item.content_id,
                            remoteContentType = item.content_type,
                            resolvedTmdbId = tmdbId,
                        )
                    }
                    if (matchingDeletes.isNotEmpty()) {
                        stillPresentDeletes += matchingDeletes
                        return@forEach
                    }
                    val resolvedId = tmdbId ?: return@forEach
                    if (existingIds.add(resolvedId)) {
                        val mediaType = if (isNuvioSeriesType(item.content_type)) "tv" else "movie"
                        val addedAt = item.added_at.takeIf { it > 0 } ?: System.currentTimeMillis()
                        watchlistDao.add(
                            WatchlistEntity(
                                tmdbId = resolvedId,
                                title = item.name,
                                posterUrl = item.poster,
                                mediaType = mediaType,
                                addedAt = addedAt,
                            )
                        )
                        pulledLibrary++
                    }
                }
                offset += page.size
            } while (page.size == pageSize)
            val confirmedDeletes = confirmedNuvioLibraryDeletes(
                pending = pendingDeletes,
                stillPresent = stillPresentDeletes,
            )
            NuvioAutoSync.confirmLibraryDeletes(
                context = context,
                deletes = confirmedDeletes,
                userId = syncUserId,
                localProfileId = syncLocalProfileId,
            )
            if (stillPresentDeletes.isNotEmpty()) {
                val message =
                    "Nuvio still returned ${stillPresentDeletes.size} library item(s) marked for deletion"
                errors += "library deletion: $message"
                Log.w(TAG, "$message; keeping the delete tombstone for retry")
            }
        }.onFailure {
            errors += "library pull: ${it.message ?: "unknown error"}"
            Log.w(TAG, "pull library: ${it.message}")
        }

        // ── Collections ─────────────────────────────────────────────────────
        runCatching {
            val text = rpc(
                "sync_pull_collections",
                buildJsonObject { put("p_profile_id", profileIndex) },
                accessToken,
            ).getOrThrow()
            val collections = json.decodeFromString(ListSerializer(PullCollection.serializer()), text)
            val collectionDao = db.userCollections()
            val folderDao = db.collectionFolders()
            val deletedKeys = SettingsRepository(context).deletedManagedCollections.first()

            db.withTransaction {
                // Replace the Nuvio-owned snapshot atomically so a failed write
                // cannot leave the local collection set partially erased.
                val oldNuvio = collectionDao.bySourceAddon(NUVIO_CLOUD_SOURCE)
                oldNuvio.forEach { col ->
                    folderDao.deleteForCollection(col.id)
                    collectionDao.delete(col.id)
                }

                collections.forEachIndexed { idx, col ->
                    // Skip collections the user has manually deleted.
                    if ("$NUVIO_CLOUD_SOURCE::${col.name}" in deletedKeys) return@forEachIndexed
                    val colId = collectionDao.upsert(
                        UserCollectionEntity(
                            name = col.name,
                            coverUrl = col.cover_url,
                            isPinned = col.is_pinned,
                            sortOrder = col.sort_order.takeIf { it >= 0 } ?: idx,
                            sourceAddonId = NUVIO_CLOUD_SOURCE,
                            viewMode = col.view_mode,
                        )
                    )
                    col.folders.forEachIndexed { fIdx, folder ->
                        folderDao.upsert(
                            CollectionFolderEntity(
                                collectionId = colId,
                                name = folder.name,
                                coverUrl = folder.cover_url,
                                tileShape = folder.tile_shape,
                                providerType = folder.provider_type,
                                linkedCategoryId = folder.linked_category_id,
                                sortOrder = folder.sort_order.takeIf { it >= 0 } ?: fIdx,
                                hideTitle = folder.hide_title,
                            )
                        )
                    }
                    pulledCollections++
                }
            }
        }.onFailure {
            collectionError = it.message ?: "Nuvio collections could not be pulled"
            errors += "collections pull: ${collectionError}"
            Log.w(TAG, "pull collections: ${it.message}")
        }

        runCatching {
            val stillPresentDeletes = pullWatchedItems(
                accessToken = accessToken,
                db = db,
                profileIndex = profileIndex,
                pendingDeletes = pendingWatchedItemDeletes,
                resolveTmdbId = { contentId, contentType ->
                    resolveTmdbId(contentId, contentType)
                },
            ) { pulledWatched++ }
            NuvioAutoSync.clearConfirmedWatchedItemDeletes(
                context = context,
                userId = syncUserId,
                localProfileId = syncLocalProfileId,
                deletes = pendingWatchedItemDeletes.filterNot { it in stillPresentDeletes },
            )
        }.onFailure {
            errors += "watched items pull: ${it.message ?: "unknown error"}"
            Log.w(TAG, "pull watched items: ${it.message}")
        }

        NuvioPullResult(
            watchProgress = pulledProgress,
            watchedItems = pulledWatched,
            library = pulledLibrary,
            collections = pulledCollections,
            addons = pulledAddons,
            plugins = pulledPlugins,
            profiles = pulledProfiles,
            collectionError = collectionError,
            errors = errors.distinct(),
            warnings = warnings.distinct(),
            localProfileId = syncLocalProfileId,
        )
    }

    private suspend fun pushWatchProgress(
        accessToken: String,
        userId: String,
        localProfileId: String,
        profileIndex: Int,
        db: LibraryDb,
    ): Int {
        val acknowledgements = NuvioProgressAcknowledgements(context, userId, localProfileId)
        val deletes = NuvioAutoSync.pendingWatchProgressDeleteKeys(context, userId, localProfileId)
        val entries = db.watchProgress().getAllEntries().filter { entry ->
            shouldPushNuvioWatchProgress(entry.mediaType, entry.seasonNumber, entry.episodeNumber) &&
                acknowledgements.isPending(entry) &&
                !(entry.positionMs <= 1L && entry.durationMs == 1L) &&
                deletes.none {
                    it.matchesLocalProgress(
                        entry.tmdbId, entry.mediaType, entry.seasonNumber, entry.episodeNumber,
                    )
                }
        }
        if (entries.isEmpty()) return 0
        val uploadedIdentities = mutableListOf<NuvioWatchProgressDeleteKey>()
        val payload = buildJsonArray {
            entries.forEach { entry ->
                val local = NuvioWatchProgressDeleteKey(
                    entry.tmdbId, entry.mediaType, entry.seasonNumber, entry.episodeNumber,
                )
                val targets = nuvioProgressUploadTargets(
                    local,
                    NuvioAutoSync.watchProgressRemoteIdentities(context, userId, localProfileId, local),
                )
                targets.forEach { target ->
                    addJsonObject {
                        put("content_id", target.contentId)
                        put("content_type", target.contentType)
                        put("video_id", target.remoteVideoId?.takeIf(String::isNotBlank) ?: target.remoteKey)
                        put(
                            "progress_key",
                            target.remoteProgressKey?.takeIf(String::isNotBlank)
                                ?: nuvioProgressKey(
                                    target.contentId,
                                    entry.seasonNumber.takeIf { it > 0 },
                                    entry.episodeNumber.takeIf { it > 0 },
                                ),
                        )
                        nuvioEpisodeProgressFields(
                            entry.seasonNumber,
                            entry.episodeNumber,
                        ).forEach { (key, value) -> put(key, value) }
                        put("position", entry.positionMs)
                        put("duration", entry.durationMs)
                        put("last_watched", entry.updatedAt)
                    }
                }
                uploadedIdentities += targets
            }
        }
        rpc(
            "sync_push_watch_progress",
            buildJsonObject {
                put("p_entries", payload)
                put("p_profile_id", profileIndex)
                put("p_origin_client_id", syncOriginClientId(userId, profileIndex))
            },
            accessToken,
        ).getOrThrow()
        // Never acknowledge the current DB snapshot: it may have advanced while
        // this request was in flight. Only these exact entries reached Nuvio.
        acknowledgements.acknowledge(entries)
        NuvioAutoSync.recordWatchProgressRemoteIdentities(
            context, userId, localProfileId, uploadedIdentities,
        )
        return entries.size
    }

    suspend fun syncAll(
        accessToken: String,
        userId: String? = null,
        localProfileId: String? = null,
        watchProgressOnly: Boolean = false,
    ): NuvioSyncResult = withContext(Dispatchers.IO) {
        val services = ServiceLocator.get(context)
        val nuvioRepo = services.nuvio
        val stremioRepo = services.stremio
        val syncUserId = userId?.trim()?.takeIf { it.isNotBlank() }
            ?: services.settings.nuvioUserId.first().trim()
        val syncLocalProfileId = localProfileId?.takeIf { it.isNotBlank() }
            ?: services.profiles.currentActiveId()
                ?.takeIf { it.isNotBlank() }
            ?: services.profiles.currentProfiles().firstOrNull()?.id
            ?: "default"
        if (syncUserId.isBlank()) error("No Nuvio account is signed in")
        val storageScope = nuvioRepo.scopeFor(syncUserId, syncLocalProfileId)
        val db = LibraryDb.getForProfile(context, syncLocalProfileId, syncUserId)
        var plugins = 0
        var addons = 0
        var progress = 0
        var library = 0
        var profiles = 0
        var collections = 0
        var collectionError: String? = null
        val errors = mutableListOf<String>()

        val profileIndex = activeCloudProfileIndex(syncUserId, syncLocalProfileId)
            ?: error("The selected StreamCloud profile is not linked to a Nuvio profile")
        if (watchProgressOnly) {
            runCatching {
                progress = pushWatchProgress(accessToken, syncUserId, syncLocalProfileId, profileIndex, db)
            }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                errors += "watch progress push: ${it.message ?: "unknown error"}"
            }
            return@withContext NuvioSyncResult(watchProgress = progress, errors = errors)
        }
        Log.i(
            TAG,
            "Pushing Nuvio data for profile_index=$profileIndex active_profile_id=$syncLocalProfileId",
        )

        // Profile indexes are assigned during the preceding pull. Do not assign
        // indexes from an incomplete local-only snapshot: sync_push_profiles can
        // otherwise make a different local profile look like the selected cloud
        // profile and route every replacement-style dataset to the wrong rows.
        runCatching {
            profiles = pushProfiles(accessToken, syncUserId, profileIndex)
        }.onFailure {
            errors += "profiles push: ${it.message ?: "unknown error"}"
            Log.w(TAG, "push profiles: ${it.message}")
        }

        runCatching {
            val currentUserId = services.settings.nuvioUserId.first().trim()
            val currentLocalProfileId = services.profiles.currentActiveId()
                ?.takeIf { it.isNotBlank() }
                ?: services.profiles.currentProfiles().firstOrNull()?.id
                ?: "default"
            if (currentUserId != syncUserId || currentLocalProfileId != syncLocalProfileId) {
                Log.i(TAG, "Skipping home layout push because the active Nuvio profile changed")
            } else {
                val homeSettingsSnapshot = services.settings.homeCatalogSyncSnapshot()
                val settingsJson = buildJsonObject { put("streamcloud", homeSettingsSnapshot) }
                rpc(
                    "sync_push_home_catalog_settings",
                    buildJsonObject {
                        put("p_profile_id", profileIndex)
                        put("p_platform", STREAMCLOUD_HOME_PLATFORM)
                        put("p_settings_json", settingsJson)
                        put("p_origin_client_id", syncOriginClientId(syncUserId, profileIndex))
                    },
                    accessToken,
                ).getOrThrow()
                services.settings.acknowledgeHomeCatalogSyncSnapshot(
                    userId = syncUserId,
                    localProfileId = syncLocalProfileId,
                    sentSnapshot = homeSettingsSnapshot,
                )
            }
        }.onFailure {
            errors += "home layout push: ${it.message ?: "unknown error"}"
            Log.w(TAG, "push home layout: ${it.message}")
        }

        runCatching {
            val repos = nuvioRepo.savedReposFor(storageScope).first()
            val arr = buildJsonArray {
                repos.forEachIndexed { i, repo ->
                    addJsonObject {
                        put("url", repo.url)
                        put("name", repo.name)
                        put("enabled", true)
                        put("sort_order", i)
                        put("repo_type", "nuvio")
                    }
                }
            }
            rpc(
                "sync_push_plugins",
                buildJsonObject {
                    put("p_plugins", arr)
                    put("p_profile_id", profileIndex)
                    put("p_origin_client_id", syncOriginClientId(syncUserId, profileIndex))
                },
                accessToken,
            ).getOrThrow()
            plugins = repos.size
        }.onFailure {
            errors += "plugins push: ${it.message ?: "unknown error"}"
            Log.w(TAG, "push Nuvio plugins: ${it.message}")
        }

        runCatching {
            val remoteSnapshot = selectAddonRows(profileIndex, accessToken)
            val remoteAddons = remoteSnapshot.addons
            val previousRemoteUrls = lastRemoteAddonUrls(syncUserId, profileIndex)
            val pendingAddonDeletes = NuvioAutoSync.pendingAddonDeletes(
                context,
                syncUserId,
                profileIndex,
            )
            if (!remoteSnapshot.isComplete) {
                error("Nuvio's addon list was incomplete; refusing to replace the profile snapshot")
            }

            val localBeforePush = stremioRepo.addonsFor(storageScope).first()
            val localAddedAfterSnapshot = localBeforePush
                .filter { it.installedAt >= lastRemoteAddonSnapshotAt(syncUserId, profileIndex) }
                .map { it.manifestUrl }
                .toSet()
            val remotelyRemovedKeys = removedNuvioAddonKeys(
                remoteUrls = remoteAddons.map { it.url },
                previouslySyncedUrls = previousRemoteUrls,
                locallyAddedAfterSnapshot = localAddedAfterSnapshot,
                snapshotIsComplete = remoteSnapshot.isComplete,
            )
            val pendingDeleteKeys = pendingAddonDeletes.map(::normalizedNuvioAddonKey).toSet()
            val localRemovalKeys = remotelyRemovedKeys + pendingDeleteKeys
            localBeforePush
                .filter { normalizedNuvioAddonKey(it.manifestUrl) in localRemovalKeys }
                .forEach { stremioRepo.removeAddon(it.manifestUrl, storageScope) }
            val addonList = stremioRepo.addonsFor(storageScope).first()

            if (remoteSnapshot.isComplete) {
                saveRemoteAddonUrls(
                    syncUserId,
                    profileIndex,
                    remoteAddons.map { it.url },
                )
            }
            // Read the target profile immediately before the replacement RPC.
            // A prior pull can race with app startup/profile changes or fail to
            // materialize a remote addon locally; never let that turn into a
            // snapshot that deletes rows already stored by Nuvio. Explicit
            // user tombstones are the only exception to that preservation.
            Log.i(
                TAG,
                "Addon push preflight profile_index=$profileIndex remote=${remoteAddons.size} " +
                    "local=${addonList.size} previously_synced=${previousRemoteUrls.size} " +
                    "complete=${remoteSnapshot.isComplete} pending_deletes=${pendingAddonDeletes.size}",
            )
            val uploadAddons = mergeNuvioAddonEntries(
                remote = remoteAddons.map {
                    NuvioAddonSyncEntry(
                        url = it.url,
                        name = it.name.orEmpty(),
                        enabled = it.enabled,
                        sortOrder = it.sort_order,
                    )
                },
                local = addonList.mapIndexed { index, addon ->
                    NuvioAddonSyncEntry(
                        url = addon.manifestUrl,
                        name = addon.name,
                        enabled = true,
                        sortOrder = index,
                    )
                },
                excludedUrls = pendingAddonDeletes,
            )
            if (
                pendingAddonDeletes.isEmpty() &&
                shouldBlockEmptyNuvioAddonReplacement(
                    replacement = uploadAddons.map { it.url },
                    lastRemote = if (remoteSnapshot.isComplete) emptySet() else previousRemoteUrls,
                )
            ) {
                error(
                    "The addon replacement for profile $profileIndex is empty, " +
                        "but that profile previously had synced addons; refusing replacement",
                )
            }
            val arr = buildJsonArray {
                uploadAddons.forEach { addon ->
                    addJsonObject {
                        put("url", addon.url)
                        put("name", addon.name)
                        put("sort_order", addon.sortOrder)
                        put("enabled", addon.enabled)
                    }
                }
            }
            // An empty array is a destructive full-snapshot replacement. Send
            // one only when an explicit deletion was recorded for this profile.
            if (uploadAddons.isNotEmpty() || pendingAddonDeletes.isNotEmpty()) {
                rpc(
                    "sync_push_addons",
                    buildJsonObject {
                        put("p_addons", arr)
                        put("p_profile_id", profileIndex)
                        put("p_origin_client_id", syncOriginClientId(syncUserId, profileIndex))
                    },
                    accessToken,
                ).getOrThrow()
            }
            val savedSnapshot = selectAddonRows(profileIndex, accessToken)
            if (!savedSnapshot.isComplete) {
                error("Nuvio's saved addon list was incomplete; the update will be retried")
            }
            val savedAddons = savedSnapshot.addons
            val expectedKeys = uploadAddons.map { normalizedNuvioAddonKey(it.url) }
                .filter { it.isNotBlank() }
                .toSet()
            val savedKeys = savedAddons.map { normalizedNuvioAddonKey(it.url) }
                .filter { it.isNotBlank() }
                .toSet()
            val missingAddons = expectedKeys - savedKeys
            if (missingAddons.isNotEmpty()) {
                error(
                    "Nuvio did not retain ${missingAddons.size} addon(s) for profile $profileIndex",
                )
            }
            if (pendingAddonDeletes.isNotEmpty()) {
                if (pendingDeleteKeys.any { it in savedKeys }) {
                    error("Nuvio still has an addon marked for deletion; it will be retried")
                }
            }
            if (savedKeys != expectedKeys) {
                error(
                    "Nuvio's saved addon list did not match the requested snapshot for profile $profileIndex",
                )
            }
            saveRemoteAddonUrls(syncUserId, profileIndex, savedAddons.map { it.url })
            if (pendingAddonDeletes.isNotEmpty()) {
                NuvioAutoSync.clearAddonDeletes(
                    context,
                    syncUserId,
                    profileIndex,
                    pendingAddonDeletes,
                )
            }
            addons = uploadAddons.size
        }.onFailure {
            errors += "addons push: ${it.message ?: "unknown error"}"
            Log.w(TAG, "push Nuvio addons: ${it.message}")
        }

        runCatching {
            progress = pushWatchProgress(accessToken, syncUserId, syncLocalProfileId, profileIndex, db)
        }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
            errors += "watch progress push: ${it.message ?: "unknown error"}"
            Log.w(TAG, "push watch progress: ${it.message}")
        }

        runCatching {
            val items = db.watchlist().all().first()
                .filter { it.mediaType == "movie" || it.mediaType == "tv" }
            val arr = buildJsonArray {
                items.forEach { item ->
                    val cid = "tmdb:${item.tmdbId}"
                    val ctype = if (item.mediaType == "tv") "series" else "movie"
                    addJsonObject {
                        put("content_id", cid)
                        put("content_type", ctype)
                        put("name", item.title)
                        item.posterUrl?.let { put("poster", it) }
                        put("poster_shape", "POSTER")
                        put("added_at", item.addedAt)
                    }
                }
            }
            rpc(
                "sync_push_library",
                buildJsonObject {
                    put("p_items", arr)
                    put("p_profile_id", profileIndex)
                    put("p_origin_client_id", syncOriginClientId(syncUserId, profileIndex))
                },
                accessToken,
            ).getOrThrow()
            library = items.size
        }.onFailure {
            errors += "library push: ${it.message ?: "unknown error"}"
            Log.w(TAG, "push library: ${it.message}")
        }

        runCatching {
            val collectionDao = db.userCollections()
            val folderDao = db.collectionFolders()

            // Only Nuvio-owned collections belong in the Nuvio cloud dataset.
            // Existing local collections are adopted on the first sync; Stremio
            // and other provider-generated collections stay local and are never
            // uploaded as if they were Nuvio collections.
            val allCols = collectionDao.all().first()
            val nuvioCols = allCols
                .filter { it.sourceAddonId.isBlank() || it.sourceAddonId == NUVIO_CLOUD_SOURCE }
                .map { col ->
                    if (col.sourceAddonId.isBlank()) {
                        col.copy(sourceAddonId = NUVIO_CLOUD_SOURCE)
                    } else {
                        col
                    }
                }
            nuvioCols
                .filter { it.sourceAddonId == NUVIO_CLOUD_SOURCE }
                .filter { it.id != 0L && allCols.firstOrNull { old -> old.id == it.id }?.sourceAddonId.isNullOrBlank() }
                .forEach { collectionDao.upsert(it) }

            // Pre-fetch folders outside the buildJsonArray lambda (suspend calls not allowed inside)
            val foldersByCol = nuvioCols.associate { col -> col.id to folderDao.forCollectionOnce(col.id) }
            val arr = buildJsonArray {
                nuvioCols.forEachIndexed { _, col ->
                    addJsonObject {
                        put("name", col.name)
                        put("cover_url", col.coverUrl)
                        put("is_pinned", col.isPinned)
                        put("sort_order", col.sortOrder)
                        put("source_addon_id", col.sourceAddonId)
                        put("view_mode", col.viewMode)
                        val folders = foldersByCol[col.id] ?: emptyList()
                        put("folders", buildJsonArray {
                            folders.forEach { f ->
                                addJsonObject {
                                    put("name", f.name)
                                    put("cover_url", f.coverUrl)
                                    put("provider_type", f.providerType)
                                    put("linked_category_id", f.linkedCategoryId)
                                    put("tile_shape", f.tileShape)
                                    put("sort_order", f.sortOrder)
                                    put("hide_title", f.hideTitle)
                                }
                            }
                        })
                    }
                }
            }
            rpc(
                "sync_push_collections",
                buildJsonObject {
                    put("p_collections_json", arr)
                    put("p_profile_id", profileIndex)
                    put("p_origin_client_id", syncOriginClientId(syncUserId, profileIndex))
                },
                accessToken,
            ).getOrThrow()
            collections = nuvioCols.size
        }.onFailure {
            collectionError = it.message ?: "Nuvio collections could not be uploaded"
            errors += "collections push: ${collectionError}"
            Log.w(TAG, "push collections: ${it.message}")
        }

        val watchedItems = runCatching {
            pushWatchedItems(accessToken, db, profileIndex, syncUserId)
        }.onFailure {
            errors += "watched items push: ${it.message ?: "unknown error"}"
            Log.w(TAG, "push watched items: ${it.message}")
        }.getOrDefault(0)

        NuvioSyncResult(
            plugins = plugins,
            addons = addons,
            watchProgress = progress,
            watchedItems = watchedItems,
            library = library,
            collections = collections,
            collectionError = collectionError,
            profiles = profiles,
            errors = errors.distinct(),
        )
    }

    internal suspend fun deleteWatchProgressItems(
        accessToken: String,
        keys: Collection<NuvioWatchProgressDeleteKey>,
        userId: String? = null,
        localProfileId: String? = null,
    ) = withContext(Dispatchers.IO) {
        if (keys.isEmpty()) return@withContext
        val services = ServiceLocator.get(context)
        val syncUserId = userId?.trim()?.takeIf { it.isNotBlank() }
            ?: services.settings.nuvioUserId.first().trim()
        val syncLocalProfileId = localProfileId?.takeIf { it.isNotBlank() }
            ?: services.profiles.currentActiveId()
                ?.takeIf { it.isNotBlank() }
            ?: services.profiles.currentProfiles().firstOrNull()?.id
            ?: "default"
        if (syncUserId.isBlank()) error("No Nuvio account is signed in")
        val profileIndex = activeCloudProfileIndex(syncUserId, syncLocalProfileId)
            ?: error("The selected StreamCloud profile is not linked to a Nuvio profile")
        val payload = buildJsonArray {
            keys.distinctBy {
                "${it.contentId}|${it.remoteVideoId}|${it.remoteProgressKey}|${it.contentType}"
            }.forEach { key ->
                addJsonObject {
                    put("content_id", key.contentId)
                    put("content_type", key.contentType)
                    put("video_id", key.remoteVideoId?.takeIf { it.isNotBlank() } ?: key.remoteKey)
                    put(
                        "progress_key",
                        key.remoteProgressKey?.takeIf { it.isNotBlank() } ?: key.remoteKey,
                    )
                    key.seasonNumber.takeIf { it > 0 }?.let { put("season", it) }
                    key.episodeNumber.takeIf { it > 0 }?.let { put("episode", it) }
                }
            }
        }
        rpc(
            "sync_delete_watch_progress",
            buildJsonObject {
                put("p_keys", payload)
                put("p_profile_id", profileIndex)
                put("p_origin_client_id", syncOriginClientId(syncUserId, profileIndex))
            },
            accessToken,
        ).getOrThrow()
    }

    suspend fun deleteLibraryItems(
        accessToken: String,
        keys: Collection<NuvioLibraryDeleteKey>,
        userId: String? = null,
        localProfileId: String? = null,
    ) = withContext(Dispatchers.IO) {
        if (keys.isEmpty()) return@withContext
        val services = ServiceLocator.get(context)
        val syncUserId = userId?.trim()?.takeIf { it.isNotBlank() }
            ?: services.settings.nuvioUserId.first().trim()
        val syncLocalProfileId = localProfileId?.takeIf { it.isNotBlank() }
            ?: services.profiles.currentActiveId()
                ?.takeIf { it.isNotBlank() }
            ?: services.profiles.currentProfiles().firstOrNull()?.id
            ?: "default"
        if (syncUserId.isBlank()) error("No Nuvio account is signed in")
        val profileIndex = activeCloudProfileIndex(syncUserId, syncLocalProfileId)
            ?: error("The selected StreamCloud profile is not linked to a Nuvio profile")
        Log.i(
            TAG,
            "Deleting Nuvio library items count=${keys.size} profile_index=$profileIndex " +
                "active_profile_id=$syncLocalProfileId",
        )

        suspend fun libraryRows(): List<PullLibraryItem> {
            val pageSize = 500
            var offset = 0
            val rows = mutableListOf<PullLibraryItem>()
            var page: List<PullLibraryItem>
            do {
                val text = rpc(
                    "sync_pull_library",
                    buildJsonObject {
                        put("p_profile_id", profileIndex)
                        put("p_limit", pageSize)
                        put("p_offset", offset)
                    },
                    accessToken,
                ).getOrThrow()
                page = json.decodeFromString(ListSerializer(PullLibraryItem.serializer()), text)
                rows += page
                offset += page.size
            } while (page.size == pageSize)
            return rows
        }

        fun sameContentType(left: String, right: String): Boolean {
            val normalize = { value: String ->
                when (value.lowercase()) {
                    "tv", "series" -> "series"
                    else -> "movie"
                }
            }
            return normalize(left) == normalize(right)
        }

        val requestedTmdbIds = keys.mapNotNull { key ->
            parseTmdbId(key.contentId)?.let { it to key.contentType }
        }
        val before = libraryRows()
        val resolvedRemoteIds = mutableMapOf<String, Long?>()
        val matchingRemoteKeys = before.mapNotNull { row ->
            val cacheKey = "${row.content_type}|${row.content_id}"
            val tmdbId = resolvedRemoteIds.getOrPut(cacheKey) {
                resolveTmdbIdFromNuvio(row.content_id, row.content_type)
            } ?: return@mapNotNull null
            if (requestedTmdbIds.any { (requestedId, requestedType) ->
                    requestedId == tmdbId && sameContentType(requestedType, row.content_type)
                }
            ) {
                NuvioLibraryDeleteKey(row.content_id, row.content_type)
            } else {
                null
            }
        }

        fun keyVariants(key: NuvioLibraryDeleteKey): List<NuvioLibraryDeleteKey> {
            val tmdbId = parseTmdbId(key.contentId) ?: return listOf(key)
            val type = if (sameContentType(key.contentType, "series")) "series" else "movie"
            return listOf(
                key,
                NuvioLibraryDeleteKey("tmdb:$tmdbId", type),
                NuvioLibraryDeleteKey("tmdb:$type:$tmdbId", type),
                NuvioLibraryDeleteKey("$type:$tmdbId", type),
                NuvioLibraryDeleteKey(tmdbId.toString(), type),
            )
        }

        val deleteKeys = (keys.flatMap(::keyVariants) + matchingRemoteKeys)
            .distinctBy { "${it.contentId}|${it.contentType}" }
        val config = currentServerConfiguration()
        deleteKeys.forEach { key ->
            val encodedContentId = URLEncoder.encode(key.contentId, "UTF-8")
            val encodedContentType = URLEncoder.encode(key.contentType, "UTF-8")
            val request = Request.Builder()
                .url(
                    "${config.backendUrl}/rest/v1/library_items" +
                        "?profile_id=eq.$profileIndex" +
                        "&content_id=eq.$encodedContentId" +
                        "&content_type=eq.$encodedContentType",
                )
                .delete()
                .header("apikey", config.publishableKey)
                .header("Authorization", "Bearer $accessToken")
                .header("Prefer", "return=minimal")
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Nuvio library delete failed (${response.code})")
                }
            }
        }

        val after = libraryRows()
        val stillPresent = after.filter { row ->
            val remoteTmdbId = resolvedRemoteIds.getOrPut("${row.content_type}|${row.content_id}") {
                resolveTmdbIdFromNuvio(row.content_id, row.content_type)
            }
            requestedTmdbIds.any { (requestedId, requestedType) ->
                requestedId == remoteTmdbId && sameContentType(requestedType, row.content_type)
            }
        }
        if (stillPresent.isNotEmpty()) {
            error("Nuvio kept ${stillPresent.size} deleted library item(s)")
        }
    }

    private suspend fun pushProfiles(accessToken: String, userId: String, profileIndex: Int): Int {
        val profileRepo = ServiceLocator.get(context).profiles
        val localProfiles = profileRepo.profilesForNuvioAccount(userId).take(6)
        if (localProfiles.isEmpty()) return 0

        val usedIndexes = localProfiles.mapNotNull {
            profileRepo.nuvioProfileIndex(userId, it.id)
        }.toMutableSet()
        var nextIndex = 1
        val assignedIndexes = mutableMapOf<String, Int>()
        val payload = buildJsonArray {
            localProfiles.forEach { profile ->
                val profileIndex = profileRepo.nuvioProfileIndex(userId, profile.id) ?: run {
                    while (nextIndex in usedIndexes) nextIndex++
                    nextIndex.also { usedIndexes += it; nextIndex++ }
                }
                assignedIndexes[profile.id] = profileIndex
                addJsonObject {
                    put("profile_index", profileIndex)
                    put("name", profile.name)
                    put("avatar_color_hex", "#1E88E5")
                    profile.avatarSeed.takeIf { it.isNotBlank() }?.let { put("avatar_id", it) }
                    profile.avatarUrl.takeIf { it.isNotBlank() }?.let { put("avatar_url", it) }
                }
            }
        }
        rpc(
            "sync_push_profiles",
            buildJsonObject {
                put("p_client_max_profiles", 6)
                put("p_profiles", payload)
                put("p_origin_client_id", syncOriginClientId(userId, profileIndex))
            },
            accessToken,
        ).getOrThrow()
        profileRepo.setNuvioProfileIndexes(userId, assignedIndexes)
        return localProfiles.size
    }

    private fun activeCloudProfileIndex(userId: String, localProfileId: String): Int? {
        val repo = ServiceLocator.get(context).profiles
        return repo.nuvioProfileIndex(userId, localProfileId)
    }

    private suspend fun pullProfiles(
        accessToken: String,
        userId: String,
        preferredLocalProfileId: String,
    ): Int {
        val text = rpc(
            "sync_pull_profiles",
            buildJsonObject {},
            accessToken,
        ).getOrThrow()
        val remoteProfiles = json.decodeFromString(
            ListSerializer(PullProfile.serializer()),
            text,
        ).filter { it.profile_index > 0 && it.name.isNotBlank() }
        val localProfiles = remoteProfiles
            .sortedBy { it.profile_index }
            .map { remote ->
                UserProfile(
                    id = "nuvio-profile-${remote.profile_index}",
                    name = remote.name,
                    avatarUrl = remote.avatar_url
                        ?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                        .orEmpty(),
                    avatarSeed = remote.avatar_id?.takeIf { it.isNotBlank() } ?: remote.name,
                    nuvioProfileIndex = remote.profile_index,
                )
            }
        ServiceLocator.get(context).profiles.mergeNuvioProfiles(
            userId = userId,
            remoteProfiles = localProfiles,
            preferredLocalProfileId = preferredLocalProfileId,
        )
        return localProfiles.size
    }

    internal suspend fun deleteWatchedItems(
        accessToken: String,
        keys: Collection<NuvioWatchedItemDeleteKey>,
        userId: String? = null,
        localProfileId: String? = null,
    ) = withContext(Dispatchers.IO) {
        if (keys.isEmpty()) return@withContext
        val services = ServiceLocator.get(context)
        val syncUserId = userId?.trim()?.takeIf { it.isNotBlank() }
            ?: services.settings.nuvioUserId.first().trim()
        val syncLocalProfileId = localProfileId?.takeIf { it.isNotBlank() }
            ?: services.profiles.currentActiveId()
                ?.takeIf { it.isNotBlank() }
            ?: services.profiles.currentProfiles().firstOrNull()?.id
            ?: "default"
        if (syncUserId.isBlank()) error("No Nuvio account is signed in")
        val profileIndex = activeCloudProfileIndex(syncUserId, syncLocalProfileId)
            ?: error("The selected StreamCloud profile is not linked to a Nuvio profile")
        val payload = buildJsonArray {
            keys.distinct().forEach { key ->
                addJsonObject {
                    put("content_id", key.contentId)
                    key.seasonNumber.takeIf { it > 0 }?.let { put("season", it) }
                    key.episodeNumber.takeIf { it > 0 }?.let { put("episode", it) }
                }
            }
        }
        rpc(
            "sync_delete_watched_items",
            buildJsonObject {
                put("p_keys", payload)
                put("p_profile_id", profileIndex)
                put("p_origin_client_id", syncOriginClientId(syncUserId, profileIndex))
            },
            accessToken,
        ).getOrThrow()
    }

    private suspend fun pushWatchedItems(
        accessToken: String,
        db: LibraryDb,
        profileIndex: Int,
        userId: String,
    ): Int {
        val items = db.watchedMovies().all().first()
            .filter { it.mediaType == "movie" || it.mediaType == "tv" }
        val episodes = db.watchedEpisodes().all()
        val payload = buildJsonArray {
            items.forEach { item ->
                addJsonObject {
                    put("content_id", "tmdb:${item.tmdbId}")
                    put("content_type", if (item.mediaType == "tv") "series" else "movie")
                    put("title", item.title)
                    put("watched_at", normalizeNuvioWatchedAt(item.watchedAt))
                }
            }
            episodes.forEach { item ->
                addJsonObject {
                    put("content_id", "tmdb:${item.tmdbShowId}")
                    put("content_type", "series")
                    put("title", item.showTitle)
                    put("season", item.seasonNumber)
                    put("episode", item.episodeNumber)
                    put("season_number", item.seasonNumber)
                    put("episode_number", item.episodeNumber)
                    put("watched_at", normalizeNuvioWatchedAt(item.watchedAt))
                }
            }
        }
        rpc(
            "sync_push_watched_items",
            buildJsonObject {
                put("p_items", payload)
                put("p_profile_id", profileIndex)
                put("p_origin_client_id", syncOriginClientId(userId, profileIndex))
            },
            accessToken,
        ).getOrThrow()
        return items.size + episodes.size
    }

    private suspend fun pullWatchedItems(
        accessToken: String,
        db: LibraryDb,
        profileIndex: Int,
        pendingDeletes: Collection<NuvioWatchedItemDeleteKey>,
        resolveTmdbId: suspend (String, String) -> Long?,
        onItemPulled: () -> Unit,
    ): Set<NuvioWatchedItemDeleteKey> {
        val watchedDao = db.watchedMovies()
        val stillPresentDeletes = mutableSetOf<NuvioWatchedItemDeleteKey>()
        val pageSize = 200
        var page = 1
        do {
            val text = rpc(
                "sync_pull_watched_items",
                buildJsonObject {
                    put("p_profile_id", profileIndex)
                    put("p_page", page)
                    put("p_page_size", pageSize)
                },
                accessToken,
            ).getOrThrow()
            val items = json.decodeFromString(
                ListSerializer(PullWatchedItem.serializer()),
                text,
            )
            items.forEach { item ->
                val isSeries = isNuvioSeriesType(item.content_type)
                val episodeNumbers = if (isSeries) {
                    nuvioEpisodeNumbers(
                        item.season,
                        item.season_number,
                        item.episode,
                        item.episode_number,
                        item.content_id,
                    )
                } else {
                    NuvioEpisodeNumbers(0, 0)
                }
                val validSeason = episodeNumbers.seasonNumber.takeIf { it > 0 }
                val validEpisode = episodeNumbers.episodeNumber.takeIf { it > 0 }
                val isEpisode = isSeries &&
                    validSeason != null && validEpisode != null
                val normalizedContentId = normaliseNuvioContentId(
                    item.content_id,
                    validSeason,
                    validEpisode,
                ) ?: item.content_id
                val tmdbId = resolveTmdbId(
                    normalizedContentId,
                    if (isSeries) "series" else item.content_type,
                )
                val matchingDeletes = pendingDeletes.filter { delete ->
                    delete.matchesRemote(
                        tmdbId = tmdbId,
                        contentId = item.content_id,
                        seasonNumber = validSeason,
                        episodeNumber = validEpisode,
                    )
                }
                if (matchingDeletes.isNotEmpty()) {
                    stillPresentDeletes += matchingDeletes
                    return@forEach
                }
                if (tmdbId == null) return@forEach
                val watchedAt = normalizeNuvioWatchedAt(
                    item.watched_at.takeIf { it > 0 } ?: System.currentTimeMillis(),
                )

                if (isEpisode) {
                    db.watchedEpisodes().mark(
                        WatchedEpisodeEntity(
                            tmdbShowId = tmdbId,
                            seasonNumber = validSeason!!,
                            episodeNumber = validEpisode!!,
                            showTitle = item.title.ifBlank { "Series" },
                            watchedAt = watchedAt,
                        ),
                    )
                } else {
                    watchedDao.mark(
                        WatchedMovieEntity(
                            tmdbId = tmdbId,
                            title = item.title,
                            posterUrl = null,
                            mediaType = if (isSeries) "tv" else "movie",
                            watchedAt = watchedAt,
                        ),
                    )
                }
                onItemPulled()
            }
            page++
        } while (items.size == pageSize)
        return stillPresentDeletes
    }

    private fun parseTmdbId(contentId: String): Long? {
        return parseNuvioLibraryTmdbId(contentId)
    }

    private suspend fun resolveTmdbIdFromNuvio(
        contentId: String,
        contentType: String,
    ): Long? {
        parseTmdbId(contentId)?.let { return it }

        val externalId = contentId.trim()
            .removePrefix("imdb:")
            .takeIf { it.startsWith("tt", ignoreCase = true) }
            ?: return null
        val apiKey = ServiceLocator.get(context).tmdbApiKey
        if (apiKey.isBlank()) return null

        return runCatching {
            val result = ServiceLocator.get(context).tmdb.find(externalId, apiKey, "imdb_id")
            val isSeries = contentType.equals("series", ignoreCase = true) ||
                contentType.equals("tv", ignoreCase = true)
            if (isSeries) {
                result.tvResults.firstOrNull()?.id ?: result.movieResults.firstOrNull()?.id
            } else {
                result.movieResults.firstOrNull()?.id ?: result.tvResults.firstOrNull()?.id
            }
        }.onFailure {
            Log.w(TAG, "resolve Nuvio content $externalId: ${it.message}")
        }.getOrNull()
    }

    companion object {
        @Volatile private var INSTANCE: NuvioAccountService? = null
        fun get(ctx: Context): NuvioAccountService =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: NuvioAccountService(ctx.applicationContext).also { INSTANCE = it }
            }
    }
}
