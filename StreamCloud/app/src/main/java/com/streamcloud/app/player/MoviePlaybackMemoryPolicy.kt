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
    val memoryConstrained = isTv || isLowRamDevice
    return if (memoryConstrained) {
        MoviePlaybackMemoryPolicy(
            targetBufferBytes = 24 * 1024 * 1024,
            minBufferMs = 15_000,
            maxBufferMs = 45_000,
            bufferForPlaybackMs = 1_000,
            bufferForPlaybackAfterRebufferMs = 2_000,
        )
    } else {
        MoviePlaybackMemoryPolicy()
    }
}
