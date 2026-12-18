package com.aperture.app.data.repository

import android.content.Context
import com.aperture.app.data.logging.AppLogger
import com.aperture.app.data.preferences.UserPreferencesRepository
import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.data.remote.MediaHttpClient
import com.aperture.app.data.remote.NuxtWebPageExtractor
import com.aperture.app.data.remote.model.H5DetailDataModel
import com.aperture.app.data.remote.model.H5HomeDataModel
import com.aperture.app.data.remote.model.H5SearchDataModel
import com.aperture.app.data.remote.model.H5SearchSuggestDataModel
import com.aperture.app.data.remote.model.H5SubjectModel
import com.aperture.app.domain.model.CastMember
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.DubTrack
import com.aperture.app.domain.model.HomeFeed
import com.aperture.app.domain.model.HomeSection
import com.aperture.app.domain.model.LocalGenreCatalog
import com.aperture.app.domain.model.MediaCategory
import com.aperture.app.domain.model.MediaDetail
import com.aperture.app.domain.model.MediaItem
import com.aperture.app.domain.model.SearchPage
import com.aperture.app.domain.model.SeasonInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaRepository @Inject constructor(
    private val httpClient: MediaHttpClient,
    private val nuxtWebPageExtractor: NuxtWebPageExtractor,
    private val appLogger: AppLogger,
    private val preferencesRepository: UserPreferencesRepository,
    @ApplicationContext private val context: Context,
    private val json: Json,
) {
    private data class CachedFeed(val feed: HomeFeed, val expiresAtMs: Long)
    private val feedCache = ConcurrentHashMap<Pair<MediaApiConfig.TabId, Boolean>, CachedFeed>()
    private val feedTtlMs = 5 * 60 * 1000L
    private val diskFeedTtlMs = 24 * 60 * 60 * 1000L

    private val feedSemaphore = Semaphore(permits = 6)

    private fun feedDiskDir(): File = File(context.cacheDir, "feeds").apply { mkdirs() }

    private fun feedDiskFile(tabId: MediaApiConfig.TabId, allowNsfw: Boolean): File =
        File(feedDiskDir(), "feed_${tabId.name}_nsfw_${allowNsfw}.json")

    private suspend fun readDiskFeed(tabId: MediaApiConfig.TabId, allowNsfw: Boolean): HomeFeed? =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = feedDiskFile(tabId, allowNsfw)
                if (!file.exists()) return@runCatching null
                if (System.currentTimeMillis() - file.lastModified() > diskFeedTtlMs) return@runCatching null
                val text = file.readText()
                if (text.isBlank()) return@runCatching null
                json.decodeFromString(HomeFeed.serializer(), text)
            }.getOrNull()
        }

    private suspend fun writeDiskFeed(tabId: MediaApiConfig.TabId, allowNsfw: Boolean, feed: HomeFeed) =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = json.encodeToString(HomeFeed.serializer(), feed)
                feedDiskFile(tabId, allowNsfw).writeText(encoded)
            }
        }

    private suspend fun isNsfwAllowed(): Boolean =
        runCatching { preferencesRepository.preferences.first().allowNsfwContent }.getOrDefault(false)

    suspend fun initialize(): Result<Unit> = runCatching {
        httpClient.ensureInitialized(force = false)
    }.onFailure {
        appLogger.e("MediaRepository", "Initialize failed", it)
    }

    fun observeHomeFeed(
        tabId: MediaApiConfig.TabId,
        forceRefresh: Boolean = false,
    ): Flow<Result<HomeFeed>> = flow {
        val allowNsfw = isNsfwAllowed()
        val cacheKey = tabId to allowNsfw
        if (!forceRefresh) {
            val cached = feedCache[cacheKey]
            if (cached != null && System.currentTimeMillis() < cached.expiresAtMs && cached.feed.sections.isNotEmpty()) {
                emit(Result.success(sanitizeFeed(cached.feed, allowNsfw)))
                return@flow
            }
        }

        var hasEmittedFeed = false
        if (!forceRefresh) {
            val diskFeed = readDiskFeed(tabId, allowNsfw)?.let { sanitizeFeed(it, allowNsfw) }
            if (diskFeed != null && (diskFeed.sections.isNotEmpty() || diskFeed.featuredBanners.isNotEmpty())) {
                emit(Result.success(diskFeed))
                hasEmittedFeed = true
            }
        }

        var lastError: Throwable? = null
        fun recordFailure(err: Throwable?) {
            if (err != null && lastError == null) lastError = err
        }

        when (tabId) {
            MediaApiConfig.TabId.ALL -> {
                // Stage 1: Fetch /home, trending, and newest concurrently; emit /home first on cold load
                val (home, trending, newest) = coroutineScope {
                    val homeDef = async { runGuarded(5500L, ::recordFailure) { fetchHomeOperatingFeed(allowNsfw) } }
                    val trendDef = async { runGuarded(5000L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.ALL.value, 1, 24, "HOT", allowNsfw = allowNsfw) } ?: emptyList() }
                    val newDef = async {
                        runGuarded(5000L, ::recordFailure) {
                            fetchFilterCatalog(MediaApiConfig.TabId.ALL.value, 1, 24, "NEWEST", allowNsfw = allowNsfw)
                                .ifEmpty {
                                    nuxtWebPageExtractor.fetchWebRoute(MediaApiConfig.WebRoute.RECENTLY_UPDATED)
                                        .filter { allowNsfw || ContentSafetyFilter.isSafe(it) }
                                }
                        } ?: emptyList()
                    }

                    val homeResult = homeDef.await()
                    if (!hasEmittedFeed && homeResult != null && (homeResult.sections.isNotEmpty() || homeResult.featuredBanners.isNotEmpty())) {
                        val quickFeed = sanitizeFeed(homeResult, allowNsfw)
                        if (quickFeed.sections.isNotEmpty() || quickFeed.featuredBanners.isNotEmpty()) {
                            emit(Result.success(quickFeed))
                            hasEmittedFeed = true
                        }
                    }
                    Triple(homeResult, trendDef.await(), newDef.await())
                }

                val stage1Sections = buildList {
                    if (trending.isNotEmpty()) add(HomeSection("Trending Right Now", trending))
                    if (newest.isNotEmpty()) add(HomeSection("New Releases", newest))
                    home?.sections.orEmpty().forEach { add(it) }
                }.distinctBy { it.title }

                val stage1Banners = home?.featuredBanners.orEmpty()
                    .ifEmpty { (trending + newest).filter { it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank() }.distinctBy { it.id }.take(7) }

                val stage1Feed = sanitizeFeed(HomeFeed(featuredBanners = stage1Banners, sections = stage1Sections), allowNsfw)
                if (stage1Feed.sections.isNotEmpty() || stage1Feed.featuredBanners.isNotEmpty()) {
                    emit(Result.success(stage1Feed))
                    hasEmittedFeed = true
                }

                // Stage 2: Movies, TV, Anime Series & Documentaries from /subject/filter
                val (movies, tvShows, animeSeries, docs) = coroutineScope {
                    val movDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 24, "HOT", allowNsfw = allowNsfw) } ?: emptyList() }
                    val tvDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "HOT", allowNsfw = allowNsfw) } ?: emptyList() }
                    val aniDef = async { runGuarded(7500L, ::recordFailure) { fetchAnimeSeriesList(1, 24, allowNsfw) } ?: emptyList() }
                    val docDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.ALL.value, 1, 20, "HOT", genre = "Documentary", allowNsfw = allowNsfw) } ?: emptyList() }
                    Quad(movDef.await(), tvDef.await(), aniDef.await(), docDef.await())
                }

                val primarySections = buildList {
                    if (trending.isNotEmpty()) add(HomeSection("Trending Right Now", trending))
                    if (newest.isNotEmpty()) add(HomeSection("New Releases", newest))
                    home?.sections.orEmpty().forEach { add(it) }
                    if (movies.isNotEmpty()) add(HomeSection("Popular Movies", movies))
                    if (tvShows.isNotEmpty()) add(HomeSection("Popular TV Shows", tvShows))
                    if (animeSeries.isNotEmpty()) add(HomeSection("Popular Anime Series", animeSeries))
                    if (docs.isNotEmpty()) add(HomeSection("Documentaries", docs))
                }
                val fallbackSections = LocalGenreCatalog.buildFallbackSectionsForTab(
                    tabId = tabId,
                    pool = primarySections.flatMap { it.items },
                )
                val fullSections = (primarySections + fallbackSections).distinctBy { it.title }

                val fullBanners = stage1Feed.featuredBanners.ifEmpty {
                    (movies + tvShows + animeSeries).filter { it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank() }.distinctBy { it.id }.take(7)
                }

                val fullFeed = sanitizeFeed(HomeFeed(featuredBanners = fullBanners, sections = fullSections), allowNsfw)
                if (fullFeed.sections.isNotEmpty() || fullFeed.featuredBanners.isNotEmpty()) {
                    feedCache[cacheKey] = CachedFeed(fullFeed, System.currentTimeMillis() + feedTtlMs)
                    writeDiskFeed(tabId, allowNsfw, fullFeed)
                    emit(Result.success(fullFeed))
                } else if (!hasEmittedFeed) {
                    val err = lastError ?: IllegalStateException("Unable to load Home feed. Please check your connection.")
                    appLogger.e("MediaRepository", "observeHomeFeed(ALL) returned empty", err)
                    emit(Result.failure(err))
                }
            }

            MediaApiConfig.TabId.MOVIE -> {
                val (popular, newest, topRated) = coroutineScope {
                    val popDef = async {
                        runGuarded(6500L, ::recordFailure) {
                            fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 24, "HOT", allowNsfw = allowNsfw)
                                .ifEmpty {
                                    nuxtWebPageExtractor.fetchWebRoute(MediaApiConfig.WebRoute.MOVIES)
                                        .filter { allowNsfw || ContentSafetyFilter.isSafe(it) }
                                }
                        } ?: emptyList()
                    }
                    val newDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 24, "NEWEST", allowNsfw = allowNsfw) } ?: emptyList() }
                    val ratDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 24, "RATING", allowNsfw = allowNsfw) } ?: emptyList() }
                    Triple(popDef.await(), newDef.await(), ratDef.await())
                }

                val stage1Feed = sanitizeFeed(
                    HomeFeed(
                        featuredBanners = popular.filter { it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank() }.take(7),
                        sections = buildList {
                            if (popular.isNotEmpty()) add(HomeSection("Popular Movies", popular))
                            if (newest.isNotEmpty()) add(HomeSection("New Movie Releases", newest))
                            if (topRated.isNotEmpty()) add(HomeSection("Top Rated Movies", topRated))
                        },
                    ),
                    allowNsfw,
                )
                if (stage1Feed.sections.isNotEmpty() || stage1Feed.featuredBanners.isNotEmpty()) {
                    emit(Result.success(stage1Feed))
                }

                val (action, sciFi, thriller, comedy, animated) = coroutineScope {
                    val actDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 20, "HOT", genre = "Action", allowNsfw = allowNsfw) } ?: emptyList() }
                    val sciDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 20, "HOT", genre = "Sci-Fi", allowNsfw = allowNsfw) } ?: emptyList() }
                    val thrDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 20, "HOT", genre = "Thriller", allowNsfw = allowNsfw) } ?: emptyList() }
                    val comDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 20, "HOT", genre = "Comedy", allowNsfw = allowNsfw) } ?: emptyList() }
                    val aniDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 20, "HOT", genre = "Animation", allowNsfw = allowNsfw) } ?: emptyList() }
                    Quintuple(actDef.await(), sciDef.await(), thrDef.await(), comDef.await(), aniDef.await())
                }

                val moviePrimary = buildList {
                    if (popular.isNotEmpty()) add(HomeSection("Popular Movies", popular))
                    if (newest.isNotEmpty()) add(HomeSection("New Movie Releases", newest))
                    if (topRated.isNotEmpty()) add(HomeSection("Top Rated Movies", topRated))
                    if (action.isNotEmpty()) add(HomeSection("Action & Adventure", action))
                    if (sciFi.isNotEmpty()) add(HomeSection("Sci-Fi & Fantasy", sciFi))
                    if (thriller.isNotEmpty()) add(HomeSection("Thriller & Mystery", thriller))
                    if (comedy.isNotEmpty()) add(HomeSection("Comedy", comedy))
                    if (animated.isNotEmpty()) add(HomeSection("Anime & Animated Films", animated))
                }
                val movieFallbacks = LocalGenreCatalog.buildFallbackSectionsForTab(
                    tabId = tabId,
                    pool = moviePrimary.flatMap { it.items },
                )

                val fullFeed = sanitizeFeed(
                    HomeFeed(
                        featuredBanners = stage1Feed.featuredBanners.ifEmpty { (action + sciFi + popular).take(7) },
                        sections = (moviePrimary + movieFallbacks).distinctBy { it.title },
                    ),
                    allowNsfw,
                )
                if (fullFeed.sections.isNotEmpty() || fullFeed.featuredBanners.isNotEmpty()) {
                    feedCache[cacheKey] = CachedFeed(fullFeed, System.currentTimeMillis() + feedTtlMs)
                    writeDiskFeed(tabId, allowNsfw, fullFeed)
                    emit(Result.success(fullFeed))
                } else if (!hasEmittedFeed) {
                    val err = lastError ?: IllegalStateException("Unable to load Movies feed. Please check your connection.")
                    emit(Result.failure(err))
                }
            }

            MediaApiConfig.TabId.TV_SERIES -> {
                val (popular, newest, topRated) = coroutineScope {
                    val popDef = async {
                        runGuarded(6500L, ::recordFailure) {
                            fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "HOT", allowNsfw = allowNsfw)
                                .ifEmpty {
                                    nuxtWebPageExtractor.fetchWebRoute(MediaApiConfig.WebRoute.TV_SERIES)
                                        .filter { allowNsfw || ContentSafetyFilter.isSafe(it) }
                                }
                        } ?: emptyList()
                    }
                    val newDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "NEWEST", allowNsfw = allowNsfw) } ?: emptyList() }
                    val ratDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "RATING", allowNsfw = allowNsfw) } ?: emptyList() }
                    Triple(popDef.await(), newDef.await(), ratDef.await())
                }

                val stage1Feed = sanitizeFeed(
                    HomeFeed(
                        featuredBanners = popular.filter { it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank() }.take(7),
                        sections = buildList {
                            if (popular.isNotEmpty()) add(HomeSection("Popular TV Shows", popular))
                            if (newest.isNotEmpty()) add(HomeSection("New Episodes & Series", newest))
                            if (topRated.isNotEmpty()) add(HomeSection("Top Rated Series", topRated))
                        },
                    ),
                    allowNsfw,
                )
                if (stage1Feed.sections.isNotEmpty() || stage1Feed.featuredBanners.isNotEmpty()) {
                    emit(Result.success(stage1Feed))
                }

                val (crime, sciFi, kDrama, cDrama, shortTv) = coroutineScope {
                    val criDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 20, "HOT", genre = "Crime", allowNsfw = allowNsfw) } ?: emptyList() }
                    val sciDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 20, "HOT", genre = "Sci-Fi", allowNsfw = allowNsfw) } ?: emptyList() }
                    val kdrDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 20, "HOT", country = "Korea", allowNsfw = allowNsfw) } ?: emptyList() }
                    val cdrDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 20, "HOT", country = "China", allowNsfw = allowNsfw) } ?: emptyList() }
                    val shtDef = async {
                        runGuarded(6500L, ::recordFailure) {
                            val webShortTv = nuxtWebPageExtractor.fetchWebRoute(MediaApiConfig.WebRoute.SHORT_TV)
                                .filter { allowNsfw || ContentSafetyFilter.isSafe(it) }
                            webShortTv.ifEmpty {
                                searchInternal("drama", MediaApiConfig.SubjectType.SHORT_TV, page = 1, perPage = 20, allowNsfw = allowNsfw)
                                    .getOrNull()?.items.orEmpty()
                            }
                        } ?: emptyList()
                    }
                    Quintuple(criDef.await(), sciDef.await(), kdrDef.await(), cdrDef.await(), shtDef.await())
                }

                val tvPrimary = buildList {
                    if (popular.isNotEmpty()) add(HomeSection("Popular TV Shows", popular))
                    if (newest.isNotEmpty()) add(HomeSection("New Episodes & Series", newest))
                    if (topRated.isNotEmpty()) add(HomeSection("Top Rated Series", topRated))
                    if (kDrama.isNotEmpty()) add(HomeSection("K-Drama", kDrama))
                    if (cDrama.isNotEmpty()) add(HomeSection("C-Drama", cDrama))
                    if (crime.isNotEmpty()) add(HomeSection("Crime & Mystery", crime))
                    if (sciFi.isNotEmpty()) add(HomeSection("Sci-Fi & Fantasy Series", sciFi))
                    if (shortTv.isNotEmpty()) add(HomeSection("Short TV Dramas", shortTv))
                }
                val tvFallbacks = LocalGenreCatalog.buildFallbackSectionsForTab(
                    tabId = tabId,
                    pool = tvPrimary.flatMap { it.items },
                )

                val fullFeed = sanitizeFeed(
                    HomeFeed(
                        featuredBanners = stage1Feed.featuredBanners.ifEmpty { (crime + sciFi + popular).take(7) },
                        sections = (tvPrimary + tvFallbacks).distinctBy { it.title },
                    ),
                    allowNsfw,
                )
                if (fullFeed.sections.isNotEmpty() || fullFeed.featuredBanners.isNotEmpty()) {
                    feedCache[cacheKey] = CachedFeed(fullFeed, System.currentTimeMillis() + feedTtlMs)
                    writeDiskFeed(tabId, allowNsfw, fullFeed)
                    emit(Result.success(fullFeed))
                } else if (!hasEmittedFeed) {
                    val err = lastError ?: IllegalStateException("Unable to load TV Shows feed. Please check your connection.")
                    emit(Result.failure(err))
                }
            }

            MediaApiConfig.TabId.ANIME -> {
                // Exact /anime hub architecture from catalog.py
                val (animeSeries, trendingAnime, newestAnime) = coroutineScope {
                    val serDef = async { runGuarded(7500L, ::recordFailure) { fetchAnimeSeriesList(1, 24, allowNsfw) } ?: emptyList() }
                    val trdDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.ANIME.value, 1, 24, "HOT", allowNsfw = allowNsfw) } ?: emptyList() }
                    val newDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.ANIME.value, 1, 24, "NEWEST", allowNsfw = allowNsfw) } ?: emptyList() }
                    Triple(serDef.await(), trdDef.await(), newDef.await())
                }

                val stage1Banners = (trendingAnime + animeSeries)
                    .filter { it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank() }
                    .distinctBy { it.id }
                    .take(7)

                val stage1Feed = sanitizeFeed(
                    HomeFeed(
                        featuredBanners = stage1Banners,
                        sections = buildList {
                            if (animeSeries.isNotEmpty()) add(HomeSection("Popular Anime Series", animeSeries))
                            if (trendingAnime.isNotEmpty()) add(HomeSection("Trending Anime", trendingAnime))
                            if (newestAnime.isNotEmpty()) add(HomeSection("New Anime Releases", newestAnime))
                        }.distinctBy { it.title },
                    ),
                    allowNsfw,
                )
                if (stage1Feed.sections.isNotEmpty() || stage1Feed.featuredBanners.isNotEmpty()) {
                    emit(Result.success(stage1Feed))
                }

                val (animeMovies, homeOps, topRatedAnime, actionAnime) = coroutineScope {
                    val movDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 24, "HOT", genre = "Animation", allowNsfw = allowNsfw) } ?: emptyList() }
                    val homDef = async { runGuarded(6500L, ::recordFailure) { fetchHomeOperatingFeed(allowNsfw) } }
                    val ratDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.ANIME.value, 1, 20, "RATING", allowNsfw = allowNsfw) } ?: emptyList() }
                    val actDef = async { runGuarded(6500L, ::recordFailure) { fetchFilterCatalog(MediaApiConfig.TabId.ANIME.value, 1, 20, "HOT", genre = "Action", allowNsfw = allowNsfw) } ?: emptyList() }
                    Quad(movDef.await(), homDef.await(), ratDef.await(), actDef.await())
                }

                val featuredTopAnime = homeOps?.sections.orEmpty()
                    .filter { it.title.contains("anime", ignoreCase = true) || it.title.contains("anim", ignoreCase = true) }
                    .flatMap { it.items }
                    .distinctBy { it.id }

                val animePrimary = buildList {
                    if (animeSeries.isNotEmpty()) add(HomeSection("Popular Anime Series", animeSeries))
                    if (trendingAnime.isNotEmpty()) add(HomeSection("Trending Anime", trendingAnime))
                    if (newestAnime.isNotEmpty()) add(HomeSection("New Anime Releases", newestAnime))
                    if (animeMovies.isNotEmpty()) add(HomeSection("Anime Movies", animeMovies))
                    if (featuredTopAnime.isNotEmpty()) add(HomeSection("Featured Top Anime", featuredTopAnime))
                    if (topRatedAnime.isNotEmpty()) add(HomeSection("Top Rated Anime", topRatedAnime))
                    if (actionAnime.isNotEmpty()) add(HomeSection("Action Anime", actionAnime))
                }
                val animeFallbacks = LocalGenreCatalog.buildFallbackSectionsForTab(
                    tabId = tabId,
                    pool = animePrimary.flatMap { it.items },
                )

                val fullFeed = sanitizeFeed(
                    HomeFeed(
                        featuredBanners = stage1Feed.featuredBanners.ifEmpty { (animeMovies + topRatedAnime).take(7) },
                        sections = (animePrimary + animeFallbacks).distinctBy { it.title },
                    ),
                    allowNsfw,
                )
                if (fullFeed.sections.isNotEmpty() || fullFeed.featuredBanners.isNotEmpty()) {
                    feedCache[cacheKey] = CachedFeed(fullFeed, System.currentTimeMillis() + feedTtlMs)
                    writeDiskFeed(tabId, allowNsfw, fullFeed)
                    emit(Result.success(fullFeed))
                } else if (!hasEmittedFeed) {
                    val err = lastError ?: IllegalStateException("Unable to load Anime feed. Please check your connection.")
                    emit(Result.failure(err))
                }
            }
        }
    }

    suspend fun getHomeFeed(
        tabId: MediaApiConfig.TabId,
        page: Int = 1,
        forceRefresh: Boolean = false,
    ): Result<HomeFeed> {
        var latest: Result<HomeFeed>? = null
        observeHomeFeed(tabId, forceRefresh = forceRefresh || page > 1).collect { latest = it }
        return latest ?: Result.failure(IllegalStateException("Empty feed"))
    }

    suspend fun browseSpecificCategory(
        tabId: MediaApiConfig.TabId,
        filterLabel: String,
    ): Result<List<MediaItem>> = runCatching {
        val allowNsfw = isNsfwAllowed()
        val lower = filterLabel.trim().lowercase()

        when (tabId) {
            MediaApiConfig.TabId.ANIME -> when (lower) {
                "shonen" -> fetchBySearchQueries(listOf("One Piece", "Naruto", "Jujutsu Kaisen", "Demon Slayer"), MediaApiConfig.SubjectType.ALL, 30, animeOnly = true, allowNsfw = allowNsfw)
                "isekai" -> fetchBySearchQueries(listOf("Re:Zero", "Overlord", "Slime", "Sword Art Online"), MediaApiConfig.SubjectType.ALL, 30, animeOnly = true, allowNsfw = allowNsfw)
                "seinen" -> fetchBySearchQueries(listOf("Vinland Saga", "Death Note", "Monster", "Parasyte"), MediaApiConfig.SubjectType.ALL, 30, animeOnly = true, allowNsfw = allowNsfw)
                "donghua" -> fetchBySearchQueries(listOf("Link Click", "Scissor Seven", "Arcane", "Blue Eye Samurai"), MediaApiConfig.SubjectType.ALL, 30, animeOnly = true, allowNsfw = allowNsfw)
                "movies" -> fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 24, "HOT", genre = "Animation", allowNsfw = allowNsfw)
                else -> {
                    val direct = fetchFilterCatalog(MediaApiConfig.TabId.ANIME.value, 1, 24, "HOT", genre = filterLabel, allowNsfw = allowNsfw)
                    if (direct.isNotEmpty()) direct else fetchAnimeSeriesList(1, 24, allowNsfw)
                }
            }
            MediaApiConfig.TabId.MOVIE -> when (lower) {
                "bollywood" -> fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 24, "HOT", country = "India", allowNsfw = allowNsfw)
                "south indian" -> searchInternal("South Indian", MediaApiConfig.SubjectType.MOVIES, 1, 24, allowNsfw).getOrNull()?.items.orEmpty()
                "hollywood" -> fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 24, "HOT", country = "United States", allowNsfw = allowNsfw)
                else -> fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 24, "HOT", genre = filterLabel, allowNsfw = allowNsfw)
            }
            MediaApiConfig.TabId.TV_SERIES -> when (lower) {
                "k-drama" -> fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "HOT", country = "Korea", allowNsfw = allowNsfw)
                "c-drama" -> fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "HOT", country = "China", allowNsfw = allowNsfw)
                "indian drama" -> fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "HOT", country = "India", allowNsfw = allowNsfw)
                "original western tv" -> fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "HOT", country = "United States", allowNsfw = allowNsfw)
                "short tv" -> nuxtWebPageExtractor.fetchWebRoute(MediaApiConfig.WebRoute.SHORT_TV)
                    .ifEmpty { searchInternal("drama", MediaApiConfig.SubjectType.SHORT_TV, 1, 24, allowNsfw).getOrNull()?.items.orEmpty() }
                "docuseries" -> fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "HOT", genre = "Documentary", allowNsfw = allowNsfw)
                else -> fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "HOT", genre = filterLabel, allowNsfw = allowNsfw)
            }
            MediaApiConfig.TabId.ALL -> when (lower) {
                "trending" -> fetchFilterCatalog(MediaApiConfig.TabId.ALL.value, 1, 24, "HOT", allowNsfw = allowNsfw)
                "cinema" -> fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 24, "NEWEST", allowNsfw = allowNsfw)
                "bollywood" -> fetchFilterCatalog(MediaApiConfig.TabId.ALL.value, 1, 24, "HOT", country = "India", allowNsfw = allowNsfw)
                "south indian" -> searchInternal("South Indian", MediaApiConfig.SubjectType.ALL, 1, 24, allowNsfw).getOrNull()?.items.orEmpty()
                "hollywood" -> fetchFilterCatalog(MediaApiConfig.TabId.ALL.value, 1, 24, "HOT", country = "United States", allowNsfw = allowNsfw)
                "k-drama" -> fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "HOT", country = "Korea", allowNsfw = allowNsfw)
                "c-drama" -> fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "HOT", country = "China", allowNsfw = allowNsfw)
                "movies" -> fetchFilterCatalog(MediaApiConfig.TabId.MOVIE.value, 1, 24, "HOT", allowNsfw = allowNsfw)
                "tv shows" -> fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, 1, 24, "HOT", allowNsfw = allowNsfw)
                "anime" -> (fetchAnimeSeriesList(1, 20, allowNsfw) + fetchFilterCatalog(MediaApiConfig.TabId.ANIME.value, 1, 20, "HOT", allowNsfw = allowNsfw)).distinctBy { it.id }
                else -> fetchFilterCatalog(MediaApiConfig.TabId.ALL.value, 1, 24, "HOT", genre = filterLabel, allowNsfw = allowNsfw)
            }
        }.let { items ->
            if (allowNsfw) items else items.filter { ContentSafetyFilter.isSafe(it) }
        }
    }

    private suspend fun fetchAnimeSeriesList(
        page: Int = 1,
        perPage: Int = 24,
        allowNsfw: Boolean = false,
    ): List<MediaItem> = coroutineScope {
        val webDef = async {
            if (page == 1) {
                nuxtWebPageExtractor.fetchWebRoute(MediaApiConfig.WebRoute.ANIMATED_SERIES)
            } else {
                emptyList()
            }
        }
        val animTvDef = async {
            runCatching {
                fetchFilterCatalog(MediaApiConfig.TabId.TV_SERIES.value, page, perPage, "HOT", genre = "Animation", allowNsfw = allowNsfw)
            }.getOrDefault(emptyList())
        }
        val searchDef = async {
            runCatching {
                searchInternal("anime", MediaApiConfig.SubjectType.TV_SERIES, page = page, perPage = perPage, allowNsfw = allowNsfw)
                    .getOrNull()?.items.orEmpty()
            }.getOrDefault(emptyList())
        }
        (webDef.await() + animTvDef.await() + searchDef.await())
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && (allowNsfw || ContentSafetyFilter.isSafe(it)) }
            .distinctBy { it.id }
    }

    private suspend fun <T> runGuarded(
        timeoutMs: Long,
        onError: ((Throwable) -> Unit)? = null,
        block: suspend () -> T,
    ): T? = feedSemaphore.withPermit {
        withTimeoutOrNull(timeoutMs) {
            runCatching { block() }
                .onFailure { onError?.invoke(it) }
                .getOrNull()
        }
    }

    private suspend fun fetchBySearchQueries(
        queries: List<String>,
        subjectType: MediaApiConfig.SubjectType,
        limit: Int,
        animeOnly: Boolean = false,
        perPage: Int = 12,
        allowNsfw: Boolean = false,
        onError: ((Throwable) -> Unit)? = null,
    ): List<MediaItem> = coroutineScope {
        val filteredQueries = if (allowNsfw) queries else queries.filter { !ContentSafetyFilter.isNsfwText(it) }
        val deferred = filteredQueries.map { q ->
            async {
                feedSemaphore.withPermit {
                    withTimeoutOrNull(7500L) {
                        searchInternal(
                            query = q,
                            subjectType = subjectType,
                            page = 1,
                            perPage = perPage,
                            allowNsfw = allowNsfw,
                        ).onFailure { onError?.invoke(it) }
                            .getOrNull()
                            ?.items
                            .orEmpty()
                    } ?: emptyList()
                }
            }
        }
        deferred.awaitAll().flatten()
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && (allowNsfw || ContentSafetyFilter.isSafe(it)) }
            .let { items ->
                if (animeOnly) items.filter(::isAnimeOrAnimated) else items
            }
            .distinctBy { it.id }
            .take(limit)
    }

    private fun isAnimeOrAnimated(item: MediaItem): Boolean =
        item.category == MediaCategory.ANIME ||
            item.genres.any {
                it.contains("anim", ignoreCase = true) ||
                    it.contains("isekai", ignoreCase = true) ||
                    it.contains("shonen", ignoreCase = true)
            } ||
            item.country.contains("Japan", ignoreCase = true) ||
            item.description.contains("anime", ignoreCase = true) ||
            item.title.contains("anime", ignoreCase = true) ||
            item.genres.isEmpty()

    private fun sanitizeFeed(feed: HomeFeed, allowNsfw: Boolean): HomeFeed {
        if (allowNsfw) {
            return feed.copy(
                featuredBanners = feed.featuredBanners.distinctBy { it.id },
                sections = feed.sections
                    .mapNotNull { sec ->
                        val clean = sec.items.filter { it.id.isNotBlank() && it.title.isNotBlank() }.distinctBy { it.id }
                        if (clean.isEmpty()) null else sec.copy(items = clean)
                    }
                    .distinctBy { it.title },
            )
        }
        val safeBanners = feed.featuredBanners
            .filter { ContentSafetyFilter.isSafe(it) }
            .distinctBy { it.id }
        val safeSections = feed.sections.mapNotNull { sec ->
            if (ContentSafetyFilter.isNsfwText(sec.title)) return@mapNotNull null
            val safeItems = sec.items
                .filter { it.id.isNotBlank() && it.title.isNotBlank() && ContentSafetyFilter.isSafe(it) }
                .distinctBy { it.id }
            if (safeItems.isEmpty()) null else sec.copy(items = safeItems)
        }.distinctBy { it.title }
        return feed.copy(featuredBanners = safeBanners, sections = safeSections)
    }

    /**
     * Exact /subject/filter payload used by the Movie Box Aperture backend (catalog.py).
     */
    private suspend fun fetchFilterCatalog(
        tabId: Int,
        page: Int = 1,
        perPage: Int = 24,
        sort: String = "HOT",
        genre: String = "ALL",
        country: String = "ALL",
        year: String = "ALL",
        language: String = "ALL",
        allowNsfw: Boolean = false,
    ): List<MediaItem> {
        val body = buildJsonObject {
            put("tabId", tabId)
            put("filter", buildJsonObject {
                put("sort", sort)
                put("genre", genre)
                put("country", country)
                put("year", year)
                put("language", language)
            })
            put("page", page)
            put("perPage", perPage)
        }.toString()

        val data = httpClient.post(
            path = MediaApiConfig.FILTER_PATH,
            bodyJson = body,
            serializer = H5SearchDataModel.serializer(),
        )
        return (data.items.ifEmpty { data.subjects.ifEmpty { data.list } })
            .map { it.toMediaItem() }
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && (allowNsfw || ContentSafetyFilter.isSafe(it)) }
            .distinctBy { it.id }
    }

    private suspend fun fetchHomeOperatingFeed(
        allowNsfw: Boolean = false,
    ): HomeFeed {
        val homeData = httpClient.get(
            path = MediaApiConfig.HOME_PATH,
            params = emptyMap(),
            serializer = H5HomeDataModel.serializer(),
            useCache = true,
        )

        val featured = mutableListOf<MediaItem>()
        val sections = mutableListOf<HomeSection>()

        homeData.banners.forEach { b ->
            val subj = b.subject
            val id = subj?.subjectId?.ifBlank { b.subjectId } ?: b.subjectId
            val slug = subj?.detailPath?.ifBlank { b.detailPath } ?: b.detailPath
            val title = subj?.title?.ifBlank { b.title } ?: b.title
            if (id.isNotBlank() && title.isNotBlank()) {
                val item = MediaItem(
                    id = id,
                    detailPath = slug,
                    title = title,
                    posterUrl = normalizeMediaUrl(subj?.cover?.url?.ifBlank { b.image?.url.orEmpty() } ?: b.image?.url.orEmpty()),
                    backdropUrl = normalizeMediaUrl(b.image?.url?.ifBlank { subj?.cover?.url.orEmpty() } ?: subj?.cover?.url.orEmpty()),
                    releaseYear = extractYear(subj?.releaseDate.orEmpty()),
                    releaseDate = subj?.releaseDate.orEmpty(),
                    genres = parseGenres(subj?.genre),
                    category = MediaCategory.fromSubjectType(subj?.subjectType ?: 0),
                    description = subj?.description.orEmpty(),
                    durationSeconds = subj?.durationSeconds ?: (subj?.duration ?: 0),
                    cornerBadge = subj?.corner.orEmpty(),
                    hasResource = subj?.hasResource ?: true,
                    contentRating = subj?.contentRating.orEmpty(),
                    restrictLevel = subj?.restrictLevel.orEmpty(),
                    tags = subj?.tag.orEmpty(),
                )
                if (allowNsfw || ContentSafetyFilter.isSafe(item)) featured.add(item)
            }
        }

        for (op in homeData.operatingList) {
            op.banner?.items.orEmpty().forEach { b ->
                val subj = b.subject
                val id = subj?.subjectId?.ifBlank { b.subjectId } ?: b.subjectId
                val slug = subj?.detailPath?.ifBlank { b.detailPath } ?: b.detailPath
                val title = subj?.title?.ifBlank { b.title } ?: b.title
                if (id.isNotBlank() && title.isNotBlank()) {
                    val item = MediaItem(
                        id = id,
                        detailPath = slug,
                        title = title,
                        posterUrl = normalizeMediaUrl(subj?.cover?.url?.ifBlank { b.image?.url.orEmpty() } ?: b.image?.url.orEmpty()),
                        backdropUrl = normalizeMediaUrl(b.image?.url?.ifBlank { subj?.cover?.url.orEmpty() } ?: subj?.cover?.url.orEmpty()),
                        releaseYear = extractYear(subj?.releaseDate.orEmpty()),
                        releaseDate = subj?.releaseDate.orEmpty(),
                        genres = parseGenres(subj?.genre),
                        category = MediaCategory.fromSubjectType(subj?.subjectType ?: 0),
                        description = subj?.description.orEmpty(),
                        durationSeconds = subj?.durationSeconds ?: (subj?.duration ?: 0),
                        cornerBadge = subj?.corner.orEmpty(),
                        hasResource = subj?.hasResource ?: true,
                        contentRating = subj?.contentRating.orEmpty(),
                        restrictLevel = subj?.restrictLevel.orEmpty(),
                        tags = subj?.tag.orEmpty(),
                    )
                    if (allowNsfw || ContentSafetyFilter.isSafe(item)) featured.add(item)
                }
            }

            val rawItems = (op.subjects + op.items + op.list + op.subjectList)
            if (rawItems.isNotEmpty() && (allowNsfw || !ContentSafetyFilter.isNsfwText(op.title))) {
                val items = rawItems
                    .map { it.toMediaItem() }
                    .filter { it.id.isNotBlank() && it.title.isNotBlank() && (allowNsfw || ContentSafetyFilter.isSafe(it)) }
                    .distinctBy { it.id }
                if (items.isNotEmpty()) {
                    sections.add(
                        HomeSection(
                            title = op.title.ifBlank { "Featured" },
                            items = items,
                            styleTemplate = op.type,
                        )
                    )
                }
            }
        }

        val topLevelItems = (homeData.subjects + homeData.items)
            .map { it.toMediaItem() }
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && (allowNsfw || ContentSafetyFilter.isSafe(it)) }
            .distinctBy { it.id }
        if (topLevelItems.isNotEmpty()) {
            sections.add(HomeSection("Featured", topLevelItems))
        }

        if (sections.isEmpty()) {
            val webItems = nuxtWebPageExtractor.fetchWebRoute(MediaApiConfig.WebRoute.HOME)
                .filter { it.id.isNotBlank() && it.title.isNotBlank() && (allowNsfw || ContentSafetyFilter.isSafe(it)) }
                .distinctBy { it.id }
            if (webItems.isNotEmpty()) {
                sections.add(HomeSection("Featured", webItems))
            }
        }

        return HomeFeed(
            featuredBanners = featured.distinctBy { it.id },
            sections = sections.distinctBy { it.title },
        )
    }

    suspend fun getSearchSuggestions(query: String): List<String> = runCatching {
        val allowNsfw = isNsfwAllowed()
        val trimmed = query.trim()
        if (trimmed.isBlank() || (!allowNsfw && ContentSafetyFilter.isNsfwText(trimmed))) {
            return@runCatching emptyList()
        }
        val body = buildJsonObject {
            put("keyword", trimmed)
            put("perPage", 10)
        }.toString()
        val data = httpClient.post(
            path = MediaApiConfig.SEARCH_SUGGEST_PATH,
            bodyJson = body,
            serializer = H5SearchSuggestDataModel.serializer(),
        )
        (data.items + data.list).mapNotNull { entry ->
            val subjItem = entry.subject?.toMediaItem()
            if (!allowNsfw && subjItem != null && !ContentSafetyFilter.isSafe(subjItem)) {
                return@mapNotNull null
            }
            val text = entry.subject?.title?.takeIf { it.isNotBlank() }
                ?: entry.word.takeIf { it.isNotBlank() }
                ?: entry.title.takeIf { it.isNotBlank() }
                ?: entry.keyword.takeIf { it.isNotBlank() }
            text?.takeIf { allowNsfw || !ContentSafetyFilter.isNsfwText(it) }
        }.distinct()
    }.getOrDefault(emptyList())

    suspend fun getTrendingDiscoveryTitles(): List<MediaItem> = runCatching {
        val allowNsfw = isNsfwAllowed()
        runGuarded(6500L) {
            fetchFilterCatalog(MediaApiConfig.TabId.ALL.value, 1, 20, "HOT", allowNsfw = allowNsfw)
        }.orEmpty()
    }.getOrDefault(emptyList())

    suspend fun search(
        query: String,
        subjectType: MediaApiConfig.SubjectType = MediaApiConfig.SubjectType.ALL,
        page: Int = 1,
        perPage: Int = MediaApiConfig.DEFAULT_PER_PAGE,
    ): Result<SearchPage> = searchInternal(
        query = query,
        subjectType = subjectType,
        page = page,
        perPage = perPage,
        allowNsfw = isNsfwAllowed(),
    )

    private suspend fun searchInternal(
        query: String,
        subjectType: MediaApiConfig.SubjectType,
        page: Int,
        perPage: Int,
        allowNsfw: Boolean,
    ): Result<SearchPage> = runCatching {
        val trimmed = query.trim()
        if (!allowNsfw && ContentSafetyFilter.isNsfwText(trimmed)) {
            return@runCatching SearchPage(
                items = emptyList(),
                page = page,
                hasMore = false,
                totalCount = 0,
            )
        }

        val isAnimeQuery = subjectType == MediaApiConfig.SubjectType.ANIME ||
            subjectType == MediaApiConfig.SubjectType.EDUCATION

        val body = buildJsonObject {
            put("keyword", trimmed)
            put("page", page)
            put("perPage", perPage)
            if (subjectType != MediaApiConfig.SubjectType.ALL && !isAnimeQuery) {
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
            .map { it.toMediaItem() }
            .filter { item ->
                when {
                    subjectType == MediaApiConfig.SubjectType.ALL -> true
                    isAnimeQuery -> isAnimeOrAnimated(item)
                    else -> item.category.subjectTypeValue == subjectType.value || item.category == MediaCategory.ALL
                }
            }
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && (allowNsfw || ContentSafetyFilter.isSafe(it)) }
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
        val allowNsfw = isNsfwAllowed()
        if (!allowNsfw && ContentSafetyFilter.isNsfwText(fallbackTitle)) {
            throw IllegalStateException("This title is blocked by content safety filters.")
        }

        var resolvedSlug = detailPath.trim()
        if (resolvedSlug.isBlank() && fallbackTitle.isNotBlank()) {
            val found = searchInternal(fallbackTitle, MediaApiConfig.SubjectType.ALL, page = 1, perPage = 5, allowNsfw = allowNsfw)
                .getOrNull()?.items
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

        val result = MediaDetail(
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
                    avatarUrl = it.avatarUrl?.let(::normalizeMediaUrl),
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

        if (!allowNsfw && !ContentSafetyFilter.isSafe(result)) {
            throw IllegalStateException("This title is unavailable. Enable NSFW in Settings to view 18+ content.")
        }

        result
    }.onFailure {
        appLogger.e("MediaRepository", "getDetails(id=$subjectId, slug=$detailPath) failed", it)
    }

    fun clearApiCache() {
        feedCache.clear()
        runCatching { feedDiskDir().listFiles()?.forEach { it.delete() } }
        nuxtWebPageExtractor.clearCache()
        httpClient.clearCache()
    }

    fun clearFeedCacheOnly() {
        feedCache.clear()
        runCatching { feedDiskDir().listFiles()?.forEach { it.delete() } }
    }

    fun getApiCacheBytes(): Long = httpClient.getCacheSizeBytes()

    private fun H5SubjectModel.toMediaItem(): MediaItem {
        val parsedGenres = parseGenres(genre)
        val resolvedCategory = when {
            subjectType == 10 || subjectType == 5 -> MediaCategory.ANIME
            subjectType == 0 && parsedGenres.any { it.contains("anim", ignoreCase = true) } -> MediaCategory.ANIME
            else -> MediaCategory.fromSubjectType(subjectType)
        }
        return MediaItem(
            id = subjectId,
            detailPath = detailPath,
            title = title,
            posterUrl = normalizeMediaUrl(cover?.url.orEmpty()),
            backdropUrl = normalizeMediaUrl(stills?.url?.ifBlank { cover?.url.orEmpty() } ?: cover?.url.orEmpty()),
            releaseYear = extractYear(releaseDate),
            releaseDate = releaseDate,
            rating = imdbRatingValue,
            genres = parsedGenres,
            category = resolvedCategory,
            description = description,
            durationSeconds = durationSeconds.takeIf { it > 0 } ?: duration,
            country = countryName,
            cornerBadge = corner,
            hasResource = hasResource,
            contentRating = contentRating,
            restrictLevel = restrictLevel,
            tags = tag,
        )
    }

    private fun normalizeMediaUrl(raw: String): String =
        when {
            raw.startsWith("//") -> "https:$raw"
            else -> raw
        }

    private fun extractYear(dateStr: String): String =
        if (dateStr.length >= 4 && dateStr.take(4).all { it.isDigit() }) dateStr.take(4) else ""

    private fun parseGenres(elem: JsonElement?): List<String> = when (elem) {
        is JsonArray -> elem.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }.filter { it.isNotEmpty() }
        is JsonPrimitive -> elem.content.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        else -> emptyList()
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
    private data class Quintuple<A, B, C, D, E>(val first: A, val second: B, val third: C, val fourth: D, val fifth: E)
}
