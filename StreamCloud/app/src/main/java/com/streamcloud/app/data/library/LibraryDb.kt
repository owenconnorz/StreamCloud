package com.streamcloud.app.data.library

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.withTransaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.streamcloud.app.data.ServiceLocator
import com.streamcloud.app.data.nuvio.NuvioAccountScopeStore
import com.streamcloud.app.data.nuvio.stableKey
import java.io.File
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val url: String,
    val title: String,
    val artist: String,
    val durationSec: Long,
    val thumbnail: String?,
    @ColumnInfo(name = "liked_at") val likedAt: Long? = null,
    @ColumnInfo(name = "last_played") val lastPlayed: Long? = null,
    @ColumnInfo(name = "play_count") val playCount: Int = 0,
    @ColumnInfo(name = "local_path") val localPath: String? = null,
)

@Dao
interface TrackDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(track: TrackEntity)

    @Query("UPDATE tracks SET last_played = :ts, play_count = play_count + 1 WHERE url = :url")
    suspend fun bumpPlayed(url: String, ts: Long)

    @Query("UPDATE tracks SET liked_at = :ts WHERE url = :url")
    suspend fun setLikedAt(url: String, ts: Long?)

    @Query("UPDATE tracks SET local_path = :path WHERE url = :url")
    suspend fun setLocalPath(url: String, path: String?)

    @Query("SELECT * FROM tracks WHERE url = :url LIMIT 1")
    suspend fun byUrl(url: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE last_played IS NOT NULL ORDER BY last_played DESC LIMIT 100")
    fun recent(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE liked_at IS NOT NULL ORDER BY liked_at DESC")
    fun liked(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE local_path IS NOT NULL ORDER BY title ASC")
    fun downloaded(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE local_path IS NOT NULL ORDER BY title ASC LIMIT 30")
    suspend fun downloadedForWear(): List<TrackEntity>

    @Query(
        "SELECT * FROM tracks WHERE title LIKE :pattern ESCAPE '\\' OR artist LIKE :pattern ESCAPE '\\' " +
            "ORDER BY title ASC LIMIT :limit",
    )
    suspend fun search(pattern: String, limit: Int): List<TrackEntity>

    @Query("SELECT * FROM tracks ORDER BY play_count DESC LIMIT 30")
    fun mostPlayed(): Flow<List<TrackEntity>>

    @Query("SELECT liked_at IS NOT NULL FROM tracks WHERE url = :url")
    fun isLiked(url: String): Flow<Boolean?>

    @Query("UPDATE tracks SET last_played = NULL WHERE last_played IS NOT NULL")
    suspend fun clearRecent()
}

@Entity(tableName = "music_playlist_download_states")
data class MusicPlaylistDownloadStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "playlist_key") val playlistKey: String,
    val enabled: Boolean,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Dao
interface MusicPlaylistDownloadStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun set(state: MusicPlaylistDownloadStateEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM music_playlist_download_states WHERE playlist_key = :playlistKey AND enabled = 1)")
    fun isEnabled(playlistKey: String): Flow<Boolean>

    @Query("SELECT enabled FROM music_playlist_download_states WHERE playlist_key = :playlistKey LIMIT 1")
    suspend fun enabled(playlistKey: String): Boolean?

    @Query("DELETE FROM music_playlist_download_states WHERE playlist_key = :playlistKey")
    suspend fun remove(playlistKey: String)
}

@Entity(
    tableName = "music_download_owners",
    primaryKeys = ["owner_key", "video_id"],
    indices = [Index(value = ["video_id"])],
)
data class MusicDownloadOwnerEntity(
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "video_id") val videoId: String,
) {
    companion object {
        const val MANUAL_OWNER_KEY = "manual"
    }
}

@Dao
interface MusicDownloadOwnerDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(owner: MusicDownloadOwnerEntity)

    @Query("SELECT owner_key FROM music_download_owners WHERE video_id = :videoId")
    suspend fun ownersForVideo(videoId: String): List<String>

    @Query("SELECT video_id FROM music_download_owners WHERE owner_key = :ownerKey")
    suspend fun videoIdsForOwner(ownerKey: String): List<String>

    @Query("DELETE FROM music_download_owners WHERE owner_key = :ownerKey AND video_id = :videoId")
    suspend fun remove(ownerKey: String, videoId: String)

    @Query("DELETE FROM music_download_owners WHERE video_id = :videoId")
    suspend fun removeAllForVideo(videoId: String)
}

@Entity(
    tableName = "watch_progress",
    primaryKeys = ["tmdb_id", "media_type", "season_number", "episode_number"],
)
data class WatchProgressEntity(
    @ColumnInfo(name = "tmdb_id") val tmdbId: Long,
    val title: String,
    @ColumnInfo(name = "poster_url") val posterUrl: String?,
    @ColumnInfo(name = "media_type") val mediaType: String,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    // For CloudStream movies, stores "cs:{plugin}|||{url}|||{title}|||{poster}"
    // so Continue Watching can navigate back to the correct plugin screen.
    @ColumnInfo(name = "source_route") val sourceRoute: String? = null,
    @ColumnInfo(name = "season_number", defaultValue = "0") val seasonNumber: Int = 0,
    @ColumnInfo(name = "episode_number", defaultValue = "0") val episodeNumber: Int = 0,
)

