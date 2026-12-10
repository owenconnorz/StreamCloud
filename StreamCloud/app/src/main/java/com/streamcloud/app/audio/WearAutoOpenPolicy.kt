package com.streamcloud.app.audio

internal const val WEAR_AUTO_OPEN_COOLDOWN_MS = 30_000L

internal fun shouldAutoOpenWearNowPlaying(
    isPlaying: Boolean,
    sonosOwnsPlayback: Boolean,
    nowMs: Long,
    lastOpenedAtMs: Long,
): Boolean {
    if (!isPlaying || sonosOwnsPlayback) return false
    return lastOpenedAtMs <= 0L || nowMs - lastOpenedAtMs >= WEAR_AUTO_OPEN_COOLDOWN_MS
}
