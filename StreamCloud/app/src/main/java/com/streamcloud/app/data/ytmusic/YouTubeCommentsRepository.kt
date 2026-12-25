package com.streamcloud.app.data.ytmusic

import android.util.Log
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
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
    val likeActionParams: String? = null,
    val unlikeActionParams: String? = null,
    val replyParams: String? = null,
    val isLiked: Boolean = false,
)

data class YouTubeCommentsPage(
    val comments: List<YouTubeComment> = emptyList(),
    val countLabel: String = "",
    val continuation: String? = null,
    val createCommentParams: String? = null,
    val visitorData: String? = null,
    val failureReason: String? = null,
)

/**
 * Loads public comments from YouTube's watch-page continuation API. The optional saved session
 * cookie is only sent to YouTube and is never logged or persisted by this repository.
 */
object YouTubeCommentsRepository {
    private const val TAG = "YouTubeComments"
    private const val ORIGIN = "https://www.youtube.com"
    private const val VIDEO_COMMENTS_SECTION = "comment-item-section"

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
        visitorData: String? = null,
    ): YouTubeCommentsPage = withContext(Dispatchers.IO) {
        if (!videoId.matches(Regex("[A-Za-z0-9_-]{11}"))) {
            return@withContext YouTubeCommentsPage(failureReason = "This YouTube video ID is invalid.")
        }
        try {
            if (continuation.isNullOrBlank()) {
                return@withContext loadInitialPage(videoId, cookie)
            }
            loadNextPage(videoId, cookie, continuation, visitorData)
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

    private suspend fun loadInitialPage(videoId: String, cookie: String): YouTubeCommentsPage {
        val apiSeed = loadNextPage(
            videoId,
            cookie,
            continuation = null,
            visitorData = null,
        )
        if (apiSeed.comments.isNotEmpty()) return apiSeed

        // Match YouTube's watch flow: fetch the watch response, take the comment-section token,
        // then load that continuation. The HTML token is only a recovery path when that request
        // does not yield comments.
        val apiPage = apiSeed.continuation?.let {
            loadNextPage(videoId, cookie, it, apiSeed.visitorData)
        }
        if (apiPage?.comments?.isNotEmpty() == true) {
            return apiPage.copy(
                countLabel = apiPage.countLabel.ifBlank { apiSeed.countLabel },
                createCommentParams = apiPage.createCommentParams ?: apiSeed.createCommentParams,
            )
        }

        val htmlSeed = loadInitialFromHtml(videoId, cookie, apiSeed.visitorData)
        if (htmlSeed.comments.isNotEmpty()) return htmlSeed
        val htmlPage = htmlSeed.continuation
            ?.takeIf { it != apiSeed.continuation }
            ?.let { loadNextPage(videoId, cookie, it, htmlSeed.visitorData ?: apiSeed.visitorData) }
        if (htmlPage?.comments?.isNotEmpty() == true) {
            return htmlPage.copy(
                countLabel = htmlPage.countLabel.ifBlank { htmlSeed.countLabel.ifBlank { apiSeed.countLabel } },
                createCommentParams = htmlPage.createCommentParams
                    ?: htmlSeed.createCommentParams
                    ?: apiSeed.createCommentParams,
            )
        }

        val loaded = htmlPage ?: apiPage ?: apiSeed
        return loaded.copy(
            countLabel = loaded.countLabel.ifBlank {
                htmlSeed.countLabel.ifBlank { apiSeed.countLabel }
            },
            createCommentParams = loaded.createCommentParams
                ?: htmlSeed.createCommentParams
                ?: apiSeed.createCommentParams,
            visitorData = loaded.visitorData ?: htmlSeed.visitorData ?: apiSeed.visitorData,
            failureReason = if (loaded.comments.isEmpty()) {
                sequenceOf(
                    loaded.failureReason,
                    htmlPage?.failureReason,
                    htmlSeed.failureReason,
                    apiPage?.failureReason,
                    apiSeed.failureReason,
                ).filterNotNull().firstOrNull {
                    it != "YouTube didn't expose comments for this video. They may be disabled or unavailable."
                } ?: "YouTube returned no readable comments. Retry, or check this video in YouTube."
            } else {
                null
            },
        )
    }

    private fun loadInitialFromHtml(
        videoId: String,
        cookie: String,
        visitorData: String?,
    ): YouTubeCommentsPage {
        val request = Request.Builder()
            .url("$ORIGIN/watch?v=$videoId")
            .header("User-Agent", YouTubeWebClientVersions.WEB_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "en-GB,en;q=0.9")
            .header("Referer", "$ORIGIN/")
            .header("X-Goog-AuthUser", YtMusicAuth.authUserIndex.toString())
            .apply { if (cookie.isNotBlank()) header("Cookie", cookie) }
            .build()

        val initialData = http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                return YouTubeCommentsPage(
                    failureReason = "YouTube's watch page couldn't be loaded (HTTP ${response.code}).",
                )
            }
            val html = response.body?.string().orEmpty()
            extractInitialData(html)
                ?: return YouTubeCommentsPage(
                    failureReason = "YouTube didn't provide a comments feed for this video.",
                )
        }
        val pageSeed = parsePage(initialData)
        val responseVisitorData = (initialData["responseContext"] as? JsonObject)
            ?.get("visitorData")?.jsonPrimitive?.contentOrNull
        val commentContinuation = findCommentsContinuation(initialData)
        return pageSeed.copy(
            continuation = commentContinuation,
            visitorData = responseVisitorData ?: visitorData,
            failureReason = if (pageSeed.comments.isEmpty() && commentContinuation == null) {
                pageSeed.failureReason
                    ?: "YouTube didn't expose comments for this video. They may be disabled or unavailable."
            } else {
                null
            },
        )
    }

    private suspend fun loadNextPage(
        videoId: String,
        cookie: String,
        continuation: String?,
        visitorData: String?,
    ): YouTubeCommentsPage {
        val clientVersion = YouTubeWebClientVersions.youtube()
        val requestVisitorData = visitorData?.takeIf(String::isNotBlank)
            ?: YtPlayerUtils.visitorDataForWebRequests()
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB")
                    put("clientVersion", clientVersion)
                    put("hl", "en")
                    put("gl", "GB")
                    put("originalUrl", "$ORIGIN/watch?v=$videoId")
                    put("platform", "DESKTOP")
                    put("clientScreen", "WATCH")
                    requestVisitorData?.let { put("visitorData", it) }
                }
                putJsonObject("user") { put("lockedSafetyMode", false) }
            }
            if (continuation.isNullOrBlank()) {
                put("videoId", videoId)
            } else {
                put("continuation", continuation)
            }
        }
        val request = Request.Builder()
            .url("$ORIGIN/youtubei/v1/next?prettyPrint=false")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .header("User-Agent", YouTubeWebClientVersions.WEB_USER_AGENT)
            .header("Accept-Language", "en-GB,en;q=0.9")
            .header("Origin", ORIGIN)
            .header("X-Origin", ORIGIN)
            .header("Referer", "$ORIGIN/watch?v=$videoId")
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", clientVersion)
            .header("X-Goog-Api-Format-Version", "1")
            .header("X-Goog-AuthUser", YtMusicAuth.authUserIndex.toString())
            .apply {
                requestVisitorData
                    ?.let { header("X-Goog-Visitor-Id", it) }
            }
            .apply {
                if (cookie.isNotBlank()) {
                    header("Cookie", cookie)
                    YtMusicAuth.sapisidHashHeader(cookie, ORIGIN)
                        ?.let { header("Authorization", it) }
                }
            }
            .build()

        return http.newCall(request).execute().use { response ->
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
                    val page = parsePage(parsed)
                    val commentContinuation = if (continuation.isNullOrBlank()) {
                        findVideoCommentsContinuation(parsed) ?: findCommentsContinuation(parsed)
                    } else {
                        findCommentsContinuation(parsed) ?: page.continuation
                    }
                    page.copy(
                        continuation = commentContinuation,
                        visitorData = page.visitorData ?: requestVisitorData,
                        failureReason = if (page.comments.isEmpty() && commentContinuation == null) {
                            page.failureReason
                                ?: "YouTube didn't expose comments for this video. They may be disabled or unavailable."
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    internal fun extractInitialData(html: String): JsonObject? {
        val scriptData = Jsoup.parse(html)
            .select("script")
            .firstNotNullOfOrNull { script ->
                extractAssignedJson(script.data(), "ytInitialData")
                    ?: extractAssignedJson(script.html(), "ytInitialData")
            }
        if (scriptData != null) {
            return runCatching { json.parseToJsonElement(scriptData) as? JsonObject }.getOrNull()
        }
        return extractAssignedJson(html, "ytInitialData")
            ?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
    }

    private fun extractAssignedJson(source: String, variable: String): String? {
        val marker = Regex("""(?:var\s+)?${Regex.escape(variable)}\s*=\s*""")
            .find(source) ?: return null
        val start = source.indexOf('{', marker.range.last + 1)
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (index in start until source.length) {
            val char = source[index]
            if (inString) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
            } else {
                when (char) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return source.substring(start, index + 1)
                    }
                }
            }
        }
        return null
    }

    internal fun findCommentsContinuation(response: JsonObject): String? {
        val panels = response.findAll("engagementPanelSectionListRenderer")
            .mapNotNull { it as? JsonObject }
        val commentsPanel = panels.firstOrNull {
            it["panelIdentifier"].text()?.contains("comment", ignoreCase = true) == true
        }
        return commentsPanel?.let { (it as JsonElement).findContinuationToken() }
    }

    internal fun findVideoCommentsContinuation(response: JsonObject): String? {
        val twoColumn = ((response["contents"] as? JsonObject)
            ?.get("twoColumnWatchNextResults") as? JsonObject)
        val results = (twoColumn?.get("results") as? JsonObject)
            ?.get("results") as? JsonObject
        val items = results?.get("contents") as? JsonArray ?: return null
        val commentsSection = items
            .mapNotNull { (it as? JsonObject)?.get("itemSectionRenderer") as? JsonObject }
            .firstOrNull {
                it["sectionIdentifier"]?.jsonPrimitive?.contentOrNull == VIDEO_COMMENTS_SECTION
            }
        val sectionItems = commentsSection?.get("contents") as? JsonArray ?: return null
        return sectionItems.firstNotNullOfOrNull { (it as? JsonObject)?.findContinuationToken() }
    }

    suspend fun createComment(
        videoId: String,
        cookie: String,
        text: String,
        createParams: String? = null,
    ): YouTubeActionResult {
        val cleanText = text.trim()
        if (!videoId.matches(Regex("[A-Za-z0-9_-]{11}"))) {
            return YouTubeActionResult(false, "This YouTube video ID is invalid.")
        }
        if (cleanText.isEmpty()) return YouTubeActionResult(false, "Write a comment before sending it.")
        return mutate(cookie, "comment/create_comment") {
            put("createCommentParams", createParams ?: createCommentParams(videoId))
            put("commentText", cleanText)
        }
    }

    suspend fun replyToComment(
        videoId: String,
        parentCommentId: String,
        cookie: String,
        text: String,
        replyParams: String? = null,
    ): YouTubeActionResult {
        val cleanText = text.trim()
        if (!videoId.matches(Regex("[A-Za-z0-9_-]{11}")) || parentCommentId.isBlank()) {
            return YouTubeActionResult(false, "This YouTube comment is unavailable.")
        }
        if (cleanText.isEmpty()) return YouTubeActionResult(false, "Write a reply before sending it.")
        return mutate(cookie, "comment/create_comment_reply") {
            put("createReplyParams", replyParams ?: createReplyParams(videoId, parentCommentId))
            put("commentText", cleanText)
        }
    }

    suspend fun toggleCommentReaction(
        cookie: String,
        actionParams: String,
    ): YouTubeActionResult =
        YouTubeActionsRepository.performCommentAction(cookie, actionParams)

    private suspend fun mutate(
        cookie: String,
        endpoint: String,
        body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit,
    ): YouTubeActionResult = withContext(Dispatchers.IO) {
        if (cookie.isBlank()) {
            return@withContext YouTubeActionResult(false, "Sign in to your YouTube account to comment.")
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
                        visitorData?.let { put("visitorData", it) }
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
                .header("X-Goog-Api-Format-Version", "1")
                .header("X-Goog-AuthUser", YtMusicAuth.authUserIndex.toString())
                .apply {
                    visitorData?.let { header("X-Goog-Visitor-Id", it) }
                }
                .header("Cookie", cookie)
                .apply {
                    YtMusicAuth.sapisidHashHeader(cookie, ORIGIN)
                        ?.let { header("Authorization", it) }
                }
                .build()

            http.newCall(request).execute().use { response ->
                val responseText = response.body?.string().orEmpty()
                val result = responseText.takeIf(String::isNotBlank)
                    ?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
                val message = result?.let(::mutationFailure)
                when {
                    !response.isSuccessful -> YouTubeActionResult(
                        false,
                        message ?: "YouTube rejected the comment (HTTP ${response.code}).",
                    )
                    message != null -> YouTubeActionResult(false, message)
                    else -> YouTubeActionResult(true)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            YouTubeActionResult(
                false,
                error.message?.takeIf(String::isNotBlank) ?: "YouTube couldn't send this comment.",
            )
        }
    }

    private fun mutationFailure(response: JsonObject): String? {
        val error = response.findFirst("error") as? JsonObject
        val message = error?.get("message")?.jsonPrimitive?.contentOrNull
            ?.takeIf(String::isNotBlank)
        if (message != null) return message
        val status = (response.findFirst("actionResult") as? JsonObject)
            ?.get("status")?.jsonPrimitive?.contentOrNull
        return status?.takeIf {
            it.contains("FAIL", ignoreCase = true) ||
                it.contains("ERROR", ignoreCase = true) ||
                it.contains("REJECT", ignoreCase = true)
        }?.let { "YouTube couldn't accept this comment." }
    }

    internal fun parsePage(response: JsonObject): YouTubeCommentsPage {
        val count = (response.findFirst("commentsHeaderRenderer") as? JsonObject)
            ?.get("countText")
            .text()
            .orEmpty()
        val mutations = response.commentMutations()

        val comments = buildList {
            response.walkObjects { node ->
                val thread = node["commentThreadRenderer"] as? JsonObject
                if (thread != null) {
                    val renderer = thread["comment"]
                        ?.findFirst("commentRenderer") as? JsonObject
                    renderer?.toComment()?.let(::add)
                }
                val modern = node["commentViewModel"] as? JsonObject
                modern?.toModernComment(mutations)?.let(::add)
            }
        }.distinctBy(YouTubeComment::id)

        val continuation = response.findContinuationToken()
        return YouTubeCommentsPage(
            comments = comments,
            countLabel = count,
            continuation = continuation,
            createCommentParams = (response.findFirst("createCommentEndpoint") as? JsonObject)
                ?.let { it["createCommentParams"].text() ?: it["params"].text() },
            visitorData = (response["responseContext"] as? JsonObject)
                ?.get("visitorData")?.jsonPrimitive?.contentOrNull,
            failureReason = if (comments.isEmpty() && continuation == null) {
                "YouTube didn't expose comments for this video. They may be disabled or unavailable."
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
            likeActionParams = this.actionParamsForButton("likeButton", "defaultServiceEndpoint"),
            unlikeActionParams = this.actionParamsForButton("likeButton", "toggledServiceEndpoint"),
            replyParams = this.findFirst("createCommentReplyEndpoint")
                ?.let { (it as? JsonObject)?.get("params")?.text() },
            isLiked = commentIsLiked(),
        )
    }

    private fun JsonObject.commentMutations(): Map<String, JsonElement?> =
        ((this["frameworkUpdates"] as? JsonObject)
            ?.get("entityBatchUpdate") as? JsonObject)
            ?.get("mutations")
            .let { it as? JsonArray }
            .orEmpty()
            .mapNotNull { element ->
                val mutation = element as? JsonObject ?: return@mapNotNull null
                val key = mutation["entityKey"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf(String::isNotBlank)
                    ?: return@mapNotNull null
                key to mutation["payload"]
            }
            .toMap()

    private fun JsonObject.toModernComment(
        mutations: Map<String, JsonElement?>,
    ): YouTubeComment? {
        val outerView = this["commentViewModel"] as? JsonObject ?: this
        val view = outerView["commentViewModel"] as? JsonObject ?: outerView
        val commentKey = view["commentKey"].text() ?: outerView["commentKey"].text()
        val entity = commentKey
            ?.let(mutations::get)
            ?.let { (it as? JsonObject)?.get("commentEntityPayload") as? JsonObject }
        val properties = entity?.get("properties") as? JsonObject
        val authorInfo = entity?.get("author") as? JsonObject
        val toolbar = entity?.get("toolbar") as? JsonObject
        val id = properties?.get("commentId").text()
            ?: view["commentId"].text()
            ?: outerView["commentId"].text()
            ?: return null
        val text = (properties?.get("content") ?: view["contentText"] ?: view["content"])
            .text()
            ?.takeIf(String::isNotBlank)
            ?: return null
        return YouTubeComment(
            id = id,
            author = authorInfo?.get("displayName").text()
                ?: view["authorText"].text()
                ?: "YouTube user",
            avatar = authorInfo?.get("avatarThumbnailUrl").text()
                ?: authorInfo?.get("avatar").bestThumbnail()
                ?: entity?.get("avatar").bestThumbnail()
                ?: view["authorThumbnail"].bestThumbnail()
                ?: view["authorAvatar"].bestThumbnail(),
            text = text,
            publishedLabel = properties?.get("publishedTime").text()
                ?: view["publishedTimeText"].text().orEmpty(),
            likeLabel = toolbar?.get("likeCountNotliked").text()
                ?: view["voteCount"].text().orEmpty(),
            likeActionParams = this.actionParamsForButton("likeButton", "defaultServiceEndpoint"),
            unlikeActionParams = this.actionParamsForButton("likeButton", "toggledServiceEndpoint"),
            replyParams = this.findFirst("createCommentReplyEndpoint")
                ?.let { (it as? JsonObject)?.get("params")?.text() },
            isLiked = commentIsLiked(),
        )
    }

    private fun JsonObject.commentIsLiked(): Boolean {
        val button = findFirst("likeButton") as? JsonObject ?: return false
        val toggle = button.findFirst("toggleButtonRenderer") as? JsonObject ?: return false
        return toggle["isToggled"]?.jsonPrimitive?.booleanOrNull ?: false
    }

    private fun JsonObject.actionParamsForButton(
        buttonName: String,
        serviceEndpointName: String,
    ): String? {
        val button = findFirst(buttonName) as? JsonObject ?: return null
        val toggle = button.findFirst("toggleButtonRenderer") as? JsonObject ?: button
        val service = toggle.findFirst(serviceEndpointName) as? JsonObject ?: return null
        val action = service.findFirst("performCommentActionEndpoint") as? JsonObject ?: return null
        return action["params"].text()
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

    internal fun createCommentParams(videoId: String): String =
        encodeCommentParams(
            ProtoBytes()
                .string(2, videoId)
                .message(5, ProtoBytes())
                .varint(10, 7),
        )

    internal fun createReplyParams(videoId: String, parentCommentId: String): String =
        encodeCommentParams(
            ProtoBytes()
                .string(2, videoId)
                .string(4, parentCommentId)
                .message(5, ProtoBytes().varint(1, 0))
                .varint(10, 7),
        )

    private fun encodeCommentParams(proto: ProtoBytes): String =
        URLEncoder.encode(
            android.util.Base64.encodeToString(proto.toByteArray(), android.util.Base64.NO_WRAP),
            Charsets.UTF_8.name(),
        )

    /** Minimal protobuf writer for YouTube's comment-create parameter envelope. */
    private class ProtoBytes {
        private val bytes = ByteArrayOutputStream()

        fun string(field: Int, value: String): ProtoBytes = apply {
            val encoded = value.toByteArray(Charsets.UTF_8)
            tag(field, 2)
            writeVarint(encoded.size.toLong())
            bytes.write(encoded)
        }

        fun message(field: Int, value: ProtoBytes): ProtoBytes = apply {
            val encoded = value.toByteArray()
            tag(field, 2)
            writeVarint(encoded.size.toLong())
            bytes.write(encoded)
        }

        fun varint(field: Int, value: Int): ProtoBytes = apply {
            tag(field, 0)
            writeVarint(value.toLong())
        }

        fun toByteArray(): ByteArray = bytes.toByteArray()

        private fun tag(field: Int, wireType: Int) {
            writeVarint(((field shl 3) or wireType).toLong())
        }

        private fun writeVarint(value: Long) {
            var remaining = value
            while (remaining and 0x7f.inv().toLong() != 0L) {
                bytes.write(((remaining and 0x7f) or 0x80).toInt())
                remaining = remaining ushr 7
            }
            bytes.write(remaining.toInt())
        }
    }
}
