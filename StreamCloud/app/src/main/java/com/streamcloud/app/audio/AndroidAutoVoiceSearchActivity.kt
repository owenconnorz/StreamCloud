package com.streamcloud.app.audio

import android.app.SearchManager
import android.content.Intent
import android.provider.MediaStore
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch

/**
 * Receives the legacy Assistant media-search intent and forwards it to the
 * existing MediaLibraryService voice-search path without showing the app UI.
 */
@UnstableApi
class AndroidAutoVoiceSearchActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.action != MEDIA_PLAY_FROM_SEARCH_ACTION) {
            finish()
            return
        }

        val query = androidAutoVoiceSearchQuery(intent.toAndroidAutoVoiceSearchRequest())
        lifecycleScope.launch {
            runCatching {
                val controller = MusicController.get(applicationContext)
                if (query.isNullOrBlank()) {
                    // An empty media-search request means "resume/play something".
                    controller.prepare()
                    controller.play()
                } else {
                    val request = MediaItem.Builder()
                        .setMediaId("android-auto-voice-search")
                        .setRequestMetadata(
                            MediaItem.RequestMetadata.Builder()
                                .setSearchQuery(query)
                                .build(),
                        )
                        .build()
                    controller.setMediaItems(listOf(request))
                    controller.prepare()
                    controller.play()
                }
            }.onFailure { error ->
                Log.w(TAG, "Could not handle Android Auto media-search intent", error)
            }
            finish()
        }
    }

    private fun Intent.toAndroidAutoVoiceSearchRequest() = AndroidAutoVoiceSearchRequest(
        action = action,
        query = getStringExtra(SearchManager.QUERY)
            ?.takeIf(String::isNotBlank)
            ?: getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
        title = getStringExtra(MediaStore.EXTRA_MEDIA_TITLE),
        artist = getStringExtra(MediaStore.EXTRA_MEDIA_ARTIST),
        album = getStringExtra(MediaStore.EXTRA_MEDIA_ALBUM),
        playlist = getStringExtra(MediaStore.EXTRA_MEDIA_PLAYLIST),
        genre = getStringExtra(MediaStore.EXTRA_MEDIA_GENRE),
    )

    private companion object {
        const val TAG = "AndroidAutoVoiceSearch"
    }
}