@Dao
interface WatchProgressDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: WatchProgressEntity)


    @Query(
        "SELECT * FROM watch_progress " +
            "WHERE position_ms > 5000 " +
            "AND (duration_ms <= 0 OR (position_ms < duration_ms " +
            "AND CAST(position_ms AS REAL) / duration_ms < 0.95)) " +
            "AND NOT EXISTS (" +
            "SELECT 1 FROM watched_episodes AS watched " +
            "WHERE watched.tmdb_show_id = watch_progress.tmdb_id " +
            "AND watched.season_number = watch_progress.season_number " +
            "AND watched.episode_number = watch_progress.episode_number" +
            ") " +
            "AND NOT EXISTS (" +
            "SELECT 1 FROM watched_movies AS watched_title " +
            "WHERE watched_title.tmdb_id = watch_progress.tmdb_id " +
            "AND watched_title.media_type = watch_progress.media_type" +
            ") " +
            "ORDER BY updated_at DESC, season_number DESC, episode_number DESC LIMIT 30",
    )
    fun continueWatching(): Flow<List<WatchProgressEntity>>

    @Query(
        "SELECT * FROM watch_progress " +
            "WHERE tmdb_id = :tmdbId AND media_type = :mediaType " +
            "AND season_number > 0 AND episode_number > 0 " +
            "AND position_ms > 5000 " +
            "AND (duration_ms <= 0 OR (position_ms < duration_ms " +
            "AND CAST(position_ms AS REAL) / duration_ms < 0.95)) " +
            "AND NOT EXISTS (" +
            "SELECT 1 FROM watched_episodes AS watched " +
            "WHERE watched.tmdb_show_id = watch_progress.tmdb_id " +
            "AND watched.season_number = watch_progress.season_number " +
            "AND watched.episode_number = watch_progress.episode_number" +
            ") " +
            "AND NOT EXISTS (" +
            "SELECT 1 FROM watched_movies AS watched_title " +
            "WHERE watched_title.tmdb_id = watch_progress.tmdb_id " +
            "AND watched_title.media_type = watch_progress.media_type" +
            ") " +
            "ORDER BY updated_at DESC, season_number DESC, episode_number DESC LIMIT 1",
    )
    fun latestInProgressEpisode(tmdbId: Long, mediaType: String): Flow<WatchProgressEntity?>

    @Query("DELETE FROM watch_progress WHERE tmdb_id = :tmdbId")
    suspend fun remove(tmdbId: Long)

    @Query(
        "DELETE FROM watch_progress WHERE tmdb_id = :tmdbId AND media_type = :mediaType " +
            "AND season_number = :seasonNumber AND episode_number = :episodeNumber",
    )
    suspend fun removeKey(tmdbId: Long, mediaType: String, seasonNumber: Int, episodeNumber: Int)

    @Query(
        "SELECT * FROM watch_progress WHERE tmdb_id = :tmdbId AND media_type = :mediaType " +
            "AND season_number = :seasonNumber AND episode_number = :episodeNumber LIMIT 1",
    )
    fun observeByKey(
        tmdbId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
    ): Flow<WatchProgressEntity?>

    @Query(
        "SELECT * FROM watch_progress WHERE tmdb_id = :tmdbId AND media_type = :mediaType " +
            "AND season_number = :seasonNumber AND episode_number = :episodeNumber LIMIT 1",
    )
    suspend fun byKey(tmdbId: Long, mediaType: String, seasonNumber: Int, episodeNumber: Int): WatchProgressEntity?

    /** A network pull must not overwrite playback saved while that pull was in flight. */
    @Transaction
    suspend fun upsertRemoteIfUnchanged(
        expected: WatchProgressEntity?,
        incoming: WatchProgressEntity,
    ): Boolean {
        val current = byKey(incoming.tmdbId, incoming.mediaType, incoming.seasonNumber, incoming.episodeNumber)
        if (current != expected) return false
        upsert(incoming)
        return true
    }

    @Transaction
    suspend fun removeRemoteIfUnchanged(expected: WatchProgressEntity): Boolean {
        val current = byKey(expected.tmdbId, expected.mediaType, expected.seasonNumber, expected.episodeNumber)
        if (current != expected) return false
        removeKey(expected.tmdbId, expected.mediaType, expected.seasonNumber, expected.episodeNumber)
        return true
    }

    @Query("SELECT * FROM watch_progress WHERE tmdb_id = :tmdbId ORDER BY updated_at DESC LIMIT 1")
    suspend fun byId(tmdbId: Long): WatchProgressEntity?

    @Query("SELECT * FROM watch_progress ORDER BY updated_at DESC")
    suspend fun getAllEntries(): List<WatchProgressEntity>
}

@Entity(tableName = "watchlist")
data class WatchlistEntity(
    @PrimaryKey @ColumnInfo(name = "tmdb_id") val tmdbId: Long,
    val title: String,
    @ColumnInfo(name = "poster_url") val posterUrl: String?,
    @ColumnInfo(name = "media_type") val mediaType: String,
    @ColumnInfo(name = "added_at") val addedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "cs_plugin", defaultValue = "") val csPlugin: String = "",
    @ColumnInfo(name = "cs_url", defaultValue = "") val csUrl: String = "",
)

