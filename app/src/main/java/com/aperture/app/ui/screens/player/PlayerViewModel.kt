package com.aperture.app.ui.screens.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aperture.app.data.logging.AppLogger
import com.aperture.app.data.preferences.UserPreferencesRepository
import com.aperture.app.data.provider.PlaybackProviderManager
import com.aperture.app.data.repository.LibraryRepository
import com.aperture.app.domain.model.UserPreferences
import com.aperture.app.ui.screens.details.PlaybackLaunchPayload
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    val okHttpClient: OkHttpClient,
    private val libraryRepository: LibraryRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val providerManager: PlaybackProviderManager,
    private val appLogger: AppLogger,
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    private val _savedPositionMs = MutableStateFlow(0L)
    val savedPositionMs: StateFlow<Long> = _savedPositionMs.asStateFlow()

    private val _isSwitchingEpisode = MutableStateFlow(false)
    val isSwitchingEpisode: StateFlow<Boolean> = _isSwitchingEpisode.asStateFlow()

    fun loadResumePosition(payload: PlaybackLaunchPayload, resumeEnabled: Boolean) {
        if (!resumeEnabled) {
            _savedPositionMs.value = 0L
            return
        }
        viewModelScope.launch {
            _savedPositionMs.value = libraryRepository.getSavedPositionMs(
                subjectId = payload.subjectId,
                season = payload.season,
                episode = payload.episode,
            )
        }
    }

    fun saveProgress(
        payload: PlaybackLaunchPayload,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (durationMs <= 0L || positionMs < 0L) return
        viewModelScope.launch {
            libraryRepository.saveWatchProgress(
                subjectId = payload.subjectId,
                detailPath = payload.detailPath,
                title = payload.title,
                posterUrl = payload.posterUrl,
                backdropUrl = payload.backdropUrl,
                categoryValue = payload.categoryValue,
                season = payload.season,
                episode = payload.episode,
                positionMs = positionMs,
                durationMs = durationMs,
            )
        }
    }

    fun switchEpisode(
        current: PlaybackLaunchPayload,
        targetEpisode: Int,
        onResolved: (PlaybackLaunchPayload) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (_isSwitchingEpisode.value || targetEpisode < 1) return
        viewModelScope.launch {
            _isSwitchingEpisode.value = true
            runCatching {
                val results = providerManager.resolveAll(
                    subjectId = current.subjectId,
                    detailPath = current.detailPath,
                    season = current.season,
                    episode = targetEpisode,
                    title = current.title,
                )
                val allStreams = results.flatMap { it.streams }
                val allSubtitles = results.flatMap { it.subtitles }.distinctBy { it.url }
                if (allStreams.isEmpty()) {
                    throw IllegalStateException("No playable streams found for Episode $targetEpisode")
                }
                current.copy(
                    episode = targetEpisode,
                    streams = allStreams,
                    subtitles = allSubtitles,
                    initialStreamIndex = 0,
                )
            }.onSuccess { nextPayload ->
                _isSwitchingEpisode.value = false
                onResolved(nextPayload)
            }.onFailure { err ->
                _isSwitchingEpisode.value = false
                appLogger.e("PlayerViewModel", "Episode switch failed (ep=$targetEpisode)", err)
                onError(err.message ?: "Failed to load Episode $targetEpisode")
            }
        }
    }

    fun updateSubtitleFontSize(sizeSp: Float) {
        viewModelScope.launch {
            preferencesRepository.updateSubtitleFontSize(sizeSp)
        }
    }

    fun logPlaybackError(message: String, throwable: Throwable? = null) {
        appLogger.e("PlayerScreen", message, throwable)
    }
}
