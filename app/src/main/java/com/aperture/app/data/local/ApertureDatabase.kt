package com.aperture.app.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "library_items")
data class LibraryItemEntity(
    @PrimaryKey val subjectId: String,
    val detailPath: String = "",
    val title: String,
    val posterUrl: String,
    val backdropUrl: String,
    val releaseYear: String,
    val rating: String,
    val categoryValue: Int,
    val genresCsv: String,
    val inWatchlist: Boolean = false,
    val isFavorite: Boolean = false,
    val addedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "watch_progress")
data class WatchProgressEntity(
    @PrimaryKey val key: String, // "$subjectId:$season:$episode"
    val subjectId: String,
    val detailPath: String = "",
    val title: String,
    val posterUrl: String,
    val backdropUrl: String,
    val categoryValue: Int,
    val season: Int,
    val episode: Int,
    val positionMs: Long,
    val durationMs: Long,
    val lastWatchedAtMs: Long = System.currentTimeMillis(),
    val completed: Boolean = false,
)

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val baseUrl: String,
    val type: String, // "BUILTIN_PRIMARY", "CUSTOM_REST", "CUSTOM_JSON"
    val isEnabled: Boolean = true,
    val priority: Int = 0,
)

@Entity(tableName = "recent_searches")
data class RecentSearchEntity(
    @PrimaryKey val query: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val downloadId: Long,
    val subjectId: String,
    val detailPath: String = "",
    val title: String,
    val posterUrl: String,
    val backdropUrl: String,
    val categoryValue: Int,
    val season: Int,
    val episode: Int,
    val qualityLabel: String,
    val audioLabel: String = "",
    val subtitleLabel: String = "",
    val subtitleDownloadId: Long = -1L,
    val relativePath: String,
    val fileName: String,
    val sizeBytes: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Dao
interface LibraryDao {
    @Query("SELECT * FROM library_items WHERE inWatchlist = 1 ORDER BY addedAtMs DESC")
    fun observeWatchlist(): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM library_items WHERE isFavorite = 1 ORDER BY addedAtMs DESC")
    fun observeFavorites(): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM library_items WHERE subjectId = :subjectId LIMIT 1")
    fun observeItem(subjectId: String): Flow<LibraryItemEntity?>

    @Query("SELECT * FROM library_items WHERE subjectId = :subjectId LIMIT 1")
    suspend fun getItem(subjectId: String): LibraryItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: LibraryItemEntity)

    @Query("SELECT * FROM library_items")
    suspend fun getAllItems(): List<LibraryItemEntity>

    @Query("DELETE FROM library_items WHERE subjectId = :subjectId AND inWatchlist = 0 AND isFavorite = 0")
    suspend fun cleanupIfEmpty(subjectId: String)
}

@Dao
interface WatchProgressDao {
    @Query("SELECT * FROM watch_progress ORDER BY lastWatchedAtMs DESC")
    fun observeAllHistory(): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE completed = 0 AND positionMs > 5000 ORDER BY lastWatchedAtMs DESC LIMIT 20")
    fun observeContinueWatching(): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE subjectId = :subjectId ORDER BY lastWatchedAtMs DESC LIMIT 1")
    fun observeLatestForSubject(subjectId: String): Flow<WatchProgressEntity?>

    @Query("SELECT * FROM watch_progress WHERE subjectId = :subjectId")
    fun observeAllEpisodesForSubject(subjectId: String): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE `key` = :key LIMIT 1")
    suspend fun getProgress(key: String): WatchProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: WatchProgressEntity)

    @Query("DELETE FROM watch_progress WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("SELECT * FROM watch_progress")
    suspend fun getAllHistory(): List<WatchProgressEntity>

    @Query("DELETE FROM watch_progress")
    suspend fun clearAll()
}

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY priority ASC, name ASC")
    fun observeProviders(): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers WHERE isEnabled = 1 ORDER BY priority ASC")
    suspend fun getEnabledProviders(): List<ProviderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(provider: ProviderEntity)

    @Query("UPDATE providers SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM providers WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM providers")
    suspend fun count(): Int
}

@Dao
interface RecentSearchDao {
    @Query("SELECT * FROM recent_searches ORDER BY timestampMs DESC LIMIT 12")
    fun observeRecent(): Flow<List<RecentSearchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: RecentSearchEntity)

    @Query("DELETE FROM recent_searches")
    suspend fun clearAll()
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE subjectId = :subjectId ORDER BY season ASC, episode ASC")
    fun observeForSubject(subjectId: String): Flow<List<DownloadEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DownloadEntity)

    @Query("DELETE FROM downloads WHERE downloadId = :downloadId")
    suspend fun deleteById(downloadId: Long)
}

@Database(
    entities = [
        LibraryItemEntity::class,
        WatchProgressEntity::class,
        ProviderEntity::class,
        RecentSearchEntity::class,
        DownloadEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class ApertureDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun watchProgressDao(): WatchProgressDao
    abstract fun providerDao(): ProviderDao
    abstract fun recentSearchDao(): RecentSearchDao
    abstract fun downloadDao(): DownloadDao
}
