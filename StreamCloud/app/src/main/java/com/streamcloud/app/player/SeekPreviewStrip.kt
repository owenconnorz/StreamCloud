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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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

internal const val MAX_SEEK_PREVIEW_FRAME_COUNT = 12

private fun seekPreviewFrameGapMs(durationMs: Long): Long =
    (durationMs / 30L).coerceIn(15_000L, 3 * 60_000L)

internal fun seekPreviewPageCount(durationMs: Long): Int {
    if (durationMs <= 0L) return 0
    val pageSpanMs = seekPreviewFrameGapMs(durationMs) * MAX_SEEK_PREVIEW_FRAME_COUNT
    return ((durationMs + pageSpanMs - 1L) / pageSpanMs).toInt().coerceAtLeast(1)
}

internal fun seekPreviewPageIndex(durationMs: Long, centerPositionMs: Long): Int {
    if (durationMs <= 0L) return 0
    val pageSpanMs = seekPreviewFrameGapMs(durationMs) * MAX_SEEK_PREVIEW_FRAME_COUNT
    return (centerPositionMs.coerceAtLeast(0L) / pageSpanMs)
        .toInt()
        .coerceIn(0, (seekPreviewPageCount(durationMs) - 1).coerceAtLeast(0))
}

internal fun seekPreviewPageCenterPositionMs(durationMs: Long, pageIndex: Int): Long {
    if (durationMs <= 0L) return 0L
    val gapMs = seekPreviewFrameGapMs(durationMs)
    val lastFrameMs = (durationMs - 1L).coerceAtLeast(0L)
    val maxStartMs = (lastFrameMs - (MAX_SEEK_PREVIEW_FRAME_COUNT - 1L) * gapMs)
        .coerceAtLeast(0L)
    val boundedPageIndex = pageIndex.coerceIn(0, seekPreviewPageCount(durationMs) - 1)
    val pageStartMs = (boundedPageIndex.toLong() * MAX_SEEK_PREVIEW_FRAME_COUNT * gapMs)
        .coerceAtMost(maxStartMs)
    return (pageStartMs + (MAX_SEEK_PREVIEW_FRAME_COUNT / 2L) * gapMs)
        .coerceIn(0L, lastFrameMs)
}

internal fun nearestLoadedSeekPreviewFrame(
    frames: List<SeekPreviewFrame>,
    centerPositionMs: Long,
): SeekPreviewFrame? = frames
    .asSequence()
    .filter { it.bitmap != null }
    .minByOrNull { abs(it.positionMs - centerPositionMs) }

