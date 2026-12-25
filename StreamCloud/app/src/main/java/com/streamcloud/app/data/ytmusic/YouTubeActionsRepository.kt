package com.streamcloud.app.data.ytmusic

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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
    private const val TAG = "YouTubeActions"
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
        // A match in the signed-in feed proves this account follows the channel. Absence is not
        // treated as unsubscribed because this check only reads the first feed page.
        if (YouTubeHomeRepository.signedInSubscriptionsContainChannel(cookie, channelId) == true) {
            return@withContext true
        }
        val apiStatus = try {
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
                .header("X-Goog-AuthUser", YtMusicAuth.authUserIndex.toString())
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
                if (!response.isSuccessful) {
                    Log.w(TAG, "YouTube subscription status returned HTTP ${response.code}")
                    return@use null
                }
                val responseText = response.body?.string().orEmpty()
                val responseJson = responseText
                    .takeIf(String::isNotBlank)
                    ?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
                responseJson?.let { parseSubscriptionState(it, channelId) }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "YouTube subscription status request failed: ${error.message}")
            null
        }
        apiStatus ?: subscriptionStateFromChannelPage(cookie, channelId)
    }

    internal fun parseSubscriptionState(response: JsonObject, channelId: String): Boolean? {
        fun stateFor(status: JsonObject): Boolean? =
            status["subscribed"]?.jsonPrimitive?.booleanOrNull
                ?: status["isSubscribed"]?.jsonPrimitive?.booleanOrNull
                ?: status["subscriptionState"]?.jsonPrimitive?.contentOrNull?.let {
                    when {
                        it.equals("SUBSCRIBED", ignoreCase = true) -> true
                        it.equals("UNSUBSCRIBED", ignoreCase = true) -> false
                        else -> null
                    }
                }

        val statusObjects = buildList {
            response.walkObjects { node ->
                if (stateFor(node) != null) add(node)
            }
        }
        statusObjects.firstOrNull {
            it["channelId"]?.jsonPrimitive?.contentOrNull == channelId
        }?.let { return stateFor(it) }

        val topLevelStatuses = sequenceOf("status", "statuses", "channelStatus")
            .flatMap { key ->
                when (val value = response[key]) {
                    is JsonArray -> value.mapNotNull { it as? JsonObject }.asSequence()
                    is JsonObject -> sequenceOf(value)
                    else -> emptySequence()
                }
            }.toList()
        return topLevelStatuses.singleOrNull()
            ?.takeIf { it["channelId"] == null }
            ?.let(::stateFor)
    }

    private suspend fun subscriptionStateFromChannelPage(
        cookie: String,
        channelId: String,
    ): Boolean? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$ORIGIN/channel/$channelId")
                .header("User-Agent", YouTubeWebClientVersions.WEB_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml")
                .header("Accept-Language", "en-GB,en;q=0.9")
                .header("Referer", "$ORIGIN/")
                .header("Cookie", cookie)
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "YouTube channel page fallback returned HTTP ${response.code}")
                    return@use null
                }
                val initialData = YouTubeHomeRepository.extractInitialData(
                    response.body?.string().orEmpty(),
                ) ?: return@use null
                parseSubscriptionPageState(initialData, channelId)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "YouTube channel page fallback failed: ${error.message}")
            null
        }
    }

    internal fun parseSubscriptionPageState(
        response: JsonObject,
        channelId: String,
    ): Boolean? {
        val buttons = buildList {
            response.walkObjects { node ->
                node["subscribeButtonRenderer"]?.let { add(it as? JsonObject ?: return@walkObjects) }
                node["subscribeButtonViewModel"]?.let { add(it as? JsonObject ?: return@walkObjects) }
            }
        }
        if (buttons.isEmpty()) return null

        fun JsonObject.referencesChannel(): Boolean {
            var matches = false
            walkObjects { node ->
                if (node["channelId"]?.jsonPrimitive?.contentOrNull == channelId) {
                    matches = true
                }
                if (node["browseId"]?.jsonPrimitive?.contentOrNull == channelId) {
                    matches = true
                }
                val ids = node["channelIds"] as? JsonArray
                if (ids?.any { it.jsonPrimitive.contentOrNull == channelId } == true) {
                    matches = true
                }
            }
            return matches
        }

        val matching = buttons.filter { it.referencesChannel() }
        val button = matching.singleOrNull()
            ?: buttons.singleOrNull()?.takeIf { matching.isEmpty() }
            ?: return null
        fun JsonObject.explicitSubscriptionState(): Boolean? =
            this["subscribed"]?.jsonPrimitive?.booleanOrNull
                ?: this["isSubscribed"]?.jsonPrimitive?.booleanOrNull
                ?: sequenceOf("subscriptionState", "state")
                    .mapNotNull { key -> this[key]?.jsonPrimitive?.contentOrNull }
                    .firstNotNullOfOrNull { value ->
                        when {
                            value.equals("SUBSCRIBED", ignoreCase = true) -> true
                            value.equals("UNSUBSCRIBED", ignoreCase = true) -> false
                            else -> null
                        }
                    }

        var explicitState: Boolean? = null
        button.walkObjects { node ->
            if (explicitState == null) explicitState = node.explicitSubscriptionState()
        }
        if (explicitState != null) return explicitState

        var hasSubscribeEndpoint = false
        var hasUnsubscribeEndpoint = false
        val labels = mutableListOf<String>()
        button.walkObjects { node ->
            hasSubscribeEndpoint = hasSubscribeEndpoint || node.containsKey("subscribeEndpoint")
            hasUnsubscribeEndpoint = hasUnsubscribeEndpoint || node.containsKey("unsubscribeEndpoint")
            sequenceOf(
                "buttonText",
                "subscribeButtonText",
                "subscribedButtonText",
                "title",
                "accessibilityText",
            ).mapNotNull { key -> node[key]?.let(::textValue) }
                .forEach(labels::add)
        }
        if (hasUnsubscribeEndpoint xor hasSubscribeEndpoint) return hasUnsubscribeEndpoint

        val label = labels.firstOrNull { it.isNotBlank() }?.trim()?.lowercase()
        return when {
            label == null -> null
            label.contains("unsubscribe") || label.contains("subscribed") -> true
            label == "subscribe" || label.startsWith("subscribe ") -> false
            else -> null
        }
    }

    private fun JsonObject.walkObjects(visitor: (JsonObject) -> Unit) {
        visitor(this)
        values.forEach { child ->
            when (child) {
                is JsonObject -> child.walkObjects(visitor)
                is JsonArray -> child.forEach { (it as? JsonObject)?.walkObjects(visitor) }
                else -> Unit
            }
        }
    }

    private fun textValue(element: JsonElement): String? {
        if (element is JsonPrimitive) return element.contentOrNull
        val objectValue = element as? JsonObject ?: return null
        objectValue["simpleText"]?.jsonPrimitive?.contentOrNull?.let { return it }
        val runs = objectValue["runs"] as? JsonArray ?: return null
        return runs.mapNotNull { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull }
            .joinToString("")
            .takeIf(String::isNotBlank)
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
                .header("X-Goog-AuthUser", YtMusicAuth.authUserIndex.toString())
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
