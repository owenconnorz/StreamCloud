package com.streamcloud.app.player

internal data class MoviePlaybackMemoryPolicy(
    val targetBufferBytes: Int? = null,
    val minBufferMs: Int? = null,
    val maxBufferMs: Int? = null,
    val bufferForPlaybackMs: Int? = null,
    val bufferForPlaybackAfterRebufferMs: Int? = null,
)

internal fun moviePlaybackMemoryPolicy(
    isTv: Boolean,
    isLowRamDevice: Boolean,
): MoviePlaybackMemoryPolicy {
    val mebibyte = 1024 * 1024
    val targetBufferBytes = if (isLowRamDevice) 8 * mebibyte else 16 * mebibyte
    val minBufferMs = if (isLowRamDevice) 8_000 else if (isTv) 12_000 else 10_000
    val maxBufferMs = if (isLowRamDevice) 20_000 else 30_000
    val bufferForPlaybackMs = if (isLowRamDevice) 800 else 1_000
    val bufferForPlaybackAfterRebufferMs = if (isLowRamDevice) 1_500 else 2_000

    return MoviePlaybackMemoryPolicy(
        targetBufferBytes = targetBufferBytes,
        minBufferMs = minBufferMs,
        maxBufferMs = maxBufferMs,
        bufferForPlaybackMs = bufferForPlaybackMs,
        bufferForPlaybackAfterRebufferMs = bufferForPlaybackAfterRebufferMs,
    )
}
