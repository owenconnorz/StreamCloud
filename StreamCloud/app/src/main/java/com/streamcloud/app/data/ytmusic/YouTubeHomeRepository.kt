package com.streamcloud.app.data.ytmusic

import android.util.Log
import com.streamcloud.app.data.newpipe.YtTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import org.jsoup.Jsoup

enum class YouTubeShelfKind {
    Videos,
    Shorts,
}

data class YouTubeFeedVideo(
    val track: YtTrack,
    val uploaderAvatar: String?,
    val viewLabel: String,
    val publishedLabel: String,
    val channelId: String? = null,
)

data class YouTubePlayable(
    val title: String,
    val subtitle: String,
    val thumbnail: String?,
)

data class YouTubeVideoPlaylist(
    val playlistId: String,
    val title: String,
    val thumbnail: String?,
    val videoCountLabel: String,
)

data class YouTubeSubscribedChannel(
    val channelId: String,
    val title: String,
    val avatar: String?,
)

data class YouTubeCommunityPost(
    val author: String,
    val avatar: String?,
    val text: String,
    val images: List<String>,
    val publishedLabel: String,
    val postId: String? = null,
    val likeLabel: String = "",
    val commentLabel: String = "",
    val likeActionParams: String? = null,
    val unlikeActionParams: String? = null,
    val isLiked: Boolean = false,
)

sealed interface YouTubeFeedBlock {
    val key: String

    data class Video(val item: YouTubeFeedVideo) : YouTubeFeedBlock {
        override val key: String = "video:${item.track.url}"
    }

    data class Shelf(
        val title: String,
        val kind: YouTubeShelfKind,
        val items: List<YouTubeFeedVideo>,
    ) : YouTubeFeedBlock {
        override val key: String = "shelf:$title:${items.firstOrNull()?.track?.url.orEmpty()}"
    }

    data class Playables(
        val title: String,
        val items: List<YouTubePlayable>,
    ) : YouTubeFeedBlock {
        override val key: String = "playables:$title:${items.firstOrNull()?.title.orEmpty()}"
    }

    data class Playlist(val playlist: YouTubeVideoPlaylist) : YouTubeFeedBlock {
        override val key: String = "playlist:${playlist.playlistId}"
    }

    data class Channel(val channel: YouTubeSubscribedChannel) : YouTubeFeedBlock {
        override val key: String = "channel:${channel.channelId}"
    }

    data class Community(val post: YouTubeCommunityPost) : YouTubeFeedBlock {
        override val key: String =
            post.postId?.let { "community:$it" } ?: "community:${post.author}:${post.text.take(48)}"
    }
}

data class YouTubeFeedPage(
    val blocks: List<YouTubeFeedBlock> = emptyList(),
    val continuation: String? = null,
    val failureReason: String? = null,
    val continuationEndpoint: String = "browse",
)

/**
 * Reads regular YouTube Home and Subscriptions from InnerTube so the mobile UI and playback stay
 * native. The saved account cookie remains on-device and is never included in logs.
 */
