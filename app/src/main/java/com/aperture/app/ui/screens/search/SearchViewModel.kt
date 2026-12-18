package com.aperture.app.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aperture.app.data.preferences.UserPreferencesRepository
import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.data.repository.LibraryRepository
import com.aperture.app.data.repository.MediaRepository
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.MediaItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SearchSortOption(val label: String) {
    RELEVANCE("Relevance"),
    RATING("Top Rated"),
    NEWEST("Newest"),
}

data class SearchUiState(
    val query: String = "",
    val selectedCategory: MediaApiConfig.SubjectType = MediaApiConfig.SubjectType.ALL,
    val selectedGenre: String? = null,
    val sortOption: SearchSortOption = SearchSortOption.RELEVANCE,
    val rawResults: List<MediaItem> = emptyList(),
    val displayedResults: List<MediaItem> = emptyList(),
    val typeaheadSuggestions: List<String> = emptyList(),
    val trendingTitles: List<MediaItem> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val currentPage: Int = 1,
    val error: String? = null,
    val hasSearched: Boolean = false,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val mediaRepository: MediaRepository,
    private val libraryRepository: LibraryRepository,
    preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val allowNsfwFlow = preferencesRepository.preferences
        .map { it.allowNsfwContent }
        .distinctUntilChanged()

    @Volatile
    private var currentAllowNsfw: Boolean = false

    val recentSearches: StateFlow<List<String>> =
        combine(libraryRepository.observeRecentSearches(), allowNsfwFlow) { list, allowNsfw ->
            list.map { it.query }.filter { allowNsfw || !ContentSafetyFilter.isNsfwText(it) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val popularSuggestions = listOf(
        "Dune", "Inception", "Interstellar", "Attack on Titan",
        "Breaking Bad", "Solo Leveling", "Oppenheimer", "Arcane",
    )

    val availableGenres = listOf(
        "Action", "Sci-Fi", "Drama", "Comedy", "Thriller", "Fantasy", "Animation", "Horror"
    )

    private var searchJob: Job? = null
    private var suggestJob: Job? = null

    init {
        viewModelScope.launch {
            allowNsfwFlow.collect { allowed ->
                currentAllowNsfw = allowed
            }
        }
        viewModelScope.launch {
            val trending = mediaRepository.getTrendingDiscoveryTitles()
            _uiState.value = _uiState.value.copy(trendingTitles = trending)
        }
        viewModelScope.launch {
            allowNsfwFlow.drop(1).collect {
                val trending = mediaRepository.getTrendingDiscoveryTitles()
                _uiState.value = _uiState.value.copy(trendingTitles = trending)
                if (_uiState.value.query.isNotBlank()) {
                    executeSearch(page = 1, append = false)
                }
            }
        }
    }

    fun onQueryChange(newQuery: String) {
        _uiState.value = _uiState.value.copy(query = newQuery)
        searchJob?.cancel()
        suggestJob?.cancel()
        if (newQuery.isBlank()) {
            _uiState.value = _uiState.value.copy(
                rawResults = emptyList(),
                displayedResults = emptyList(),
                typeaheadSuggestions = emptyList(),
                hasSearched = false,
                error = null,
            )
            return
        }
        suggestJob = viewModelScope.launch {
            delay(180)
            val suggestions = mediaRepository.getSearchSuggestions(newQuery)
            _uiState.value = _uiState.value.copy(typeaheadSuggestions = suggestions)
        }
        searchJob = viewModelScope.launch {
            delay(420)
            executeSearch(page = 1, append = false)
        }
    }

    fun submitSearch() {
        searchJob?.cancel()
        val q = _uiState.value.query.trim()
        if (q.isEmpty()) return
        viewModelScope.launch {
            if (currentAllowNsfw || !ContentSafetyFilter.isNsfwText(q)) {
                libraryRepository.recordSearch(q)
            }
            executeSearch(page = 1, append = false)
        }
    }

    fun searchWithQuery(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        suggestJob?.cancel()
        _uiState.value = _uiState.value.copy(
            query = q,
            selectedCategory = MediaApiConfig.SubjectType.ALL,
            selectedGenre = null,
            rawResults = emptyList(),
            displayedResults = emptyList(),
            typeaheadSuggestions = emptyList(),
            isLoading = true,
            isLoadingMore = false,
            hasMore = false,
            currentPage = 1,
            error = null,
            hasSearched = true,
        )
        searchJob = viewModelScope.launch {
            executeSearch(page = 1, append = false)
        }
    }

    fun selectCategory(category: MediaApiConfig.SubjectType) {
        _uiState.value = _uiState.value.copy(selectedCategory = category)
        if (_uiState.value.query.isNotBlank()) {
            viewModelScope.launch { executeSearch(page = 1, append = false) }
        }
    }

    fun selectGenre(genre: String?) {
        val toggled = if (_uiState.value.selectedGenre == genre) null else genre
        val updated = _uiState.value.copy(selectedGenre = toggled)
        _uiState.value = updated.copy(displayedResults = applyFiltersAndSort(updated))
    }

    fun selectSort(sort: SearchSortOption) {
        val updated = _uiState.value.copy(sortOption = sort)
        _uiState.value = updated.copy(displayedResults = applyFiltersAndSort(updated))
    }

    fun loadNextPage() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMore) return
        viewModelScope.launch {
            executeSearch(page = state.currentPage + 1, append = true)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            libraryRepository.clearSearchHistory()
        }
    }

    private suspend fun executeSearch(page: Int, append: Boolean) {
        val state = _uiState.value
        val q = state.query.trim()
        if (q.isEmpty()) return

        _uiState.value = if (append) {
            state.copy(isLoadingMore = true, error = null)
        } else {
            state.copy(isLoading = true, error = null, hasSearched = true)
        }

        mediaRepository.search(
            query = q,
            subjectType = state.selectedCategory,
            page = page,
        ).onSuccess { resultPage ->
            val combined = if (append) {
                (state.rawResults + resultPage.items).distinctBy { it.id }
            } else {
                resultPage.items
            }
            val nextState = _uiState.value.copy(
                rawResults = combined,
                isLoading = false,
                isLoadingMore = false,
                hasMore = resultPage.hasMore,
                currentPage = resultPage.page,
                error = null,
            )
            _uiState.value = nextState.copy(displayedResults = applyFiltersAndSort(nextState))
        }.onFailure { err ->
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isLoadingMore = false,
                error = err.message ?: "Search failed",
            )
        }
    }

    private fun applyFiltersAndSort(state: SearchUiState): List<MediaItem> {
        var list = if (currentAllowNsfw) state.rawResults else state.rawResults.filter { ContentSafetyFilter.isSafe(it) }
        val genre = state.selectedGenre
        if (!genre.isNullOrBlank()) {
            list = list.filter { item ->
                item.genres.any { it.contains(genre, ignoreCase = true) }
            }
        }
        return when (state.sortOption) {
            SearchSortOption.RELEVANCE -> list
            SearchSortOption.RATING -> list.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
            SearchSortOption.NEWEST -> list.sortedByDescending { it.releaseDate }
        }
    }
}
