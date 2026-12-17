package com.aperture.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aperture.app.data.local.LibraryItemEntity
import com.aperture.app.data.local.WatchProgressEntity
import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.data.repository.LibraryRepository
import com.aperture.app.data.repository.MediaRepository
import com.aperture.app.domain.model.HomeFeed
import com.aperture.app.domain.model.MediaCategory
import com.aperture.app.domain.model.MediaItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val feed: HomeFeed? = null,
    val error: String? = null,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val mediaRepository: MediaRepository,
    libraryRepository: LibraryRepository,
) : ViewModel() {

    private val feedStates = mutableMapOf<MediaApiConfig.TabId, MutableStateFlow<HomeUiState>>()

    val continueWatching: StateFlow<List<WatchProgressEntity>> =
        libraryRepository.observeContinueWatching()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyWatched: StateFlow<List<MediaItem>> =
        libraryRepository.observeHistory()
            .map { list ->
                list.distinctBy { it.subjectId }.take(15).map { entry ->
                    MediaItem(
                        id = entry.subjectId,
                        detailPath = entry.detailPath,
                        title = entry.title,
                        posterUrl = entry.posterUrl,
                        backdropUrl = entry.backdropUrl,
                        category = MediaCategory.fromSubjectType(entry.categoryValue),
                    )
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchlistItems: StateFlow<List<MediaItem>> =
        libraryRepository.observeWatchlist()
            .map { list -> list.map { it.toMediaItem() } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun stateForTab(tabId: MediaApiConfig.TabId): StateFlow<HomeUiState> {
        val flow = feedStates.getOrPut(tabId) {
            MutableStateFlow(HomeUiState(isLoading = true)).also {
                loadTab(tabId, forceRefresh = false)
            }
        }
        return flow.asStateFlow()
    }

    fun loadTab(tabId: MediaApiConfig.TabId, forceRefresh: Boolean = false) {
        val flow = feedStates.getOrPut(tabId) { MutableStateFlow(HomeUiState()) }
        viewModelScope.launch {
            if (forceRefresh) {
                if (flow.value.feed != null) {
                    flow.value = flow.value.copy(isRefreshing = true, error = null)
                } else {
                    flow.value = flow.value.copy(isLoading = true, error = null)
                }
            } else if (flow.value.feed == null) {
                flow.value = flow.value.copy(isLoading = true, error = null)
            }

            mediaRepository.getHomeFeed(tabId)
                .onSuccess { feed ->
                    flow.value = HomeUiState(
                        isLoading = false,
                        isRefreshing = false,
                        feed = feed,
                        error = null,
                    )
                }
                .onFailure { err ->
                    flow.value = flow.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = err.message ?: "Network error",
                    )
                }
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
