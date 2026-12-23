package com.streamcloud.app.data.ytmusic

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Xml
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.streamcloud.app.MainActivity
import com.streamcloud.app.R
import com.streamcloud.app.data.ServiceLocator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URI
import java.util.concurrent.TimeUnit

enum class YouTubeUploadAlertMode {
    All,
    Personalised,
    None,
}

data class YouTubeUploadAlertVideo(
    val videoId: String,
    val title: String,
    val url: String,
    val thumbnailUrl: String? = null,
)

data class YouTubeUploadAlertChannel(
    val channelId: String,
    val channelName: String,
    val mode: YouTubeUploadAlertMode,
    val seenVideoIds: List<String>,
)

@Serializable
private data class StoredChannelAlert(
    val channelName: String = "",
    val mode: String = "Personalised",
    val seenVideoIds: List<String> = emptyList(),
    val hasSeededBaseline: Boolean = false,
)

/**
 * Keeps app notification choices separate from YouTube's own account-level notification settings.
 * Values are scoped to the currently selected YouTube account.
 */
object YouTubeUploadAlerts {
    private const val PREFS_NAME = "youtube_upload_alerts"
    private const val SEEN_VIDEO_LIMIT = 40
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun preferences(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun key(accountId: String): String = "account:${accountId.ifBlank { "legacy" }}"

    private fun readStored(context: Context, accountId: String): MutableMap<String, StoredChannelAlert> =
        runCatching {
            json.decodeFromString<Map<String, StoredChannelAlert>>(
                preferences(context).getString(key(accountId), "{}").orEmpty(),
            ).toMutableMap()
        }.getOrDefault(mutableMapOf())

    fun channels(context: Context, accountId: String): List<YouTubeUploadAlertChannel> =
        synchronized(lock) {
            readStored(context, accountId).mapNotNull { (channelId, stored) ->
                if (!channelId.startsWith("UC")) return@mapNotNull null
                YouTubeUploadAlertChannel(
                    channelId = channelId,
                    channelName = stored.channelName,
                    mode = runCatching {
                        YouTubeUploadAlertMode.valueOf(stored.mode)
                    }.getOrDefault(YouTubeUploadAlertMode.Personalised),
                    seenVideoIds = stored.seenVideoIds,
                )
            }
        }

    fun mode(
        context: Context,
        accountId: String,
        channelId: String,
    ): YouTubeUploadAlertMode = synchronized(lock) {
        readStored(context, accountId)[channelId]?.mode
            ?.let { runCatching { YouTubeUploadAlertMode.valueOf(it) }.getOrNull() }
            ?: YouTubeUploadAlertMode.Personalised
    }

    fun hasMode(context: Context, accountId: String, channelId: String): Boolean =
        synchronized(lock) {
            readStored(context, accountId).containsKey(channelId)
        }

    fun setMode(
        context: Context,
        accountId: String,
        channelId: String,
        channelName: String,
        mode: YouTubeUploadAlertMode,
    ) {
        if (!channelId.startsWith("UC") || channelId.length < 10) return
        synchronized(lock) {
            val stored = readStored(context, accountId)
            val previous = stored[channelId]
            stored[channelId] = StoredChannelAlert(
                channelName = channelName.take(160).ifBlank { previous?.channelName.orEmpty() },
                mode = mode.name,
                seenVideoIds = if (previous?.mode == mode.name) {
                    previous.seenVideoIds
                } else {
                    emptyList()
                },
                hasSeededBaseline = previous?.let {
                    it.mode == mode.name && it.hasSeededBaseline
                } == true,
            )
            preferences(context).edit()
                .putString(key(accountId), json.encodeToString(stored))
                .apply()
        }
    }

    /**
     * Persists each scan's recent IDs. The first successful scan seeds history without generating
     * alerts for videos that were already available when the user enabled this channel.
     */
    fun recordScan(
        context: Context,
        accountId: String,
        channelId: String,
        latestFirst: List<YouTubeUploadAlertVideo>,
    ): List<YouTubeUploadAlertVideo> = synchronized(lock) {
        val stored = readStored(context, accountId)
        val previous = stored[channelId] ?: return@synchronized emptyList()
        val newVideos = findNewYouTubeUploads(
            previouslySeenIds = previous.seenVideoIds,
            latestFirst = latestFirst,
            hasSeededBaseline = previous.hasSeededBaseline,
        )
        val seen = mergeSeenYouTubeUploadIds(previous.seenVideoIds, latestFirst)
            .take(SEEN_VIDEO_LIMIT)
        stored[channelId] = previous.copy(
            seenVideoIds = seen,
            hasSeededBaseline = true,
        )
        preferences(context).edit()
            .putString(key(accountId), json.encodeToString(stored))
            .apply()
        newVideos
    }
}

internal fun findNewYouTubeUploads(
    previouslySeenIds: List<String>,
    latestFirst: List<YouTubeUploadAlertVideo>,
    hasSeededBaseline: Boolean = previouslySeenIds.isNotEmpty(),
): List<YouTubeUploadAlertVideo> =
    if (!hasSeededBaseline)
        emptyList()
    else latestFirst.filterNot { it.videoId in previouslySeenIds }

internal fun mergeSeenYouTubeUploadIds(
    previouslySeenIds: List<String>,
    latestFirst: List<YouTubeUploadAlertVideo>,
): List<String> =
    (latestFirst.map { it.videoId } + previouslySeenIds).distinct().take(40)

internal fun defaultYouTubeUploadThumbnailUrl(videoId: String): String? =
    videoId.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
        ?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }

