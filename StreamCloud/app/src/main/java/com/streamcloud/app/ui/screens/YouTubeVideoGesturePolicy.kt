package com.streamcloud.app.ui.screens

internal fun youtubeDoubleTapSeekDelta(tapX: Float, videoWidth: Float): Long? {
    if (videoWidth <= 0f || tapX < 0f || tapX > videoWidth) return null
    return if (tapX < videoWidth / 2f) -10_000L else 10_000L
}

internal fun youtubeZoomedForScale(currentlyZoomed: Boolean, gestureScale: Float): Boolean =
    when {
        gestureScale >= 1.08f -> true
        gestureScale <= 0.92f -> false
        else -> currentlyZoomed
    }
