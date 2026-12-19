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

@Entity(
    tableName = "library_items",
    primaryKeys = ["profileId", "subjectId"],
)
data class LibraryItemEntity(
    val subjectId: String,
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
    val profileId: String = "local",
)

@Entity(
    tableName = "watch_progress",
    primaryKeys = ["profileId", "key"],
)
data class WatchProgressEntity(
    val key: String, // "$subjectId:$season:$episode"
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
    val profileId: String = "local",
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

@Entity(
    tableName = "recent_searches",
    primaryKeys = ["profileId", "query"],
)
data class RecentSearchEntity(
    val query: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val profileId: String = "local",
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
    @Query("SELECT * FROM library_items WHERE profileId = :profileId AND inWatchlist = 1 ORDER BY addedAtMs DESC")
    fun observeWatchlist(profileId: String): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM library_items WHERE profileId = :profileId AND isFavorite = 1 ORDER BY addedAtMs DESC")
    fun observeFavorites(profileId: String): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM library_items WHERE profileId = :profileId AND subjectId = :subjectId LIMIT 1")
    fun observeItem(profileId: String, subjectId: String): Flow<LibraryItemEntity?>

    @Query("SELECT * FROM library_items WHERE profileId = :profileId AND subjectId = :subjectId LIMIT 1")
    suspend fun getItem(profileId: String, subjectId: String): LibraryItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: LibraryItemEntity)

    @Query("SELECT * FROM library_items WHERE profileId = :profileId")
    suspend fun getAllItemsForProfile(profileId: String): List<LibraryItemEntity>

    @Query("DELETE FROM library_items WHERE profileId = :profileId AND subjectId = :subjectId AND inWatchlist = 0 AND isFavorite = 0")
    suspend fun cleanupIfEmpty(profileId: String, subjectId: String)

    @Query("DELETE FROM library_items WHERE profileId = :profileId AND subjectId = :subjectId")
    suspend fun deleteItem(profileId: String, subjectId: String)

    @Query("DELETE FROM library_items WHERE profileId = :profileId")
    suspend fun clearAllForProfile(profileId: String)
}

@Dao
interface WatchProgressDao {
    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId ORDER BY lastWatchedAtMs DESC")
    fun observeAllHistory(profileId: String): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND completed = 0 AND positionMs > 5000 ORDER BY lastWatchedAtMs DESC LIMIT 20")
    fun observeContinueWatching(profileId: String): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND subjectId = :subjectId ORDER BY lastWatchedAtMs DESC LIMIT 1")
    fun observeLatestForSubject(profileId: String, subjectId: String): Flow<WatchProgressEntity?>

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND subjectId = :subjectId")
    fun observeAllEpisodesForSubject(profileId: String, subjectId: String): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND `key` = :key LIMIT 1")
    suspend fun getProgress(profileId: String, key: String): WatchProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: WatchProgressEntity)

    @Query("DELETE FROM watch_progress WHERE profileId = :profileId AND `key` = :key")
    suspend fun delete(profileId: String, key: String)

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId")
    suspend fun getAllHistoryForProfile(profileId: String): List<WatchProgressEntity>

    @Query("DELETE FROM watch_progress WHERE profileId = :profileId")
    suspend fun clearAllForProfile(profileId: String)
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
    @Query("SELECT * FROM recent_searches WHERE profileId = :profileId ORDER BY timestampMs DESC LIMIT 12")
    fun observeRecent(profileId: String): Flow<List<RecentSearchEntity>>

    @Query("SELECT * FROM recent_searches WHERE profileId = :profileId ORDER BY timestampMs DESC LIMIT 30")
    suspend fun getAllForProfile(profileId: String): List<RecentSearchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: RecentSearchEntity)

    @Query("DELETE FROM recent_searches WHERE profileId = :profileId")
    suspend fun clearAllForProfile(profileId: String)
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
    version = 4,
    exportSchema = false,
)
abstract class ApertureDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun watchProgressDao(): WatchProgressDao
    abstract fun providerDao(): ProviderDao
    abstract fun recentSearchDao(): RecentSearchDao
    abstract fun downloadDao(): DownloadDao
}
