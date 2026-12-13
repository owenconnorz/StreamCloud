package com.streamcloud.app.player

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.LruCache
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.inspector.frame.FrameExtractor
import androidx.media3.effect.Presentation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.abs

internal data class SeekPreviewFrame(
    val positionMs: Long,
    val bitmap: Bitmap?,
)

internal fun nearestLoadedSeekPreviewFrame(
    frames: List<SeekPreviewFrame>,
    centerPositionMs: Long,
): SeekPreviewFrame? = frames
    .asSequence()
    .filter { it.bitmap != null }
    .minByOrNull { abs(it.positionMs - centerPositionMs) }

internal fun seekPreviewPositions(durationMs: Long, centerPositionMs: Long): List<Long> {
    if (durationMs <= 0L) return emptyList()
    val lastFrameMs = (durationMs - 1L).coerceAtLeast(0L)
    val gapMs = (durationMs / 30L).coerceIn(15_000L, 3 * 60_000L)
    val maxStart = (lastFrameMs - 4L * gapMs).coerceAtLeast(0L)
    val startMs = (centerPositionMs.coerceIn(0L, lastFrameMs) - 2L * gapMs).coerceIn(0L, maxStart)
    return (0..4)
        .map { (startMs + it * gapMs).coerceAtMost(lastFrameMs) }
        .distinct()
}

/**
 * Extracts small preview frames from the active stream. Work is serialized off the UI thread;
 * preview failures never affect the ExoPlayer instance or interrupt playback.
 */
@OptIn(UnstableApi::class)
internal class SeekPreviewLoader(context: Context) : Closeable {
    private companion object {
        const val FAILED_FRAME_RETRY_DELAY_MS = 20_000L
        const val UNAVAILABLE_SOURCE_RETRY_DELAY_MS = 8_000L
        const val MAX_FRAME_BATCH_MS = 18_000L
        const val NEARBY_FRAME_CACHE_TOLERANCE_MS = 5_000L
        const val TAG = "SeekPreviewLoader"
    }

