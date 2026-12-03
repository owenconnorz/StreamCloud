package com.streamcloud.app.data.ytmusic

import android.util.Log
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

data class YouTubeComment(
    val id: String,
    val author: String,
    val avatar: String?,
    val text: String,
    val publishedLabel: String,
    val likeLabel: String,
)

data class YouTubeCommentsPage(
    val comments: List<YouTubeComment> = emptyList(),
    val countLabel: String = "",
    val continuation: String? = null,
    val failureReason: String? = null,
)

/**
 * Loads public comments from YouTube's watch-page continuation API. The optional saved session
 * cookie is only sent to YouTube and is never logged or persisted by this repository.
 */
object YouTubeCommentsRepository {
    private const val TAG = "YouTubeComments"
    private const val ORIGIN = "https://www.youtube.com"
    private const val CLIENT_VERSION = "2.20260213.00.00"
    private const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .build()

    suspend fun load(
        videoId: String,
        cookie: String,
        continuation: String? = null,
    ): YouTubeCommentsPage = withContext(Dispatchers.IO) {
        if (!videoId.matches(Regex("[A-Za-z0-9_-]{11}"))) {
            return@withContext YouTubeCommentsPage(failureReason = "This YouTube video ID is invalid.")
        }
        try {
            val body = buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB")
                        put("clientVersion", CLIENT_VERSION)
                        put("hl", "en")
                        put("gl", "GB")
                        put("originalUrl", "$ORIGIN/watch?v=$videoId")
                        put("platform", "DESKTOP")
                    }
                    putJsonObject("user") { put("lockedSafetyMode", false) }
                }
                if (continuation.isNullOrBlank()) put("videoId", videoId)
                else put("continuation", continuation)
            }
            val request = Request.Builder()
                .url("$ORIGIN/youtubei/v1/next?prettyPrint=false")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .header("User-Agent", WEB_USER_AGENT)
                .header("Origin", ORIGIN)
                .header("X-Origin", ORIGIN)
                .header("Referer", "$ORIGIN/watch?v=$videoId")
                .header("X-YouTube-Client-Name", "1")
                .header("X-YouTube-Client-Version", CLIENT_VERSION)
                .apply {
                    if (cookie.isNotBlank()) {
                        header("Cookie", cookie)
                        YtMusicAuth.sapisidHashHeader(cookie, ORIGIN)
                            ?.let { header("Authorization", it) }
                    }
                }
                .build()

            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "YouTube comments returned HTTP ${response.code}")
                    YouTubeCommentsPage(
                        failureReason = "YouTube comments couldn't be loaded (HTTP ${response.code}).",
                    )
                } else {
                    val content = response.body?.string().orEmpty()
                    val parsed = json.parseToJsonElement(content) as? JsonObject
                    if (parsed == null) {
                        YouTubeCommentsPage(failureReason = "YouTube returned unreadable comments.")
                    } else {
                        parsePage(parsed)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            YouTubeCommentsPage(
                failureReason = error.message
                    ?.takeIf(String::isNotBlank)
                    ?: "YouTube comments couldn't be loaded. Check your connection and retry.",
            )
        }
    }

    internal fun parsePage(response: JsonObject): YouTubeCommentsPage {
        val count = (response.findFirst("commentsHeaderRenderer") as? JsonObject)
            ?.get("countText")
            .text()
            .orEmpty()

        val comments = buildList {
            response.walkObjects { node ->
                val thread = node["commentThreadRenderer"] as? JsonObject
                if (thread != null) {
                    val renderer = thread["comment"]
                        ?.findFirst("commentRenderer") as? JsonObject
                    renderer?.toComment()?.let(::add)
                }
                val modern = node["commentViewModel"] as? JsonObject
                modern?.toModernComment()?.let(::add)
            }
        }.distinctBy(YouTubeComment::id)

        val continuation = (response.findFirst("continuationCommand") as? JsonObject)
            ?.get("token")
            .text()
        return YouTubeCommentsPage(
            comments = comments,
            countLabel = count,
            continuation = continuation,
            failureReason = if (comments.isEmpty() && continuation == null) {
                "YouTube didn't return any comments for this video."
            } else {
                null
            },
        )
    }

    private fun JsonObject.toComment(): YouTubeComment? {
        val id = this["commentId"].text()?.takeIf(String::isNotBlank) ?: return null
        val text = this["contentText"].text()?.takeIf(String::isNotBlank) ?: return null
        return YouTubeComment(
            id = id,
            author = this["authorText"].text().orEmpty().ifBlank { "YouTube user" },
            avatar = this["authorThumbnail"].bestThumbnail(),
            text = text,
            publishedLabel = this["publishedTimeText"].text().orEmpty(),
            likeLabel = this["voteCount"].text().orEmpty(),
        )
    }

    private fun JsonObject.toModernComment(): YouTubeComment? {
        val id = this["commentId"].text()
            ?: this["commentKey"].text()
            ?: return null
        val text = this["contentText"].text()?.takeIf(String::isNotBlank) ?: return null
        return YouTubeComment(
            id = id,
            author = this["authorText"].text().orEmpty().ifBlank { "YouTube user" },
            avatar = this["authorThumbnail"].bestThumbnail()
                ?: this["authorAvatar"].bestThumbnail(),
            text = text,
            publishedLabel = this["publishedTimeText"].text().orEmpty(),
            likeLabel = this["voteCount"].text().orEmpty(),
        )
    }

    private fun JsonObject.findFirst(name: String): JsonElement? {
        this[name]?.let { return it }
        values.forEach { child ->
            when (child) {
                is JsonObject -> child.findFirst(name)?.let { return it }
                is JsonArray -> child.forEach { item ->
                    (item as? JsonObject)?.findFirst(name)?.let { return it }
                }
                else -> Unit
            }
        }
        return null
    }

    private fun JsonElement.walkObjects(visitor: (JsonObject) -> Unit) {
        when (this) {
            is JsonObject -> {
                visitor(this)
                values.forEach { it.walkObjects(visitor) }
            }
            is JsonArray -> forEach { it.walkObjects(visitor) }
            else -> Unit
        }
    }

    private fun JsonElement?.text(): String? {
        if (this == null) return null
        if (this is JsonPrimitive) return contentOrNull
        val obj = this as? JsonObject ?: return null
        obj["simpleText"]?.jsonPrimitive?.contentOrNull?.let { return it }
        obj["content"]?.jsonPrimitive?.contentOrNull?.let { return it }
        val runs = obj["runs"] as? JsonArray ?: return null
        return runs.mapNotNull { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull }
            .joinToString("")
            .takeIf(String::isNotBlank)
    }

    private fun JsonElement?.bestThumbnail(): String? {
        val obj = this as? JsonObject ?: return null
        val thumbnails = ((obj["thumbnails"] as? JsonArray)
            ?: ((obj["sources"] as? JsonArray)))
            ?: return obj.findFirst("url")?.jsonPrimitive?.contentOrNull
        return thumbnails.mapNotNull { (it as? JsonObject)?.get("url")?.jsonPrimitive?.contentOrNull }
            .lastOrNull()
    }
}
