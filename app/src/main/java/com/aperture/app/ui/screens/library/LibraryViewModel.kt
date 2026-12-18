package com.aperture.app.ui.screens.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aperture.app.data.local.LibraryItemEntity
import com.aperture.app.data.local.WatchProgressEntity
import com.aperture.app.data.preferences.UserPreferencesRepository
import com.aperture.app.data.repository.LibraryRepository
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.MediaCategory
import com.aperture.app.domain.model.MediaItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val allowNsfwFlow = preferencesRepository.preferences
        .map { it.allowNsfwContent }
        .distinctUntilChanged()

    val continueWatching: StateFlow<List<WatchProgressEntity>> =
        combine(libraryRepository.observeContinueWatching(), allowNsfwFlow) { list, allowNsfw ->
            if (allowNsfw) list else list.filter { ContentSafetyFilter.isSafeMetadata(it.title, it.detailPath) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchlist: StateFlow<List<MediaItem>> =
        combine(libraryRepository.observeWatchlist(), allowNsfwFlow) { list, allowNsfw ->
            list.map { it.toMediaItem() }.let { items ->
                if (allowNsfw) items else items.filter { ContentSafetyFilter.isSafe(it) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favorites: StateFlow<List<MediaItem>> =
        combine(libraryRepository.observeFavorites(), allowNsfwFlow) { list, allowNsfw ->
            list.map { it.toMediaItem() }.let { items ->
                if (allowNsfw) items else items.filter { ContentSafetyFilter.isSafe(it) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<WatchProgressEntity>> =
        combine(libraryRepository.observeHistory(), allowNsfwFlow) { list, allowNsfw ->
            if (allowNsfw) list else list.filter { ContentSafetyFilter.isSafeMetadata(it.title, it.detailPath) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun clearHistory() {
        viewModelScope.launch {
            libraryRepository.clearHistory()
        }
    }

    private fun LibraryItemEntity.toMediaItem(): MediaItem = MediaItem(
        id = subjectId,
        detailPath = detailPath,
        title = title,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        releaseYear = releaseYear,
        rating = rating,
        genres = genresCsv.split(",").filter { it.isNotBlank() },
        category = MediaCategory.fromSubjectType(categoryValue),
    )
}
