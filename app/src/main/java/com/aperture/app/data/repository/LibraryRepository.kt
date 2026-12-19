package com.aperture.app.data.repository

import com.aperture.app.data.cloud.ActiveProfileStore
import com.aperture.app.data.local.LibraryDao
import com.aperture.app.data.local.LibraryItemEntity
import com.aperture.app.data.local.RecentSearchDao
import com.aperture.app.data.local.RecentSearchEntity
import com.aperture.app.data.local.WatchProgressDao
import com.aperture.app.data.local.WatchProgressEntity
import com.aperture.app.domain.model.MediaItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flatMapLatest
import javax.inject.Inject
import javax.inject.Singleton

sealed class ProfileMutationEvent {
    data class LibraryUpsert(val profileKey: String, val item: LibraryItemEntity) : ProfileMutationEvent()
    data class LibraryDelete(val profileKey: String, val subjectId: String) : ProfileMutationEvent()
    data class ProgressUpsert(val profileKey: String, val progress: WatchProgressEntity) : ProfileMutationEvent()
    data class HistoryCleared(val profileKey: String) : ProfileMutationEvent()
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class LibraryRepository @Inject constructor(
    private val libraryDao: LibraryDao,
    private val watchProgressDao: WatchProgressDao,
    private val recentSearchDao: RecentSearchDao,
    private val activeProfileStore: ActiveProfileStore,
) {
    private val _mutationEvents = MutableSharedFlow<ProfileMutationEvent>(extraBufferCapacity = 64)
    val mutationEvents: SharedFlow<ProfileMutationEvent> = _mutationEvents.asSharedFlow()

    fun observeWatchlist(): Flow<List<LibraryItemEntity>> =
        activeProfileStore.activeProfileKey.flatMapLatest { key -> libraryDao.observeWatchlist(key) }

    fun observeFavorites(): Flow<List<LibraryItemEntity>> =
        activeProfileStore.activeProfileKey.flatMapLatest { key -> libraryDao.observeFavorites(key) }

    fun observeItem(subjectId: String): Flow<LibraryItemEntity?> =
        activeProfileStore.activeProfileKey.flatMapLatest { key -> libraryDao.observeItem(key, subjectId) }

    fun observeContinueWatching(): Flow<List<WatchProgressEntity>> =
        activeProfileStore.activeProfileKey.flatMapLatest { key -> watchProgressDao.observeContinueWatching(key) }

    fun observeHistory(): Flow<List<WatchProgressEntity>> =
        activeProfileStore.activeProfileKey.flatMapLatest { key -> watchProgressDao.observeAllHistory(key) }

    fun observeLatestProgress(subjectId: String): Flow<WatchProgressEntity?> =
        activeProfileStore.activeProfileKey.flatMapLatest { key -> watchProgressDao.observeLatestForSubject(key, subjectId) }

    fun observeEpisodeProgress(subjectId: String): Flow<List<WatchProgressEntity>> =
        activeProfileStore.activeProfileKey.flatMapLatest { key -> watchProgressDao.observeAllEpisodesForSubject(key, subjectId) }

    fun observeRecentSearches(): Flow<List<RecentSearchEntity>> =
        activeProfileStore.activeProfileKey.flatMapLatest { key -> recentSearchDao.observeRecent(key) }

    suspend fun toggleWatchlist(item: MediaItem) {
        val profileKey = activeProfileStore.currentKey()
        val existing = libraryDao.getItem(profileKey, item.id)
        val updated = if (existing == null) {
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
                addedAtMs = System.currentTimeMillis(),
                profileId = profileKey,
            )
        } else {
            existing.copy(
                inWatchlist = !existing.inWatchlist,
                addedAtMs = System.currentTimeMillis(),
                profileId = profileKey,
            )
        }
        libraryDao.upsert(updated)
        if (!updated.inWatchlist && !updated.isFavorite) {
            libraryDao.deleteItem(profileKey, item.id)
            _mutationEvents.tryEmit(ProfileMutationEvent.LibraryDelete(profileKey, item.id))
        } else {
            _mutationEvents.tryEmit(ProfileMutationEvent.LibraryUpsert(profileKey, updated))
        }
    }

