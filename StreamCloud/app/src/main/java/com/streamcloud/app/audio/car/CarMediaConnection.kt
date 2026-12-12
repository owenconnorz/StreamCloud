package com.streamcloud.app.audio.car

import android.content.ComponentName
import android.os.Bundle
import android.util.Log
import androidx.car.app.CarContext
import androidx.car.app.media.MediaPlaybackManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.coroutineScope
import androidx.media3.common.MediaItem
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.streamcloud.app.audio.MusicPlaybackService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class CarMediaConnection(
    private val carContext: CarContext,
    lifecycle: Lifecycle,
) {
    private var browserFuture: ListenableFuture<MediaBrowser>? = null
    private val hostPackage = carContext.hostInfo?.packageName
    val tokenRegistered = MutableStateFlow(false)

    init {
        hostPackage?.let(CarArtworkProvider.allowedPackages::add)
        lifecycle.coroutineScope.launch {
            MusicPlaybackService.androidAutoCompatSessionToken
                .filterNotNull()
                .collect { token ->
                    runCatching {
                        carContext.getCarService(MediaPlaybackManager::class.java)
                            .registerMediaPlaybackToken(token)
                    }.onSuccess {
                        tokenRegistered.value = true
                    }.onFailure {
                        Log.w(TAG, "Couldn't register the Android Auto playback token", it)
                    }
                }
        }
        lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    browserFuture?.let(MediaBrowser::releaseFuture)
                    browserFuture = null
                    hostPackage?.let(CarArtworkProvider.allowedPackages::remove)
                }
            },
        )
    }

    private suspend fun browser(): MediaBrowser {
        val future = browserFuture ?: MediaBrowser.Builder(
            carContext,
            SessionToken(carContext, ComponentName(carContext, MusicPlaybackService::class.java)),
        ).buildAsync().also { browserFuture = it }

        val connected = withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
            runCatching { future.awaitFuture() }
                .getOrElse { error ->
                    if (error is CancellationException) throw error
                    throw IllegalStateException("Couldn't connect to StreamCloud's media library.", error)
                }
        }
        if (connected != null) return connected

        MediaBrowser.releaseFuture(future)
        if (browserFuture === future) browserFuture = null
        throw IllegalStateException("StreamCloud's media library did not connect in time.")
    }

    suspend fun connect() {
        browser()
    }

    suspend fun children(parentId: String, page: Int, pageSize: Int): List<MediaItem> {
        val browser = browser()
        val params = if (parentId == MusicPlaybackService.ROOT_ID) {
            LibraryParams.Builder()
                .setExtras(
                    Bundle().apply {
                        putInt(MediaConstants.EXTRAS_KEY_ROOT_CHILDREN_LIMIT, Int.MAX_VALUE)
                    },
                )
                .build()
                .also { browser.getLibraryRoot(it).awaitFuture() }
        } else {
            null
        }
        val result = browser.getChildren(parentId, page, pageSize, params).awaitFuture()
        check(result.resultCode == LibraryResult.RESULT_SUCCESS) {
            "Loading Android Auto items failed with ${result.resultCode}."
        }
        return result.value.orEmpty()
    }

    suspend fun play(item: MediaItem) {
        val browser = browser()
        browser.setMediaItem(item)
        browser.prepare()
        browser.play()
    }

    private suspend fun <T> ListenableFuture<T>.awaitFuture(): T =
        suspendCancellableCoroutine { continuation ->
            addListener(
                {
                    if (!continuation.isActive) return@addListener
                    try {
                        continuation.resume(get())
                    } catch (error: ExecutionException) {
                        continuation.resumeWithException(error.cause ?: error)
                    } catch (error: Exception) {
                        continuation.resumeWithException(error)
                    }
                },
                MoreExecutors.directExecutor(),
            )
        }

    private companion object {
        const val TAG = "CarMediaConnection"
        const val CONNECT_TIMEOUT_MS = 15_000L
    }
}

