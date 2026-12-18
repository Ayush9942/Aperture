package com.aperture.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aperture.app.data.local.LibraryItemEntity
import com.aperture.app.data.local.WatchProgressEntity
import com.aperture.app.data.preferences.UserPreferencesRepository
import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.data.repository.LibraryRepository
import com.aperture.app.data.repository.MediaRepository
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.HomeFeed
import com.aperture.app.domain.model.LocalGenreCatalog
import com.aperture.app.domain.model.MediaCategory
import com.aperture.app.domain.model.MediaItem
import com.aperture.app.ui.navigation.AppLifecycleCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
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

data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val feed: HomeFeed? = null,
    val error: String? = null,
    val selectedFilter: String = "All",
    val isLoadingFilter: Boolean = false,
    val filteredItems: List<MediaItem> = emptyList(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val mediaRepository: MediaRepository,
    libraryRepository: LibraryRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val appLifecycleCoordinator: AppLifecycleCoordinator,
) : ViewModel() {

    private val feedStates = mutableMapOf<MediaApiConfig.TabId, MutableStateFlow<HomeUiState>>()
    private val filterCache = mutableMapOf<Pair<MediaApiConfig.TabId, String>, List<MediaItem>>()
    private val tabLoadJobs = mutableMapOf<MediaApiConfig.TabId, Job>()
    private val lastRefreshTriggerAtMs = mutableMapOf<MediaApiConfig.TabId, Long>()

    private val allowNsfwFlow = preferencesRepository.preferences
        .map { it.allowNsfwContent }
        .distinctUntilChanged()

    @Volatile
    private var currentAllowNsfw: Boolean = false

    init {
        viewModelScope.launch {
            allowNsfwFlow.collect { allowed ->
                currentAllowNsfw = allowed
            }
        }
        viewModelScope.launch {
            allowNsfwFlow.drop(1).collect { allowed ->
                filterCache.clear()
                if (!allowed) {
                    feedStates.values.forEach { stateFlow ->
                        val cur = stateFlow.value
                        val sanitizedFeed = cur.feed?.let { feed ->
                            feed.copy(
                                featuredBanners = feed.featuredBanners.filter { ContentSafetyFilter.isSafe(it) },
                                sections = feed.sections.mapNotNull { sec ->
                                    if (ContentSafetyFilter.isNsfwText(sec.title)) return@mapNotNull null
                                    val safeItems = sec.items.filter { ContentSafetyFilter.isSafe(it) }
                                    if (safeItems.isEmpty()) null else sec.copy(items = safeItems)
                                },
                            )
                        }
                        stateFlow.value = cur.copy(
                            feed = sanitizedFeed,
                            filteredItems = cur.filteredItems.filter { ContentSafetyFilter.isSafe(it) },
                        )
                    }
                }
                feedStates.keys.toList().forEach { tabId ->
                    loadTab(tabId, forceRefresh = true)
                }
            }
        }
        viewModelScope.launch {
            appLifecycleCoordinator.reopenEvents.collect {
                val now = System.currentTimeMillis()
                val last = lastRefreshTriggerAtMs[MediaApiConfig.TabId.ALL] ?: 0L
                val activeJob = tabLoadJobs[MediaApiConfig.TabId.ALL]
                if (now - last >= 1500L || activeJob?.isActive != true) {
                    loadTab(MediaApiConfig.TabId.ALL, forceRefresh = true)
                }
            }
        }
        stateForTab(MediaApiConfig.TabId.ALL)
    }

    val continueWatching: StateFlow<List<WatchProgressEntity>> =
        combine(libraryRepository.observeContinueWatching(), allowNsfwFlow) { list, allowNsfw ->
            if (allowNsfw) list else list.filter { ContentSafetyFilter.isSafeMetadata(it.title, it.detailPath) }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val recentlyWatched: StateFlow<List<MediaItem>> =
        combine(libraryRepository.observeHistory(), allowNsfwFlow) { list, allowNsfw ->
            list.distinctBy { it.subjectId }.take(15).map { entry ->
                MediaItem(
                    id = entry.subjectId,
                    detailPath = entry.detailPath,
                    title = entry.title,
                    posterUrl = entry.posterUrl,
                    backdropUrl = entry.backdropUrl,
                    category = MediaCategory.fromSubjectType(entry.categoryValue),
                )
            }.let { items ->
                if (allowNsfw) items else items.filter { ContentSafetyFilter.isSafe(it) }
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val watchlistItems: StateFlow<List<MediaItem>> =
        combine(libraryRepository.observeWatchlist(), allowNsfwFlow) { list, allowNsfw ->
            list.map { it.toMediaItem() }.let { items ->
                if (allowNsfw) items else items.filter { ContentSafetyFilter.isSafe(it) }
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun filterChipsForTab(tabId: MediaApiConfig.TabId): List<String> =
        LocalGenreCatalog.filterChipsForTab(tabId)

    fun stateForTab(tabId: MediaApiConfig.TabId): StateFlow<HomeUiState> {
        val flow = feedStates.getOrPut(tabId) {
            MutableStateFlow(HomeUiState(isLoading = true)).also {
                loadTab(tabId, forceRefresh = true)
            }
        }
        return flow.asStateFlow()
    }

    fun loadTab(tabId: MediaApiConfig.TabId, forceRefresh: Boolean = false) {
        val flow = feedStates.getOrPut(tabId) { MutableStateFlow(HomeUiState()) }
        if (forceRefresh) {
            lastRefreshTriggerAtMs[tabId] = System.currentTimeMillis()
        }
        tabLoadJobs[tabId]?.cancel()
        tabLoadJobs[tabId] = viewModelScope.launch {
            if (forceRefresh) {
                filterCache.keys.removeAll { it.first == tabId }
                if (flow.value.feed != null) {
                    flow.value = flow.value.copy(isRefreshing = true, error = null)
                } else {
                    flow.value = flow.value.copy(isLoading = true, isRefreshing = true, error = null)
                }
            } else if (flow.value.feed == null) {
                flow.value = flow.value.copy(isLoading = true, error = null)
            }

            mediaRepository.observeHomeFeed(tabId, forceRefresh = forceRefresh).collect { result ->
                result
                    .onSuccess { feed ->
                        val currentFilter = flow.value.selectedFilter
                        flow.value = flow.value.copy(
                            isLoading = false,
                            feed = feed,
                            error = null,
                        )
                        if (currentFilter != "All") {
                            selectFilter(tabId, currentFilter, forceReload = forceRefresh)
                        }
                    }
                    .onFailure { err ->
                        flow.value = flow.value.copy(
                            isLoading = false,
                            isRefreshing = false,
                            error = err.message ?: "Network error",
                        )
                    }
            }
            flow.value = flow.value.copy(
                isLoading = false,
                isRefreshing = false,
            )
        }
    }

    fun selectFilter(tabId: MediaApiConfig.TabId, filterLabel: String, forceReload: Boolean = false) {
        val flow = feedStates.getOrPut(tabId) { MutableStateFlow(HomeUiState()) }
        if (filterLabel == "All") {
            flow.value = flow.value.copy(
                selectedFilter = "All",
                isLoadingFilter = false,
                filteredItems = emptyList(),
            )
            return
        }

        val cacheKey = tabId to filterLabel
        if (!forceReload) {
            filterCache[cacheKey]?.let { cached ->
                flow.value = flow.value.copy(
                    selectedFilter = filterLabel,
                    isLoadingFilter = false,
                    filteredItems = cached,
                )
                return
            }
        }

        val allLoadedSections = buildList {
            flow.value.feed?.sections?.let { addAll(it) }
            feedStates.values.forEach { stateFlow ->
                stateFlow.value.feed?.sections?.let { addAll(it) }
            }
        }
        val localMatches = allLoadedSections
            .flatMap { sec ->
                if (sec.title.contains(filterLabel, ignoreCase = true)) {
                    sec.items
                } else {
                    sec.items.filter { item ->
                        LocalGenreCatalog.matches(item, filterLabel, sec.title)
                    }
                }
            }
            .let { items -> if (currentAllowNsfw) items else items.filter { ContentSafetyFilter.isSafe(it) } }
            .distinctBy { it.id }

        flow.value = flow.value.copy(
            selectedFilter = filterLabel,
            isLoadingFilter = localMatches.isEmpty(),
            filteredItems = localMatches,
        )

        viewModelScope.launch {
            mediaRepository.browseSpecificCategory(tabId, filterLabel)
                .onSuccess { fetched ->
                    val merged = (localMatches + fetched)
                        .let { items -> if (currentAllowNsfw) items else items.filter { ContentSafetyFilter.isSafe(it) } }
                        .distinctBy { it.id }
                    if (merged.isNotEmpty()) {
                        filterCache[cacheKey] = merged
                    }
                    if (flow.value.selectedFilter == filterLabel) {
                        flow.value = flow.value.copy(
                            isLoadingFilter = false,
                            filteredItems = merged,
                        )
                    }
                }
                .onFailure {
                    if (flow.value.selectedFilter == filterLabel) {
                        flow.value = flow.value.copy(isLoadingFilter = false)
                    }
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