internal fun seekPreviewPositions(
    durationMs: Long,
    centerPositionMs: Long,
    requestedPageIndex: Int? = null,
): List<Long> {
    if (durationMs <= 0L) return emptyList()
    val lastFrameMs = (durationMs - 1L).coerceAtLeast(0L)
    val gapMs = seekPreviewFrameGapMs(durationMs)
    val count = MAX_SEEK_PREVIEW_FRAME_COUNT
    val maxStart = (lastFrameMs - (count - 1).toLong() * gapMs).coerceAtLeast(0L)
    val pageIndex = (requestedPageIndex ?: seekPreviewPageIndex(durationMs, centerPositionMs))
        .coerceIn(0, seekPreviewPageCount(durationMs) - 1)
    val startMs = (pageIndex.toLong() * count * gapMs).coerceAtMost(maxStart)
    return (0 until count)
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
        const val MAX_FRAME_BATCH_MS = 36_000L
        const val NEARBY_FRAME_CACHE_TOLERANCE_MS = 5_000L
        const val TAG = "SeekPreviewLoader"
    }

    private val dispatcher: ExecutorCoroutineDispatcher =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "StreamCloud-frame-previews").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    private val appContext = context.applicationContext
    // 12 thumbnails at 256x144 stay below roughly 1.8 MiB of pixel storage.
    private val cache = LruCache<String, Bitmap>(MAX_SEEK_PREVIEW_FRAME_COUNT)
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

    fun cachedFrames(
        sourceUrl: String,
        mediaItem: MediaItem,
        headers: Map<String, String>,
        durationMs: Long,
        centerPositionMs: Long,
        pageIndex: Int? = null,
    ): List<SeekPreviewFrame> {
        if (sourceUrl.isBlank() || durationMs <= 0L) return emptyList()
        val sourceKey = fingerprint(
            "$sourceUrl\n${mediaItem.localConfiguration?.mimeType.orEmpty()}",
            headers,
        )
        val snapshot = cache.snapshot()
        return seekPreviewPositions(durationMs, centerPositionMs, pageIndex).map { positionMs ->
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

    suspend fun clearSession() {
        withContext(dispatcher) {
            releaseActiveExtractorOnDispatcher()
            cache.evictAll()
            failedFrames.clear()
            unavailableSources.clear()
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
    val scale = minOf(256f / width.coerceAtLeast(1), 144f / height.coerceAtLeast(1), 1f)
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
    modifier: Modifier = Modifier,
) {
    if (isTv) {
        if (previewUnavailable && frames.none { it.bitmap != null }) {
            Text(
                text = "Preview unavailable for this stream",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 13.sp,
                modifier = modifier.padding(vertical = 18.dp),
            )
            return
        }
        val displayFrames = remember(frames, durationMs, centerPositionMs) {
            when {
                frames.isNotEmpty() -> frames.sortedBy { it.positionMs }
                durationMs > 0L -> seekPreviewPositions(durationMs, centerPositionMs)
                    .map { SeekPreviewFrame(positionMs = it, bitmap = null) }
                else -> emptyList()
            }
        }
        val selectedIndex = remember(displayFrames, centerPositionMs) {
            displayFrames.indices.minByOrNull { idx -> abs(displayFrames[idx].positionMs - centerPositionMs) } ?: 0
        }
        val selectedPosition = displayFrames.getOrNull(selectedIndex)?.positionMs
        val listState = rememberLazyListState()
        LaunchedEffect(selectedIndex, displayFrames.size) {
            if (displayFrames.isNotEmpty()) {
                val targetStart = (selectedIndex - 2).coerceIn(0, (displayFrames.size - 1).coerceAtLeast(0))
                listState.scrollToItem(targetStart)
            }
        }
        val cardHeight = 96.dp
        val cardShape = RoundedCornerShape(12.dp)

        BoxWithConstraints(
            modifier = modifier
                .fillMaxWidth()
                .height(cardHeight + 8.dp)
                .focusGroup(),
        ) {
            val spacing = 10.dp
            val cardWidth = ((maxWidth - spacing * 4) / 5f).coerceAtLeast(140.dp)
            LazyRow(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(displayFrames, key = { it.positionMs }) { frame ->
                    val selected = frame.positionMs == selectedPosition
                    var focused by remember(frame.positionMs) { mutableStateOf(false) }
                    val highlighted = focused || selected
                    Box(
                        modifier = Modifier
                            .width(cardWidth)
                            .height(cardHeight)
                            .drawBehind {
                                if (highlighted) {
                                    val pad = if (focused) 4.dp.toPx() else 2.dp.toPx()
                                    val radius = 14.dp.toPx()
                                    drawRoundRect(
                                        color = Color(0xFF9362FF).copy(alpha = if (focused) 0.42f else 0.24f),
                                        topLeft = Offset(-pad, -pad),
                                        size = Size(size.width + pad * 2, size.height + pad * 2),
                                        cornerRadius = CornerRadius(radius, radius),
                                    )
                                }
                            }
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
                                    focused -> 2.5.dp
                                    selected -> 2.dp
                                    else -> 1.dp
                                },
                                color = when {
                                    focused -> Color(0xFFEBD9FF)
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
                text = "Preview",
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
                text = "Preview unavailable for this stream",
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun SeekPreviewGrid(
    frames: List<SeekPreviewFrame>,
    centerPositionMs: Long,
    durationMs: Long,
    pageIndex: Int,
    isLoading: Boolean,
    previewUnavailable: Boolean,
    isTv: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (previewUnavailable && frames.none { it.bitmap != null }) {
        Text(
            text = "Preview unavailable for this stream",
            color = Color.White.copy(alpha = 0.72f),
            fontSize = 13.sp,
            modifier = modifier.padding(vertical = 14.dp),
        )
        return
    }

    val displayFrames = remember(frames, durationMs, centerPositionMs, pageIndex) {
        when {
            frames.isNotEmpty() -> frames.sortedBy { it.positionMs }
            durationMs > 0L -> seekPreviewPositions(durationMs, centerPositionMs, pageIndex)
                .map { SeekPreviewFrame(positionMs = it, bitmap = null) }
            else -> emptyList()
        }
    }
    val selectedPosition = displayFrames
        .minByOrNull { abs(it.positionMs - centerPositionMs) }
        ?.positionMs

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = when {
            isTv -> 4
            maxWidth >= 560.dp -> 3
            else -> 2
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            displayFrames.chunked(columns).forEach { rowFrames ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowFrames.forEach { frame ->
                        val selected = frame.positionMs == selectedPosition
                        var focused by remember(frame.positionMs) { mutableStateOf(false) }
                        val cardShape = RoundedCornerShape(if (isTv) 12.dp else 10.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(16f / 9f)
                                .drawBehind {
                                    if (focused || selected) {
                                        val inset = if (focused) 3.dp.toPx() else 1.dp.toPx()
                                        drawRoundRect(
                                            color = Color(0xFFB69BFA).copy(
                                                alpha = if (focused) 0.42f else 0.2f,
                                            ),
                                            topLeft = Offset(-inset, -inset),
                                            size = Size(
                                                width = size.width + inset * 2,
                                                height = size.height + inset * 2,
                                            ),
                                            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                        )
                                    }
                                }
                                .clip(cardShape)
                                .background(Color(0xFF171A24))
                                .onFocusChanged {
                                    focused = it.isFocused
                                    onFocusChanged(it.isFocused)
                                }
                                .clickable { onSeek(frame.positionMs) }
                                .focusable()
                                .border(
                                    width = when {
                                        focused -> 2.5.dp
                                        selected -> 2.dp
                                        else -> 1.dp
                                    },
                                    color = when {
                                        focused -> Color(0xFFF1E8FF)
                                        selected -> Color(0xFFCFB8FF)
                                        else -> Color.White.copy(alpha = 0.22f)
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
                                        .size(if (isTv) 20.dp else 17.dp),
                                    color = Color(0xFFD5C0FF),
                                    strokeWidth = 2.dp,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(if (isTv) 30.dp else 27.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color(0xE7090C14)),
                                        ),
                                    ),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                Text(
                                    text = formatPreviewTime(frame.positionMs),
                                    color = Color.White,
                                    fontSize = if (isTv) 13.sp else 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(bottom = 5.dp),
                                )
                            }
                        }
                    }
                    repeat(columns - rowFrames.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun SeekPreviewPager(
    pageIndex: Int,
    pageCount: Int,
    isTv: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    onPageSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pageCount <= 1) return
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PreviewPageArrow(
            icon = Icons.Default.ChevronLeft,
            description = "Previous preview page",
            enabled = pageIndex > 0,
            isTv = isTv,
            onFocusChanged = onFocusChanged,
            onClick = { onPageSelected(pageIndex - 1) },
        )
        val visibleDotCount = minOf(pageCount, 5)
        val firstVisibleDot = (pageIndex - visibleDotCount / 2)
            .coerceIn(0, (pageCount - visibleDotCount).coerceAtLeast(0))
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(visibleDotCount) { offset ->
                val index = firstVisibleDot + offset
                Box(
                    Modifier
                        .size(if (index == pageIndex) 9.dp else 7.dp)
                        .clip(CircleShape)
                        .background(
                            if (index == pageIndex) Color(0xFFD0B6FF)
                            else Color.White.copy(alpha = 0.36f),
                        ),
                )
            }
        }
        Text(
            text = "${pageIndex + 1} / $pageCount",
            color = Color.White.copy(alpha = 0.68f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(end = 12.dp),
        )
        PreviewPageArrow(
            icon = Icons.Default.ChevronRight,
            description = "Next preview page",
            enabled = pageIndex < pageCount - 1,
            isTv = isTv,
            onFocusChanged = onFocusChanged,
            onClick = { onPageSelected(pageIndex + 1) },
        )
    }
}

@Composable
private fun PreviewPageArrow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    isTv: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .size(if (isTv) 44.dp else 48.dp)
            .clip(shape)
            .background(
                when {
                    !enabled -> Color.White.copy(alpha = 0.035f)
                    focused -> Color(0xFF52456F)
                    else -> Color.White.copy(alpha = 0.09f)
                },
            )
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) Color(0xFFE8DCFF) else Color.White.copy(alpha = 0.16f),
                shape,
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
            contentDescription = description,
            tint = if (enabled) Color.White else Color.White.copy(alpha = 0.3f),
            modifier = Modifier.size(22.dp),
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

internal fun formatPreviewTime(positionMs: Long): String {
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
