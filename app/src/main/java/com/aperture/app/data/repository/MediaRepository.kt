package com.aperture.app.data.repository

import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.data.remote.MediaHttpClient
import com.aperture.app.data.remote.model.HomepageSubjectModel
import com.aperture.app.data.remote.model.ResultsSubjectModel
import com.aperture.app.data.remote.model.RootHomepageModel
import com.aperture.app.data.remote.model.RootSearchResultsModel
import com.aperture.app.data.remote.model.SeasonsModel
import com.aperture.app.domain.model.CastMember
import com.aperture.app.domain.model.DubTrack
import com.aperture.app.domain.model.HomeFeed
import com.aperture.app.domain.model.HomeSection
import com.aperture.app.domain.model.MediaCategory
import com.aperture.app.domain.model.MediaDetail
import com.aperture.app.domain.model.MediaItem
import com.aperture.app.domain.model.SearchPage
import com.aperture.app.domain.model.SeasonInfo
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaRepository @Inject constructor(
    private val httpClient: MediaHttpClient,
) {
    suspend fun initialize(): Result<Unit> = runCatching {
        httpClient.ensureInitialized(force = false)
    }

    suspend fun getHomeFeed(tabId: MediaApiConfig.TabId, page: Int = 1): Result<HomeFeed> = runCatching {
        val model = httpClient.get(
            path = MediaApiConfig.MAIN_PAGE_PATH,
            params = mapOf(
                "page" to page.toString(),
                "tabId" to tabId.value.toString(),
                "version" to "",
            ),
            serializer = RootHomepageModel.serializer(),
            useCache = true,
        )

        val featured = mutableListOf<MediaItem>()
        val sections = mutableListOf<HomeSection>()

        for (section in model.items) {
            section.banner?.banners?.forEach { b ->
                val subj = b.subject
                val item = MediaItem(
                    id = subj?.subjectId?.ifBlank { b.subjectId } ?: b.subjectId,
                    title = subj?.title?.ifBlank { b.content } ?: b.content,
                    posterUrl = subj?.cover?.url?.ifBlank { b.image?.url.orEmpty() } ?: b.image?.url.orEmpty(),
                    backdropUrl = b.image?.url?.ifBlank { subj?.cover?.url.orEmpty() } ?: subj?.cover?.url.orEmpty(),
                    releaseYear = extractYear(subj?.releaseDate.orEmpty()),
                    releaseDate = subj?.releaseDate.orEmpty(),
                    genres = parseGenres(subj?.genre),
                    category = MediaCategory.fromSubjectType(subj?.subjectType ?: 0),
                    durationSeconds = subj?.duration ?: 0,
                    hasResource = b.hasResource,
                )
                if (item.id.isNotBlank() && item.title.isNotBlank()) {
                    featured.add(item)
                }
            }

            val subjectItems = section.subjects.map { it.toMediaItem() }.filter { it.id.isNotBlank() }
            val customItems = section.customData?.items.orEmpty().mapNotNull { c ->
                val subj = c.subject ?: return@mapNotNull null
                MediaItem(
                    id = subj.subjectId.ifBlank { c.subjectId },
                    title = subj.title.ifBlank { c.content },
                    posterUrl = subj.cover?.url?.ifBlank { c.image?.url.orEmpty() } ?: c.image?.url.orEmpty(),
                    backdropUrl = c.image?.url.orEmpty(),
                    releaseYear = extractYear(subj.releaseDate),
                    releaseDate = subj.releaseDate,
                    genres = parseGenres(subj.genre),
                    category = MediaCategory.fromSubjectType(subj.subjectType),
                    durationSeconds = subj.duration ?: 0,
                    hasResource = c.hasResource,
                )
            }

            val combined = (subjectItems + customItems).distinctBy { it.id }
            if (combined.isNotEmpty()) {
                sections.add(
                    HomeSection(
                        title = section.title.ifBlank { "Featured" },
                        items = combined,
                        styleTemplate = section.styleTemplate,
                    )
                )
            }
        }

        HomeFeed(
            featuredBanners = featured.distinctBy { it.id },
            sections = sections,
            trendingTitle = model.trendingTitle,
        )
    }

    suspend fun search(
        query: String,
        subjectType: MediaApiConfig.SubjectType = MediaApiConfig.SubjectType.ALL,
        page: Int = 1,
        perPage: Int = MediaApiConfig.DEFAULT_PER_PAGE,
    ): Result<SearchPage> = runCatching {
        val body = buildJsonObject {
            put("keyword", query.trim())
            put("page", page)
            put("perPage", perPage)
            put("subjectType", subjectType.value)
        }.toString()

        val resp = httpClient.post(
            path = MediaApiConfig.SEARCH_PATH,
            bodyJson = body,
            serializer = RootSearchResultsModel.serializer(),
        )

        val mapped = resp.items
            .filter { subjectType == MediaApiConfig.SubjectType.ALL || it.subjectType == subjectType.value }
            .map { it.toMediaItem() }

        SearchPage(
            items = mapped,
            page = resp.pager.page,
            hasMore = resp.pager.hasMore,
            totalCount = resp.pager.totalCount,
        )
    }

    suspend fun getDetails(subjectId: String): Result<MediaDetail> = runCatching {
        val subj = httpClient.get(
            path = MediaApiConfig.SUBJECT_GET_PATH,
            params = mapOf("subjectId" to subjectId),
            serializer = ResultsSubjectModel.serializer(),
            useCache = true,
        )

        val seasonsModel = runCatching {
            httpClient.get(
                path = MediaApiConfig.SEASON_INFO_PATH,
                params = mapOf("subjectId" to subjectId),
                serializer = SeasonsModel.serializer(),
                useCache = true,
            )
        }.getOrNull()

        val seasons = seasonsModel?.seasons?.map { s ->
            SeasonInfo(
                seasonNumber = s.se,
                totalEpisodes = s.maxEp,
                resolutions = s.resolutions.map { it.resolution }.filter { it > 0 }.distinct().sortedDescending(),
            )
        } ?: emptyList()

        MediaDetail(
            item = subj.toMediaItem(),
            originalTitle = subj.aka,
            contentRating = subj.contentRating,
            totalSeasons = seasons.size.coerceAtLeast(subj.seasonNumbers),
            seasons = seasons,
            cast = subj.staffList.map {
                CastMember(
                    id = it.staffId,
                    name = it.name,
                    character = it.character,
                    avatarUrl = it.avatarUrl,
                )
            },
            dubs = subj.dubs.map {
                DubTrack(
                    subjectId = it.subjectId,
                    languageName = it.lanName,
                    languageCode = it.lanCode,
                    isOriginal = it.original,
                )
            },
            trailerUrl = subj.trailer?.videoAddress?.url?.takeIf { it.isNotBlank() },
        )
    }

    fun clearApiCache() {
        httpClient.clearCache()
    }

    fun getApiCacheBytes(): Long = httpClient.getCacheSizeBytes()

    private fun HomepageSubjectModel.toMediaItem(): MediaItem = MediaItem(
        id = subjectId,
        title = title,
        posterUrl = cover?.url.orEmpty(),
        backdropUrl = cover?.url.orEmpty(),
        releaseYear = extractYear(releaseDate),
        releaseDate = releaseDate,
        rating = imdbRatingValue.ifBlank { imdbRate },
        genres = parseGenres(genre),
        category = MediaCategory.fromSubjectType(subjectType),
        description = description,
        durationSeconds = seconds.takeIf { it > 0 } ?: (duration ?: 0),
        country = countryName,
        cornerBadge = corner,
        hasResource = hasResource,
    )

    private fun ResultsSubjectModel.toMediaItem(): MediaItem = MediaItem(
        id = subjectId,
        title = title,
        posterUrl = cover?.url.orEmpty(),
        backdropUrl = stills?.url?.ifBlank { cover?.url.orEmpty() } ?: cover?.url.orEmpty(),
        releaseYear = extractYear(releaseDate),
        releaseDate = releaseDate,
        rating = imdbRatingValue,
        genres = parseGenres(genre),
        category = MediaCategory.fromSubjectType(subjectType),
        description = description,
        durationSeconds = durationSeconds,
        country = countryName,
        cornerBadge = corner,
        hasResource = hasResource,
    )

    private fun extractYear(dateStr: String): String =
        if (dateStr.length >= 4 && dateStr.take(4).all { it.isDigit() }) dateStr.take(4) else ""

    private fun parseGenres(elem: JsonElement?): List<String> = when (elem) {
        is JsonArray -> elem.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }.filter { it.isNotEmpty() }
        is JsonPrimitive -> elem.content.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        else -> emptyList()
    }
}