@Dao
interface WatchlistDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(entry: WatchlistEntity)

    @Query("DELETE FROM watchlist WHERE tmdb_id = :tmdbId")
    suspend fun remove(tmdbId: Long)

    @Query("SELECT * FROM watchlist ORDER BY added_at DESC")
    fun all(): Flow<List<WatchlistEntity>>

    @Query("SELECT COUNT(*) > 0 FROM watchlist WHERE tmdb_id = :tmdbId")
    fun isWatchlisted(tmdbId: Long): Flow<Boolean>

    @Query("SELECT * FROM watchlist WHERE tmdb_id = :tmdbId LIMIT 1")
    suspend fun byId(tmdbId: Long): WatchlistEntity?
}

@Entity(tableName = "movie_watchlists")
data class MovieWatchlistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "movie_watchlist_items",
    primaryKeys = ["watchlist_id", "tmdb_id"],
    foreignKeys = [
        ForeignKey(
            entity = MovieWatchlistEntity::class,
            parentColumns = ["id"],
            childColumns = ["watchlist_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("watchlist_id")],
)
data class MovieWatchlistItemEntity(
    @ColumnInfo(name = "watchlist_id") val watchlistId: Long,
    @ColumnInfo(name = "tmdb_id") val tmdbId: Long,
    val title: String,
    @ColumnInfo(name = "poster_url") val posterUrl: String?,
    @ColumnInfo(name = "media_type") val mediaType: String,
    @ColumnInfo(name = "added_at") val addedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "cs_plugin", defaultValue = "") val csPlugin: String = "",
    @ColumnInfo(name = "cs_url", defaultValue = "") val csUrl: String = "",
)

fun WatchlistEntity.toMovieWatchlistItem(watchlistId: Long) = MovieWatchlistItemEntity(
    watchlistId = watchlistId,
    tmdbId = tmdbId,
    title = title,
    posterUrl = posterUrl,
    mediaType = mediaType,
    addedAt = addedAt,
    csPlugin = csPlugin,
    csUrl = csUrl,
)

fun MovieWatchlistItemEntity.toWatchlistEntity() = WatchlistEntity(
    tmdbId = tmdbId,
    title = title,
    posterUrl = posterUrl,
    mediaType = mediaType,
    addedAt = addedAt,
    csPlugin = csPlugin,
    csUrl = csUrl,
)

@Dao
interface MovieWatchlistDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun create(watchlist: MovieWatchlistEntity): Long

    @Query("DELETE FROM movie_watchlists WHERE id = :watchlistId")
    suspend fun delete(watchlistId: Long)

    @Query("SELECT * FROM movie_watchlists ORDER BY created_at ASC")
    fun all(): Flow<List<MovieWatchlistEntity>>

    @Query("SELECT * FROM movie_watchlists ORDER BY created_at ASC")
    suspend fun allOnce(): List<MovieWatchlistEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addItem(item: MovieWatchlistItemEntity)

    @Query("DELETE FROM movie_watchlist_items WHERE watchlist_id = :watchlistId AND tmdb_id = :tmdbId")
    suspend fun removeItem(watchlistId: Long, tmdbId: Long)

    @Query("DELETE FROM movie_watchlist_items WHERE watchlist_id = :watchlistId AND tmdb_id IN (:tmdbIds)")
    suspend fun removeItems(watchlistId: Long, tmdbIds: List<Long>)

    @Query("DELETE FROM movie_watchlist_items WHERE watchlist_id = :watchlistId")
    suspend fun clear(watchlistId: Long)

    @Query("SELECT * FROM movie_watchlist_items WHERE watchlist_id = :watchlistId ORDER BY added_at DESC")
    fun items(watchlistId: Long): Flow<List<MovieWatchlistItemEntity>>

    @Query("SELECT * FROM movie_watchlist_items WHERE watchlist_id = :watchlistId ORDER BY added_at DESC")
    suspend fun itemsOnce(watchlistId: Long): List<MovieWatchlistItemEntity>

    @Query("SELECT watchlist_id FROM movie_watchlist_items WHERE tmdb_id = :tmdbId")
    suspend fun watchlistIdsForMovie(tmdbId: Long): List<Long>

    @Query("SELECT COUNT(*) > 0 FROM movie_watchlist_items WHERE tmdb_id = :tmdbId")
    fun isInAnyWatchlist(tmdbId: Long): Flow<Boolean>
}

suspend fun LibraryDb.reconcileMovieWatchlists(
    entry: WatchlistEntity,
    selectedListIds: Set<Long>,
) = withTransaction {
    if (0L in selectedListIds) watchlist().add(entry) else watchlist().remove(entry.tmdbId)
    movieWatchlists().allOnce().forEach { list ->
        if (list.id in selectedListIds) {
            movieWatchlists().addItem(entry.toMovieWatchlistItem(list.id))
        } else {
            movieWatchlists().removeItem(list.id, entry.tmdbId)
        }
    }
}

suspend fun LibraryDb.moveMovieWatchlistItems(
    entries: List<WatchlistEntity>,
    sourceListId: Long?,
    destinationListId: Long?,
) = withTransaction {
    entries.forEach { entry ->
        if (destinationListId == null) {
            if (watchlist().byId(entry.tmdbId) == null) watchlist().add(entry)
        } else {
            movieWatchlists().addItem(entry.toMovieWatchlistItem(destinationListId))
        }
    }
    if (sourceListId == null) entries.forEach { watchlist().remove(it.tmdbId) }
    else movieWatchlists().removeItems(sourceListId, entries.map { it.tmdbId })
}

