package com.aperture.app.ui.screens.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aperture.app.data.preferences.UserPreferencesRepository
import com.aperture.app.data.repository.LibraryRepository
import com.aperture.app.domain.model.StreamSource
import com.aperture.app.domain.model.SubtitleTrack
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
    preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    private val _savedPositionMs = MutableStateFlow(0L)
    val savedPositionMs: StateFlow<Long> = _savedPositionMs.asStateFlow()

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
}
