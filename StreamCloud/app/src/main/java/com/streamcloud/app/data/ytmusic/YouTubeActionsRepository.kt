package com.streamcloud.app.data.ytmusic

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

enum class YouTubeVideoRating {
    Like,
    Dislike,
    None,
}

data class YouTubeActionResult(
    val success: Boolean,
    val message: String? = null,
)

/**
 * Signed-in YouTube actions implemented against the same InnerTube request surface used by the
 * YouTube app. The session cookie is sent only to youtube.com and is never written to logs.
 */
object YouTubeActionsRepository {
    private const val ORIGIN = "https://www.youtube.com"
    private const val VIDEO_ID_PATTERN = "[A-Za-z0-9_-]{11}"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .build()

    suspend fun rateVideo(
        cookie: String,
        videoId: String,
        rating: YouTubeVideoRating,
    ): YouTubeActionResult {
        if (!videoId.matches(Regex(VIDEO_ID_PATTERN))) {
            return YouTubeActionResult(false, "This YouTube video ID is invalid.")
        }
        val endpoint = when (rating) {
            YouTubeVideoRating.Like -> "like/like"
            YouTubeVideoRating.Dislike -> "like/dislike"
            YouTubeVideoRating.None -> "like/removelike"
        }
        return mutate(cookie, endpoint) {
            putJsonObject("target") { put("videoId", videoId) }
        }
    }

    suspend fun removeVideoRating(
        cookie: String,
        videoId: String,
        previousRating: YouTubeVideoRating,
    ): YouTubeActionResult {
        if (!videoId.matches(Regex(VIDEO_ID_PATTERN))) {
            return YouTubeActionResult(false, "This YouTube video ID is invalid.")
        }
        val endpoint = when (previousRating) {
            YouTubeVideoRating.Dislike -> "like/removedislike"
            else -> "like/removelike"
        }
        return mutate(cookie, endpoint) {
            putJsonObject("target") { put("videoId", videoId) }
        }
    }

    suspend fun subscribe(
        cookie: String,
        channelId: String,
        subscribed: Boolean,
    ): YouTubeActionResult {
        if (channelId.isBlank()) return YouTubeActionResult(false, "This YouTube channel is unavailable.")
        return mutate(cookie, if (subscribed) "subscription/subscribe" else "subscription/unsubscribe") {
            putJsonArray("channelIds") { add(JsonPrimitive(channelId)) }
        }
    }