@Entity(tableName = "local_playlists")
data class LocalPlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "playlist_tracks", primaryKeys = ["playlist_id", "track_url"])
data class PlaylistTrackEntity(
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    @ColumnInfo(name = "track_url") val trackUrl: String,
    val position: Int = 0,
    @ColumnInfo(name = "added_at") val addedAt: Long = System.currentTimeMillis(),
)

@Dao
interface LocalPlaylistDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun createPlaylist(playlist: LocalPlaylistEntity): Long

    @Query("DELETE FROM local_playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM playlist_tracks WHERE playlist_id = :id")
    suspend fun clearPlaylistTracks(id: Long)

    @Query("SELECT * FROM local_playlists ORDER BY created_at DESC")
    fun allPlaylists(): Flow<List<LocalPlaylistEntity>>

    @Query("SELECT * FROM local_playlists ORDER BY created_at DESC")
    suspend fun allPlaylistsOnce(): List<LocalPlaylistEntity>

    @Query("SELECT * FROM local_playlists WHERE id = :id LIMIT 1")
    suspend fun playlistById(id: Long): LocalPlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTrack(entry: PlaylistTrackEntity)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlist_id = :playlistId")
    suspend fun nextTrackPosition(playlistId: Long): Int

    @Query("SELECT COUNT(*) FROM playlist_tracks WHERE playlist_id = :playlistId AND track_url = :trackUrl")
    suspend fun containsTrack(playlistId: Long, trackUrl: String): Int

    /**
     * Result values are stable for command feedback: 1 added, 0 already present, -1 playlist missing.
     * The transaction serializes the duplicate check and next-position calculation.
     */
    @Transaction
    suspend fun appendTrackIfPlaylistExists(playlistId: Long, trackUrl: String): Int {
        if (playlistById(playlistId) == null) return -1
        if (containsTrack(playlistId, trackUrl) > 0) return 0
        addTrack(PlaylistTrackEntity(playlistId, trackUrl, nextTrackPosition(playlistId)))
        return 1
    }

    @Query("DELETE FROM playlist_tracks WHERE playlist_id = :playlistId AND track_url = :trackUrl")
    suspend fun removeTrack(playlistId: Long, trackUrl: String)

    @Query("""
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON t.url = pt.track_url
        WHERE pt.playlist_id = :playlistId
        ORDER BY pt.position ASC
    """)
    fun tracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>>

    @Query("SELECT COUNT(*) FROM playlist_tracks WHERE playlist_id = :playlistId")
    fun trackCount(playlistId: Long): Flow<Int>
}

@Entity(tableName = "audio_formats")
data class FormatEntity(
    @PrimaryKey @ColumnInfo(name = "video_id") val videoId: String,
    val itag: Int,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    val codecs: String,
    val bitrate: Long,
    @ColumnInfo(name = "sample_rate") val sampleRate: Int?,
    @ColumnInfo(name = "content_length") val contentLength: Long,
    @ColumnInfo(name = "loudness_db") val loudnessDb: Double?,
)

@Dao
interface FormatDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(format: FormatEntity)

    @Query("SELECT * FROM audio_formats WHERE video_id = :videoId LIMIT 1")
    suspend fun byVideoId(videoId: String): FormatEntity?
}

// ── User-defined Collections ─────────────────────────────────────────────────

@Entity(tableName = "user_collections")
data class UserCollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "cover_url") val coverUrl: String = "",
    @ColumnInfo(name = "is_pinned") val isPinned: Boolean = false,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "source_addon_id", defaultValue = "") val sourceAddonId: String = "",
    @ColumnInfo(name = "view_mode", defaultValue = "rows") val viewMode: String = "rows",
)

@Entity(tableName = "collection_folders")
data class CollectionFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "collection_id") val collectionId: Long,
    val name: String,
    @ColumnInfo(name = "cover_url") val coverUrl: String = "",
    @ColumnInfo(name = "tile_shape") val tileShape: String = "wide",
    @ColumnInfo(name = "linked_category_id") val linkedCategoryId: String = "",
    @ColumnInfo(name = "provider_type", defaultValue = "tmdb") val providerType: String = "tmdb",
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "hide_title", defaultValue = "0") val hideTitle: Boolean = false,
)

@Dao
interface UserCollectionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: UserCollectionEntity): Long

    @Query("DELETE FROM user_collections WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM user_collections ORDER BY sort_order ASC, created_at ASC")
    fun all(): Flow<List<UserCollectionEntity>>

    @Query("SELECT * FROM user_collections WHERE is_pinned = 1 ORDER BY sort_order ASC, created_at ASC")
    fun pinned(): Flow<List<UserCollectionEntity>>

    @Query("SELECT * FROM user_collections WHERE id = :id LIMIT 1")
    suspend fun byId(id: Long): UserCollectionEntity?

    @Query("UPDATE user_collections SET sort_order = :order WHERE id = :id")
    suspend fun updateOrder(id: Long, order: Int)

    @Query("SELECT * FROM user_collections WHERE source_addon_id = :addonId")
    suspend fun bySourceAddon(addonId: String): List<UserCollectionEntity>

    @Query("SELECT DISTINCT source_addon_id FROM user_collections WHERE source_addon_id != ''")
    suspend fun allSourceAddonIds(): List<String>

    @Query("DELETE FROM user_collections WHERE source_addon_id = :addonId")
    suspend fun deleteBySourceAddon(addonId: String)
}

