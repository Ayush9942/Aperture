package com.aperture.app.data.repository

import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.data.remote.MediaHttpClient
import com.aperture.app.data.remote.model.H5DetailDataModel
import com.aperture.app.data.remote.model.H5HomeDataModel
import com.aperture.app.data.remote.model.H5SearchDataModel
import com.aperture.app.data.remote.model.H5SubjectModel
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
        if (tabId == MediaApiConfig.TabId.ALL) {
            return@runCatching fetchHomeOperatingFeed()
        }

        // Try /subject/filter for specific category tabs (Movies, TV Shows, Anime)
        val filterBody = buildJsonObject {
            put("tabId", tabId.value)
            put("filter", buildJsonObject {
                put("sort", "RECOMMEND")
                put("genre", "ALL")
                put("country", "ALL")
                put("year", "ALL")
                put("language", "ALL")
            })
            put("page", page)
            put("perPage", 24)
        }.toString()

        val filterData = runCatching {
            httpClient.post(
                path = MediaApiConfig.FILTER_PATH,
                bodyJson = filterBody,
                serializer = H5SearchDataModel.serializer(),
            )
        }.getOrNull()

        val filterItems = filterData?.let { d ->
            (d.items.ifEmpty { d.subjects.ifEmpty { d.list } }).map { it.toMediaItem() }
        }.orEmpty()

        if (filterItems.isNotEmpty()) {
            val sectionTitle = when (tabId) {
                MediaApiConfig.TabId.MOVIE -> "Recommended Movies"
                MediaApiConfig.TabId.TV_SERIES -> "Recommended TV Shows"
                MediaApiConfig.TabId.ANIME -> "Recommended Anime"
                else -> "Featured"
            }
            return@runCatching HomeFeed(
                featuredBanners = filterItems.take(5),
                sections = listOf(
                    HomeSection(title = sectionTitle, items = filterItems),
                ),
            )
        }

        // Fallback: filter sections from /home operatingList by category keywords
        val homeFeed = fetchHomeOperatingFeed()
        val keywords = when (tabId) {
            MediaApiConfig.TabId.MOVIE -> listOf("movie", "cinema", "nollywood", "bollywood", "hollywood", "south indian")
            MediaApiConfig.TabId.TV_SERIES -> listOf("series", "tv", "show", "drama")
            MediaApiConfig.TabId.ANIME -> listOf("anime", "animation")
            else -> emptyList()
        }
        val filteredSections = homeFeed.sections.filter { sec ->
            keywords.any { kw -> sec.title.contains(kw, ignoreCase = true) }
        }.ifEmpty { homeFeed.sections }

        HomeFeed(
            featuredBanners = filteredSections.firstOrNull()?.items?.take(5) ?: homeFeed.featuredBanners,
            sections = filteredSections,
        )
    }

    private suspend fun fetchHomeOperatingFeed(): HomeFeed {
        val homeData = httpClient.get(
            path = MediaApiConfig.HOME_PATH,
            serializer = H5HomeDataModel.serializer(),
            useCache = true,
        )

        val featured = mutableListOf<MediaItem>()
        val sections = mutableListOf<HomeSection>()

        for (op in homeData.operatingList) {
            when (op.type) {
                "BANNER" -> {
                    op.banner?.items.orEmpty().forEach { b ->
                        val subj = b.subject
                        val id = subj?.subjectId?.ifBlank { b.subjectId } ?: b.subjectId
                        val slug = subj?.detailPath?.ifBlank { b.detailPath } ?: b.detailPath
                        val title = subj?.title?.ifBlank { b.title } ?: b.title
                        if (id.isNotBlank() && title.isNotBlank()) {
                            featured.add(
                                MediaItem(
                                    id = id,
                                    detailPath = slug,
                                    title = title,
                                    posterUrl = subj?.cover?.url?.ifBlank { b.image?.url.orEmpty() } ?: b.image?.url.orEmpty(),
                                    backdropUrl = b.image?.url?.ifBlank { subj?.cover?.url.orEmpty() } ?: subj?.cover?.url.orEmpty(),
                                    releaseYear = extractYear(subj?.releaseDate.orEmpty()),
                                    releaseDate = subj?.releaseDate.orEmpty(),
                                    genres = parseGenres(subj?.genre),
                                    category = MediaCategory.fromSubjectType(subj?.subjectType ?: 0),
                                    durationSeconds = subj?.durationSeconds ?: (subj?.duration ?: 0),
                                    hasResource = subj?.hasResource ?: true,
                                )
                            )
                        }
                    }
                }
                "SUBJECTS_MOVIE", "SUBJECTS_TV", "SUBJECTS_ANIMATION" -> {
                    val items = op.subjects.map { it.toMediaItem() }.filter { it.id.isNotBlank() }
                    if (items.isNotEmpty()) {
                        sections.add(
                            HomeSection(
                                title = op.title.ifBlank { "Featured" },
                                items = items,
                            )
                        )
                    }
                }
            }
        }

        return HomeFeed(
            featuredBanners = featured.distinctBy { it.id },
            sections = sections,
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
            if (subjectType != MediaApiConfig.SubjectType.ALL) {
                put("subjectType", subjectType.value)
            }
        }.toString()

        val resp = httpClient.post(
            path = MediaApiConfig.SEARCH_PATH,
            bodyJson = body,
            serializer = H5SearchDataModel.serializer(),
        )

        val raw = resp.items.ifEmpty { resp.list.ifEmpty { resp.subjects } }
        val mapped = raw
            .filter { subjectType == MediaApiConfig.SubjectType.ALL || it.subjectType == subjectType.value }
            .map { it.toMediaItem() }

        SearchPage(
            items = mapped,
            page = resp.pager.page.takeIf { it > 0 } ?: page,
            hasMore = resp.pager.hasMore,
            totalCount = resp.pager.totalCount.takeIf { it > 0 } ?: resp.total,
        )
    }

    suspend fun getDetails(subjectId: String, detailPath: String = ""): Result<MediaDetail> = runCatching {
        val resolvedSlug = detailPath.ifBlank { subjectId }
        val detail = httpClient.get(
            path = MediaApiConfig.DETAIL_PATH,
            params = mapOf("detailPath" to resolvedSlug),
            serializer = H5DetailDataModel.serializer(),
            useCache = true,
        )

        val subj = detail.subject ?: H5SubjectModel(subjectId = subjectId, detailPath = resolvedSlug)
        val seasons = detail.resource?.seasons
            ?.filter { it.se > 0 || it.maxEp > 0 }
            ?.map { s ->
                SeasonInfo(
                    seasonNumber = s.se.coerceAtLeast(1),
                    totalEpisodes = s.maxEp.coerceAtLeast(1),
                    resolutions = s.resolutions.map { it.resolution }.filter { it > 0 }.distinct().sortedDescending(),
                )
            } ?: emptyList()

        MediaDetail(
            item = subj.toMediaItem(),
            originalTitle = subj.aka,
            contentRating = subj.contentRating,
            totalSeasons = seasons.size.coerceAtLeast(subj.seasonNumbers),
            seasons = seasons,
            cast = detail.stars.map {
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

    private fun H5SubjectModel.toMediaItem(): MediaItem = MediaItem(
        id = subjectId,
        detailPath = detailPath,
        title = title,
        posterUrl = cover?.url.orEmpty(),
        backdropUrl = stills?.url?.ifBlank { cover?.url.orEmpty() } ?: cover?.url.orEmpty(),
        releaseYear = extractYear(releaseDate),
        releaseDate = releaseDate,
        rating = imdbRatingValue,
        genres = parseGenres(genre),
        category = MediaCategory.fromSubjectType(subjectType),
        description = description,
        durationSeconds = durationSeconds.takeIf { it > 0 } ?: duration,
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
