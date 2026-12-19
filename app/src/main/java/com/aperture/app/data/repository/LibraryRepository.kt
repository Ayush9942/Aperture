package com.aperture.app.data.repository

import com.aperture.app.data.local.LibraryDao
import com.aperture.app.data.local.LibraryItemEntity
import com.aperture.app.data.local.RecentSearchDao
import com.aperture.app.data.local.RecentSearchEntity
import com.aperture.app.data.local.WatchProgressDao
import com.aperture.app.data.local.WatchProgressEntity
import com.aperture.app.domain.model.MediaItem
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepository @Inject constructor(
    private val libraryDao: LibraryDao,
    private val watchProgressDao: WatchProgressDao,
    private val recentSearchDao: RecentSearchDao,
) {
    fun observeWatchlist(): Flow<List<LibraryItemEntity>> = libraryDao.observeWatchlist()
    fun observeFavorites(): Flow<List<LibraryItemEntity>> = libraryDao.observeFavorites()
    fun observeItem(subjectId: String): Flow<LibraryItemEntity?> = libraryDao.observeItem(subjectId)

    fun observeContinueWatching(): Flow<List<WatchProgressEntity>> = watchProgressDao.observeContinueWatching()
    fun observeHistory(): Flow<List<WatchProgressEntity>> = watchProgressDao.observeAllHistory()
    fun observeLatestProgress(subjectId: String): Flow<WatchProgressEntity?> =
        watchProgressDao.observeLatestForSubject(subjectId)
    fun observeEpisodeProgress(subjectId: String): Flow<List<WatchProgressEntity>> =
        watchProgressDao.observeAllEpisodesForSubject(subjectId)

    fun observeRecentSearches(): Flow<List<RecentSearchEntity>> = recentSearchDao.observeRecent()

    suspend fun toggleWatchlist(item: MediaItem) {
        val existing = libraryDao.getItem(item.id)
        if (existing == null) {
            libraryDao.upsert(
                LibraryItemEntity(
                    subjectId = item.id,
                    detailPath = item.detailPath,
                    title = item.title,
                    posterUrl = item.posterUrl,
                    backdropUrl = item.backdropUrl,
                    releaseYear = item.releaseYear,
                    rating = item.rating,
                    categoryValue = item.category.subjectTypeValue,
                    genresCsv = item.genres.joinToString(","),
                    inWatchlist = true,
                    isFavorite = false,
                )
            )
        } else {
            libraryDao.upsert(existing.copy(inWatchlist = !existing.inWatchlist, addedAtMs = System.currentTimeMillis()))
            libraryDao.cleanupIfEmpty(item.id)
        }
    }

    suspend fun toggleFavorite(item: MediaItem) {
        val existing = libraryDao.getItem(item.id)
        if (existing == null) {
            libraryDao.upsert(
                LibraryItemEntity(
                    subjectId = item.id,
                    detailPath = item.detailPath,
                    title = item.title,
                    posterUrl = item.posterUrl,
                    backdropUrl = item.backdropUrl,
                    releaseYear = item.releaseYear,
                    rating = item.rating,
                    categoryValue = item.category.subjectTypeValue,
                    genresCsv = item.genres.joinToString(","),
                    inWatchlist = false,
                    isFavorite = true,
                )
            )
        } else {
            libraryDao.upsert(existing.copy(isFavorite = !existing.isFavorite, addedAtMs = System.currentTimeMillis()))
            libraryDao.cleanupIfEmpty(item.id)
        }
    }

    suspend fun saveWatchProgress(
        subjectId: String,
        detailPath: String,
        title: String,
        posterUrl: String,
        backdropUrl: String,
        categoryValue: Int,
        season: Int,
        episode: Int,
        positionMs: Long,
        durationMs: Long,
    ) {
        val key = "$subjectId:$season:$episode"
        val completed = durationMs > 0 && positionMs >= (durationMs * 0.92f).toLong()
        watchProgressDao.upsert(
            WatchProgressEntity(
                key = key,
                subjectId = subjectId,
                detailPath = detailPath,
                title = title,
                posterUrl = posterUrl,
                backdropUrl = backdropUrl,
                categoryValue = categoryValue,
                season = season,
                episode = episode,
                positionMs = positionMs,
                durationMs = durationMs,
                lastWatchedAtMs = System.currentTimeMillis(),
                completed = completed,
            )
        )
    }

    suspend fun getSavedPositionMs(subjectId: String, season: Int, episode: Int): Long {
        return watchProgressDao.getProgress("$subjectId:$season:$episode")?.positionMs ?: 0L
    }

    suspend fun clearHistory() {
        watchProgressDao.clearAll()
    }

    suspend fun recordSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            recentSearchDao.insert(RecentSearchEntity(trimmed))
        }
    }

    suspend fun clearSearchHistory() {
        recentSearchDao.clearAll()
    }

    suspend fun getAllLibraryItems(): List<LibraryItemEntity> = libraryDao.getAllItems()

    suspend fun getAllWatchHistory(): List<WatchProgressEntity> = watchProgressDao.getAllHistory()

    suspend fun upsertCloudLibraryItem(item: LibraryItemEntity) {
        val existing = libraryDao.getItem(item.subjectId)
        if (existing == null || item.addedAtMs >= existing.addedAtMs) {
            libraryDao.upsert(item)
            libraryDao.cleanupIfEmpty(item.subjectId)
        }
    }

    suspend fun upsertCloudProgress(progress: WatchProgressEntity) {
        val existing = watchProgressDao.getProgress(progress.key)
        if (existing == null || progress.lastWatchedAtMs >= existing.lastWatchedAtMs) {
            watchProgressDao.upsert(progress)
        }
    }
}