    private val dispatcher: ExecutorCoroutineDispatcher =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "StreamCloud-frame-previews").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    private val appContext = context.applicationContext
    private val cache = object : LruCache<String, Bitmap>(8 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }
    private val failedFrames = mutableMapOf<String, Long>()
    private val unavailableSources = mutableMapOf<String, Long>()
    private var activeExtractor: FrameExtractor? = null
    private var activeSourceKey: String? = null
    private var activeMediaItem: MediaItem? = null
    private var activeMediaSourceFactory: MediaSource.Factory? = null

    suspend fun loadFrames(
        sourceUrl: String,
        mediaSourceFactory: MediaSource.Factory,
        mediaItem: MediaItem,
        headers: Map<String, String>,
        durationMs: Long,
        centerPositionMs: Long,
        onFramesUpdated: suspend (List<SeekPreviewFrame>) -> Unit,
        requestedPositions: List<Long> = seekPreviewPositions(durationMs, centerPositionMs),
        shouldContinue: () -> Boolean = { true },
    ): List<SeekPreviewFrame> = withContext(dispatcher) {
        if (sourceUrl.isBlank() || durationMs <= 0L) return@withContext emptyList()

        val sourceKey = fingerprint(
            "$sourceUrl\n${mediaItem.localConfiguration?.mimeType.orEmpty()}",
            headers,
        )
        val lastFrameMs = (durationMs - 1L).coerceAtLeast(0L)
        val positions = requestedPositions
            .map { it.coerceIn(0L, lastFrameMs) }
            .distinct()
            .sortedBy { abs(it - centerPositionMs) }
        val now = SystemClock.elapsedRealtime()

        val keys = positions.associateWith { frameKey(sourceKey, it) }
        val missing = positions.filter { position ->
            val key = keys.getValue(position)
            cachedBitmap(sourceKey, position) == null &&
                (failedFrames[key] ?: 0L) <= now
        }.sortedBy { abs(it - centerPositionMs) }

        if (
            missing.isNotEmpty() &&
            (unavailableSources[sourceKey] ?: 0L) <= now
        ) {
            try {
                val extractor = extractorFor(sourceKey, mediaSourceFactory, mediaItem)
                val deadline = SystemClock.elapsedRealtime() + MAX_FRAME_BATCH_MS
                for (positionMs in missing) {
                    currentCoroutineContext().ensureActive()
                    if (!shouldContinue()) break
                    val key = keys.getValue(positionMs)
                    val remainingMs = deadline - SystemClock.elapsedRealtime()
                    if (remainingMs <= 0L) {
                        failedFrames[key] =
                            SystemClock.elapsedRealtime() + FAILED_FRAME_RETRY_DELAY_MS
                        unavailableSources[sourceKey] =
                            SystemClock.elapsedRealtime() + UNAVAILABLE_SOURCE_RETRY_DELAY_MS
                        break
                    }

                    val frameFuture = extractor.getFrame(positionMs)
                    val bitmap = try {
                        runInterruptible {
                            frameFuture.get(remainingMs, TimeUnit.MILLISECONDS).bitmap
                        }
                    } catch (timeout: TimeoutException) {
                        frameFuture.cancel(true)
                        Log.w(TAG, "Frame extraction timed out")
                        unavailableSources[sourceKey] =
                            SystemClock.elapsedRealtime() + UNAVAILABLE_SOURCE_RETRY_DELAY_MS
                        failedFrames[key] =
                            SystemClock.elapsedRealtime() + FAILED_FRAME_RETRY_DELAY_MS
                        releaseActiveExtractorOnDispatcher()
                        break
                    } catch (failure: ExecutionException) {
                        Log.w(
                            TAG,
                            "Frame extraction failed (${failure.cause?.javaClass?.simpleName ?: "unknown"})",
                        )
                        null
                    } catch (failure: Exception) {
                        if (failure is kotlinx.coroutines.CancellationException) {
                            frameFuture.cancel(true)
                            throw failure
                        }
                        Log.w(TAG, "Frame extraction failed (${failure.javaClass.simpleName})")
                        null
                    }

                    if (bitmap == null) {
                        failedFrames[key] =
                            SystemClock.elapsedRealtime() + FAILED_FRAME_RETRY_DELAY_MS
                    } else {
                        cache.put(key, bitmap.toPreviewBitmap())
                        failedFrames.remove(key)
                        withContext(Dispatchers.Main.immediate) {
                            onFramesUpdated(
                                positions.map { position ->
                                    SeekPreviewFrame(
                                        positionMs = position,
                                        bitmap = cachedBitmap(sourceKey, position),
                                    )
                                },
                            )
                        }
                    }
                    if (!shouldContinue()) break
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                releaseActiveExtractorOnDispatcher()
                throw cancelled
            } catch (error: Exception) {
                Log.w(
                    TAG,
                    "Could not open playback source for frame extraction (${error.javaClass.simpleName})",
                )
                unavailableSources[sourceKey] =
                    SystemClock.elapsedRealtime() + UNAVAILABLE_SOURCE_RETRY_DELAY_MS
                releaseActiveExtractorOnDispatcher()
            }
        }

        positions.map { positionMs ->
            SeekPreviewFrame(positionMs, cachedBitmap(sourceKey, positionMs))
        }
    }

    suspend fun prewarmFrame(
        sourceUrl: String,
        mediaSourceFactory: MediaSource.Factory,
        mediaItem: MediaItem,
        headers: Map<String, String>,
        durationMs: Long,
        positionMs: Long,
    ): List<SeekPreviewFrame> = loadFrames(
        sourceUrl = sourceUrl,
        mediaSourceFactory = mediaSourceFactory,
        mediaItem = mediaItem,
        headers = headers,
        durationMs = durationMs,
        centerPositionMs = positionMs,
        onFramesUpdated = {},
        requestedPositions = listOf(positionMs),
    )

    fun cachedFrames(
        sourceUrl: String,
        mediaItem: MediaItem,
        headers: Map<String, String>,
        durationMs: Long,
        centerPositionMs: Long,
    ): List<SeekPreviewFrame> {
        if (sourceUrl.isBlank() || durationMs <= 0L) return emptyList()
        val sourceKey = fingerprint(
            "$sourceUrl\n${mediaItem.localConfiguration?.mimeType.orEmpty()}",
            headers,
        )
        val snapshot = cache.snapshot()
        return seekPreviewPositions(durationMs, centerPositionMs).map { positionMs ->
            SeekPreviewFrame(
                positionMs = positionMs,
                bitmap = cachedBitmap(sourceKey, positionMs, snapshot),
            )
        }
    }

    private fun cachedBitmap(sourceKey: String, positionMs: Long): Bitmap? {
        return cachedBitmap(sourceKey, positionMs, cache.snapshot())
    }

    private fun cachedBitmap(
        sourceKey: String,
        positionMs: Long,
        cacheSnapshot: Map<String, Bitmap>,
    ): Bitmap? {
        val exactKey = frameKey(sourceKey, positionMs)
        cacheSnapshot[exactKey]?.let { return it }

        val targetSecond = positionMs / 1_000L
        val prefix = "$sourceKey:"
        val nearestKey = cacheSnapshot.keys.asSequence()
            .filter { it.startsWith(prefix) }
            .mapNotNull { key ->
                key.substring(prefix.length).toLongOrNull()?.let { key to it }
            }
            .filter { (_, second) ->
                abs(second - targetSecond) * 1_000L <= NEARBY_FRAME_CACHE_TOLERANCE_MS
            }
            .minByOrNull { (_, second) -> abs(second - targetSecond) }
            ?.first

        return nearestKey?.let(cacheSnapshot::get)
    }

    override fun close() {
        dispatcher.dispatch(EmptyCoroutineContext, Runnable {
            releaseActiveExtractorOnDispatcher()
            cache.evictAll()
        })
        dispatcher.close()
    }

    suspend fun releaseActiveExtractor() {
        withContext(dispatcher) {
            releaseActiveExtractorOnDispatcher()
        }
    }

    private fun extractorFor(
        sourceKey: String,
        mediaSourceFactory: MediaSource.Factory,
        mediaItem: MediaItem,
    ): FrameExtractor {
        activeExtractor?.let { existing ->
            if (
                activeSourceKey == sourceKey &&
                activeMediaItem == mediaItem &&
                activeMediaSourceFactory === mediaSourceFactory
            ) {
                return existing
            }
        }

        releaseActiveExtractorOnDispatcher()
        return FrameExtractor.Builder(appContext, mediaItem)
            .setMediaSourceFactory(mediaSourceFactory)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .setEffects(listOf(Presentation.createForHeight(180)))
            .build()
            .also {
                activeExtractor = it
                activeSourceKey = sourceKey
                activeMediaItem = mediaItem
                activeMediaSourceFactory = mediaSourceFactory
            }
    }

    private fun releaseActiveExtractorOnDispatcher() {
        runCatching { activeExtractor?.close() }
        activeExtractor = null
        activeSourceKey = null
        activeMediaItem = null
        activeMediaSourceFactory = null
    }

    private fun fingerprint(url: String, headers: Map<String, String>): String {
        val requestIdentity = buildString {
            append(url)
            headers.toSortedMap(String.CASE_INSENSITIVE_ORDER).forEach { (name, value) ->
                append('\n').append(name.lowercase()).append(':').append(value)
            }
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(requestIdentity.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun frameKey(sourceKey: String, positionMs: Long) =
        "$sourceKey:${positionMs / 1_000L}"
}

private fun Bitmap.toPreviewBitmap(): Bitmap {
    val scale = minOf(320f / width.coerceAtLeast(1), 180f / height.coerceAtLeast(1), 1f)
    val targetWidth = (width * scale).toInt().coerceAtLeast(1)
    val targetHeight = (height * scale).toInt().coerceAtLeast(1)
    if (targetWidth == width && targetHeight == height) return this
    val scaled = Bitmap.createScaledBitmap(this, targetWidth, targetHeight, true)
    if (scaled !== this) recycle()
    return scaled
}

@Composable
internal fun SeekPreviewStrip(
    frames: List<SeekPreviewFrame>,
    centerPositionMs: Long,
    isLoading: Boolean,
    previewUnavailable: Boolean,
    isTv: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    onSeek: (Long) -> Unit,
    durationMs: Long = 0L,
    onStepWindow: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (isTv) {
        val displayFrames = remember(frames, durationMs, centerPositionMs) {
            when {
                frames.isNotEmpty() -> frames.take(5)
                durationMs > 0L -> seekPreviewPositions(durationMs, centerPositionMs)
                    .map { SeekPreviewFrame(positionMs = it, bitmap = null) }
                else -> emptyList()
            }
        }
        val selectedPosition = displayFrames
            .minByOrNull { abs(it.positionMs - centerPositionMs) }
            ?.positionMs
        val cardHeight = 96.dp
        val cardShape = RoundedCornerShape(12.dp)

        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(cardHeight)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TvChapterChevronButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Previous chapters",
                enabled = onStepWindow != null && displayFrames.isNotEmpty(),
                onFocusChanged = onFocusChanged,
                onClick = { onStepWindow?.invoke(-1) },
            )

            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                displayFrames.forEach { frame ->
                    val selected = frame.positionMs == selectedPosition
                    var focused by remember(frame.positionMs) { mutableStateOf(false) }
                    val highlighted = focused || selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(cardHeight)
                            .then(
                                if (highlighted) {
                                    Modifier.shadow(
                                        elevation = if (focused) 18.dp else 10.dp,
                                        shape = cardShape,
                                        ambientColor = Color(0xFF8C56FF),
                                        spotColor = Color(0xFF8C56FF),
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .clip(cardShape)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xCC1C2446), Color(0xEE0D1229)),
                                ),
                            )
                            .onFocusChanged {
                                focused = it.isFocused
                                onFocusChanged(it.isFocused)
                            }
                            .clickable { onSeek(frame.positionMs) }
                            .focusable()
                            .border(
                                width = when {
                                    focused -> 3.dp
                                    selected -> 2.dp
                                    else -> 1.dp
                                },
                                color = when {
                                    focused -> Color(0xFFE7D3FF)
                                    selected -> Color(0xFFC9A6FF)
                                    else -> Color.White.copy(alpha = 0.24f)
                                },
                                shape = cardShape,
                            )
                            .semantics {
                                contentDescription = "Seek to ${formatPreviewTime(frame.positionMs)}"
                            },
                    ) {
                        if (frame.bitmap != null) {
                            Image(
                                bitmap = frame.bitmap.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize(),
                            )
                        } else if (isLoading && !previewUnavailable) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .offset(y = (-8).dp)
                                    .size(18.dp),
                                color = Color(0xFFAE8CFF).copy(alpha = 0.72f),
                                strokeWidth = 2.dp,
                            )
                        }

                        // Bottom gradient scrim with centered timestamp inside the card
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(34.dp)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            Color(0xD9070B1E),
                                        ),
                                    ),
                                ),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Text(
                                text = formatPreviewTime(frame.positionMs),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                    }
                }
            }

            TvChapterChevronButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Next chapters",
                enabled = onStepWindow != null && displayFrames.isNotEmpty(),
                onFocusChanged = onFocusChanged,
                onClick = { onStepWindow?.invoke(1) },
            )
        }
        return
    }

    Column(
        modifier.focusGroup(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Frame previews",
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    color = Color.White.copy(alpha = 0.85f),
                    strokeWidth = 1.5.dp,
                )
            }
        }
        Spacer(Modifier.height(7.dp))

        when {
            frames.isNotEmpty() && (frames.any { it.bitmap != null } || isLoading) -> {
                val selectedPosition = frames
                    .minByOrNull { kotlin.math.abs(it.positionMs - centerPositionMs) }
                    ?.positionMs
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    contentPadding = PaddingValues(end = 2.dp),
                ) {
                    items(frames, key = { it.positionMs }) { frame ->
                        val selected = frame.positionMs == selectedPosition
                        val shape = RoundedCornerShape(6.dp)
                        val cardWidth = 92.dp
                        val imageHeight = 52.dp
                        var focused by remember(frame.positionMs) { mutableStateOf(false) }
                        Column(
                            modifier = Modifier
                                .width(cardWidth)
                                .clip(shape)
                                .onFocusChanged {
                                    focused = it.isFocused
                                    onFocusChanged(it.isFocused)
                                }
                                .clickable { onSeek(frame.positionMs) }
                                .border(
                                    width = when {
                                        focused -> 4.dp
                                        selected -> 2.dp
                                        else -> 1.dp
                                    },
                                    color = when {
                                        focused -> MaterialTheme.colorScheme.primary
                                        selected -> Color.White
                                        else -> Color.White.copy(alpha = 0.18f)
                                    },
                                    shape = shape,
                                )
                                .semantics {
                                    contentDescription = "Seek to ${formatPreviewTime(frame.positionMs)}"
                                },
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(cardWidth)
                                    .height(imageHeight),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (frame.bitmap != null) {
                                    Image(
                                        bitmap = frame.bitmap.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.matchParentSize(),
                                    )
                                } else {
                                    Box(
                                        Modifier
                                            .matchParentSize()
                                            .clip(shape)
                                            .background(Color.White.copy(alpha = 0.12f)),
                                    )
                                }
                            }
                            Text(
                                text = formatPreviewTime(frame.positionMs),
                                color = Color.White,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(horizontal = 4.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
            previewUnavailable -> Text(
                text = "Frame previews aren’t available for this stream",
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TvChapterChevronButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(
                if (focused) Color(0xCC6D42EE) else Color(0x88161C3B),
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Color(0xFFE5D1FF) else Color.White.copy(alpha = 0.18f),
                shape = CircleShape,
            )
            .onFocusChanged {
                focused = it.isFocused
                onFocusChanged(it.isFocused)
            }
            .clickable(enabled = enabled, onClick = onClick)
            .focusable(enabled = enabled),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) Color.White else Color.White.copy(alpha = 0.35f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
internal fun FloatingSeekPreviewCard(
    frames: List<SeekPreviewFrame>,
    centerPositionMs: Long,
    title: String,
    isLoading: Boolean,
    previewUnavailable: Boolean,
    isTv: Boolean,
    modifier: Modifier = Modifier,
) {
    val nearestFrame = nearestLoadedSeekPreviewFrame(frames, centerPositionMs)
    if (nearestFrame == null && !isLoading && !previewUnavailable) return

    val cardWidth = if (isTv) 248.dp else 190.dp
    val imageHeight = if (isTv) 94.dp else 72.dp
    val cardBackground = Color(0xF21A1A1A)

    Box(
        modifier = modifier.semantics {
            contentDescription = "Frame preview at ${formatPreviewTime(centerPositionMs)}"
        },
    ) {
        Column(
            Modifier
                .width(cardWidth)
                .shadow(12.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .background(cardBackground)
                .border(1.5.dp, Color.White.copy(alpha = 0.88f), RoundedCornerShape(12.dp)),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.34f))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = formatPreviewTime(centerPositionMs),
                    color = Color.White,
                    fontSize = if (isTv) 14.sp else 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = title,
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = if (isTv) 10.sp else 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(imageHeight)
                    .background(Color.White.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                nearestFrame?.bitmap?.let { bitmap ->
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                } ?: if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.White.copy(alpha = 0.85f),
                        strokeWidth = 1.7.dp,
                    )
                } else {
                    Text(
                        "Preview unavailable",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = if (isTv) 10.sp else 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Canvas(
            Modifier
                .align(Alignment.BottomCenter)
                .offset(y = 7.dp)
                .size(width = 18.dp, height = 9.dp),
        ) {
            val notchWidth = size.width
            val notchHeight = size.height
            val notch = Path().apply {
                moveTo(0f, 0f)
                lineTo(notchWidth, 0f)
                lineTo(notchWidth / 2f, notchHeight)
                close()
            }
            drawPath(notch, cardBackground)
            drawPath(notch, Color.White.copy(alpha = 0.88f), style = Stroke(1.dp.toPx()))
        }
    }
}

private fun formatPreviewTime(positionMs: Long): String {
    val totalSeconds = (positionMs / 1_000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
