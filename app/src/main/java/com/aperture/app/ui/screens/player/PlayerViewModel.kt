package com.aperture.app.ui.screens.player

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aperture.app.data.logging.AppLogger
import com.aperture.app.data.preferences.UserPreferencesRepository
import com.aperture.app.data.provider.PlaybackProviderManager
import com.aperture.app.data.repository.LibraryRepository
import com.aperture.app.data.repository.MediaRepository
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.DubTrack
import com.aperture.app.domain.model.PlaybackPreferenceResolver
import com.aperture.app.domain.model.SubtitleTrack
import com.aperture.app.domain.model.UserPreferences
import com.aperture.app.ui.screens.details.PlaybackLaunchPayload
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val okHttpClient: OkHttpClient,
    private val libraryRepository: LibraryRepository,
    private val mediaRepository: MediaRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val providerManager: PlaybackProviderManager,
    private val appLogger: AppLogger,
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    private val _savedPositionMs = MutableStateFlow(0L)
    val savedPositionMs: StateFlow<Long> = _savedPositionMs.asStateFlow()

    private val _resumeLoaded = MutableStateFlow(false)
    val resumeLoaded: StateFlow<Boolean> = _resumeLoaded.asStateFlow()

    private val _isSwitchingEpisode = MutableStateFlow(false)
    val isSwitchingEpisode: StateFlow<Boolean> = _isSwitchingEpisode.asStateFlow()

    private val _isSwitchingDub = MutableStateFlow(false)
    val isSwitchingDub: StateFlow<Boolean> = _isSwitchingDub.asStateFlow()

    private val _subtitleCues = MutableStateFlow<List<SubtitleCue>>(emptyList())
    val subtitleCues: StateFlow<List<SubtitleCue>> = _subtitleCues.asStateFlow()

    private val _useExoFallbackSubtitle = MutableStateFlow(false)
    val useExoFallbackSubtitle: StateFlow<Boolean> = _useExoFallbackSubtitle.asStateFlow()

    private val _isLoadingSubtitle = MutableStateFlow(false)
    val isLoadingSubtitle: StateFlow<Boolean> = _isLoadingSubtitle.asStateFlow()

    private val subtitleCueCache = LinkedHashMap<String, List<SubtitleCue>>(8)
    private var subtitleLoadJob: Job? = null

    fun loadResumePosition(payload: PlaybackLaunchPayload, resumeEnabled: Boolean) {
        _resumeLoaded.value = false
        if (!resumeEnabled) {
            _savedPositionMs.value = 0L
            _resumeLoaded.value = true
            return
        }
        viewModelScope.launch {
            _savedPositionMs.value = libraryRepository.getSavedPositionMs(
                subjectId = payload.subjectId,
                season = payload.season,
                episode = payload.episode,
            )
            _resumeLoaded.value = true
        }
    }

    fun loadSubtitleTrack(track: SubtitleTrack?, headers: Map<String, String>) {
        subtitleLoadJob?.cancel()
        if (track == null || track.url.isBlank()) {
            _subtitleCues.value = emptyList()
            _useExoFallbackSubtitle.value = false
            _isLoadingSubtitle.value = false
            return
        }

        if (SubtitleParser.isAssOrSsaUrl(track.url)) {
            _subtitleCues.value = emptyList()
            _useExoFallbackSubtitle.value = true
            _isLoadingSubtitle.value = false
            return
        }

        subtitleCueCache[track.url]?.let { cached ->
            _subtitleCues.value = cached
            _useExoFallbackSubtitle.value = false
            _isLoadingSubtitle.value = false
            return
        }

        subtitleLoadJob = viewModelScope.launch {
            _isLoadingSubtitle.value = true
            _useExoFallbackSubtitle.value = false
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    val isLocalUri = track.url.startsWith("content://", ignoreCase = true) ||
                        track.url.startsWith("file://", ignoreCase = true)
                    val body = if (isLocalUri) {
                        context.contentResolver.openInputStream(Uri.parse(track.url))
                            ?.bufferedReader()
                            ?.use { it.readText() }
                            .orEmpty()
                    } else {
                        val reqBuilder = Request.Builder().url(track.url).get()
                        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                throw IllegalStateException("HTTP ${resp.code}")
                            }
                            resp.body?.string().orEmpty()
                        }
                    }
                    SubtitleParser.parse(body)
                }.onFailure { err ->
                    appLogger.w("PlayerViewModel", "Client subtitle parse failed for ${track.url}: ${err.message}")
                }.getOrNull()
            }

            if (parsed != null && parsed.isNotEmpty()) {
                if (subtitleCueCache.size >= 8) {
                    val firstKey = subtitleCueCache.keys.firstOrNull()
                    if (firstKey != null) subtitleCueCache.remove(firstKey)
                }
                subtitleCueCache[track.url] = parsed
                _subtitleCues.value = parsed
                _useExoFallbackSubtitle.value = false
            } else {
                // Fall back to ExoPlayer's native subtitle configuration if format is unusual
                _subtitleCues.value = emptyList()
                _useExoFallbackSubtitle.value = true
            }
            _isLoadingSubtitle.value = false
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
                val prefs = preferencesRepository.preferences.first()
                if (!prefs.allowNsfwContent && !ContentSafetyFilter.isSafeMetadata(current.title, current.detailPath)) {
                    throw IllegalStateException("Playback blocked: NSFW / 18+ content is turned off in Settings.")
                }
                val results = providerManager.resolveAll(
                    subjectId = current.subjectId,
                    detailPath = current.detailPath,
                    season = current.season,
                    episode = targetEpisode,
                    title = current.title,
                )
                val allStreams = results.flatMap { it.streams }
                val allSubtitles = results.flatMap { it.subtitles }.distinctBy { it.url }
                val allSkipSegments = results.flatMap { it.skipSegments }
                    .distinctBy { "${it.type}_${it.startMs}_${it.endMs}" }
                if (allStreams.isEmpty()) {
                    throw IllegalStateException("No playable streams found for Episode $targetEpisode")
                }
                val preferredIdx = PlaybackPreferenceResolver.selectPreferredStreamIndex(
                    streams = allStreams,
                    preferredQuality = prefs.preferredQuality,
                )
                current.copy(
                    episode = targetEpisode,
                    streams = allStreams,
                    subtitles = allSubtitles,
                    initialStreamIndex = preferredIdx,
                    skipSegments = allSkipSegments,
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

    fun switchDubTrack(
        current: PlaybackLaunchPayload,
        dub: DubTrack,
        onResolved: (PlaybackLaunchPayload) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (_isSwitchingDub.value || dub.subjectId == current.subjectId) return
        viewModelScope.launch {
            _isSwitchingDub.value = true
            runCatching {
                val prefs = preferencesRepository.preferences.first()
                if (!prefs.allowNsfwContent && !ContentSafetyFilter.isSafeMetadata(current.title, current.detailPath)) {
                    throw IllegalStateException("Playback blocked: NSFW / 18+ content is turned off in Settings.")
                }
                val dubDetail = mediaRepository.getDetails(
                    subjectId = dub.subjectId,
                    fallbackTitle = current.title,
                ).getOrNull()
                val resolvedSlug = dubDetail?.item?.detailPath?.ifBlank { dub.subjectId } ?: dub.subjectId
                val results = providerManager.resolveAll(
                    subjectId = dub.subjectId,
                    detailPath = resolvedSlug,
                    season = current.season,
                    episode = current.episode,
                    title = dubDetail?.item?.title?.ifBlank { current.title } ?: current.title,
                )
                val allStreams = results.flatMap { it.streams }
                val allSubtitles = results.flatMap { it.subtitles }.distinctBy { it.url }
                val allSkipSegments = results.flatMap { it.skipSegments }
                    .distinctBy { "${it.type}_${it.startMs}_${it.endMs}" }
                if (allStreams.isEmpty()) {
                    throw IllegalStateException("No playable streams found for ${dub.languageName}")
                }
                val preferredIdx = PlaybackPreferenceResolver.selectPreferredStreamIndex(
                    streams = allStreams,
                    preferredQuality = prefs.preferredQuality,
                )
                current.copy(
                    subjectId = dub.subjectId,
                    detailPath = resolvedSlug,
                    streams = allStreams,
                    subtitles = allSubtitles.ifEmpty { current.subtitles },
                    initialStreamIndex = preferredIdx,
                    skipSegments = allSkipSegments,
                )
            }.onSuccess { nextPayload ->
                _isSwitchingDub.value = false
                onResolved(nextPayload)
            }.onFailure { err ->
                _isSwitchingDub.value = false
                appLogger.e("PlayerViewModel", "Dub switch failed (dub=${dub.languageName})", err)
                onError(err.message ?: "Failed to switch audio to ${dub.languageName}")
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
