package com.streamcloud.app.data.ytmusic

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Resolves the current browser client versions from YouTube's own service workers.
 *
 * InnerTube rejects or changes responses for stale web-client versions. Keep a pinned value only
 * as an offline fallback, and refresh each site's worker version periodically.
 */
internal object YouTubeWebClientVersions {
    internal const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

    private data class CachedVersion(
        val value: String?,
        val expiresAtMs: Long,
        val retryAtMs: Long,
    )

    private const val YOUTUBE = "https://www.youtube.com"
    private const val MUSIC = "https://music.youtube.com"
    private const val CACHE_TTL_MS = 6 * 60 * 60 * 1000L
    private const val RETRY_TTL_MS = 10 * 60 * 1000L
    private const val FETCH_TIMEOUT_MS = 6_000L

    private val lock = Mutex()
    private val versions = mutableMapOf<String, CachedVersion>()
    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    suspend fun youtube(): String =
        resolve(
            url = "$YOUTUBE/sw.js",
            clientName = "WEB",
            fallback = "2.20261203.03.00",
        )

    suspend fun music(): String =
        resolve(
            url = "$MUSIC/sw.js",
            clientName = "WEB_REMIX",
            fallback = "1.20261130.07.00",
        )

    private suspend fun resolve(
        url: String,
        clientName: String,
        fallback: String,
    ): String = lock.withLock {
        val now = System.currentTimeMillis()
        val cached = versions[url]
        if (cached != null && now < cached.expiresAtMs) {
            cached.value?.let { return@withLock it }
        }
        if (cached != null && now < cached.retryAtMs) {
            return@withLock cached.value ?: fallback
        }

        val worker = withTimeoutOrNull(FETCH_TIMEOUT_MS) {
            try {
                fetch(url)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
        val fresh = worker?.let { parseServiceWorker(it, clientName) }
        val next = System.currentTimeMillis()
        if (fresh != null) {
            versions[url] = CachedVersion(
                value = fresh,
                expiresAtMs = next + CACHE_TTL_MS,
                retryAtMs = next + CACHE_TTL_MS,
            )
            fresh
        } else {
            versions[url] = CachedVersion(
                value = cached?.value,
                expiresAtMs = next,
                retryAtMs = next + RETRY_TTL_MS,
            )
            cached?.value ?: fallback
        }
    }

    private suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", WEB_USER_AGENT)
            .header("Accept", "application/javascript,text/javascript,*/*;q=0.8")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("YouTube service worker returned HTTP ${response.code}")
            response.body?.string().orEmpty()
        }
    }

    internal fun parseServiceWorker(
        body: String,
        expectedClientName: String,
    ): String? {
        val servedClientName = CLIENT_NAME_PATTERN.find(body)?.groupValues?.getOrNull(1)
        if (servedClientName != null && servedClientName != expectedClientName) return null
        return VERSION_PATTERNS.firstNotNullOfOrNull { pattern ->
            pattern.find(body)?.groupValues?.getOrNull(1)
        }?.takeIf { it.matches(Regex("[0-9.]+")) }
    }

    private val CLIENT_NAME_PATTERN = Regex("""INNERTUBE_CLIENT_NAME":"([A-Z_]+)"""")
    private val VERSION_PATTERNS = listOf(
        Regex("""INNERTUBE_CONTEXT_CLIENT_VERSION":"([0-9.]+)"""),
        Regex("""innertube_context_client_version":"([0-9.]+)"""),
        Regex("""client\.version=([0-9.]+)"""),
    )
}
