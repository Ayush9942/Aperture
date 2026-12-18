package com.aperture.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class MediaCategory(val label: String, val subjectTypeValue: Int, val tabIdValue: Int) {
    ALL("All", 0, 0),
    MOVIE("Movies", 1, 2),
    TV_SERIES("TV Shows", 2, 5),
    ANIME("Anime", 10, 8);

    companion object {
        fun fromSubjectType(value: Int): MediaCategory = when (value) {
            1 -> MOVIE
            2 -> TV_SERIES
            10, 5 -> ANIME
            else -> ALL
        }
    }
}

@Serializable
data class MediaItem(
    val id: String,
    val detailPath: String = "",
    val title: String,
    val posterUrl: String,
    val backdropUrl: String = "",
    val releaseYear: String = "",
    val releaseDate: String = "",
    val rating: String = "",
    val genres: List<String> = emptyList(),
    val category: MediaCategory = MediaCategory.MOVIE,
    val description: String = "",
    val durationSeconds: Int = 0,
    val country: String = "",
    val cornerBadge: String = "",
    val hasResource: Boolean = true,
    val contentRating: String = "",
    val restrictLevel: String = "",
    val tags: String = "",
)

@Serializable
data class HomeSection(
    val title: String,
    val items: List<MediaItem>,
    val styleTemplate: String? = null,
)

@Serializable
data class HomeFeed(
    val featuredBanners: List<MediaItem>,
    val sections: List<HomeSection>,
    val trendingTitle: String = "",
)

data class CastMember(
    val id: String,
    val name: String,
    val character: String,
    val avatarUrl: String?,
)

fun List<CastMember>.deduplicatedByName(): List<CastMember> {
    val merged = LinkedHashMap<String, CastMember>()
    for (member in this) {
        val normalizedName = member.name.trim().lowercase().replace(Regex("\\s+"), " ")
        if (normalizedName.isEmpty()) continue
        val existing = merged[normalizedName]
        if (existing == null) {
            merged[normalizedName] = member.copy(
                name = member.name.trim().replace(Regex("\\s+"), " "),
                character = member.character.trim(),
                avatarUrl = member.avatarUrl?.takeIf { it.isNotBlank() },
            )
        } else {
            merged[normalizedName] = existing.copy(
                id = existing.id.ifBlank { member.id },
                character = existing.character.ifBlank { member.character.trim() },
                avatarUrl = existing.avatarUrl?.takeIf { it.isNotBlank() }
                    ?: member.avatarUrl?.takeIf { it.isNotBlank() },
            )
        }
    }
    return merged.values.toList()
}

data class SeasonInfo(
    val seasonNumber: Int,
    val totalEpisodes: Int,
    val resolutions: List<Int>,
)

data class DubTrack(
    val subjectId: String,
    val languageName: String,
    val languageCode: String,
    val isOriginal: Boolean,
)

data class MediaDetail(
    val item: MediaItem,
    val originalTitle: String = "",
    val contentRating: String = "",
    val totalSeasons: Int = 0,
    val seasons: List<SeasonInfo> = emptyList(),
    val cast: List<CastMember> = emptyList(),
    val dubs: List<DubTrack> = emptyList(),
    val trailerUrl: String? = null,
)

data class StreamSource(
    val id: String,
    val url: String,
    val qualityLabel: String,
    val resolution: Int,
    val format: String,
    val sizeBytes: Long = 0L,
    val codec: String = "",
    val providerId: String,
    val providerName: String,
    val headers: Map<String, String> = emptyMap(),
)

data class SubtitleTrack(
    val id: String,
    val languageCode: String,
    val languageName: String,
    val url: String,
    val delayMs: Int = 0,
)

enum class SkipSegmentType(val defaultLabel: String) {
    INTRO("Skip Intro"),
    RECAP("Skip Recap"),
    OUTRO("Skip Outro"),
    CREDITS("Skip Credits"),
}

data class SkipSegment(
    val type: SkipSegmentType,
    val startMs: Long,
    val endMs: Long,
    val label: String = type.defaultLabel,
)

data class ProviderResolutionResult(
    val providerId: String,
    val providerName: String,
    val streams: List<StreamSource>,
    val subtitles: List<SubtitleTrack>,
    val skipSegments: List<SkipSegment> = emptyList(),
    val error: String? = null,
)

data class SearchPage(
    val items: List<MediaItem>,
    val page: Int,
    val hasMore: Boolean,
    val totalCount: Int,
)

data class UserPreferences(
    val defaultPlaybackSpeed: Float = 1.0f,
    val preferredQuality: String = "1080p",
    val preferredAudioLanguage: String = "en",
    val defaultAspectMode: String = "Fit",
    val seekStepSeconds: Int = 10,
    val autoEnterPip: Boolean = true,
    val keepScreenOn: Boolean = true,
    val controlsAutoHideMs: Long = 3500L,
    val volumeGestureEnabled: Boolean = true,
    val brightnessGestureEnabled: Boolean = true,
    val holdTo2xEnabled: Boolean = true,
    val autoPlayNextEpisode: Boolean = true,
    val resumePlayback: Boolean = true,
    val subtitleEnabled: Boolean = true,
    val subtitleLanguage: String = "en",
    val subtitleFontSizeSp: Float = 18f,
    val amoledBlackMode: Boolean = true,
    val subtleBlurEnabled: Boolean = true,
    val allowNsfwContent: Boolean = false,
)