internal fun isYouTubeUploadThumbnailUrl(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val host = uri.host?.lowercase().orEmpty()
    return uri.scheme.equals("https", ignoreCase = true) &&
        (host == "ytimg.com" || host.endsWith(".ytimg.com"))
}

internal object YouTubeUploadAlertNotifier {
    private const val CHANNEL_ID = "youtube_uploads"
    private const val CHANNEL_NAME = "YouTube uploads"
    private const val MAX_THUMBNAIL_BYTES = 5L * 1024 * 1024
    private val thumbnailClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(7, TimeUnit.SECONDS)
        .build()

    suspend fun notify(context: Context, channelName: String, video: YouTubeUploadAlertVideo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        ensureChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            action = YouTubeVideoOpenRequest.ACTION_OPEN_FROM_UPLOAD_NOTIFICATION
            data = Uri.parse("streamcloud://youtube-upload/${video.videoId}")
            putExtra(YouTubeVideoOpenRequest.EXTRA_VIDEO_ID, video.videoId)
            putExtra(YouTubeVideoOpenRequest.EXTRA_TITLE, video.title)
            putExtra(YouTubeVideoOpenRequest.EXTRA_UPLOADER, channelName)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            video.videoId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val thumbnail = withContext(Dispatchers.IO) {
            downloadThumbnail(video)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(channelName.ifBlank { "New YouTube video" })
            .setContentText(video.title)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        if (thumbnail != null) {
            builder
                .setLargeIcon(thumbnail)
                .setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(thumbnail)
                        .bigLargeIcon(null as Bitmap?)
                        .setSummaryText(video.title),
                )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(video.title))
        }
        val notification = builder.build()
        manager.notify(video.videoId.hashCode(), notification)
    }

    private fun downloadThumbnail(video: YouTubeUploadAlertVideo): Bitmap? {
        val urls = listOfNotNull(
            video.thumbnailUrl,
            defaultYouTubeUploadThumbnailUrl(video.videoId),
        ).distinct().filter(::isYouTubeUploadThumbnailUrl)

        for (url in urls) {
            val bitmap = runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "StreamCloud Android")
                    .build()
                thumbnailClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body ?: return@use null
                    if (body.contentLength() > MAX_THUMBNAIL_BYTES) return@use null
                    val bytes = body.bytes()
                    if (bytes.size > MAX_THUMBNAIL_BYTES) return@use null
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }.getOrNull()
            if (bitmap != null) return bitmap
        }
        return null
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "New uploads from YouTube channels you follow"
            },
        )
    }
}

class YouTubeUploadAlertWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val settings = ServiceLocator.get(applicationContext).settings
        val cookie = settings.ytMusicCookie.first()
        if (cookie.isBlank()) return@withContext Result.success()

        val accountId = settings.activeYtMusicAccountId.first().orEmpty().ifBlank { "legacy" }
        val configuredChannels = YouTubeUploadAlerts.channels(applicationContext, accountId)
            .filter { it.mode != YouTubeUploadAlertMode.None }
        if (configuredChannels.isEmpty()) return@withContext Result.success()

        val subscribedIds = YouTubeHomeRepository.signedInSubscriptionChannelIds(cookie)
            ?: configuredChannels.map { it.channelId }.toSet()
        val channels = configuredChannels.filter { it.channelId in subscribedIds }
        if (channels.isEmpty()) return@withContext Result.success()

        val personalisedChannels = channels.filter { it.mode == YouTubeUploadAlertMode.Personalised }
        var retryPersonalisedFeed = false
        var personalisedFeedAvailable = personalisedChannels.isEmpty()
        val personalisedVideos = if (personalisedChannels.isEmpty()) {
            emptyMap()
        } else {
            val page = YouTubeHomeRepository.subscriptions(cookie)
            if (page.failureReason != null && page.blocks.isEmpty()) {
                retryPersonalisedFeed = runAttemptCount < 4
                emptyMap()
            } else {
                personalisedFeedAvailable = true
                page.blocks.flatMap { block ->
                    when (block) {
                        is YouTubeFeedBlock.Video -> listOf(block.item)
                        is YouTubeFeedBlock.Shelf -> block.items
                        else -> emptyList()
                    }
                }.mapNotNull { item ->
                    val channelId = item.channelId ?: return@mapNotNull null
                    val videoId = item.track.url.substringAfter("v=", "").substringBefore('&')
                        .takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
                        ?: return@mapNotNull null
                    channelId to YouTubeUploadAlertVideo(
                        videoId = videoId,
                        title = item.track.title,
                        url = item.track.url,
                        thumbnailUrl = item.track.thumbnail
                            ?: defaultYouTubeUploadThumbnailUrl(videoId),
                    )
                }.groupBy({ it.first }, { it.second })
            }
        }

        val allChannels = channels.filter { it.mode == YouTubeUploadAlertMode.All }
        val semaphore = Semaphore(permits = 6)
        val allResults: Map<String, List<YouTubeUploadAlertVideo>?> = coroutineScope {
            allChannels.map { channel ->
                async {
                    channel.channelId to semaphore.withPermit {
                        YouTubeUploadAlertFeeds.channelUploads(channel.channelId)
                    }
                }
            }.awaitAll().toMap()
        }

        for (channel in channels) {
            val videos = when (channel.mode) {
                YouTubeUploadAlertMode.All -> allResults[channel.channelId] ?: continue
                YouTubeUploadAlertMode.Personalised -> {
                    if (!personalisedFeedAvailable) continue
                    personalisedVideos[channel.channelId].orEmpty()
                }
                YouTubeUploadAlertMode.None -> emptyList()
            }
            val newUploads = YouTubeUploadAlerts.recordScan(
                applicationContext,
                accountId,
                channel.channelId,
                videos,
            )
            newUploads.forEach { video ->
                YouTubeUploadAlertNotifier.notify(
                    applicationContext,
                    channel.channelName,
                    video,
                )
            }
        }
        if (retryPersonalisedFeed) Result.retry() else Result.success()
    }

    companion object {
        private const val PERIODIC_WORK = "youtube_upload_alert_periodic"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<YouTubeUploadAlertWorker>(
                15,
                TimeUnit.MINUTES,
            ).setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            ).build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun checkSoon(context: Context) {
            val request = OneTimeWorkRequestBuilder<YouTubeUploadAlertWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "youtube_upload_alert_check_soon",
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}

private object YouTubeUploadAlertFeeds {
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun channelUploads(channelId: String): List<YouTubeUploadAlertVideo>? =
        withContext(Dispatchers.IO) {
            if (!channelId.startsWith("UC") || channelId.length !in 10..40) {
                return@withContext emptyList()
            }
            try {
                val request = Request.Builder()
                    .url("https://www.youtube.com/feeds/videos.xml?channel_id=${Uri.encode(channelId)}")
                    .header("Accept", "application/atom+xml,application/xml")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    parseAtomFeed(response.body?.string().orEmpty())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }

    private fun parseAtomFeed(xml: String): List<YouTubeUploadAlertVideo> {
        if (xml.isBlank()) return emptyList()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))
        val result = mutableListOf<YouTubeUploadAlertVideo>()
        var event = parser.eventType
        var entryDepth = -1
        var title = ""
        var videoId = ""
        var thumbnailUrl: String? = null
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "entry") {
                        entryDepth = parser.depth
                        title = ""
                        videoId = ""
                        thumbnailUrl = null
                    } else if (entryDepth >= 0) {
                        when (parser.name) {
                            "title" -> title = parser.nextText().trim()
                            "videoId" -> videoId = parser.nextText().trim()
                            "thumbnail" -> {
                                thumbnailUrl = parser.getAttributeValue(null, "url")
                                    ?: parser.getAttributeValue(
                                        "http://search.yahoo.com/mrss/",
                                        "url",
                                    )
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "entry" && entryDepth == parser.depth) {
                        if (videoId.matches(Regex("[A-Za-z0-9_-]{11}"))) {
                            result += YouTubeUploadAlertVideo(
                                videoId = videoId,
                                title = title.ifBlank { "New video" },
                                url = "https://www.youtube.com/watch?v=$videoId",
                                thumbnailUrl = thumbnailUrl
                                    ?: defaultYouTubeUploadThumbnailUrl(videoId),
                            )
                        }
                        entryDepth = -1
                    }
                }
            }
            event = parser.next()
        }
        return result
    }
}