    suspend fun isSubscribed(cookie: String, channelId: String): Boolean? = withContext(Dispatchers.IO) {
        if (cookie.isBlank() || !channelId.startsWith("UC") || channelId.length <= 2) {
            return@withContext null
        }
        try {
            val clientVersion = YouTubeWebClientVersions.youtube()
            val visitorData = YtPlayerUtils.visitorDataForWebRequests()
            val payload = buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB")
                        put("clientVersion", clientVersion)
                        put("hl", "en")
                        put("gl", "GB")
                        put("originalUrl", "$ORIGIN/")
                        put("platform", "DESKTOP")
                        visitorData?.takeIf(String::isNotBlank)?.let { put("visitorData", it) }
                    }
                    putJsonObject("user") { put("lockedSafetyMode", false) }
                }
                putJsonArray("channelIds") { add(JsonPrimitive(channelId)) }
            }
            val request = Request.Builder()
                .url("$ORIGIN/youtubei/v1/subscription/get_channel_status?prettyPrint=false")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .header("User-Agent", YouTubeWebClientVersions.WEB_USER_AGENT)
                .header("Origin", ORIGIN)
                .header("X-Origin", ORIGIN)
                .header("Referer", "$ORIGIN/")
                .header("X-YouTube-Client-Name", "1")
                .header("X-YouTube-Client-Version", clientVersion)
                .header("X-Goog-AuthUser", "0")
                .apply {
                    visitorData?.takeIf(String::isNotBlank)
                        ?.let { header("X-Goog-Visitor-Id", it) }
                }
                .header("Cookie", cookie)
                .apply {
                    YtMusicAuth.sapisidHashHeader(cookie, ORIGIN)
                        ?.let { header("Authorization", it) }
                }
                .build()

            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val responseJson = response.body?.string().orEmpty()
                    .takeIf(String::isNotBlank)
                    ?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
                    ?: return@withContext null
                parseSubscriptionState(responseJson, channelId)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseSubscriptionState(response: JsonObject, channelId: String): Boolean? {
        val statuses = response["status"] as? JsonArray ?: return null
        val statusObjects = statuses.mapNotNull { it as? JsonObject }
        val matchingStatus = statusObjects
            .firstOrNull { status ->
                status["channelId"]?.jsonPrimitive?.contentOrNull == channelId
            }
            ?: statusObjects.singleOrNull()?.takeIf { it["channelId"] == null }
            ?: return null
        return matchingStatus["subscribed"]?.jsonPrimitive?.booleanOrNull
            ?: matchingStatus["subscriptionState"]?.jsonPrimitive?.contentOrNull
                ?.equals("SUBSCRIBED", ignoreCase = true)
    }

    suspend fun saveToWatchLater(cookie: String, videoId: String): YouTubeActionResult =
        editWatchLater(cookie, videoId, add = true)

    suspend fun removeFromWatchLater(cookie: String, videoId: String): YouTubeActionResult =
        editWatchLater(cookie, videoId, add = false)

    suspend fun performAction(
        cookie: String,
        endpoint: String,
        params: String,
    ): YouTubeActionResult {
        if (params.isBlank() || !endpoint.matches(Regex("[A-Za-z0-9_/-]{1,120}"))) {
            return YouTubeActionResult(false, "YouTube did not provide a valid action.")
        }
        return mutate(cookie, endpoint) {
            put("params", params)
        }
    }

    suspend fun performCommentAction(
        cookie: String,
        actionParams: String,
    ): YouTubeActionResult {
        if (actionParams.isBlank()) {
            return YouTubeActionResult(false, "YouTube did not provide a valid comment action.")
        }
        return mutate(cookie, "comment/perform_comment_action") {
            putJsonArray("actions") {
                add(JsonPrimitive(actionParams))
            }
        }
    }

    private suspend fun editWatchLater(
        cookie: String,
        videoId: String,
        add: Boolean,
    ): YouTubeActionResult {
        if (!videoId.matches(Regex(VIDEO_ID_PATTERN))) {
            return YouTubeActionResult(false, "This YouTube video ID is invalid.")
        }
        return mutate(cookie, "playlist/edit") {
            put("playlistId", "WL")
            putJsonArray("actions") {
                add(buildJsonObject {
                    put("action", if (add) "ACTION_ADD_VIDEO" else "ACTION_REMOVE_VIDEO_BY_VIDEO_ID")
                    put(if (add) "addedVideoId" else "removedVideoId", videoId)
                })
            }
        }
    }

    private suspend fun mutate(
        cookie: String,
        endpoint: String,
        body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit,
    ): YouTubeActionResult = withContext(Dispatchers.IO) {
        if (cookie.isBlank()) {
            return@withContext YouTubeActionResult(false, "Sign in to your YouTube account to do this.")
        }
        try {
            val clientVersion = YouTubeWebClientVersions.youtube()
            val visitorData = YtPlayerUtils.visitorDataForWebRequests()
            val payload = buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB")
                        put("clientVersion", clientVersion)
                        put("hl", "en")
                        put("gl", "GB")
                        put("originalUrl", "$ORIGIN/")
                        put("platform", "DESKTOP")
                        visitorData?.takeIf(String::isNotBlank)?.let { put("visitorData", it) }
                    }
                    putJsonObject("user") { put("lockedSafetyMode", false) }
                }
                body()
            }
            val request = Request.Builder()
                .url("$ORIGIN/youtubei/v1/$endpoint?prettyPrint=false")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .header("User-Agent", YouTubeWebClientVersions.WEB_USER_AGENT)
                .header("Origin", ORIGIN)
                .header("X-Origin", ORIGIN)
                .header("Referer", "$ORIGIN/")
                .header("X-YouTube-Client-Name", "1")
                .header("X-YouTube-Client-Version", clientVersion)
                .header("X-Goog-AuthUser", "0")
                .apply {
                    visitorData?.takeIf(String::isNotBlank)
                        ?.let { header("X-Goog-Visitor-Id", it) }
                }
                .header("Cookie", cookie)
                .apply {
                    YtMusicAuth.sapisidHashHeader(cookie, ORIGIN)
                        ?.let { header("Authorization", it) }
                }
                .build()

            http.newCall(request).execute().use { response ->
                val responseText = response.body?.string().orEmpty()
                val parsed = responseText.takeIf(String::isNotBlank)
                    ?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
                val serverMessage = parsed?.let(::actionErrorMessage)
                when {
                    !response.isSuccessful -> YouTubeActionResult(
                        false,
                        serverMessage ?: "YouTube rejected the action (HTTP ${response.code}).",
                    )
                    serverMessage != null -> YouTubeActionResult(false, serverMessage)
                    else -> YouTubeActionResult(true)
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            YouTubeActionResult(
                false,
                error.message?.takeIf(String::isNotBlank) ?: "YouTube couldn't complete this action.",
            )
        }
    }

    private fun actionErrorMessage(response: JsonObject): String? {
        val error = response["error"]?.jsonObject
        val message = error?.get("message")?.jsonPrimitive?.contentOrNull
            ?.takeIf(String::isNotBlank)
        if (message != null) return message
        val status = (response["actionResult"] as? JsonObject)
            ?.get("status")?.jsonPrimitive?.contentOrNull
        return status?.takeIf {
            it.contains("FAIL", ignoreCase = true) ||
                it.contains("ERROR", ignoreCase = true) ||
                it.contains("REJECT", ignoreCase = true)
        }?.let { "YouTube couldn't complete this action." }
    }

    internal fun endpointForRating(rating: YouTubeVideoRating): String = when (rating) {
        YouTubeVideoRating.Like -> "like/like"
        YouTubeVideoRating.Dislike -> "like/dislike"
        YouTubeVideoRating.None -> "like/removelike"
    }
}
