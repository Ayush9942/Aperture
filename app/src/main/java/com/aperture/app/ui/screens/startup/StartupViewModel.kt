package com.aperture.app.ui.screens.startup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aperture.app.data.preferences.UserPreferencesRepository
import com.aperture.app.data.provider.PlaybackProviderManager
import com.aperture.app.data.repository.MediaRepository
import com.aperture.app.domain.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

data class StartupUiState(
    val isInitialized: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class StartupViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val providerManager: PlaybackProviderManager,
    private val mediaRepository: MediaRepository,
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    private val _startupState = MutableStateFlow(StartupUiState())
    val startupState: StateFlow<StartupUiState> = _startupState.asStateFlow()

    init {
        initializeApp()
    }

    fun initializeApp() {
        viewModelScope.launch {
            _startupState.value = StartupUiState(isInitialized = false, error = null)
            // Read initial preferences and ensure default providers exist
            preferencesRepository.preferences.first()
            providerManager.ensureDefaultProviders()

            // Warm up remote session with a bounded timeout so startup never hangs indefinitely
            val result = withTimeoutOrNull(4500L) {
                mediaRepository.initialize()
            }
            if (result != null && result.isFailure) {
                // Allow entering app anyway; HomeScreen has its own retry state,
                // or show brief retryable banner if needed.
                _startupState.value = StartupUiState(isInitialized = true, error = null)
            } else {
                _startupState.value = StartupUiState(isInitialized = true, error = null)
            }
        }
    }
}
