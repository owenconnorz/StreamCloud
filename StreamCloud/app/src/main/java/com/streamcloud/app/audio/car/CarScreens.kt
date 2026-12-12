package com.streamcloud.app.audio.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.media.model.MediaPlaybackTemplate
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridSection
import androidx.car.app.model.Header
import androidx.car.app.model.Row
import androidx.car.app.model.RowSection
import androidx.car.app.model.Section
import androidx.car.app.model.SectionedItemTemplate
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import com.streamcloud.app.audio.MusicPlaybackService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val MAX_CAR_SCREEN_DEPTH = 4

internal fun ScreenManager.pushWithinLimit(screen: Screen) {
    if (stackSize >= MAX_CAR_SCREEN_DEPTH) pop()
    push(screen)
}

internal class CarBrowseScreen(
    carContext: CarContext,
    private val media: CarMediaConnection,
    private val parentId: String,
    private val title: CharSequence,
    private val page: Int = 0,
) : Screen(carContext) {
    private var sections: List<Section<*>>? = null
    private var loadJob: Job? = null

    private val pageSize = minOf(
        limit(ConstraintManager.CONTENT_LIMIT_TYPE_GRID),
        limit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST),
    ).minus(1).coerceAtLeast(1)

    init {
        lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    load()
                }
            },
        )
    }

    private fun load() {
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            sections = try {
                val items = media.children(parentId, page, pageSize)
                    .filterNot { it.mediaMetadata.title.isNullOrBlank() }
                val hasMore = items.size >= pageSize
                val inline = if (parentId == MusicPlaybackService.ROOT_ID && page == 0) {
                    inlineSections(items)
                } else {
                    emptyList()
                }
                inline + folderSections(items, hasMore)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.w(TAG, "Couldn't load car library section $parentId", error)
                sections ?: listOf(retrySection())
            }
            invalidate()
        }
    }

    private fun retrySection(): RowSection =
        RowSection.Builder()
            .setTitle("Android Auto")
            .addItem(
                Row.Builder()
                    .setTitle("Retry")
                    .setOnClickListener {
                        sections = null
                        invalidate()
                        load()
                    }
                    .build(),
            )
            .build()

    override fun onGetTemplate(): Template {
        val header = Header.Builder()
            .setStartHeaderAction(
                if (parentId == MusicPlaybackService.ROOT_ID && page == 0) {
                    Action.APP_ICON
                } else {
                    Action.BACK
                },
            )
            .setTitle(title)
            .build()
        val template = SectionedItemTemplate.Builder()
            .setHeader(header)
            .addAction(
                Action.Builder()
                    .setTitle("Now playing")
                    .setOnClickListener {
                        screenManager.pushWithinLimit(CarNowPlayingScreen(carContext, media))
                    }
                    .build(),
            )
        val loaded = sections ?: return template.setLoading(true).build()
        return template.setSections(loaded).build()
    }

    private suspend fun inlineSections(folders: List<MediaItem>): List<Section<*>> =
        listOf(
            MusicPlaybackService.PINNED_PLAYLISTS_ID,
            MusicPlaybackService.HOME_ID,
        ).mapNotNull { id ->
            val folder = folders.firstOrNull { it.mediaId == id } ?: return@mapNotNull null
            val items = try {
                media.children(id, 0, pageSize)
                    .filterNot { it.mediaMetadata.title.isNullOrBlank() }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.w(TAG, "Couldn't load car home shelf $id", error)
                emptyList()
            }
            if (items.isEmpty()) return@mapNotNull null
            GridSection.Builder()
                .setTitle(folder.mediaMetadata.title ?: "Music")
                .setItems(items.map(::gridItem))
                .build()
        }

    private fun folderSections(items: List<MediaItem>, hasMore: Boolean): List<Section<*>> {
        val (browsable, playable) = items.partition { it.mediaMetadata.isBrowsable == true }
        val rows = playable.map(::row) + listOfNotNull(if (hasMore) moreRow() else null)
        return buildList {
            if (browsable.isNotEmpty()) {
                add(GridSection.Builder().setItems(browsable.map(::gridItem)).build())
            }
            if (rows.isNotEmpty() || browsable.isEmpty()) {
                add(
                    RowSection.Builder()
                        .setItems(rows)
                        .setNoItemsMessage("No items")
                        .build(),
                )
            }
        }
    }

    private fun moreRow(): Row =
        Row.Builder()
            .setTitle("More")
            .setBrowsable(true)
            .setOnClickListener {
                screenManager.pushWithinLimit(
                    CarBrowseScreen(carContext, media, parentId, title, page + 1),
                )
            }
            .build()

    private fun limit(type: Int): Int =
        carContext.getCarService(ConstraintManager::class.java).getContentLimit(type)

    private fun gridItem(item: MediaItem): GridItem {
        val metadata = item.mediaMetadata
        val builder = GridItem.Builder()
            .setTitle(metadata.title?.toString().orEmpty())
            .setOnClickListener { open(item) }
        metadata.subtitle?.takeIf { it.isNotBlank() }?.let(builder::setText)
        builder.setImage(artwork(item) ?: CarIcon.APP_ICON)
        return builder.build()
    }

    private fun row(item: MediaItem): Row {
        val metadata = item.mediaMetadata
        val builder = Row.Builder()
            .setTitle(metadata.title?.toString().orEmpty())
            .setBrowsable(metadata.isBrowsable == true)
        if (!item.mediaId.startsWith(MusicPlaybackService.ERROR_PREFIX)) {
            builder.setOnClickListener { open(item) }
        }
        (metadata.subtitle ?: metadata.artist)?.takeIf { it.isNotBlank() }?.let(builder::addText)
        artwork(item)?.let { builder.setImage(it, Row.IMAGE_TYPE_LARGE) }
        return builder.build()
    }

    private fun artwork(item: MediaItem): CarIcon? =
        item.mediaMetadata.artworkUri
            ?.let { CarArtworkProvider.contentUri(carContext, it) }
            ?.let { CarIcon.Builder(IconCompat.createWithContentUri(it)).build() }

    private fun open(item: MediaItem) {
        if (item.mediaMetadata.isBrowsable == true) {
            screenManager.pushWithinLimit(
                CarBrowseScreen(
                    carContext,
                    media,
                    item.mediaId,
                    item.mediaMetadata.title ?: "Browse",
                ),
            )
            return
        }
        lifecycleScope.launch {
            try {
                media.play(item)
                screenManager.pushWithinLimit(CarNowPlayingScreen(carContext, media))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.w(TAG, "Couldn't play car item ${item.mediaId}", error)
            }
        }
    }

    private companion object {
        const val TAG = "CarBrowseScreen"
    }
}

internal class CarNowPlayingScreen(
    carContext: CarContext,
    private val media: CarMediaConnection,
) : Screen(carContext) {
    private var failed = false

    init {
        if (!media.tokenRegistered.value) {
            lifecycleScope.launch {
                try {
                    media.connect()
                    withTimeout(15_000L) { media.tokenRegistered.first { it } }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    android.util.Log.w(TAG, "Couldn't prepare the car playback screen", error)
                    failed = true
                }
                invalidate()
            }
        }
    }

    override fun onGetTemplate(): Template {
        val header = Header.Builder()
            .setStartHeaderAction(Action.BACK)
            .setTitle("Now playing")
            .build()
        if (failed) {
            return SectionedItemTemplate.Builder()
                .setHeader(header)
                .addSection(RowSection.Builder().setNoItemsMessage("Playback is unavailable").build())
                .build()
        }
        if (!media.tokenRegistered.value) {
            return SectionedItemTemplate.Builder()
                .setHeader(header)
                .setLoading(true)
                .build()
        }
        return MediaPlaybackTemplate.Builder().setHeader(header).build()
    }

    private companion object {
        const val TAG = "CarNowPlayingScreen"
    }
}

