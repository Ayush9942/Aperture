package com.aperture.app.ui.screens.details

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aperture.app.data.download.MediaDownloadManager
import com.aperture.app.data.local.DownloadEntity
import com.aperture.app.data.local.LibraryItemEntity
import com.aperture.app.data.local.WatchProgressEntity
import com.aperture.app.data.preferences.UserPreferencesRepository
import com.aperture.app.data.provider.PlaybackProviderManager
import com.aperture.app.data.repository.LibraryRepository
import com.aperture.app.data.repository.MediaRepository
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.DubTrack
import com.aperture.app.domain.model.MediaDetail
import com.aperture.app.domain.model.PlaybackPreferenceResolver
import com.aperture.app.domain.model.ProviderResolutionResult
import com.aperture.app.domain.model.SkipSegment
import com.aperture.app.domain.model.StreamSource
import com.aperture.app.domain.model.SubtitleTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DetailsUiState(
    val isLoading: Boolean = true,
    val detail: MediaDetail? = null,
    val error: String? = null,
    val selectedSeason: Int = 1,
    val selectedEpisode: Int = 1,
    val isResolvingSources: Boolean = false,
    val providerResults: List<ProviderResolutionResult> = emptyList(),
    val showSourcesSheet: Boolean = false,
    val sourceError: String? = null,
    val showDownloadSheet: Boolean = false,
    val isPreparingDownload: Boolean = false,
    val isQueueingDownloads: Boolean = false,
    val downloadSeason: Int = 1,
    val downloadEpisode: Int = 1,
    val downloadSelectedDubId: String = "",
    val downloadAudioLabel: String = "",
    val downloadStreams: List<StreamSource> = emptyList(),
    val downloadSubtitles: List<SubtitleTrack> = emptyList(),
    val downloadError: String? = null,
    val downloadMessage: String? = null,
)

data class PlaybackLaunchPayload(
    val subjectId: String,
    val detailPath: String,
    val title: String,
    val posterUrl: String,
    val backdropUrl: String,
    val categoryValue: Int,
    val season: Int,
    val episode: Int,
    val totalEpisodesInSeason: Int = 0,
    val streams: List<StreamSource>,
    val subtitles: List<SubtitleTrack>,
    val initialStreamIndex: Int = 0,
    val dubs: List<DubTrack> = emptyList(),
    val skipSegments: List<SkipSegment> = emptyList(),
)