@Dao
interface CollectionFolderDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CollectionFolderEntity): Long

    @Query("SELECT * FROM collection_folders WHERE id = :id LIMIT 1")
    suspend fun byId(id: Long): CollectionFolderEntity?

    @Query("DELETE FROM collection_folders WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM collection_folders WHERE collection_id = :collectionId")
    suspend fun deleteForCollection(collectionId: Long)

    @Query("UPDATE collection_folders SET sort_order = :order WHERE id = :id")
    suspend fun updateOrder(id: Long, order: Int)

    @Query("SELECT * FROM collection_folders WHERE collection_id = :collectionId ORDER BY sort_order ASC")
    fun forCollection(collectionId: Long): Flow<List<CollectionFolderEntity>>

    @Query("SELECT * FROM collection_folders WHERE collection_id = :collectionId ORDER BY sort_order ASC")
    suspend fun forCollectionOnce(collectionId: Long): List<CollectionFolderEntity>

    @Query("SELECT * FROM collection_folders")
    fun all(): Flow<List<CollectionFolderEntity>>
}

// ── Adult Watch History ──────────────────────────────────────────────────────

@Entity(tableName = "adult_history")
data class AdultHistoryEntity(
    @PrimaryKey val id: String,
    val title: String,
    val thumbnail: String?,
    val source: String,
    @ColumnInfo(name = "embed_url") val embedUrl: String?,
    @ColumnInfo(name = "duration_label") val durationLabel: String?,
    @ColumnInfo(name = "watched_at") val watchedAt: Long = System.currentTimeMillis(),
)

@Dao
interface AdultHistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AdultHistoryEntity)

    @Query("SELECT * FROM adult_history ORDER BY watched_at DESC LIMIT 200")
    fun all(): Flow<List<AdultHistoryEntity>>

    @Query("DELETE FROM adult_history WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM adult_history")
    suspend fun clearAll()
}

// ── Watched Movies ───────────────────────────────────────────────────────────

@Entity(tableName = "watched_movies")
data class WatchedMovieEntity(
    @PrimaryKey @ColumnInfo(name = "tmdb_id") val tmdbId: Long,
    val title: String,
    @ColumnInfo(name = "poster_url") val posterUrl: String?,
    @ColumnInfo(name = "media_type") val mediaType: String = "movie",
    @ColumnInfo(name = "watched_at") val watchedAt: Long = System.currentTimeMillis(),
)

@Dao
interface WatchedMovieDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun mark(entity: WatchedMovieEntity)

    @Query("DELETE FROM watched_movies WHERE tmdb_id = :tmdbId")
    suspend fun unmark(tmdbId: Long)

    @Query("SELECT COUNT(*) > 0 FROM watched_movies WHERE tmdb_id = :tmdbId")
    fun isWatched(tmdbId: Long): Flow<Boolean>

    @Query("SELECT * FROM watched_movies ORDER BY watched_at DESC")
    fun all(): Flow<List<WatchedMovieEntity>>
}

@Entity(
    tableName = "watched_episodes",
    primaryKeys = ["tmdb_show_id", "season_number", "episode_number"],
)
data class WatchedEpisodeEntity(
    @ColumnInfo(name = "tmdb_show_id") val tmdbShowId: Long,
    @ColumnInfo(name = "season_number") val seasonNumber: Int,
    @ColumnInfo(name = "episode_number") val episodeNumber: Int,
    @ColumnInfo(name = "show_title") val showTitle: String,
    @ColumnInfo(name = "episode_title") val episodeTitle: String? = null,
    @ColumnInfo(name = "watched_at") val watchedAt: Long = System.currentTimeMillis(),
)

@Dao
interface WatchedEpisodeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun mark(entity: WatchedEpisodeEntity)

    @Query(
        "SELECT * FROM watched_episodes WHERE tmdb_show_id = :showId " +
            "ORDER BY season_number, episode_number",
    )
    fun forShow(showId: Long): Flow<List<WatchedEpisodeEntity>>

    @Query("SELECT * FROM watched_episodes ORDER BY watched_at DESC")
    suspend fun all(): List<WatchedEpisodeEntity>
}

// ── Movie Downloads ───────────────────────────────────────────────────────────

@Entity(tableName = "movie_downloads")
data class MovieDownloadEntity(
    @PrimaryKey @ColumnInfo(name = "tmdb_id") val tmdbId: Long,
    val title: String,
    @ColumnInfo(name = "poster_url") val posterUrl: String?,
    @ColumnInfo(name = "media_type") val mediaType: String = "movie",
    @ColumnInfo(name = "stream_url") val streamUrl: String,
    @ColumnInfo(name = "file_path") val filePath: String? = null,
    val status: String = "queued",
    val progress: Float = 0f,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long = 0L,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface MovieDownloadDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MovieDownloadEntity)

    @Query("DELETE FROM movie_downloads WHERE tmdb_id = :tmdbId")
    suspend fun remove(tmdbId: Long)

    @Query("SELECT * FROM movie_downloads WHERE tmdb_id = :tmdbId LIMIT 1")
    fun watchById(tmdbId: Long): Flow<MovieDownloadEntity?>

    @Query("SELECT * FROM movie_downloads WHERE tmdb_id = :tmdbId LIMIT 1")
    suspend fun getByTmdbId(tmdbId: Long): MovieDownloadEntity?

    @Query("SELECT * FROM movie_downloads ORDER BY created_at DESC")
    fun all(): Flow<List<MovieDownloadEntity>>

    @Query("SELECT * FROM movie_downloads ORDER BY created_at DESC LIMIT 30")
    suspend fun latestForWear(): List<MovieDownloadEntity>
}

