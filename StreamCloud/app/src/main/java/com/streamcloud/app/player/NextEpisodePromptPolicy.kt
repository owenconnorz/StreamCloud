package com.streamcloud.app.player

internal const val NEXT_EPISODE_AUTOPLAY_COUNTDOWN_SECONDS = 10
internal const val NEXT_EPISODE_PROMPT_THRESHOLD_PERCENT = 99.0

private val NEXT_EPISODE_OUTRO_TYPES = setOf("outro", "ed", "mixed-ed", "credits")
private val NEXT_EPISODE_POST_CREDIT_TYPES = setOf("post-credits", "postcredits", "post_credit", "postcredit")

internal fun shouldShowNextEpisodePrompt(
    hasNextEpisode: Boolean,
    canPlayNext: Boolean,
    dismissed: Boolean,
    playbackEnded: Boolean,
    skipIntervals: List<SkipInterval> = emptyList(),
    positionMs: Long = 0L,
    durationMs: Long = 0L,
): Boolean {
    if (!hasNextEpisode || !canPlayNext || dismissed) return false
    if (playbackEnded) return true
    val promptPositionMs = nextEpisodePromptPositionMs(durationMs, skipIntervals) ?: return false
    return positionMs >= promptPositionMs
}

internal fun nextEpisodePromptPositionMs(
    durationMs: Long,
    skipIntervals: List<SkipInterval> = emptyList(),
): Long? {
    if (durationMs <= 0L) return null
    val thresholdPositionMs = kotlin.math.ceil(
        durationMs * NEXT_EPISODE_PROMPT_THRESHOLD_PERCENT / 100.0,
    ).toLong().coerceIn(0L, durationMs)
    val validOutros = skipIntervals.filter { interval ->
        interval.type.lowercase() in NEXT_EPISODE_OUTRO_TYPES &&
            interval.startMs >= 0L &&
            interval.startMs < durationMs &&
            interval.endMs > interval.startMs
    }
    if (validOutros.isEmpty()) return thresholdPositionMs

    val latestOutro = validOutros.maxByOrNull { it.endMs } ?: return thresholdPositionMs
    val latestOutroEndMs = latestOutro.endMs.coerceAtMost(durationMs)
    val postCreditsEndMs = skipIntervals
        .asSequence()
        .filter { interval ->
            interval.type.lowercase() in NEXT_EPISODE_POST_CREDIT_TYPES &&
                interval.startMs >= latestOutroEndMs &&
                interval.startMs < durationMs &&
                interval.endMs > interval.startMs
        }
        .maxOfOrNull { it.endMs.coerceAtMost(durationMs) }
    if (postCreditsEndMs != null) {
        return maxOf(thresholdPositionMs, postCreditsEndMs)
    }

    val gapAfterOutroMs = durationMs - latestOutroEndMs
    val thresholdWindowMs = durationMs - thresholdPositionMs
    return if (gapAfterOutroMs > thresholdWindowMs) {
        thresholdPositionMs
    } else {
        validOutros.minOf { it.startMs }
    }
}

internal fun nextEpisodeCountdownSeconds(positionMs: Long, durationMs: Long): Int? {
    if (durationMs <= 0L) return null
    val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
    return ((remainingMs + 999L) / 1_000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

internal fun nextEpisodeCountdownTotalSeconds(
    durationMs: Long,
    skipIntervals: List<SkipInterval> = emptyList(),
): Int {
    val promptPositionMs = nextEpisodePromptPositionMs(durationMs, skipIntervals)
        ?: return NEXT_EPISODE_AUTOPLAY_COUNTDOWN_SECONDS
    val remainingMs = (durationMs - promptPositionMs).coerceAtLeast(0L)
    return ((remainingMs + 999L) / 1_000L)
        .coerceAtLeast(1L)
        .coerceAtMost(Int.MAX_VALUE.toLong())
        .toInt()
}
