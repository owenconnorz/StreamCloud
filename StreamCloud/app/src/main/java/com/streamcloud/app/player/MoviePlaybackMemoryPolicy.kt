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
    memoryClassMiB: Int,
): MoviePlaybackMemoryPolicy {
    val mebibyte = 1024 * 1024
    val targetBufferBytes = when {
        isLowRamDevice -> 12 * mebibyte
        memoryClassMiB <= 256 -> 20 * mebibyte
        isTv -> 24 * mebibyte
        else -> 32 * mebibyte
    }
    val minBufferMs = when {
        isLowRamDevice -> 12_000
        memoryClassMiB <= 256 -> 18_000
        isTv -> 18_000
        else -> 20_000
    }
    val maxBufferMs = when {
        isLowRamDevice -> 30_000
        memoryClassMiB <= 256 -> 45_000
        isTv -> 50_000
        else -> 60_000
    }
    val bufferForPlaybackMs = if (isLowRamDevice) 1_000 else 1_500
    val bufferForPlaybackAfterRebufferMs = when {
        isLowRamDevice -> 2_500
        memoryClassMiB <= 256 -> 3_500
        isTv -> 4_000
        else -> 5_000
    }

    return MoviePlaybackMemoryPolicy(
        targetBufferBytes = targetBufferBytes,
        minBufferMs = minBufferMs,
        maxBufferMs = maxBufferMs,
        bufferForPlaybackMs = bufferForPlaybackMs,
        bufferForPlaybackAfterRebufferMs = bufferForPlaybackAfterRebufferMs,
    )
}