// ── Followed Artists ─────────────────────────────────────────────────────────

@Entity(tableName = "followed_artists")
data class FollowedArtistEntity(
    @PrimaryKey @ColumnInfo(name = "channel_id") val channelId: String,
    val name: String,
    val thumbnail: String? = null,
    @ColumnInfo(name = "subscriber_label") val subscriberLabel: String? = null,
    @ColumnInfo(name = "latest_release_id") val latestReleaseId: String? = null,
    @ColumnInfo(name = "followed_at") val followedAt: Long = System.currentTimeMillis(),
)

@Dao
interface FollowedArtistDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun follow(entity: FollowedArtistEntity)

    @Query("DELETE FROM followed_artists WHERE channel_id = :channelId")
    suspend fun unfollow(channelId: String)

    @Query("SELECT * FROM followed_artists ORDER BY followed_at DESC")
    fun all(): Flow<List<FollowedArtistEntity>>

    @Query("SELECT COUNT(*) > 0 FROM followed_artists WHERE channel_id = :channelId")
    fun isFollowed(channelId: String): Flow<Boolean>

    @Query("UPDATE followed_artists SET latest_release_id = :latestId WHERE channel_id = :channelId")
    suspend fun updateLatestRelease(channelId: String, latestId: String)
}

// ── Database ─────────────────────────────────────────────────────────────────

@Database(
    entities = [
        TrackEntity::class,
        MusicPlaylistDownloadStateEntity::class,
        MusicDownloadOwnerEntity::class,
        WatchProgressEntity::class,
        WatchlistEntity::class,
        MovieWatchlistEntity::class,
        MovieWatchlistItemEntity::class,
        LocalPlaylistEntity::class,
        PlaylistTrackEntity::class,
        FormatEntity::class,
        UserCollectionEntity::class,
        CollectionFolderEntity::class,
        AdultHistoryEntity::class,
        FollowedArtistEntity::class,
        WatchedMovieEntity::class,
        WatchedEpisodeEntity::class,
        MovieDownloadEntity::class,
    ],
    version = 20,
    exportSchema = false,
)
abstract class LibraryDb : RoomDatabase() {
    abstract fun tracks(): TrackDao
    abstract fun musicPlaylistDownloadStates(): MusicPlaylistDownloadStateDao
    abstract fun musicDownloadOwners(): MusicDownloadOwnerDao
    abstract fun watchProgress(): WatchProgressDao
    abstract fun watchlist(): WatchlistDao
    abstract fun movieWatchlists(): MovieWatchlistDao
    abstract fun localPlaylists(): LocalPlaylistDao
    abstract fun formats(): FormatDao
    abstract fun userCollections(): UserCollectionDao
    abstract fun collectionFolders(): CollectionFolderDao
    abstract fun adultHistory(): AdultHistoryDao
    abstract fun followedArtists(): FollowedArtistDao
    abstract fun watchedMovies(): WatchedMovieDao
    abstract fun watchedEpisodes(): WatchedEpisodeDao
    abstract fun movieDownloads(): MovieDownloadDao