    suspend fun toggleFavorite(item: MediaItem) {
        val profileKey = activeProfileStore.currentKey()
        val existing = libraryDao.getItem(profileKey, item.id)
        val updated = if (existing == null) {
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
                addedAtMs = System.currentTimeMillis(),
                profileId = profileKey,
            )
        } else {
            existing.copy(
                isFavorite = !existing.isFavorite,
                addedAtMs = System.currentTimeMillis(),
                profileId = profileKey,
            )
        }
        libraryDao.upsert(updated)
        if (!updated.inWatchlist && !updated.isFavorite) {
            libraryDao.deleteItem(profileKey, item.id)
            _mutationEvents.tryEmit(ProfileMutationEvent.LibraryDelete(profileKey, item.id))
        } else {
            _mutationEvents.tryEmit(ProfileMutationEvent.LibraryUpsert(profileKey, updated))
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
        val profileKey = activeProfileStore.currentKey()
        val key = "$subjectId:$season:$episode"
        val completed = durationMs > 0 && positionMs >= (durationMs * 0.92f).toLong()
        val entity = WatchProgressEntity(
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
            profileId = profileKey,
        )
        watchProgressDao.upsert(entity)
        _mutationEvents.tryEmit(ProfileMutationEvent.ProgressUpsert(profileKey, entity))
    }

    suspend fun getSavedPositionMs(subjectId: String, season: Int, episode: Int): Long {
        val profileKey = activeProfileStore.currentKey()
        return watchProgressDao.getProgress(profileKey, "$subjectId:$season:$episode")?.positionMs ?: 0L
    }

    suspend fun clearHistory() {
        val profileKey = activeProfileStore.currentKey()
        watchProgressDao.clearAllForProfile(profileKey)
        _mutationEvents.tryEmit(ProfileMutationEvent.HistoryCleared(profileKey))
    }

    suspend fun recordSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            val profileKey = activeProfileStore.currentKey()
            recentSearchDao.insert(RecentSearchEntity(query = trimmed, profileId = profileKey))
        }
    }

    suspend fun clearSearchHistory() {
        val profileKey = activeProfileStore.currentKey()
        recentSearchDao.clearAllForProfile(profileKey)
    }

    suspend fun getAllLibraryItemsForProfile(profileKey: String): List<LibraryItemEntity> =
        libraryDao.getAllItemsForProfile(profileKey)

    suspend fun getAllWatchHistoryForProfile(profileKey: String): List<WatchProgressEntity> =
        watchProgressDao.getAllHistoryForProfile(profileKey)

    suspend fun upsertCloudLibraryItem(profileKey: String, item: LibraryItemEntity) {
        val scoped = item.copy(profileId = profileKey)
        val existing = libraryDao.getItem(profileKey, scoped.subjectId)
        if (existing == null || scoped.addedAtMs >= existing.addedAtMs) {
            libraryDao.upsert(scoped)
            libraryDao.cleanupIfEmpty(profileKey, scoped.subjectId)
        }
    }

    suspend fun upsertCloudProgress(profileKey: String, progress: WatchProgressEntity) {
        val scoped = progress.copy(profileId = profileKey)
        val existing = watchProgressDao.getProgress(profileKey, scoped.key)
        if (existing == null || scoped.lastWatchedAtMs >= existing.lastWatchedAtMs) {
            watchProgressDao.upsert(scoped)
        }
    }

    suspend fun clearLocalDataForProfile(profileKey: String) {
        libraryDao.clearAllForProfile(profileKey)
        watchProgressDao.clearAllForProfile(profileKey)
        recentSearchDao.clearAllForProfile(profileKey)
    }
}
