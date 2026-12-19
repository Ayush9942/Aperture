package com.aperture.app.ui.screens.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.Coil
import com.aperture.app.data.cloud.AccountRepository
import com.aperture.app.data.cloud.AccountSessionState
import com.aperture.app.data.cloud.WatchProfile
import com.aperture.app.data.local.ProviderEntity
import com.aperture.app.data.logging.AppLogger
import com.aperture.app.data.preferences.UserPreferencesRepository
import com.aperture.app.data.provider.PlaybackProviderManager
import com.aperture.app.data.repository.LibraryRepository
import com.aperture.app.data.repository.MediaRepository
import com.aperture.app.domain.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: UserPreferencesRepository,
    private val providerManager: PlaybackProviderManager,
    private val mediaRepository: MediaRepository,
    private val libraryRepository: LibraryRepository,
    private val accountRepository: AccountRepository,
    private val appLogger: AppLogger,
) : ViewModel() {

    val accountSession: StateFlow<AccountSessionState> = accountRepository.sessionState

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val providers: StateFlow<List<ProviderEntity>> = providerManager.observeProviders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _cacheSizeLabel = MutableStateFlow("Calculating...")
    val cacheSizeLabel: StateFlow<String> = _cacheSizeLabel.asStateFlow()

    private val _logSizeLabel = MutableStateFlow("0.00 MB / 4.0 MB")
    val logSizeLabel: StateFlow<String> = _logSizeLabel.asStateFlow()

    private val _logContent = MutableStateFlow("")
    val logContent: StateFlow<String> = _logContent.asStateFlow()

    init {
        viewModelScope.launch {
            providerManager.ensureDefaultProviders()
            refreshCacheSize()
            refreshLogs()
        }
    }

    fun refreshLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            val mb = appLogger.getTotalLogBytes() / (1024.0 * 1024.0)
            _logSizeLabel.value = "%.2f MB / 4.0 MB".format(mb)
            _logContent.value = appLogger.readRecentLogs().ifBlank { "No logs recorded yet." }
        }
    }

    fun clearLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            appLogger.clearLogs()
            refreshLogs()
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            val diskBytes = dirSize(context.cacheDir)
            val memBytes = mediaRepository.getApiCacheBytes()
            val totalMb = (diskBytes + memBytes) / (1024.0 * 1024.0)
            _cacheSizeLabel.value = "%.1f MB".format(totalMb)
        }
    }

    fun clearAllCaches() {
        viewModelScope.launch(Dispatchers.IO) {
            mediaRepository.clearApiCache()
            runCatching {
                Coil.imageLoader(context).memoryCache?.clear()
                Coil.imageLoader(context).diskCache?.clear()
            }
            context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            refreshCacheSize()
        }
    }

    fun setAmoledBlack(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateAmoledBlack(enabled)
    }

    fun setSubtleBlur(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateSubtleBlur(enabled)
    }

    fun setAllowNsfwContent(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateAllowNsfwContent(enabled)
        mediaRepository.clearFeedCacheOnly()
    }

    fun setPlaybackSpeed(speed: Float) = viewModelScope.launch {
        preferencesRepository.updatePlaybackSpeed(speed)
    }

    fun setPreferredQuality(quality: String) = viewModelScope.launch {
        preferencesRepository.updatePreferredQuality(quality)
    }

    fun setPreferredAudioLanguage(language: String) = viewModelScope.launch {
        preferencesRepository.updatePreferredAudioLanguage(language)
    }

    fun setDefaultAspectMode(mode: String) = viewModelScope.launch {
        preferencesRepository.updateDefaultAspectMode(mode)
    }

    fun setSeekStepSeconds(seconds: Int) = viewModelScope.launch {
        preferencesRepository.updateSeekStepSeconds(seconds)
    }

    fun setAutoEnterPip(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateAutoEnterPip(enabled)
    }

    fun setKeepScreenOn(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateKeepScreenOn(enabled)
    }

    fun setControlsAutoHideMs(delayMs: Long) = viewModelScope.launch {
        preferencesRepository.updateControlsAutoHideMs(delayMs)
    }

    fun setVolumeGestureEnabled(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateVolumeGestureEnabled(enabled)
    }

    fun setBrightnessGestureEnabled(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateBrightnessGestureEnabled(enabled)
    }

    fun setHoldTo2xEnabled(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateHoldTo2xEnabled(enabled)
    }

    fun setAutoPlayNext(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateAutoPlayNext(enabled)
    }

    fun setResumePlayback(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateResumePlayback(enabled)
    }

    fun setSubtitleEnabled(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateSubtitleEnabled(enabled)
    }

    fun setSubtitleLanguage(lang: String) = viewModelScope.launch {
        preferencesRepository.updateSubtitleLanguage(lang)
    }

    fun setSubtitleFontSize(sizeSp: Float) = viewModelScope.launch {
        preferencesRepository.updateSubtitleFontSize(sizeSp)
    }

    fun clearWatchHistory() = viewModelScope.launch {
        libraryRepository.clearHistory()
    }

    fun clearSearchHistory() = viewModelScope.launch {
        libraryRepository.clearSearchHistory()
    }

    fun setProviderEnabled(id: String, enabled: Boolean) = viewModelScope.launch {
        providerManager.setProviderEnabled(id, enabled)
    }

    fun addProvider(name: String, url: String, type: String) = viewModelScope.launch {
        if (name.isNotBlank() && url.isNotBlank()) {
            providerManager.addProvider(name, url, type)
        }
    }

    fun removeProvider(id: String) = viewModelScope.launch {
        providerManager.removeProvider(id)
    }

    fun signInWithGoogle(activityContext: Context) = viewModelScope.launch {
        accountRepository.signInWithGoogle(activityContext)
    }

    fun signOut(activityContext: Context) = viewModelScope.launch {
        accountRepository.signOut(activityContext)
    }

    fun syncNow() = viewModelScope.launch {
        accountRepository.syncNow()
    }

    fun selectProfile(profileId: String) = viewModelScope.launch {
        accountRepository.selectActiveProfile(profileId)
    }

    fun createProfile(
        name: String,
        avatarData: String,
        accentColorHex: String,
        kidsProfile: Boolean,
        onResult: (Result<WatchProfile>) -> Unit = {},
    ) = viewModelScope.launch {
        onResult(accountRepository.createProfile(name, avatarData, accentColorHex, kidsProfile))
    }

    fun updateProfile(
        profile: WatchProfile,
        name: String,
        avatarData: String,
        accentColorHex: String,
        kidsProfile: Boolean,
        onResult: (Result<Unit>) -> Unit = {},
    ) = viewModelScope.launch {
        onResult(accountRepository.updateProfile(profile, name, avatarData, accentColorHex, kidsProfile))
    }

    fun deleteProfile(
        profileId: String,
        onResult: (Result<Unit>) -> Unit = {},
    ) = viewModelScope.launch {
        onResult(accountRepository.deleteProfile(profileId))
    }

    private fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf { dirSize(it) } ?: 0L
    }
}