    companion object {
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE watchlist ADD COLUMN cs_plugin TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE watchlist ADD COLUMN cs_url TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE collection_folders ADD COLUMN provider_type TEXT NOT NULL DEFAULT 'tmdb'"
                )
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE watch_progress ADD COLUMN source_route TEXT")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE user_collections ADD COLUMN source_addon_id TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // source_addon_id was added in MIGRATION_9_10 but the device's original v11
                // DB may predate that column — add it safely with a try/catch because SQLite
                // has no ALTER TABLE ... ADD COLUMN IF NOT EXISTS syntax.
                try {
                    db.execSQL(
                        "ALTER TABLE user_collections ADD COLUMN source_addon_id TEXT NOT NULL DEFAULT ''"
                    )
                } catch (_: Exception) {
                    // Column already exists — nothing to do.
                }
                // Create new tables; IF NOT EXISTS is safe for devices that already have them.
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS adult_history (
                        id TEXT PRIMARY KEY NOT NULL,
                        title TEXT NOT NULL,
                        thumbnail TEXT,
                        source TEXT NOT NULL,
                        embed_url TEXT,
                        duration_label TEXT,
                        watched_at INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS followed_artists (
                        channel_id TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        thumbnail TEXT,
                        subscriber_label TEXT,
                        latest_release_id TEXT,
                        followed_at INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS adult_history (
                        id TEXT PRIMARY KEY NOT NULL,
                        title TEXT NOT NULL,
                        thumbnail TEXT,
                        source TEXT NOT NULL,
                        embed_url TEXT,
                        duration_label TEXT,
                        watched_at INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS followed_artists (
                        channel_id TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        thumbnail TEXT,
                        subscriber_label TEXT,
                        latest_release_id TEXT,
                        followed_at INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS user_collections (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        cover_url TEXT NOT NULL DEFAULT '',
                        is_pinned INTEGER NOT NULL DEFAULT 0,
                        sort_order INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS collection_folders (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        collection_id INTEGER NOT NULL,
                        name TEXT NOT NULL,
                        cover_url TEXT NOT NULL DEFAULT '',
                        tile_shape TEXT NOT NULL DEFAULT 'wide',
                        linked_category_id TEXT NOT NULL DEFAULT '',
                        sort_order INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS watched_movies (
                        tmdb_id INTEGER PRIMARY KEY NOT NULL,
                        title TEXT NOT NULL,
                        poster_url TEXT,
                        media_type TEXT NOT NULL DEFAULT 'movie',
                        watched_at INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS movie_downloads (
                        tmdb_id INTEGER PRIMARY KEY NOT NULL,
                        title TEXT NOT NULL,
                        poster_url TEXT,
                        media_type TEXT NOT NULL DEFAULT 'movie',
                        stream_url TEXT NOT NULL,
                        file_path TEXT,
                        status TEXT NOT NULL DEFAULT 'queued',
                        progress REAL NOT NULL DEFAULT 0,
                        size_bytes INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE collection_folders ADD COLUMN hide_title INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_collections ADD COLUMN view_mode TEXT NOT NULL DEFAULT 'rows'")
            }
        }

        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS movie_watchlists (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        created_at INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS movie_watchlist_items (
                        watchlist_id INTEGER NOT NULL,
                        tmdb_id INTEGER NOT NULL,
                        title TEXT NOT NULL,
                        poster_url TEXT,
                        media_type TEXT NOT NULL,
                        added_at INTEGER NOT NULL,
                        cs_plugin TEXT NOT NULL DEFAULT '',
                        cs_url TEXT NOT NULL DEFAULT '',
                        PRIMARY KEY(watchlist_id, tmdb_id),
                        FOREIGN KEY(watchlist_id) REFERENCES movie_watchlists(id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_movie_watchlist_items_watchlist_id " +
                        "ON movie_watchlist_items(watchlist_id)",
                )
            }
        }

        private val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Remove local collections previously imported from Stremio. Keep the
                // Nuvio-owned dataset intact; the migration never touches remote data.
                db.execSQL("CREATE TEMP TABLE stremio_collection_cleanup_ids (id INTEGER PRIMARY KEY NOT NULL)")
                db.execSQL(
                    """
                    INSERT INTO stremio_collection_cleanup_ids (id)
                    SELECT DISTINCT collections.id
                    FROM user_collections AS collections
                    WHERE collections.source_addon_id != '__nuvio__'
                      AND EXISTS (
                          SELECT 1
                          FROM collection_folders AS folders
                          WHERE folders.collection_id = collections.id
                            AND LOWER(folders.provider_type) = 'stremio'
                      )
                    """.trimIndent(),
                )
                db.execSQL(
                    "DELETE FROM collection_folders WHERE collection_id IN " +
                        "(SELECT id FROM stremio_collection_cleanup_ids)",
                )
                db.execSQL(
                    "DELETE FROM user_collections WHERE id IN " +
                        "(SELECT id FROM stremio_collection_cleanup_ids)",
                )
                db.execSQL("DROP TABLE stremio_collection_cleanup_ids")
            }
        }

        private val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS watched_episodes (
                        tmdb_show_id INTEGER NOT NULL,
                        season_number INTEGER NOT NULL,
                        episode_number INTEGER NOT NULL,
                        show_title TEXT NOT NULL,
                        episode_title TEXT,
                        watched_at INTEGER NOT NULL,
                        PRIMARY KEY(tmdb_show_id, season_number, episode_number)
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE watch_progress_new (
                        tmdb_id INTEGER NOT NULL,
                        title TEXT NOT NULL,
                        poster_url TEXT,
                        media_type TEXT NOT NULL,
                        position_ms INTEGER NOT NULL,
                        duration_ms INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        source_route TEXT,
                        season_number INTEGER NOT NULL DEFAULT 0,
                        episode_number INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(tmdb_id, media_type, season_number, episode_number)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO watch_progress_new (
                        tmdb_id, title, poster_url, media_type, position_ms, duration_ms,
                        updated_at, source_route, season_number, episode_number
                    )
                    SELECT tmdb_id, title, poster_url, media_type, position_ms, duration_ms,
                           updated_at, source_route, 0, 0
                    FROM watch_progress
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE watch_progress")
                db.execSQL("ALTER TABLE watch_progress_new RENAME TO watch_progress")
            }
        }

        private const val LEGACY_DATABASE_NAME = "streamcloud-library.db"
        private const val PROFILE_DATABASE_PREFIX = "streamcloud-profile-"
        private const val NUVIO_DATABASE_PREFIX = "streamcloud-nuvio-"
        private const val PROFILE_PREFS = "sc_profiles"
        private const val LEGACY_MIGRATION_TARGET = "legacy_library_migrated_to"
        private const val NUVIO_LEGACY_OWNER_PREFIX = "nuvio_legacy_owner_"

        @Volatile private var INSTANCES: MutableMap<String, LibraryDb> = mutableMapOf()

        fun get(context: Context): LibraryDb {
            val appContext = context.applicationContext
            val profileRepo = ServiceLocator.get(appContext).profiles
            val profileId = (
                profileRepo.currentActiveId()
                    ?: profileRepo.currentProfiles().firstOrNull()?.id
            ).takeIf { !it.isNullOrBlank() } ?: "default"
            return getForProfile(
                context = appContext,
                profileId = profileId,
                userId = NuvioAccountScopeStore.currentUserId(appContext),
            )
        }

        /**
         * Select the local library for a specific Nuvio account and StreamCloud
         * profile. The first account to use a profile inherits its existing
         * profile database; later accounts start with their own retained copy.
         */
        fun getForProfile(context: Context, profileId: String, userId: String): LibraryDb {
            val appContext = context.applicationContext
            val normalizedProfileId = profileId.takeIf { it.isNotBlank() } ?: "default"
            val normalizedUserId = userId.trim()
            val baseName = databaseName(normalizedProfileId)
            val databaseName = databaseName(normalizedProfileId, normalizedUserId)
            return synchronized(this) {
                INSTANCES[databaseName] ?: run {
                    if (normalizedUserId.isBlank()) {
                        migrateLegacyDatabaseIfNeeded(appContext, normalizedProfileId, databaseName)
                    } else {
                        migrateLegacyDatabaseIfNeeded(appContext, normalizedProfileId, baseName)
                        migrateProfileDatabaseToFirstAccount(
                            context = appContext,
                            profileId = normalizedProfileId,
                            userId = normalizedUserId,
                            sourceName = baseName,
                            targetName = databaseName,
                        )
                    }
                    Room.databaseBuilder(
                        appContext, LibraryDb::class.java, databaseName,
                    ).addMigrations(
                        MIGRATION_13_14,
                        MIGRATION_14_15,
                        MIGRATION_15_16,
                        MIGRATION_16_17,
                        MIGRATION_17_18,
                        MIGRATION_18_19,
                        MIGRATION_19_20,
                    )
                        .fallbackToDestructiveMigration()
                        .build()
                        .also { INSTANCES[databaseName] = it }
                }
            }
        }

        private val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS music_playlist_download_states (
                        playlist_key TEXT NOT NULL,
                        enabled INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY(playlist_key)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS music_download_owners (
                        owner_key TEXT NOT NULL,
                        video_id TEXT NOT NULL,
                        PRIMARY KEY(owner_key, video_id)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_music_download_owners_video_id " +
                        "ON music_download_owners(video_id)",
                )
            }
        }

        private fun databaseName(profileId: String, userId: String = ""): String {
            val safeId = profileId
                .lowercase()
                .replace(Regex("[^a-z0-9_-]"), "_")
                .take(48)
                .ifBlank { "default" }
            if (userId.isNotBlank()) {
                val accountKey = stableKey(userId).take(16)
                return "$NUVIO_DATABASE_PREFIX$accountKey-$safeId.db"
            }
            return if (safeId == "default") {
                LEGACY_DATABASE_NAME
            } else {
                "$PROFILE_DATABASE_PREFIX$safeId.db"
            }
        }

        private fun migrateProfileDatabaseToFirstAccount(
            context: Context,
            profileId: String,
            userId: String,
            sourceName: String,
            targetName: String,
        ) {
            val prefs = context.getSharedPreferences(PROFILE_PREFS, Context.MODE_PRIVATE)
            val ownerKey = "$NUVIO_LEGACY_OWNER_PREFIX${stableKey(profileId).take(16)}"
            val owner = prefs.getString(ownerKey, null)
            if (owner != null && owner != userId) return

            val source = context.getDatabasePath(sourceName)
            val target = context.getDatabasePath(targetName)
            if (!target.exists() && source.exists()) {
                // Flush SQLite's WAL before copying the profile's existing data
                // into its first Nuvio account database.
                INSTANCES.remove(sourceName)?.close()
                target.parentFile?.mkdirs()
                source.copyTo(target, overwrite = false)
                copyDatabaseSidecar(source, target, "-wal")
                copyDatabaseSidecar(source, target, "-shm")
            }
            if (owner == null) {
                check(prefs.edit().putString(ownerKey, userId).commit()) {
                    "Could not persist the first Nuvio account for the local library"
                }
            }
        }

        /**
         * Existing installs have one unscoped database. Give that data to the first
         * profile that opens the new profile-scoped storage instead of silently
         * throwing it away. Other profiles start with their own empty database.
         */
        private fun migrateLegacyDatabaseIfNeeded(
            context: Context,
            profileId: String,
            targetName: String,
        ) {
            if (targetName == LEGACY_DATABASE_NAME) return
            val prefs = context.getSharedPreferences(PROFILE_PREFS, Context.MODE_PRIVATE)
            if (prefs.getString(LEGACY_MIGRATION_TARGET, null) != null) return

            val source = context.getDatabasePath(LEGACY_DATABASE_NAME)
            val target = context.getDatabasePath(targetName)
            if (!source.exists() || target.exists()) return

            target.parentFile?.mkdirs()
            source.copyTo(target, overwrite = false)
            copyDatabaseSidecar(source, target, "-wal")
            copyDatabaseSidecar(source, target, "-shm")
            prefs.edit().putString(LEGACY_MIGRATION_TARGET, profileId).apply()
        }

        private fun copyDatabaseSidecar(source: File, target: File, suffix: String) {
            val sidecar = File(source.path + suffix)
            if (sidecar.exists()) {
                sidecar.copyTo(File(target.path + suffix), overwrite = false)
            }
        }
    }
}