object YouTubeHomeRepository {
    private const val TAG = "YouTubeHome"
    private const val ORIGIN = "https://www.youtube.com"
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(14, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun home(cookie: String): YouTubeFeedPage =
        browse(cookie, browseId = "FEwhat_to_watch")

    suspend fun searchVideos(
        cookie: String,
        query: String,
        params: String? = null,
    ): YouTubeFeedPage =
        request(cookie, endpoint = "search") {
            put("query", query)
            params?.takeIf(String::isNotBlank)?.let { put("params", it) }
        }

    suspend fun subscriptions(cookie: String): YouTubeFeedPage {
        if (cookie.isBlank()) {
            return YouTubeFeedPage(failureReason = "Connect your YouTube account to view subscriptions.")
        }
        val apiPage = browse(cookie, browseId = "FEsubscriptions")
        if (apiPage.blocks.isNotEmpty()) return apiPage
        val webPage = subscriptionsFromWebPage(cookie)
        return preferAccountFeed(apiPage, webPage)
    }

    suspend fun subscriptionChannels(cookie: String): List<YouTubeSubscribedChannel> {
        if (cookie.isBlank()) return emptyList()
        return subscriptionChannelsFromWebPage(cookie).orEmpty()
    }

    internal suspend fun signedInSubscriptionsContainChannel(
        cookie: String,
        channelId: String,
    ): Boolean? {
        if (cookie.isBlank() || !channelId.startsWith("UC")) return null
        // The channels page contains the account's actual subscriptions, unlike the videos feed,
        // which can omit a subscribed creator simply because they have not uploaded recently.
        val subscribedChannelIds = subscriptionChannelIdsFromWebPage(cookie)
        if (subscribedChannelIds?.contains(channelId) == true) return true
        val page = browse(cookie, browseId = "FEsubscriptions")
        return accountFeedContainsChannel(page, channelId)
    }

    internal suspend fun signedInSubscriptionChannelIds(cookie: String): Set<String>? {
        if (cookie.isBlank()) return null
        return subscriptionChannelIdsFromWebPage(cookie)
    }

    internal fun parseSubscriptionChannelIds(response: JsonObject): Set<String>? {
        val channelRenderers = sequenceOf(
            "channelRenderer",
            "gridChannelRenderer",
            "compactChannelRenderer",
            "subscriptionChannelRenderer",
        ).flatMap { key -> response.findAll(key).asSequence() }
            .mapNotNull { it as? JsonObject }
            .toList()
        if (channelRenderers.isEmpty()) return null

        val channelIds = channelRenderers.mapNotNull { renderer ->
            sequenceOf(
                renderer["channelId"],
                renderer.findFirst("browseId"),
                renderer.findFirst("channelId"),
            ).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .firstOrNull { it.startsWith("UC") }
        }.toSet()
        return channelIds.takeIf { it.isNotEmpty() }
    }

    internal fun parseSubscriptionChannels(response: JsonObject): List<YouTubeSubscribedChannel> {
        val channelRenderers = sequenceOf(
            "channelRenderer",
            "gridChannelRenderer",
            "subscriptionChannelRenderer",
        ).flatMap { key -> response.findAll(key).asSequence() }
            .mapNotNull { it as? JsonObject }

        return channelRenderers.mapNotNull { renderer ->
            val channelId = sequenceOf(
                renderer["channelId"],
                renderer.findFirst("browseId"),
                renderer.findFirst("channelId"),
            ).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .firstOrNull { it.startsWith("UC") }
                ?: return@mapNotNull null
            val title = sequenceOf(
                renderer["title"].text(),
                renderer["channelTitle"].text(),
                renderer["name"].text(),
            ).filterNotNull().firstOrNull(String::isNotBlank)
                ?: return@mapNotNull null
            YouTubeSubscribedChannel(
                channelId = channelId,
                title = title,
                avatar = renderer["thumbnail"]?.bestThumbnailAnywhere()
                    ?: renderer["avatar"]?.bestThumbnailAnywhere()
                    ?: renderer.bestThumbnailAnywhere(),
            )
        }.distinctBy(YouTubeSubscribedChannel::channelId)
            .toList()
    }

    private suspend fun subscriptionChannelIdsFromWebPage(cookie: String): Set<String>? =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$ORIGIN/feed/channels")
                    .header("User-Agent", YouTubeWebClientVersions.WEB_USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml")
                    .header("Accept-Language", "en-GB,en;q=0.9")
                    .header("Referer", "$ORIGIN/")
                    .header("X-Goog-AuthUser", YtMusicAuth.authUserIndex.toString())
                    .header("Cookie", cookie)
                    .build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext null
                    val initialData = extractInitialData(response.body?.string().orEmpty())
                        ?: return@withContext null
                    parseSubscriptionChannelIds(initialData)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "YouTube account channels page request failed: ${error.message}")
                null
            }
        }

    private suspend fun subscriptionChannelsFromWebPage(
        cookie: String,
    ): List<YouTubeSubscribedChannel>? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$ORIGIN/feed/channels")
                .header("User-Agent", YouTubeWebClientVersions.WEB_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml")
                .header("Accept-Language", "en-GB,en;q=0.9")
                .header("Referer", "$ORIGIN/")
                .header("X-Goog-AuthUser", YtMusicAuth.authUserIndex.toString())
                .header("Cookie", cookie)
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val initialData = extractInitialData(response.body?.string().orEmpty())
                    ?: return@withContext null
                parseSubscriptionChannels(initialData)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "YouTube subscription channels request failed: ${error.message}")
            null
        }
    }

    internal fun accountFeedContainsChannel(
        page: YouTubeFeedPage,
        channelId: String,
    ): Boolean? {
        if (channelId.isBlank()) return null
        val videos = page.blocks.flatMap { block ->
            when (block) {
                is YouTubeFeedBlock.Video -> listOf(block.item)
                is YouTubeFeedBlock.Shelf -> block.items
                else -> emptyList()
            }
        }
        return true.takeIf { videos.any { it.channelId == channelId } }
    }

    private suspend fun subscriptionsFromWebPage(cookie: String): YouTubeFeedPage =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$ORIGIN/feed/subscriptions")
                    .header("User-Agent", YouTubeWebClientVersions.WEB_USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml")
                    .header("Accept-Language", "en-GB,en;q=0.9")
                    .header("Referer", "$ORIGIN/")
                    .header("X-Goog-AuthUser", YtMusicAuth.authUserIndex.toString())
                    .header("Cookie", cookie)
                    .build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext YouTubeFeedPage(
                            failureReason = "YouTube's subscriptions page couldn't be loaded (HTTP ${response.code}).",
                        )
                    }
                    val html = response.body?.string().orEmpty()
                    val initialData = extractInitialData(html)
                        ?: return@withContext YouTubeFeedPage(
                            failureReason = "YouTube didn't provide a readable subscriptions page.",
                        )
                    parseFeed(initialData)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "YouTube subscriptions page request failed: ${error.message}")
                YouTubeFeedPage(
                    failureReason = "YouTube couldn't load your subscriptions. Check your connection and retry.",
                )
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

    internal fun preferAccountFeed(
        accountPage: YouTubeFeedPage,
        generalPage: YouTubeFeedPage?,
    ): YouTubeFeedPage =
        accountPage.takeIf { it.blocks.isNotEmpty() }
            ?: generalPage?.takeIf { it.blocks.isNotEmpty() }
            ?: accountPage

    internal fun httpFailureReason(statusCode: Int): String =
        when (statusCode) {
            401, 403 ->
                "YouTube rejected the request (HTTP $statusCode). The saved sign-in may have expired; reconnect it in Settings, then retry."
            else -> "YouTube couldn't load this feed (HTTP $statusCode)."
        }

    suspend fun shorts(cookie: String): YouTubeFeedPage {
        val browsePage = browse(cookie, browseId = "FEshorts")
        toShortsPage(browsePage, "browse")?.let { return it }

        // FEshorts is rejected by some YouTube WEB client versions. The Shorts search filter
        // uses the same InnerTube client but remains available when the dedicated browse ID does not.
        val searchPage = searchVideos(cookie, query = "shorts", params = SHORTS_SEARCH_PARAMS)
        return preferShortsPage(browsePage, searchPage)
    }

    internal fun preferShortsPage(
        browsePage: YouTubeFeedPage,
        searchPage: YouTubeFeedPage,
    ): YouTubeFeedPage {
        toShortsPage(browsePage, "browse")?.let { return it }
        return toShortsPage(searchPage, "search")
            ?: browsePage.copy(
                failureReason = searchPage.failureReason ?: browsePage.failureReason,
            )
    }

    internal fun isPlaceholderCreator(name: String): Boolean {
        val normalized = name.trim().lowercase()
        return normalized.isBlank() || normalized in setOf(
            "youtube creator",
            "youtube channel",
            "unknown creator",
        )
    }

    suspend fun continueShorts(
        cookie: String,
        continuation: String,
        endpoint: String,
    ): YouTubeFeedPage {
        val page = continueFeed(cookie, continuation, endpoint)
        return toShortsPage(page, endpoint)
            ?: page.copy(
                failureReason = page.failureReason ?: "YouTube returned no more Shorts.",
            )
    }

    private fun toShortsPage(
        page: YouTubeFeedPage,
        endpoint: String,
    ): YouTubeFeedPage? {
        val alreadyShorts = page.blocks.filterIsInstance<YouTubeFeedBlock.Shelf>()
            .filter { it.kind == YouTubeShelfKind.Shorts }
            .flatMap { it.items }
        val videos = (alreadyShorts + page.blocks.flatMap { block ->
            when (block) {
                is YouTubeFeedBlock.Video -> listOf(block.item)
                is YouTubeFeedBlock.Shelf -> block.items
                else -> emptyList()
            }
        }).distinctBy { it.track.url }
        if (videos.isEmpty()) return null
        return page.copy(
            blocks = listOf(YouTubeFeedBlock.Shelf("Shorts", YouTubeShelfKind.Shorts, videos)),
            continuationEndpoint = endpoint,
        )
    }

    suspend fun history(cookie: String): YouTubeFeedPage {
        if (cookie.isBlank()) {
            return YouTubeFeedPage(failureReason = "Sign in to see your YouTube watch history.")
        }
        return browse(cookie, browseId = "FEhistory")
    }

    suspend fun watchLater(cookie: String): YouTubeFeedPage {
        if (cookie.isBlank()) {
            return YouTubeFeedPage(failureReason = "Sign in to see your Watch later videos.")
        }
        return browse(cookie, browseId = "WL")
    }

    suspend fun likedVideos(cookie: String): YouTubeFeedPage {
        if (cookie.isBlank()) {
            return YouTubeFeedPage(failureReason = "Sign in to see your liked videos.")
        }
        return browse(cookie, browseId = "LL")
    }

    suspend fun library(cookie: String): YouTubeFeedPage {
        if (cookie.isBlank()) {
            return YouTubeFeedPage(failureReason = "Sign in to see your YouTube library.")
        }
        return browse(cookie, browseId = "FElibrary")
    }

    suspend fun channel(cookie: String, channelId: String): YouTubeFeedPage {
        val id = channelId.trim()
        if (!id.startsWith("UC")) {
            return YouTubeFeedPage(failureReason = "This YouTube channel link is invalid.")
        }
        return browse(cookie, browseId = id)
    }

    suspend fun playlist(cookie: String, playlistId: String): YouTubeFeedPage {
        val id = playlistId.trim().removePrefix("VL")
        if (id.isBlank()) {
            return YouTubeFeedPage(failureReason = "This playlist link is invalid.")
        }
        return browse(cookie, browseId = "VL$id")
    }

    suspend fun continueFeed(
        cookie: String,
        continuation: String,
        endpoint: String = "browse",
    ): YouTubeFeedPage =
        request(cookie, endpoint = endpoint) {
            put("continuation", continuation)
        }.copy(continuationEndpoint = endpoint)

    private suspend fun browse(cookie: String, browseId: String): YouTubeFeedPage =
        request(cookie) {
            put("browseId", browseId)
        }

    private suspend fun request(
        cookie: String,
        endpoint: String = "browse",
        body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit,
    ): YouTubeFeedPage {
        return try {
            val clientVersion = YouTubeWebClientVersions.youtube()
            val visitorData = YtPlayerUtils.visitorDataForWebRequests()
            val requestBody = buildJsonObject {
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
                    putJsonObject("user") {
                        put("lockedSafetyMode", false)
                    }
                }
                body()
            }
            val request = Request.Builder()
                .url("$ORIGIN/youtubei/v1/$endpoint?prettyPrint=false")
                .post(requestBody.toString().toRequestBody("application/json".toMediaType()))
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
                .apply {
                    if (cookie.isNotBlank()) {
                        header("Cookie", cookie)
                        YtMusicAuth.sapisidHashHeader(cookie, ORIGIN)
                            ?.let { header("Authorization", it) }
                    }
                }
                .build()

            val call = http.newCall(request)
            return suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, error: IOException) {
                        if (!continuation.isActive) return
                        Log.w(TAG, "YouTube $endpoint request failed: ${error.message}")
                        continuation.resume(
                            YouTubeFeedPage(
                                failureReason = "YouTube couldn't load this feed. Check your connection.",
                            ),
                        )
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val page = try {
                            response.use {
                                if (!it.isSuccessful) {
                                    Log.w(TAG, "YouTube $endpoint returned HTTP ${it.code}")
                                    YouTubeFeedPage(
                                        failureReason = httpFailureReason(it.code),
                                    )
                                } else {
                                    val content = it.body?.string().orEmpty()
                                    val parsed = json.parseToJsonElement(content) as? JsonObject
                                    if (parsed == null) {
                                        YouTubeFeedPage(
                                            failureReason = "YouTube returned an unreadable feed.",
                                        )
                                    } else {
                                        parseFeed(parsed)
                                    }
                                }
                            }
                        } catch (error: Exception) {
                            Log.w(TAG, "YouTube $endpoint response failed: ${error.message}")
                            YouTubeFeedPage(
                                failureReason = "YouTube couldn't load this feed. Check your connection.",
                            )
                        }
                        continuation.resume(page)
                    }
                })
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "YouTube $endpoint request failed: ${error.message}")
            YouTubeFeedPage(failureReason = "YouTube couldn't load this feed. Check your connection.")
        }
    }

    internal fun parseFeed(response: JsonObject): YouTubeFeedPage {
        val blocks = mutableListOf<YouTubeFeedBlock>()
        val seen = mutableSetOf<String>()
        val grid = response.findFirst("richGridRenderer") as? JsonObject
        val contents = grid?.get("contents") as? JsonArray

        contents.orEmpty().forEach { raw ->
            val entry = raw as? JsonObject ?: return@forEach
            val section = (
                entry.findFirst("richSectionRenderer") as? JsonObject
                    ?: entry.findFirst("richShelfRenderer") as? JsonObject
                )
            if (section != null) {
                parseShelf(section)?.let { shelf ->
                    when (shelf) {
                        is YouTubeFeedBlock.Shelf -> {
                            val newItems = shelf.items.filter { seen.add(it.track.url) }
                            if (newItems.isNotEmpty()) blocks += shelf.copy(items = newItems)
                        }
                        is YouTubeFeedBlock.Playables -> blocks += shelf
                        else -> Unit
                    }
                }
                val communityRenderer = section.findFirst("backstagePostRenderer") as? JsonObject
                parseCommunityPost(communityRenderer)?.let { blocks += YouTubeFeedBlock.Community(it) }
                return@forEach
            }

            val videoRenderer = findVideoRenderers(entry).firstOrNull()
            parseVideo(videoRenderer)?.let { video ->
                if (seen.add(video.track.url)) blocks += YouTubeFeedBlock.Video(video)
            }
            val communityRenderer = entry.findFirst("backstagePostRenderer") as? JsonObject
            parseCommunityPost(communityRenderer)?.let { blocks += YouTubeFeedBlock.Community(it) }
        }

        response.findAll("backstagePostRenderer")
            .mapNotNull { parseCommunityPost(it as? JsonObject) }
            .distinctBy { YouTubeFeedBlock.Community(it).key }
            .forEach { post ->
                val block = YouTubeFeedBlock.Community(post)
                if (blocks.none { it.key == block.key }) blocks += block
            }

        if (blocks.none { it is YouTubeFeedBlock.Video }) {
            findVideoRenderers(response)
                .mapNotNull(::parseVideo)
                .distinctBy { it.track.url }
                .forEach { video ->
                    if (seen.add(video.track.url)) blocks += YouTubeFeedBlock.Video(video)
                }
        }

        (response.findAll("videoViewModel") + response.findAll("lockupViewModel"))
            .mapNotNull { parseModernVideo(it as? JsonObject) }
            .distinctBy { it.track.url }
            .forEach { video ->
                if (seen.add(video.track.url)) blocks += YouTubeFeedBlock.Video(video)
            }

        val existingShorts = blocks.filterIsInstance<YouTubeFeedBlock.Shelf>()
            .filter { it.kind == YouTubeShelfKind.Shorts }
            .flatMap { it.items }
        val shorts = (response.findAll("reelItemRenderer") +
            response.findAll("shortsLockupViewModel"))
            .mapNotNull { parseShort(it as? JsonObject) }
            .distinctBy { it.track.url }
            .filter { existingShorts.none { existing -> existing.track.url == it.track.url } }
        if (shorts.isNotEmpty()) {
            val index = blocks.indexOfFirst { it is YouTubeFeedBlock.Video }
                .let { if (it < 0) blocks.size else it }
            blocks.add(index, YouTubeFeedBlock.Shelf("Shorts", YouTubeShelfKind.Shorts, shorts))
        }

        val hasPlayables = blocks.any { it is YouTubeFeedBlock.Playables }
        if (!hasPlayables) {
            val playables = response.findAll("gameCardRenderer")
                .mapNotNull { parsePlayable(it as? JsonObject) }
                .distinctBy(YouTubePlayable::title)
            if (playables.isNotEmpty()) {
                val index = blocks.indexOfFirst { it is YouTubeFeedBlock.Video }
                    .let { if (it < 0) blocks.size else it + 1 }
                blocks.add(index.coerceAtMost(blocks.size), YouTubeFeedBlock.Playables("Playables", playables))
            }
        }

        (
            response.findAll("gridPlaylistRenderer") +
                response.findAll("playlistRenderer") +
                response.findAll("compactPlaylistRenderer")
            )
            .mapNotNull { parsePlaylist(it as? JsonObject) }
            .distinctBy(YouTubeVideoPlaylist::playlistId)
            .forEach { playlist ->
                blocks += YouTubeFeedBlock.Playlist(playlist)
            }

        parseSubscriptionChannels(response).forEach { channel ->
            if (blocks.none { it.key == YouTubeFeedBlock.Channel(channel).key }) {
                blocks += YouTubeFeedBlock.Channel(channel)
            }
        }

        return YouTubeFeedPage(
            blocks = blocks,
            continuation = response.findContinuationToken(),
            failureReason = if (blocks.isEmpty()) {
                val structures = response.feedStructureSummary()
                if (structures.isEmpty()) {
                    "YouTube's response contained no supported feed items."
                } else {
                    "No supported feed items. Response types: ${structures.joinToString(", ")}."
                }
            } else {
                null
            },
        )
    }

    private fun JsonObject.feedStructureSummary(): List<String> {
        val types = linkedSetOf<String>()
        walk { element ->
            val renderer = element as? JsonObject ?: return@walk
            renderer.keys.forEach { key ->
                if (key.endsWith("Renderer") || key.endsWith("ViewModel")) types += key
            }
        }
        return types.take(6)
    }

    private fun parseShelf(renderer: JsonObject): YouTubeFeedBlock? {
        val nestedShelf = renderer.findFirst("richShelfRenderer") as? JsonObject ?: renderer
        val title = nestedShelf["title"].text()
            ?: nestedShelf["header"].text()
            ?: renderer["title"].text()
            ?: "More videos"
        if (title.contains("playable", ignoreCase = true) || title.contains("game", ignoreCase = true)) {
            val items = nestedShelf.findAll("gameCardRenderer")
                .mapNotNull { parsePlayable(it as? JsonObject) }
                .distinctBy(YouTubePlayable::title)
            return items.takeIf { it.isNotEmpty() }?.let { YouTubeFeedBlock.Playables(title, it) }
        }
        val kind = if (title.contains("short", ignoreCase = true)) {
            YouTubeShelfKind.Shorts
        } else {
            YouTubeShelfKind.Videos
        }
        val items = if (kind == YouTubeShelfKind.Shorts) {
            (nestedShelf.findAll("reelItemRenderer") + nestedShelf.findAll("shortsLockupViewModel"))
                .mapNotNull { parseShort(it as? JsonObject) }
        } else {
            findVideoRenderers(nestedShelf).mapNotNull(::parseVideo)
        }.distinctBy { it.track.url }
        return items.takeIf { it.isNotEmpty() }?.let { YouTubeFeedBlock.Shelf(title, kind, it) }
    }

    private fun findVideoRenderers(element: JsonElement): List<JsonObject> =
        listOf("videoRenderer", "gridVideoRenderer", "compactVideoRenderer", "videoWithContextRenderer")
            .flatMap { key -> element.findAll(key).mapNotNull { it as? JsonObject } }
            .distinctBy { it["videoId"]?.jsonPrimitive?.contentOrNull }

    private fun parsePlayable(renderer: JsonObject?): YouTubePlayable? {
        renderer ?: return null
        val title = renderer["title"].text()?.takeIf(String::isNotBlank) ?: return null
        return YouTubePlayable(
            title = title,
            subtitle = renderer["subtitle"].text().orEmpty(),
            thumbnail = renderer["thumbnail"].bestThumbnail()
                ?: renderer.bestThumbnailAnywhere(),
        )
    }

    private fun parsePlaylist(renderer: JsonObject?): YouTubeVideoPlaylist? {
        renderer ?: return null
        val playlistId = sequenceOf(
            renderer["playlistId"],
            renderer.findFirst("playlistId"),
            renderer.findFirst("browseId"),
        )
            .mapNotNull { it?.jsonPrimitive?.contentOrNull }
            .firstOrNull { it.isNotBlank() && it !in setOf("WL", "LL") }
            ?.removePrefix("VL")
            ?.takeUnless { it.startsWith("FE") || it.startsWith("UC") }
            ?: return null
        val title = (renderer["title"].text() ?: renderer["headline"].text())
            ?.takeIf(String::isNotBlank)
            ?: return null
        return YouTubeVideoPlaylist(
            playlistId = playlistId,
            title = title,
            thumbnail = renderer["thumbnail"].bestThumbnail()
                ?: renderer.bestThumbnailAnywhere(),
            videoCountLabel = renderer["videoCountText"].text()
                ?: renderer["videoCountShortText"].text()
                ?: "",
        )
    }

    private fun parseCommunityPost(renderer: JsonObject?): YouTubeCommunityPost? {
        renderer ?: return null
        val text = renderer["contentText"].text()
            ?: renderer["postText"].text()
            ?: return null
        val images = renderer.findAll("backstageImageRenderer")
            .mapNotNull { (it as? JsonObject)?.bestThumbnailAnywhere() }
            .distinct()
        val likeButton = renderer.findFirst("likeButton") as? JsonObject
        val likeToggle = likeButton?.findFirst("toggleButtonRenderer") as? JsonObject
        val likeEndpoint = (likeToggle?.findFirst("defaultServiceEndpoint") as? JsonObject)
            ?.findFirst("performCommentActionEndpoint") as? JsonObject
        val unlikeEndpoint = (likeToggle?.findFirst("toggledServiceEndpoint") as? JsonObject)
            ?.findFirst("performCommentActionEndpoint") as? JsonObject
        return YouTubeCommunityPost(
            author = renderer["authorText"].text()
                ?: renderer["authorName"].text()
                ?: "YouTube creator",
            avatar = renderer["authorThumbnail"]?.bestThumbnailAnywhere()
                ?: renderer["channelThumbnail"]?.bestThumbnailAnywhere(),
            text = text,
            images = images,
            publishedLabel = renderer["publishedTimeText"].text().orEmpty(),
            postId = (renderer.findFirst("postId") ?: renderer.findFirst("backstagePostId"))
                ?.jsonPrimitive?.contentOrNull,
            likeLabel = renderer.findFirst("voteCount").text().orEmpty(),
            commentLabel = renderer.findFirst("commentCount").text().orEmpty(),
            likeActionParams = likeEndpoint?.get("params")?.text(),
            unlikeActionParams = unlikeEndpoint?.get("params")?.text(),
            isLiked = likeToggle?.get("isToggled")?.jsonPrimitive?.contentOrNull == "true",
        )
    }

    private fun parseVideo(renderer: JsonObject?): YouTubeFeedVideo? {
        renderer ?: return null
        val id = renderer["videoId"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.matches(VIDEO_ID) }
            ?: return null
        val title = renderer["title"].text()?.takeIf(String::isNotBlank) ?: return null
        val uploader = renderer.creatorName() ?: "YouTube creator"
        val thumbnail = renderer["thumbnail"].bestThumbnail()
            ?: renderer.bestThumbnailAnywhere()
        val durationLabel = renderer["lengthText"].text().orEmpty()
        val viewLabel = renderer["viewCountText"].text().orEmpty()
        val track = YtTrack(
            title = title,
            uploader = uploader,
            durationSec = parseDuration(durationLabel),
            url = "$ORIGIN/watch?v=$id",
            thumbnail = thumbnail,
            isVideo = true,
            viewCount = parseCount(viewLabel),
        )
        val channelThumbnail = renderer["channelThumbnailSupportedRenderers"]?.bestThumbnailAnywhere()
            ?: renderer["channelThumbnail"]?.bestThumbnailAnywhere()
        return YouTubeFeedVideo(
            track = track,
            uploaderAvatar = channelThumbnail,
            viewLabel = viewLabel,
            publishedLabel = renderer["publishedTimeText"].text().orEmpty(),
            channelId = renderer.creatorChannelId(),
        )
    }

    private fun parseModernVideo(renderer: JsonObject?): YouTubeFeedVideo? {
        renderer ?: return null
        val contentType = renderer["contentType"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val id = renderer.findFirst("videoId")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.matches(VIDEO_ID) }
            ?: renderer["contentId"]?.jsonPrimitive?.contentOrNull
                ?.takeIf {
                    it.matches(VIDEO_ID) &&
                        (contentType.contains("VIDEO", ignoreCase = true) ||
                            renderer.containsKey("videoId"))
                }
            ?: return null
        val titleElement = renderer["title"]
            ?: renderer["headline"]
            ?: renderer.findFirst("title")
            ?: renderer.findFirst("headline")
        val title = titleElement.text()?.takeIf(String::isNotBlank) ?: return null
        val uploader = renderer.creatorName()
            ?: renderer.findFirst("subtitle").text()
                ?.takeUnless { isPlaceholderCreator(it) }
            ?: "YouTube creator"
        val thumbnail = renderer["thumbnail"].bestThumbnail()
            ?: renderer.bestThumbnailAnywhere()
        val viewLabel = renderer.findFirst("viewCountText").text().orEmpty()
        val durationLabel = renderer.findFirst("lengthText").text()
            ?: renderer.findFirst("durationText").text().orEmpty()
        val track = YtTrack(
            title = title,
            uploader = uploader,
            durationSec = parseDuration(durationLabel),
            url = "$ORIGIN/watch?v=$id",
            thumbnail = thumbnail,
            isVideo = true,
            viewCount = parseCount(viewLabel),
        )
        return YouTubeFeedVideo(
            track = track,
            uploaderAvatar = renderer.findFirst("channelThumbnail")?.bestThumbnailAnywhere(),
            viewLabel = viewLabel,
            publishedLabel = renderer.findFirst("publishedTimeText").text().orEmpty(),
            channelId = renderer.creatorChannelId(),
        )
    }

    private fun parseShort(renderer: JsonObject?): YouTubeFeedVideo? {
        renderer ?: return null
        val id = renderer.findFirst("videoId")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.matches(VIDEO_ID) }
            ?: return null
        val metadata = renderer.findFirst("overlayMetadata") as? JsonObject
        val title = metadata?.get("primaryText").text()
            ?: renderer["headline"].text()
            ?: renderer["accessibilityText"].text()
            ?: return null
        val uploader = metadata?.get("secondaryText").text()
            ?.takeUnless { isPlaceholderCreator(it) }
            ?: renderer.creatorName()
            ?: "YouTube creator"
        val track = YtTrack(
            title = title,
            uploader = uploader,
            durationSec = 0L,
            url = "$ORIGIN/watch?v=$id",
            thumbnail = renderer.bestThumbnailAnywhere(),
            isVideo = true,
        )
        return YouTubeFeedVideo(
            track = track,
            uploaderAvatar = null,
            viewLabel = "",
            publishedLabel = "",
            channelId = renderer.creatorChannelId(),
        )
    }

    private fun JsonElement?.text(): String? =
        this?.runsText()
            ?: (this as? JsonPrimitive)?.contentOrNull
            ?: (this as? JsonObject)?.get("simpleText")?.jsonPrimitive?.contentOrNull
            ?: (this as? JsonObject)?.get("content")?.jsonPrimitive?.contentOrNull

    private fun JsonObject.creatorName(): String? {
        val candidates = sequenceOf(
            this["ownerText"].text(),
            this["shortBylineText"].text(),
            this["longBylineText"].text(),
            this["bylineText"].text(),
            this["channelTitle"].text(),
            this["channelName"].text(),
            this["ownerName"].text(),
            (this.findFirst("videoOwnerRenderer") as? JsonObject)?.get("title").text(),
            (this.findFirst("channelRenderer") as? JsonObject)?.get("title").text(),
        )
        return candidates.mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }
            .firstOrNull { !isPlaceholderCreator(it) }
    }

    private fun JsonObject.creatorChannelId(): String? {
        val directId = sequenceOf(
            this["channelId"],
            this.findFirst("channelId"),
        ).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .firstOrNull { it.startsWith("UC") }
        if (directId != null) return directId

        return sequenceOf("ownerText", "shortBylineText", "longBylineText", "bylineText")
            .mapNotNull { this[it] }
            .mapNotNull { (it.findFirst("browseId") as? JsonPrimitive)?.contentOrNull }
            .firstOrNull { it.startsWith("UC") }
    }

    private fun parseDuration(label: String): Long {
        if (label.isBlank()) return 0L
        return label.split(':').mapNotNull(String::toLongOrNull)
            .takeIf { it.size == label.count { ch -> ch == ':' } + 1 }
            ?.fold(0L) { total, part -> total * 60L + part }
            ?: 0L
    }

    private fun parseCount(label: String): Long {
        val value = Regex("""([\d,.]+)\s*([KMB])?""", RegexOption.IGNORE_CASE)
            .find(label.replace(",", ""))
            ?: return 0L
        val number = value.groupValues[1].toDoubleOrNull() ?: return 0L
        val multiplier = when (value.groupValues[2].uppercase()) {
            "K" -> 1_000.0
            "M" -> 1_000_000.0
            "B" -> 1_000_000_000.0
            else -> 1.0
        }
        return (number * multiplier).toLong()
    }

    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    private const val SHORTS_SEARCH_PARAMS = "EgIYAQ%3D%3D"

    internal fun preferredVideoThumbnail(videoId: String): String? =
        videoId.takeIf { VIDEO_ID.matches(it) }
            ?.let { "https://i.ytimg.com/vi/$it/maxresdefault.jpg" }
}
