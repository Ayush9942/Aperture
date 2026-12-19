package com.aperture.app.ui.screens.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aperture.app.data.cloud.AccountRepository
import com.aperture.app.data.download.DownloadItemUi
import com.aperture.app.data.download.MediaDownloadManager
import com.aperture.app.data.local.LibraryItemEntity
import com.aperture.app.data.local.WatchProgressEntity
import com.aperture.app.data.preferences.UserPreferencesRepository
import com.aperture.app.data.repository.LibraryRepository
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.MediaCategory
import com.aperture.app.domain.model.MediaItem
import com.aperture.app.ui.screens.details.PlaybackLaunchPayload
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val downloadManager: MediaDownloadManager,
    preferencesRepository: UserPreferencesRepository,
    accountRepository: AccountRepository,
) : ViewModel() {

    val activeProfileLabel: StateFlow<String?> = accountRepository.sessionState
        .map { session -> if (session.signedIn) session.effectiveDisplayName else null }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val allowNsfwFlow = preferencesRepository.preferences
        .map { it.allowNsfwContent }
        .distinctUntilChanged()

    private val _downloadNotice = MutableStateFlow<String?>(null)
    val downloadNotice: StateFlow<String?> = _downloadNotice.asStateFlow()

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

    val downloads: StateFlow<List<DownloadItemUi>> =
        combine(downloadManager.observeDownloads(), allowNsfwFlow) { list, allowNsfw ->
            if (allowNsfw) list else list.filter {
                ContentSafetyFilter.isSafeMetadata(it.entity.title, it.entity.detailPath)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun clearHistory() {
        viewModelScope.launch {
            libraryRepository.clearHistory()
        }
    }

    fun playDownloadInApp(item: DownloadItemUi, onLaunchPlayer: (PlaybackLaunchPayload) -> Unit) {
        val payload = downloadManager.buildInAppPlaybackPayload(item.entity)
        if (payload == null) {
            _downloadNotice.value = "Downloaded file could not be found."
            return
        }
        onLaunchPlayer(payload)
    }

    fun playDownloadExternally(item: DownloadItemUi) {
        val opened = downloadManager.openWithExternalPlayer(item.entity)
        if (!opened) {
            _downloadNotice.value = "Could not find the file or a compatible video player app."
        }
    }

    fun deleteDownload(item: DownloadItemUi) {
        viewModelScope.launch {
            downloadManager.removeDownload(item.entity)
        }
    }

    fun clearDownloadNotice() {
        _downloadNotice.value = null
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