@HiltViewModel
class DetailsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val mediaRepository: MediaRepository,
    private val libraryRepository: LibraryRepository,
    private val providerManager: PlaybackProviderManager,
    private val preferencesRepository: UserPreferencesRepository,
    private val downloadManager: MediaDownloadManager,
) : ViewModel() {

    val subjectId: String = savedStateHandle.get<String>("subjectId").orEmpty()
    val detailPath: String = savedStateHandle.get<String>("slug").orEmpty()
    val fallbackTitle: String = savedStateHandle.get<String>("title").orEmpty()

    private val _uiState = MutableStateFlow(DetailsUiState())
    val uiState: StateFlow<DetailsUiState> = _uiState.asStateFlow()

    val libraryEntry: StateFlow<LibraryItemEntity?> =
        libraryRepository.observeItem(subjectId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val latestProgress: StateFlow<WatchProgressEntity?> =
        libraryRepository.observeLatestProgress(subjectId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val episodeProgressList: StateFlow<List<WatchProgressEntity>> =
        libraryRepository.observeEpisodeProgress(subjectId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val subjectDownloads: StateFlow<List<DownloadEntity>> =
        downloadManager.observeSubjectDownloads(subjectId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var cachedDubSlugById: MutableMap<String, String> = mutableMapOf()

    init {
        loadDetails()
    }

    fun loadDetails() {
        viewModelScope.launch {
            if (subjectId.isBlank() && detailPath.isBlank()) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = "Invalid media item")
                return@launch
            }
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            mediaRepository.getDetails(subjectId, detailPath, fallbackTitle)
                .onSuccess { detail ->
                    val firstSeason = detail.seasons.firstOrNull()?.seasonNumber ?: 1
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        detail = detail,
                        selectedSeason = firstSeason,
                        selectedEpisode = 1,
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = err.message ?: "Failed to load details",
                    )
                }
        }
    }

    fun selectSeason(seasonNumber: Int) {
        _uiState.value = _uiState.value.copy(selectedSeason = seasonNumber, selectedEpisode = 1)
    }

    fun selectEpisode(episodeNumber: Int) {
        _uiState.value = _uiState.value.copy(selectedEpisode = episodeNumber)
    }

    fun toggleWatchlist() {
        val item = _uiState.value.detail?.item ?: return
        viewModelScope.launch { libraryRepository.toggleWatchlist(item) }
    }

    fun toggleFavorite() {
        val item = _uiState.value.detail?.item ?: return
        viewModelScope.launch { libraryRepository.toggleFavorite(item) }
    }

    fun dismissSourcesSheet() {
        _uiState.value = _uiState.value.copy(showSourcesSheet = false)
    }

    fun dismissDownloadSheet() {
        _uiState.value = _uiState.value.copy(
            showDownloadSheet = false,
            downloadError = null,
        )
    }

    fun clearDownloadMessage() {
        _uiState.value = _uiState.value.copy(downloadMessage = null)
    }

    fun openDownloadSheet(season: Int, episode: Int) {
        val detail = _uiState.value.detail ?: return
        val isSeries = detail.seasons.isNotEmpty() || detail.totalSeasons > 0
        val effectiveSeason = if (isSeries) season.coerceAtLeast(1) else 0
        val effectiveEpisode = if (isSeries) episode.coerceAtLeast(1) else 0

        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            if (!prefs.allowNsfwContent && (
                    !ContentSafetyFilter.isSafe(detail) ||
                        !ContentSafetyFilter.isSafeMetadata(fallbackTitle, detailPath)
                    )
            ) {
                _uiState.value = _uiState.value.copy(
                    showDownloadSheet = false,
                    downloadMessage = "Download blocked: NSFW / 18+ content is turned off in Settings.",
                )
                return@launch
            }

            val preferredDub = PlaybackPreferenceResolver.findPreferredDub(
                detail.dubs,
                prefs.preferredAudioLanguage,
            )
            val initialDubId = preferredDub?.subjectId?.takeIf { it.isNotBlank() } ?: subjectId
            val initialAudioLabel = preferredDub?.languageName?.ifBlank { preferredDub.languageCode.uppercase() }
                ?: detail.dubs.firstOrNull { it.subjectId == subjectId }?.languageName
                ?: "Original"

            _uiState.value = _uiState.value.copy(
                showDownloadSheet = true,
                isPreparingDownload = true,
                downloadSeason = if (isSeries) effectiveSeason else 0,
                downloadEpisode = if (isSeries) effectiveEpisode else 0,
                downloadSelectedDubId = initialDubId,
                downloadAudioLabel = initialAudioLabel,
                downloadStreams = emptyList(),
                downloadSubtitles = emptyList(),
                downloadError = null,
            )

            loadDownloadSources(
                season = effectiveSeason,
                episode = effectiveEpisode,
                dubSubjectId = initialDubId,
                audioLabel = initialAudioLabel,
            )
        }
    }

    fun loadDownloadSources(
        season: Int,
        episode: Int,
        dubSubjectId: String? = null,
        audioLabel: String? = null,
    ) {
        val detail = _uiState.value.detail ?: return
        val isSeries = detail.seasons.isNotEmpty() || detail.totalSeasons > 0
        val effectiveSeason = if (isSeries) season.coerceAtLeast(1) else 0
        val effectiveEpisode = if (isSeries) episode.coerceAtLeast(1) else 0
        val targetDubId = dubSubjectId?.ifBlank { subjectId }
            ?: _uiState.value.downloadSelectedDubId.ifBlank { subjectId }
        val resolvedLabel = audioLabel
            ?: detail.dubs.firstOrNull { it.subjectId == targetDubId }?.languageName
            ?: _uiState.value.downloadAudioLabel.ifBlank { "Original" }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isPreparingDownload = true,
                downloadSeason = effectiveSeason,
                downloadEpisode = effectiveEpisode,
                downloadSelectedDubId = targetDubId,
                downloadAudioLabel = resolvedLabel,
                downloadError = null,
            )

            val (effectiveSlug, effectiveTitle) = resolveDubSlugAndTitle(detail, targetDubId)
            val results = providerManager.resolveAll(
                subjectId = targetDubId,
                detailPath = effectiveSlug,
                season = effectiveSeason,
                episode = effectiveEpisode,
                title = effectiveTitle,
            )

            val streams = results.flatMap { it.streams }
                .distinctBy { it.url }
                .sortedWith(
                    compareByDescending<StreamSource> { MediaDownloadManager.isDirectDownloadable(it) }
                        .thenByDescending { it.resolution },
                )
            val subtitles = results.flatMap { it.subtitles }.distinctBy { it.url }

            val hasDirect = streams.any { MediaDownloadManager.isDirectDownloadable(it) }
            val errorMsg = when {
                streams.isEmpty() -> "No downloadable streams found for this selection."
                !hasDirect -> "Only streaming-only playlists (HLS/DASH) are available for this source."
                else -> null
            }

            _uiState.value = _uiState.value.copy(
                isPreparingDownload = false,
                downloadStreams = streams,
                downloadSubtitles = subtitles,
                downloadError = errorMsg,
            )
        }
    }

    fun startDownloads(
        episodes: List<Int>,
        season: Int,
        selectedStream: StreamSource,
        audioLabel: String,
        selectedSubtitle: SubtitleTrack?,
    ) {
        val detail = _uiState.value.detail ?: return
        val isSeries = detail.seasons.isNotEmpty() || detail.totalSeasons > 0
        val effectiveSeason = if (isSeries) season.coerceAtLeast(1) else 0
        val targetEpisodes = if (isSeries) {
            episodes.filter { it > 0 }.distinct().sorted().ifEmpty { listOf(_uiState.value.downloadEpisode.coerceAtLeast(1)) }
        } else {
            listOf(0)
        }
        val activeDubId = _uiState.value.downloadSelectedDubId.ifBlank { subjectId }
        val loadedEpisode = _uiState.value.downloadEpisode
        val loadedSeason = _uiState.value.downloadSeason

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isQueueingDownloads = true,
                downloadError = null,
            )

            val prefs = preferencesRepository.preferences.first()
            if (!prefs.allowNsfwContent && (
                    !ContentSafetyFilter.isSafe(detail) ||
                        !ContentSafetyFilter.isSafeMetadata(fallbackTitle, detailPath)
                    )
            ) {
                _uiState.value = _uiState.value.copy(
                    isQueueingDownloads = false,
                    showDownloadSheet = false,
                    downloadMessage = "Download blocked: NSFW / 18+ content is turned off in Settings.",
                )
                return@launch
            }

            val (effectiveSlug, effectiveTitle) = resolveDubSlugAndTitle(detail, activeDubId)
            var queuedCount = 0
            var lastError: String? = null

            for (ep in targetEpisodes) {
                val (epStream, epSub) = if (!isSeries || (effectiveSeason == loadedSeason && ep == loadedEpisode)) {
                    selectedStream to selectedSubtitle
                } else {
                    val res = providerManager.resolveAll(
                        subjectId = activeDubId,
                        detailPath = effectiveSlug,
                        season = effectiveSeason,
                        episode = ep,
                        title = effectiveTitle,
                    )
                    val directStreams = res.flatMap { it.streams }
                        .distinctBy { it.url }
                        .filter { MediaDownloadManager.isDirectDownloadable(it) }
                    val matchedStream = directStreams.firstOrNull { it.resolution == selectedStream.resolution }
                        ?: directStreams.maxByOrNull { it.resolution }
                    val subs = res.flatMap { it.subtitles }.distinctBy { it.url }
                    val matchedSub = selectedSubtitle?.let { targetSub ->
                        subs.firstOrNull {
                            targetSub.languageCode.isNotBlank() &&
                                it.languageCode.equals(targetSub.languageCode, ignoreCase = true)
                        } ?: subs.firstOrNull {
                            it.languageName.equals(targetSub.languageName, ignoreCase = true)
                        }
                    }
                    matchedStream to matchedSub
                }

                if (epStream == null) {
                    lastError = "No direct MP4/MKV source found for episode $ep."
                    continue
                }

                val result = downloadManager.enqueueDownload(
                    detail = detail,
                    season = effectiveSeason,
                    episode = ep,
                    stream = epStream,
                    audioLabel = audioLabel,
                    subtitle = epSub,
                    allowNsfwContent = prefs.allowNsfwContent,
                    subjectIdOverride = subjectId,
                )
                result.onSuccess {
                    queuedCount++
                }.onFailure { err ->
                    lastError = err.message ?: "Failed to queue download."
                }
            }

            val folderHint = "Downloads/Aperture/${MediaDownloadManager.sanitizeSegment(detail.item.title, "Video")}"
            val summary = when {
                queuedCount == 0 -> lastError ?: "Could not start download."
                isSeries && queuedCount > 1 -> "Downloading $queuedCount episodes to $folderHint"
                isSeries -> "Downloading S${effectiveSeason}E${targetEpisodes.first()} (${selectedStream.qualityLabel}) to $folderHint"
                else -> "Downloading ${detail.item.title} (${selectedStream.qualityLabel}) to $folderHint"
            }

            _uiState.value = _uiState.value.copy(
                isQueueingDownloads = false,
                showDownloadSheet = queuedCount == 0,
                downloadError = if (queuedCount == 0) summary else null,
                downloadMessage = if (queuedCount > 0) summary else null,
            )
        }
    }

    private suspend fun resolveDubSlugAndTitle(
        detail: MediaDetail,
        dubSubjectId: String,
    ): Pair<String, String> {
        val primarySlug = detail.item.detailPath.ifBlank { detailPath }
        if (dubSubjectId.isBlank() || dubSubjectId == subjectId) {
            return primarySlug to detail.item.title
        }
        val cached = cachedDubSlugById[dubSubjectId]
        if (!cached.isNullOrBlank()) {
            return cached to detail.item.title
        }
        val dubDetail = mediaRepository.getDetails(
            subjectId = dubSubjectId,
            fallbackTitle = detail.item.title,
        ).getOrNull()
        val dubSlug = dubDetail?.item?.detailPath?.ifBlank { dubSubjectId } ?: dubSubjectId
        val dubTitle = dubDetail?.item?.title?.ifBlank { detail.item.title } ?: detail.item.title
        cachedDubSlugById[dubSubjectId] = dubSlug
        return dubSlug to dubTitle
    }

    fun resolveAndPlay(
        season: Int,
        episode: Int,
        openSheetOnly: Boolean = false,
        onReadyToPlay: (PlaybackLaunchPayload) -> Unit,
    ) {
        val detail = _uiState.value.detail ?: return
        val isSeries = detail.seasons.isNotEmpty() || detail.totalSeasons > 0
        val effectiveSeason = if (isSeries) season.coerceAtLeast(1) else 0
        val effectiveEpisode = if (isSeries) episode.coerceAtLeast(1) else 0

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isResolvingSources = true,
                sourceError = null,
                selectedSeason = if (isSeries) effectiveSeason else 1,
                selectedEpisode = if (isSeries) effectiveEpisode else 1,
            )

            val prefs = preferencesRepository.preferences.first()
            if (!prefs.allowNsfwContent && (
                    !ContentSafetyFilter.isSafe(detail) ||
                        !ContentSafetyFilter.isSafeMetadata(fallbackTitle, detailPath)
                    )
            ) {
                _uiState.value = _uiState.value.copy(
                    isResolvingSources = false,
                    showSourcesSheet = false,
                    sourceError = "Playback blocked: NSFW / 18+ content is turned off in Settings.",
                    error = "This title is blocked by content safety filters.",
                )
                return@launch
            }
            val primarySlug = detail.item.detailPath.ifBlank { detailPath }
            var effectiveSubjectId = subjectId
            var effectiveSlug = primarySlug
            var effectiveSeasons = detail.seasons

            val preferredDub = if (!openSheetOnly) {
                PlaybackPreferenceResolver.findPreferredDub(detail.dubs, prefs.preferredAudioLanguage)
            } else {
                null
            }

            var results: List<ProviderResolutionResult> = emptyList()
            if (preferredDub != null &&
                preferredDub.subjectId.isNotBlank() &&
                preferredDub.subjectId != subjectId
            ) {
                val dubDetail = mediaRepository.getDetails(
                    subjectId = preferredDub.subjectId,
                    fallbackTitle = detail.item.title,
                ).getOrNull()
                val dubSlug = dubDetail?.item?.detailPath?.ifBlank { preferredDub.subjectId }
                    ?: preferredDub.subjectId
                val dubResults = providerManager.resolveAll(
                    subjectId = preferredDub.subjectId,
                    detailPath = dubSlug,
                    season = effectiveSeason,
                    episode = effectiveEpisode,
                    title = dubDetail?.item?.title?.ifBlank { detail.item.title } ?: detail.item.title,
                )
                if (dubResults.any { it.streams.isNotEmpty() }) {
                    results = dubResults
                    effectiveSubjectId = preferredDub.subjectId
                    effectiveSlug = dubSlug
                    if (dubDetail != null && dubDetail.seasons.isNotEmpty()) {
                        effectiveSeasons = dubDetail.seasons
                    }
                }
            }

            if (results.isEmpty()) {
                results = providerManager.resolveAll(
                    subjectId = subjectId,
                    detailPath = primarySlug,
                    season = effectiveSeason,
                    episode = effectiveEpisode,
                    title = detail.item.title,
                )
            }

            val allStreams = results.flatMap { it.streams }
            val allSubtitles = results.flatMap { it.subtitles }.distinctBy { it.url }
            val allSkipSegments = results.flatMap { it.skipSegments }
                .distinctBy { "${it.type}_${it.startMs}_${it.endMs}" }
            val initialStreamIdx = PlaybackPreferenceResolver.selectPreferredStreamIndex(
                streams = allStreams,
                preferredQuality = prefs.preferredQuality,
            )

            _uiState.value = _uiState.value.copy(
                isResolvingSources = false,
                providerResults = results,
                showSourcesSheet = openSheetOnly || allStreams.isEmpty(),
                sourceError = if (allStreams.isEmpty()) "No streams available from enabled providers." else null,
            )

            if (!openSheetOnly && allStreams.isNotEmpty()) {
                val seasonTotalEps = effectiveSeasons
                    .firstOrNull { it.seasonNumber == effectiveSeason }
                    ?.totalEpisodes
                    ?: detail.seasons.firstOrNull { it.seasonNumber == effectiveSeason }?.totalEpisodes
                    ?: 0
                onReadyToPlay(
                    PlaybackLaunchPayload(
                        subjectId = effectiveSubjectId,
                        detailPath = effectiveSlug,
                        title = detail.item.title,
                        posterUrl = detail.item.posterUrl,
                        backdropUrl = detail.item.backdropUrl,
                        categoryValue = detail.item.category.subjectTypeValue,
                        season = effectiveSeason,
                        episode = effectiveEpisode,
                        totalEpisodesInSeason = seasonTotalEps,
                        streams = allStreams,
                        subtitles = allSubtitles,
                        initialStreamIndex = initialStreamIdx,
                        dubs = detail.dubs,
                        skipSegments = allSkipSegments,
                    )
                )
            }
        }
    }

    fun buildPayloadForStream(stream: StreamSource): PlaybackLaunchPayload? {
        val detail = _uiState.value.detail ?: return null
        val results = _uiState.value.providerResults
        val allStreams = results.flatMap { it.streams }
        val allSubtitles = results.flatMap { it.subtitles }.distinctBy { it.url }
        val allSkipSegments = results.flatMap { it.skipSegments }
            .distinctBy { "${it.type}_${it.startMs}_${it.endMs}" }
        val idx = allStreams.indexOfFirst { it.id == stream.id }.coerceAtLeast(0)
        val isSeries = detail.seasons.isNotEmpty() || detail.totalSeasons > 0
        val seasonTotalEps = detail.seasons
            .firstOrNull { it.seasonNumber == _uiState.value.selectedSeason }
            ?.totalEpisodes ?: 0
        return PlaybackLaunchPayload(
            subjectId = subjectId,
            detailPath = detail.item.detailPath.ifBlank { detailPath },
            title = detail.item.title,
            posterUrl = detail.item.posterUrl,
            backdropUrl = detail.item.backdropUrl,
            categoryValue = detail.item.category.subjectTypeValue,
            season = if (isSeries) _uiState.value.selectedSeason else 0,
            episode = if (isSeries) _uiState.value.selectedEpisode else 0,
            totalEpisodesInSeason = if (isSeries) seasonTotalEps else 0,
            streams = allStreams,
            subtitles = allSubtitles,
            initialStreamIndex = idx,
            dubs = detail.dubs,
            skipSegments = allSkipSegments,
        )
    }
}
