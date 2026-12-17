package com.aperture.app.data.repository

import com.aperture.app.data.logging.AppLogger
import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.data.remote.MediaHttpClient
import com.aperture.app.data.remote.model.H5DetailDataModel
import com.aperture.app.data.remote.model.H5HomeDataModel
import com.aperture.app.data.remote.model.H5SearchDataModel
import com.aperture.app.data.remote.model.H5SearchSuggestDataModel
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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
    private val appLogger: AppLogger,
) {
    suspend fun initialize(): Result<Unit> = runCatching {
        httpClient.ensureInitialized(force = false)
    }.onFailure {
        appLogger.e("MediaRepository", "Initialize failed", it)
    }

    suspend fun getHomeFeed(tabId: MediaApiConfig.TabId, page: Int = 1): Result<HomeFeed> = runCatching {
        when (tabId) {
            MediaApiConfig.TabId.ALL -> fetchHomeWithNewAndPopular()
            MediaApiConfig.TabId.ANIME -> fetchAnimeFeed(page)
            MediaApiConfig.TabId.MOVIE -> fetchCategoryFeed(
                tabId = tabId,
                page = page,
                labels = listOf("Popular Movies", "New Releases", "Top Rated Movies"),
                fallbackKeywords = listOf("movie", "cinema", "hollywood", "bollywood", "south indian"),
            )
            MediaApiConfig.TabId.TV_SERIES -> fetchCategoryFeed(
                tabId = tabId,
                page = page,
                labels = listOf("Popular TV Shows", "New Episodes & Series", "Top Rated Series"),
                fallbackKeywords = listOf("series", "tv", "show", "drama", "k-drama", "c-drama"),
            )
        }
    }.onFailure {
        appLogger.e("MediaRepository", "getHomeFeed($tabId) failed", it)
    }

    private suspend fun fetchHomeWithNewAndPopular(): HomeFeed = coroutineScope {
        val homeDeferred = async { runCatching { fetchHomeOperatingFeed() }.getOrNull() }
        val popularDeferred = async { runCatching { fetchFiltered(0, "HOT", 1, 18) }.getOrDefault(emptyList()) }
        val newestDeferred = async { runCatching { fetchFiltered(0, "NEWEST", 1, 18) }.getOrDefault(emptyList()) }
        val popMoviesDeferred = async { runCatching { fetchFiltered(MediaApiConfig.TabId.MOVIE.value, "HOT", 1, 18) }.getOrDefault(emptyList()) }
        val popTvDeferred = async { runCatching { fetchFiltered(MediaApiConfig.TabId.TV_SERIES.value, "HOT", 1, 18) }.getOrDefault(emptyList()) }
        val popAnimeDeferred = async { runCatching { fetchFiltered(MediaApiConfig.TabId.ANIME.value, "HOT", 1, 18) }.getOrDefault(emptyList()) }

        val home = homeDeferred.await()
        val popular = popularDeferred.await()
        val newest = newestDeferred.await()
        val popMovies = popMoviesDeferred.await()
        val popTv = popTvDeferred.await()
        val popAnime = popAnimeDeferred.await()

        val extraSections = buildList {
            if (popular.isNotEmpty()) add(HomeSection(title = "Popular Right Now", items = popular))
            if (newest.isNotEmpty()) add(HomeSection(title = "New Releases", items = newest))
            if (popMovies.isNotEmpty()) add(HomeSection(title = "Popular Movies", items = popMovies))
            if (popTv.isNotEmpty()) add(HomeSection(title = "Popular TV Shows", items = popTv))
            if (popAnime.isNotEmpty()) add(HomeSection(title = "Popular Anime", items = popAnime))
        }

        val mergedSections = (extraSections + home?.sections.orEmpty()).distinctBy { it.title }
        val banners = home?.featuredBanners.orEmpty().ifEmpty { popular.take(6) }
        appLogger.i("MediaRepository", "Home feed loaded: banners=${banners.size}, sections=${mergedSections.size}")
        HomeFeed(
            featuredBanners = banners,
            sections = mergedSections,
        )
    }

    private suspend fun fetchCategoryFeed(
        tabId: MediaApiConfig.TabId,
        page: Int,
        labels: List<String>,
        fallbackKeywords: List<String>,
    ): HomeFeed = coroutineScope {
        val hotDeferred = async { runCatching { fetchFiltered(tabId.value, "HOT", page, 24) }.getOrDefault(emptyList()) }
        val newDeferred = async { runCatching { fetchFiltered(tabId.value, "NEWEST", page, 24) }.getOrDefault(emptyList()) }
        val ratingDeferred = async { runCatching { fetchFiltered(tabId.value, "RATING", page, 24) }.getOrDefault(emptyList()) }

        val hot = hotDeferred.await()
        val newest = newDeferred.await()
        val rated = ratingDeferred.await()

        val sections = buildList {
            if (hot.isNotEmpty()) add(HomeSection(title = labels[0], items = hot))
            if (newest.isNotEmpty()) add(HomeSection(title = labels[1], items = newest))
            if (rated.isNotEmpty()) add(HomeSection(title = labels[2], items = rated))
        }

        if (sections.isNotEmpty()) {
            return@coroutineScope HomeFeed(
                featuredBanners = hot.take(6).ifEmpty { newest.take(6) },
                sections = sections,
            )
        }

        val homeFeed = fetchHomeOperatingFeed()
        val filteredSections = homeFeed.sections.filter { sec ->
            fallbackKeywords.any { kw -> sec.title.contains(kw, ignoreCase = true) }
        }.ifEmpty { homeFeed.sections }

        HomeFeed(
            featuredBanners = filteredSections.firstOrNull()?.items?.take(6) ?: homeFeed.featuredBanners,
            sections = filteredSections,
        )
    }

    private suspend fun fetchAnimeFeed(page: Int): HomeFeed = coroutineScope {
        val hotDeferred = async { runCatching { fetchFiltered(MediaApiConfig.TabId.ANIME.value, "HOT", page, 24) }.getOrDefault(emptyList()) }
        val newDeferred = async { runCatching { fetchFiltered(MediaApiConfig.TabId.ANIME.value, "NEWEST", page, 24) }.getOrDefault(emptyList()) }
        val animeSeriesDeferred = async {
            runCatching {
                search("anime", MediaApiConfig.SubjectType.TV_SERIES, page = 1, perPage = 24).getOrNull()?.items.orEmpty()
            }.getOrDefault(emptyList())
        }
        val animeGenreSeriesDeferred = async {
            runCatching {
                fetchFiltered(
                    tabId = MediaApiConfig.TabId.TV_SERIES.value,
                    sort = "HOT",
                    page = 1,
                    perPage = 24,
                    genre = "Animation",
                )
            }.getOrDefault(emptyList())
        }
        val homeDeferred = async { runCatching { fetchHomeOperatingFeed() }.getOrNull() }

        val hot = hotDeferred.await()
        val newest = newDeferred.await()
        val animeSeries = (animeSeriesDeferred.await() + animeGenreSeriesDeferred.await()).distinctBy { it.id }
        val homeTopAnime = homeDeferred.await()?.sections
            ?.filter { it.title.contains("anime", ignoreCase = true) }
            .orEmpty()

        val sections = buildList {
            if (animeSeries.isNotEmpty()) add(HomeSection(title = "Popular Anime Series", items = animeSeries))
            if (hot.isNotEmpty()) add(HomeSection(title = "Trending Anime", items = hot))
            if (newest.isNotEmpty()) add(HomeSection(title = "New Anime Releases", items = newest))
            addAll(homeTopAnime)
        }.distinctBy { it.title }

        val banners = (animeSeries.take(3) + hot.take(3)).distinctBy { it.id }
        HomeFeed(
            featuredBanners = banners,
            sections = sections,
        )
    }

    private suspend fun fetchFiltered(
        tabId: Int,
        sort: String,
        page: Int,
        perPage: Int,
        genre: String = "ALL",
    ): List<MediaItem> {
        val filterBody = buildJsonObject {
            put("tabId", tabId)
            put("filter", buildJsonObject {
                put("sort", sort)
                put("genre", genre)
                put("country", "ALL")
                put("year", "ALL")
                put("language", "ALL")
            })
            put("page", page)
            put("perPage", perPage)
        }.toString()

        val data = httpClient.post(
            path = MediaApiConfig.FILTER_PATH,
            bodyJson = filterBody,
            serializer = H5SearchDataModel.serializer(),
        )
        return (data.items.ifEmpty { data.subjects.ifEmpty { data.list } })
            .map { it.toMediaItem() }
            .filter { it.id.isNotBlank() && it.title.isNotBlank() }
            .distinctBy { it.id }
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
                    val items = op.subjects
                        .map { it.toMediaItem() }
                        .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                        .distinctBy { it.id }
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

    suspend fun getSearchSuggestions(query: String): List<String> = runCatching {
        val body = buildJsonObject {
            put("keyword", query.trim())
            put("perPage", 10)
        }.toString()
        val data = httpClient.post(
            path = MediaApiConfig.SEARCH_SUGGEST_PATH,
            bodyJson = body,
            serializer = H5SearchSuggestDataModel.serializer(),
        )
        (data.items + data.list).mapNotNull { entry ->
            entry.subject?.title?.takeIf { it.isNotBlank() }
                ?: entry.word.takeIf { it.isNotBlank() }
                ?: entry.title.takeIf { it.isNotBlank() }
                ?: entry.keyword.takeIf { it.isNotBlank() }
        }.distinct()
    }.getOrDefault(emptyList())

    suspend fun getTrendingDiscoveryTitles(): List<MediaItem> = runCatching {
        coroutineScope {
            val hot = async { runCatching { fetchFiltered(0, "HOT", 1, 10) }.getOrDefault(emptyList()) }
            val newest = async { runCatching { fetchFiltered(0, "NEWEST", 1, 10) }.getOrDefault(emptyList()) }
            val anime = async { runCatching { fetchFiltered(MediaApiConfig.TabId.ANIME.value, "HOT", 1, 8) }.getOrDefault(emptyList()) }
            (hot.await() + newest.await() + anime.await()).distinctBy { it.id }
        }
    }.getOrDefault(emptyList())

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
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }

        SearchPage(
            items = mapped,
            page = resp.pager.page.takeIf { it > 0 } ?: page,
            hasMore = resp.pager.hasMore,
            totalCount = resp.pager.totalCount.takeIf { it > 0 } ?: resp.total,
        )
    }.onFailure {
        appLogger.e("MediaRepository", "search($query) failed", it)
    }

    suspend fun getDetails(
        subjectId: String,
        detailPath: String = "",
        fallbackTitle: String = "",
    ): Result<MediaDetail> = runCatching {
        var resolvedSlug = detailPath.trim()
        if (resolvedSlug.isBlank() && fallbackTitle.isNotBlank()) {
            val found = search(fallbackTitle, page = 1, perPage = 5).getOrNull()?.items
                ?.firstOrNull { it.id == subjectId || it.detailPath.isNotBlank() }
            if (found != null && found.detailPath.isNotBlank()) {
                resolvedSlug = found.detailPath
            }
        }
        if (resolvedSlug.isBlank()) {
            resolvedSlug = subjectId
        }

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
            trailerUrl = null,
        )
    }.onFailure {
        appLogger.e("MediaRepository", "getDetails(id=$subjectId, slug=$detailPath) failed", it)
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
