package com.nuvio.tv.music

import android.os.SystemClock
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import com.music.bitchord.data.model.Song
import java.util.concurrent.ConcurrentHashMap

/**
 * When YouTube refuses a song's links partway through (HTTP 403, seen about a minute in, in some countries), the player
 * looks the song up again, passing over the client that was refused, and carries on from where it stopped. Two tries per
 * song in ten minutes.
 */
internal object MusicStreamRecovery {
    private const val MAX_ATTEMPTS = 2
    private const val ATTEMPT_WINDOW_MS = 10 * 60 * 1000L

    private val attempts = HashMap<String, MutableList<Long>>()
    private val lastClient = ConcurrentHashMap<String, String>()
    private val refusedClients: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Records which client [videoId]'s links came from. */
    fun noteClient(videoId: String, clientName: String?) {
        if (clientName.isNullOrBlank()) lastClient.remove(videoId) else lastClient[videoId] = clientName
    }

    fun isRefused(clientName: String?): Boolean = clientName != null && clientName in refusedClients

    /** Whether to look [song] up again after [error]: only a 403 on a song from the net. */
    fun shouldRetry(song: Song?, error: PlaybackException): Boolean {
        if (song == null || song.localUri != null || song.videoId.isBlank() || !isRefusedLink(error)) return false
        if (!MusicAddonRegistry.isAddonTrack(song.videoId)) lastClient[song.videoId]?.let { refusedClients += it }
        val now = SystemClock.elapsedRealtime()
        return synchronized(attempts) {
            val times = attempts.getOrPut(song.videoId) { mutableListOf() }
            times.removeAll { now - it >= ATTEMPT_WINDOW_MS }
            times.size < MAX_ATTEMPTS && times.add(now)
        }
    }

    private fun isRefusedLink(error: PlaybackException): Boolean =
        generateSequence<Throwable>(error) { it.cause }.take(10)
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode == 403
}
