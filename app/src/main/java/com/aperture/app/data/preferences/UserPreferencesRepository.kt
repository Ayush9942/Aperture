package com.aperture.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aperture.app.domain.model.UserPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "aperture_prefs")

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val PREFERRED_QUALITY = stringPreferencesKey("preferred_quality")
        val PREFERRED_AUDIO_LANGUAGE = stringPreferencesKey("preferred_audio_language")
        val DEFAULT_ASPECT_MODE = stringPreferencesKey("default_aspect_mode")
        val SEEK_STEP_SECONDS = intPreferencesKey("seek_step_seconds")
        val AUTO_ENTER_PIP = booleanPreferencesKey("auto_enter_pip")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val CONTROLS_AUTO_HIDE_MS = longPreferencesKey("controls_auto_hide_ms")
        val VOLUME_GESTURE_ENABLED = booleanPreferencesKey("volume_gesture_enabled")
        val BRIGHTNESS_GESTURE_ENABLED = booleanPreferencesKey("brightness_gesture_enabled")
        val HOLD_TO_2X_ENABLED = booleanPreferencesKey("hold_to_2x_enabled")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val RESUME_PLAYBACK = booleanPreferencesKey("resume_playback")
        val SUBTITLE_ENABLED = booleanPreferencesKey("subtitle_enabled")
        val SUBTITLE_LANGUAGE = stringPreferencesKey("subtitle_language")
        val SUBTITLE_FONT_SIZE = floatPreferencesKey("subtitle_font_size")
        val AMOLED_BLACK = booleanPreferencesKey("amoled_black")
        val SUBTLE_BLUR = booleanPreferencesKey("subtle_blur")
        val ALLOW_NSFW_CONTENT = booleanPreferencesKey("allow_nsfw_content")
    }

    val preferences: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            defaultPlaybackSpeed = prefs[Keys.PLAYBACK_SPEED] ?: 1.0f,
            preferredQuality = prefs[Keys.PREFERRED_QUALITY] ?: "1080p",
            preferredAudioLanguage = prefs[Keys.PREFERRED_AUDIO_LANGUAGE] ?: "en",
            defaultAspectMode = prefs[Keys.DEFAULT_ASPECT_MODE] ?: "Fit",
            seekStepSeconds = prefs[Keys.SEEK_STEP_SECONDS] ?: 10,
            autoEnterPip = prefs[Keys.AUTO_ENTER_PIP] ?: true,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            controlsAutoHideMs = prefs[Keys.CONTROLS_AUTO_HIDE_MS] ?: 3500L,
            volumeGestureEnabled = prefs[Keys.VOLUME_GESTURE_ENABLED] ?: true,
            brightnessGestureEnabled = prefs[Keys.BRIGHTNESS_GESTURE_ENABLED] ?: true,
            holdTo2xEnabled = prefs[Keys.HOLD_TO_2X_ENABLED] ?: true,
            autoPlayNextEpisode = prefs[Keys.AUTO_PLAY_NEXT] ?: true,
            resumePlayback = prefs[Keys.RESUME_PLAYBACK] ?: true,
            subtitleEnabled = prefs[Keys.SUBTITLE_ENABLED] ?: true,
            subtitleLanguage = prefs[Keys.SUBTITLE_LANGUAGE] ?: "en",
            subtitleFontSizeSp = prefs[Keys.SUBTITLE_FONT_SIZE] ?: 18f,
            amoledBlackMode = prefs[Keys.AMOLED_BLACK] ?: true,
            subtleBlurEnabled = prefs[Keys.SUBTLE_BLUR] ?: true,
            allowNsfwContent = prefs[Keys.ALLOW_NSFW_CONTENT] ?: false,
        )
    }

    suspend fun updatePlaybackSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.PLAYBACK_SPEED] = speed }
    }

    suspend fun updatePreferredQuality(quality: String) {
        context.dataStore.edit { it[Keys.PREFERRED_QUALITY] = quality }
    }

    suspend fun updatePreferredAudioLanguage(language: String) {
        context.dataStore.edit { it[Keys.PREFERRED_AUDIO_LANGUAGE] = language }
    }

    suspend fun updateDefaultAspectMode(mode: String) {
        context.dataStore.edit { it[Keys.DEFAULT_ASPECT_MODE] = mode }
    }

    suspend fun updateSeekStepSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.SEEK_STEP_SECONDS] = seconds }
    }

    suspend fun updateAutoEnterPip(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_ENTER_PIP] = enabled }
    }

    suspend fun updateKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun updateControlsAutoHideMs(delayMs: Long) {
        context.dataStore.edit { it[Keys.CONTROLS_AUTO_HIDE_MS] = delayMs }
    }

    suspend fun updateVolumeGestureEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VOLUME_GESTURE_ENABLED] = enabled }
    }

    suspend fun updateBrightnessGestureEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BRIGHTNESS_GESTURE_ENABLED] = enabled }
    }

    suspend fun updateHoldTo2xEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HOLD_TO_2X_ENABLED] = enabled }
    }

    suspend fun updateAutoPlayNext(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PLAY_NEXT] = enabled }
    }

    suspend fun updateResumePlayback(enabled: Boolean) {
        context.dataStore.edit { it[Keys.RESUME_PLAYBACK] = enabled }
    }

    suspend fun updateSubtitleEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SUBTITLE_ENABLED] = enabled }
    }

    suspend fun updateSubtitleLanguage(language: String) {
        context.dataStore.edit { it[Keys.SUBTITLE_LANGUAGE] = language }
    }

    suspend fun updateSubtitleFontSize(sizeSp: Float) {
        context.dataStore.edit { it[Keys.SUBTITLE_FONT_SIZE] = sizeSp }
    }

    suspend fun updateAmoledBlack(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AMOLED_BLACK] = enabled }
    }

    suspend fun updateSubtleBlur(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SUBTLE_BLUR] = enabled }
    }

    suspend fun updateAllowNsfwContent(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ALLOW_NSFW_CONTENT] = enabled }
    }
}
