package com.streamcloud.app.torrent

internal fun torrentMemoryCacheBytes(
    isTvBuild: Boolean,
    isLowRamDevice: Boolean,
): Long = when {
    isLowRamDevice -> 16L * 1024L * 1024L
    isTvBuild -> 32L * 1024L * 1024L
    else -> 64L * 1024L * 1024L
}
