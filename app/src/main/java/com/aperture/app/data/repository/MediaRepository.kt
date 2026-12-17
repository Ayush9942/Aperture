package com.aperture.app.data.repository

import com.aperture.app.data.logging.AppLogger
import com.aperture.app.data.preferences.UserPreferencesRepository
import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.data.remote.MediaHttpClient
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
import com.aperture.app.domain.model.MediaCategory
import com.aperture.app.domain.model.MediaDetail
import com.aperture.app.domain.model.MediaItem
import com.aperture.app.domain.model.SearchPage
import com.aperture.app.domain.model.SeasonInfo
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaRepository @Inject constructor(
    private val httpClient: MediaHttpClient,
    private val appLogger: AppLogger,
    private val preferencesRepository: UserPreferencesRepository,
) {
    private data class CachedFeed(val feed: HomeFeed, val expiresAtMs: Long)
    private val feedCache = ConcurrentHashMap<Pair<MediaApiConfig.TabId, Boolean>, CachedFeed>()
    private val feedTtlMs = 5 * 60 * 1000L

    private val feedSemaphore = Semaphore(permits = 3)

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

        var lastError: Throwable? = null
        fun recordFailure(err: Throwable?) {
            if (err != null && lastError == null) lastError = err
        }

        when (tabId) {
            MediaApiConfig.TabId.ALL -> {
                val (home, trending, moviesQuick, tvQuick, animeQuick) = coroutineScope {
                    val homeDef = async { runGuarded(6500L, ::recordFailure) { fetchHomeOperatingFeed(allowNsfw = allowNsfw) } }
                    val trendDef = async { runGuarded(5500L, ::recordFailure) { fetchTrendingEndpoint(0, 1, 20, allowNsfw) } ?: emptyList() }
                    val moviesDef = async {
                        fetchBySearchQueries(listOf("Avengers"), MediaApiConfig.SubjectType.MOVIES, limit = 18, perPage = 20, allowNsfw = allowNsfw, onError = ::recordFailure)
                    }
                    val tvDef = async {
                        fetchBySearchQueries(listOf("Stranger"), MediaApiConfig.SubjectType.TV_SERIES, limit = 18, perPage = 20, allowNsfw = allowNsfw, onError = ::recordFailure)
                    }
                    val animeDef = async {
                        fetchBySearchQueries(listOf("Demon Slayer", "Solo Leveling"), MediaApiConfig.SubjectType.ALL, limit = 18, animeOnly = true, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure)
                    }
                    Quintuple(homeDef.await(), trendDef.await(), moviesDef.await(), tvDef.await(), animeDef.await())
                }

                val stage1Sections = buildList {
                    if (trending.isNotEmpty()) add(HomeSection("Trending Right Now", trending))
                    home?.sections.orEmpty().forEach { add(it) }
                    if (moviesQuick.isNotEmpty()) add(HomeSection("Popular Movies", moviesQuick))
                    if (tvQuick.isNotEmpty()) add(HomeSection("Binge-Worthy TV Shows", tvQuick))
                    if (animeQuick.isNotEmpty()) add(HomeSection("Trending Anime", animeQuick))
                }.distinctBy { it.title }

                val stage1Banners = home?.featuredBanners.orEmpty()
                    .ifEmpty { (trending + moviesQuick + animeQuick + tvQuick).filter { it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank() }.distinctBy { it.id }.take(7) }

                val stage1Feed = sanitizeFeed(HomeFeed(featuredBanners = stage1Banners, sections = stage1Sections), allowNsfw)
                if (stage1Feed.sections.isNotEmpty() || stage1Feed.featuredBanners.isNotEmpty()) {
                    emit(Result.success(stage1Feed))
                }

                val (newest, actionSciFi, kDrama, sciFiSeries) = coroutineScope {
                    val newestDef = async { runGuarded(5500L, ::recordFailure) { fetchFiltered(0, "NEWEST", 1, 20, allowNsfw = allowNsfw) } ?: emptyList() }
                    val actionDef = async {
                        fetchBySearchQueries(listOf("Interstellar", "John Wick"), MediaApiConfig.SubjectType.ALL, limit = 18, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure)
                    }
                    val kDramaDef = async {
                        fetchBySearchQueries(listOf("Squid Game", "All of Us Are Dead"), MediaApiConfig.SubjectType.TV_SERIES, limit = 16, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure)
                    }
                    val sciFiDef = async {
                        fetchBySearchQueries(listOf("Dune", "Spider-Verse"), MediaApiConfig.SubjectType.MOVIES, limit = 18, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure)
                    }
                    Quad(newestDef.await(), actionDef.await(), kDramaDef.await(), sciFiDef.await())
                }

                val fullSections = buildList {
                    if (trending.isNotEmpty()) add(HomeSection("Trending Right Now", trending))
                    if (newest.isNotEmpty()) add(HomeSection("New Releases", newest))
                    home?.sections.orEmpty().forEach { add(it) }
                    if (moviesQuick.isNotEmpty()) add(HomeSection("Popular Movies", moviesQuick))
                    if (tvQuick.isNotEmpty()) add(HomeSection("Binge-Worthy TV Shows", tvQuick))
                    if (animeQuick.isNotEmpty()) add(HomeSection("Trending Anime", animeQuick))
                    if (actionSciFi.isNotEmpty()) add(HomeSection("Action & Sci-Fi Hits", actionSciFi))
                    if (sciFiSeries.isNotEmpty()) add(HomeSection("Critically Acclaimed", sciFiSeries))
                    if (kDrama.isNotEmpty()) add(HomeSection("K-Drama & Asian Hits", kDrama))
                }.distinctBy { it.title }

                val fullBanners = stage1Feed.featuredBanners.ifEmpty {
                    (newest + actionSciFi + sciFiSeries).filter { it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank() }.distinctBy { it.id }.take(7)
                }

                val fullFeed = sanitizeFeed(HomeFeed(featuredBanners = fullBanners, sections = fullSections), allowNsfw)
                if (fullFeed.sections.isNotEmpty() || fullFeed.featuredBanners.isNotEmpty()) {
                    feedCache[cacheKey] = CachedFeed(fullFeed, System.currentTimeMillis() + feedTtlMs)
                    emit(Result.success(fullFeed))
                } else {
                    val err = lastError ?: IllegalStateException("Unable to load Home feed. Please check your connection.")
                    appLogger.e("MediaRepository", "observeHomeFeed(ALL) returned empty", err)
                    emit(Result.failure(err))
                }
            }

            MediaApiConfig.TabId.MOVIE -> {
                val (tabHome, hotFilter, popMovies) = coroutineScope {
                    val homeDef = async { runGuarded(6000L, ::recordFailure) { fetchHomeOperatingFeed(tabId.value, allowNsfw) } }
                    val hotDef = async { runGuarded(5500L, ::recordFailure) { fetchFiltered(tabId.value, "HOT", 1, 22, subjectTypeOverride = 1, allowNsfw = allowNsfw) } ?: emptyList() }
                    val popDef = async {
                        fetchBySearchQueries(listOf("Batman", "Oppenheimer"), MediaApiConfig.SubjectType.MOVIES, limit = 20, perPage = 20, allowNsfw = allowNsfw, onError = ::recordFailure)
                    }
                    Triple(homeDef.await(), hotDef.await(), popDef.await())
                }

                val hotCombined = (hotFilter + popMovies).distinctBy { it.id }
                val stage1Feed = sanitizeFeed(
                    HomeFeed(
                        featuredBanners = tabHome?.featuredBanners.orEmpty().ifEmpty { hotCombined.take(6) },
                        sections = buildList {
                            if (hotCombined.isNotEmpty()) add(HomeSection("Popular Movies", hotCombined))
                            tabHome?.sections.orEmpty().forEach { add(it) }
                        }.distinctBy { it.title },
                    ),
                    allowNsfw,
                )
                if (stage1Feed.sections.isNotEmpty() || stage1Feed.featuredBanners.isNotEmpty()) {
                    emit(Result.success(stage1Feed))
                }

                val (newest, action, sciFi, thriller, animated) = coroutineScope {
                    val newDef = async { runGuarded(5500L, ::recordFailure) { fetchFiltered(tabId.value, "NEWEST", 1, 20, subjectTypeOverride = 1, allowNsfw = allowNsfw) } ?: emptyList() }
                    val actDef = async { fetchBySearchQueries(listOf("John Wick", "Gladiator"), MediaApiConfig.SubjectType.MOVIES, limit = 18, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    val sciDef = async { fetchBySearchQueries(listOf("Interstellar", "Inception"), MediaApiConfig.SubjectType.MOVIES, limit = 18, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    val thrDef = async { fetchBySearchQueries(listOf("Conjuring", "Parasite"), MediaApiConfig.SubjectType.MOVIES, limit = 18, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    val aniDef = async { fetchBySearchQueries(listOf("Spider-Verse", "Spirited Away"), MediaApiConfig.SubjectType.MOVIES, limit = 18, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    Quintuple(newDef.await(), actDef.await(), sciDef.await(), thrDef.await(), aniDef.await())
                }

                val fullFeed = sanitizeFeed(
                    HomeFeed(
                        featuredBanners = stage1Feed.featuredBanners.ifEmpty { (action + sciFi).take(6) },
                        sections = buildList {
                            if (hotCombined.isNotEmpty()) add(HomeSection("Popular Movies", hotCombined))
                            if (newest.isNotEmpty()) add(HomeSection("New Movie Releases", newest))
                            tabHome?.sections.orEmpty().forEach { add(it) }
                            if (action.isNotEmpty()) add(HomeSection("Action & Adventure", action))
                            if (sciFi.isNotEmpty()) add(HomeSection("Sci-Fi & Fantasy", sciFi))
                            if (thriller.isNotEmpty()) add(HomeSection("Thriller, Mystery & Horror", thriller))
                            if (animated.isNotEmpty()) add(HomeSection("Animated & Anime Films", animated))
                        }.distinctBy { it.title },
                    ),
                    allowNsfw,
                )
                if (fullFeed.sections.isNotEmpty() || fullFeed.featuredBanners.isNotEmpty()) {
                    feedCache[cacheKey] = CachedFeed(fullFeed, System.currentTimeMillis() + feedTtlMs)
                    emit(Result.success(fullFeed))
                } else {
                    val err = lastError ?: IllegalStateException("Unable to load Movies feed. Please check your connection.")
                    emit(Result.failure(err))
                }
            }

            MediaApiConfig.TabId.TV_SERIES -> {
                val (tabHome, hotFilter, popSeries) = coroutineScope {
                    val homeDef = async { runGuarded(6000L, ::recordFailure) { fetchHomeOperatingFeed(tabId.value, allowNsfw) } }
                    val hotDef = async { runGuarded(5500L, ::recordFailure) { fetchFiltered(tabId.value, "HOT", 1, 22, subjectTypeOverride = 2, allowNsfw = allowNsfw) } ?: emptyList() }
                    val popDef = async {
                        fetchBySearchQueries(listOf("Breaking Bad", "Game of Thrones"), MediaApiConfig.SubjectType.TV_SERIES, limit = 20, perPage = 20, allowNsfw = allowNsfw, onError = ::recordFailure)
                    }
                    Triple(homeDef.await(), hotDef.await(), popDef.await())
                }

                val hotCombined = (hotFilter + popSeries).distinctBy { it.id }
                val stage1Feed = sanitizeFeed(
                    HomeFeed(
                        featuredBanners = tabHome?.featuredBanners.orEmpty().ifEmpty { hotCombined.take(6) },
                        sections = buildList {
                            if (hotCombined.isNotEmpty()) add(HomeSection("Popular TV Shows", hotCombined))
                            tabHome?.sections.orEmpty().forEach { add(it) }
                        }.distinctBy { it.title },
                    ),
                    allowNsfw,
                )
                if (stage1Feed.sections.isNotEmpty() || stage1Feed.featuredBanners.isNotEmpty()) {
                    emit(Result.success(stage1Feed))
                }

                val (newest, crime, sciFi, kDrama, comedy) = coroutineScope {
                    val newDef = async { runGuarded(5500L, ::recordFailure) { fetchFiltered(tabId.value, "NEWEST", 1, 20, subjectTypeOverride = 2, allowNsfw = allowNsfw) } ?: emptyList() }
                    val criDef = async { fetchBySearchQueries(listOf("True Detective", "Sherlock"), MediaApiConfig.SubjectType.TV_SERIES, limit = 18, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    val sciDef = async { fetchBySearchQueries(listOf("Severance", "The Last of Us"), MediaApiConfig.SubjectType.TV_SERIES, limit = 18, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    val kdrDef = async { fetchBySearchQueries(listOf("Squid Game", "Alice in Borderland"), MediaApiConfig.SubjectType.TV_SERIES, limit = 18, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    val comDef = async { fetchBySearchQueries(listOf("The Office", "Ted Lasso"), MediaApiConfig.SubjectType.TV_SERIES, limit = 18, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    Quintuple(newDef.await(), criDef.await(), sciDef.await(), kdrDef.await(), comDef.await())
                }

                val fullFeed = sanitizeFeed(
                    HomeFeed(
                        featuredBanners = stage1Feed.featuredBanners.ifEmpty { (sciFi + crime).take(6) },
                        sections = buildList {
                            if (hotCombined.isNotEmpty()) add(HomeSection("Popular TV Shows", hotCombined))
                            if (newest.isNotEmpty()) add(HomeSection("New Episodes & Series", newest))
                            tabHome?.sections.orEmpty().forEach { add(it) }
                            if (crime.isNotEmpty()) add(HomeSection("Crime, Mystery & Thriller", crime))
                            if (sciFi.isNotEmpty()) add(HomeSection("Sci-Fi & Fantasy Series", sciFi))
                            if (kDrama.isNotEmpty()) add(HomeSection("K-Drama & Asian Series", kDrama))
                            if (comedy.isNotEmpty()) add(HomeSection("Comedy & Drama", comedy))
                        }.distinctBy { it.title },
                    ),
                    allowNsfw,
                )
                if (fullFeed.sections.isNotEmpty() || fullFeed.featuredBanners.isNotEmpty()) {
                    feedCache[cacheKey] = CachedFeed(fullFeed, System.currentTimeMillis() + feedTtlMs)
                    emit(Result.success(fullFeed))
                } else {
                    val err = lastError ?: IllegalStateException("Unable to load TV Shows feed. Please check your connection.")
                    emit(Result.failure(err))
                }
            }

            MediaApiConfig.TabId.ANIME -> {
                val (tabHome, apiAnime, trendingAnimeQuick) = coroutineScope {
                    val homeDef = async { runGuarded(6000L, ::recordFailure) { fetchHomeOperatingFeed(tabId.value, allowNsfw) } }
                    val hotDef = async { runGuarded(5500L, ::recordFailure) { fetchFiltered(tabId.value, "HOT", 1, 20, subjectTypeOverride = 10, allowNsfw = allowNsfw) } ?: emptyList() }
                    val trendDef = async {
                        fetchBySearchQueries(listOf("Solo Leveling", "Demon Slayer", "Jujutsu Kaisen"), MediaApiConfig.SubjectType.ALL, limit = 22, animeOnly = true, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure)
                    }
                    Triple(homeDef.await(), hotDef.await(), trendDef.await())
                }

                val trendingAnime = (apiAnime + trendingAnimeQuick).distinctBy { it.id }
                val stage1Feed = sanitizeFeed(
                    HomeFeed(
                        featuredBanners = tabHome?.featuredBanners.orEmpty().ifEmpty { trendingAnime.take(6) },
                        sections = buildList {
                            if (trendingAnime.isNotEmpty()) add(HomeSection("Trending & Popular Anime", trendingAnime))
                            tabHome?.sections.orEmpty().forEach { add(it) }
                        }.distinctBy { it.title },
                    ),
                    allowNsfw,
                )
                if (stage1Feed.sections.isNotEmpty() || stage1Feed.featuredBanners.isNotEmpty()) {
                    emit(Result.success(stage1Feed))
                }

                val (shonen, isekai, movies, seinen, romance) = coroutineScope {
                    val shoDef = async { fetchBySearchQueries(listOf("One Piece", "Naruto", "Dragon Ball"), MediaApiConfig.SubjectType.ALL, limit = 20, animeOnly = true, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    val iseDef = async { fetchBySearchQueries(listOf("Re:Zero", "Frieren", "Overlord"), MediaApiConfig.SubjectType.ALL, limit = 18, animeOnly = true, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    val movDef = async { fetchBySearchQueries(listOf("Spirited Away", "Your Name", "Suzume"), MediaApiConfig.SubjectType.ALL, limit = 18, animeOnly = true, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    val seiDef = async { fetchBySearchQueries(listOf("Attack on Titan", "Death Note", "Vinland Saga"), MediaApiConfig.SubjectType.ALL, limit = 18, animeOnly = true, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    val romDef = async { fetchBySearchQueries(listOf("Spy x Family", "Horimiya", "Violet Evergarden"), MediaApiConfig.SubjectType.ALL, limit = 18, animeOnly = true, perPage = 16, allowNsfw = allowNsfw, onError = ::recordFailure) }
                    Quintuple(shoDef.await(), iseDef.await(), movDef.await(), seiDef.await(), romDef.await())
                }

                val fullFeed = sanitizeFeed(
                    HomeFeed(
                        featuredBanners = stage1Feed.featuredBanners.ifEmpty { (trendingAnime.take(4) + movies.take(3)).distinctBy { it.id } },
                        sections = buildList {
                            if (trendingAnime.isNotEmpty()) add(HomeSection("Trending & Popular Anime", trendingAnime))
                            tabHome?.sections.orEmpty().forEach { add(it) }
                            if (shonen.isNotEmpty()) add(HomeSection("Shonen & Action Anime", shonen))
                            if (isekai.isNotEmpty()) add(HomeSection("Isekai & Fantasy", isekai))
                            if (movies.isNotEmpty()) add(HomeSection("Anime Movies & Studio Ghibli", movies))
                            if (seinen.isNotEmpty()) add(HomeSection("Dark, Seinen & Psychological", seinen))
                            if (romance.isNotEmpty()) add(HomeSection("Romance & Slice of Life", romance))
                        }.distinctBy { it.title },
                    ),
                    allowNsfw,
                )
                if (fullFeed.sections.isNotEmpty() || fullFeed.featuredBanners.isNotEmpty()) {
                    feedCache[cacheKey] = CachedFeed(fullFeed, System.currentTimeMillis() + feedTtlMs)
                    emit(Result.success(fullFeed))
                } else {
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
        val queries: List<String>
        val subjectType: MediaApiConfig.SubjectType
        val animeOnly: Boolean

        when (tabId) {
            MediaApiConfig.TabId.ANIME -> {
                subjectType = MediaApiConfig.SubjectType.ALL
                animeOnly = true
                queries = when (filterLabel.lowercase()) {
                    "shonen" -> listOf("One Piece", "Naruto", "Jujutsu Kaisen", "Demon Slayer")
                    "action" -> listOf("Solo Leveling", "Attack on Titan", "Dragon Ball", "One Punch Man")
                    "isekai" -> listOf("Re:Zero", "Overlord", "Slime", "Sword Art Online")
                    "fantasy" -> listOf("Frieren", "Fullmetal Alchemist", "Black Clover", "Fairy Tail")
                    "movies" -> listOf("Spirited Away", "Your Name", "Suzume", "A Silent Voice")
                    "seinen" -> listOf("Vinland Saga", "Death Note", "Monster", "Parasyte")
                    "romance" -> listOf("Horimiya", "Kaguya-sama", "Your Lie in April", "Fruits Basket")
                    "sci-fi" -> listOf("Steins;Gate", "Evangelion", "Code Geass", "Cowboy Bebop")
                    "donghua" -> listOf("Link Click", "Scissor Seven", "Arcane", "Blue Eye Samurai")
                    else -> listOf("Solo Leveling", "Attack on Titan", "One Piece")
                }
            }
            MediaApiConfig.TabId.MOVIE -> {
                subjectType = MediaApiConfig.SubjectType.MOVIES
                animeOnly = false
                queries = when (filterLabel.lowercase()) {
                    "action" -> listOf("John Wick", "Mission Impossible", "Mad Max", "Gladiator")
                    "sci-fi" -> listOf("Dune", "Interstellar", "Inception", "Blade Runner")
                    "horror" -> listOf("Conjuring", "Hereditary", "Talk to Me", "Smile")
                    "thriller" -> listOf("Se7en", "Prisoners", "Gone Girl", "Parasite")
                    "comedy" -> listOf("Deadpool", "Superbad", "Barbie", "Game Night")
                    "romance" -> listOf("La La Land", "Notebook", "Past Lives", "Pride and Prejudice")
                    "animation" -> listOf("Spider-Verse", "Spirited Away", "Inside Out", "Coco")
                    "crime" -> listOf("Godfather", "Goodfellas", "Departed", "Batman")
                    else -> listOf("Oppenheimer", "Dune", "Avatar")
                }
            }
            MediaApiConfig.TabId.TV_SERIES -> {
                subjectType = MediaApiConfig.SubjectType.TV_SERIES
                animeOnly = false
                queries = when (filterLabel.lowercase()) {
                    "drama" -> listOf("Succession", "The Crown", "The Bear", "Better Call Saul")
                    "crime" -> listOf("Breaking Bad", "True Detective", "Mindhunter", "Peaky Blinders")
                    "sci-fi" -> listOf("Severance", "Dark", "Stranger Things", "Fallout")
                    "comedy" -> listOf("The Office", "Friends", "Ted Lasso", "Brooklyn Nine-Nine")
                    "k-drama" -> listOf("Squid Game", "All of Us Are Dead", "Vincenzo", "Goblin")
                    "thriller" -> listOf("Mr. Robot", "Money Heist", "Reacher", "Jack Ryan")
                    "fantasy" -> listOf("Game of Thrones", "House of the Dragon", "The Witcher", "Wednesday")
                    "docuseries" -> listOf("Planet Earth", "Drive to Survive", "Our Planet", "The Last Dance")
                    else -> listOf("Breaking Bad", "Stranger Things", "The Last of Us")
                }
            }
            MediaApiConfig.TabId.ALL -> {
                animeOnly = filterLabel.equals("Anime", ignoreCase = true)
                subjectType = when (filterLabel.lowercase()) {
                    "movies" -> MediaApiConfig.SubjectType.MOVIES
                    "tv shows" -> MediaApiConfig.SubjectType.TV_SERIES
                    else -> MediaApiConfig.SubjectType.ALL
                }
                queries = when (filterLabel.lowercase()) {
                    "movies" -> listOf("Dune", "Oppenheimer", "Interstellar", "John Wick")
                    "tv shows" -> listOf("Breaking Bad", "Stranger Things", "The Last of Us", "Severance")
                    "anime" -> listOf("Solo Leveling", "Attack on Titan", "Demon Slayer", "Your Name")
                    "action" -> listOf("John Wick", "Mad Max", "Reacher", "Solo Leveling")
                    "sci-fi" -> listOf("Interstellar", "Dune", "Dark", "Severance")
                    "thriller" -> listOf("Se7en", "True Detective", "Parasite", "Squid Game")
                    "comedy" -> listOf("Deadpool", "The Office", "Spy x Family", "Ted Lasso")
                    "drama" -> listOf("Oppenheimer", "Succession", "The Bear", "Violet Evergarden")
                    else -> listOf("Dune", "Breaking Bad", "Attack on Titan")
                }
            }
        }

        fetchBySearchQueries(
            queries = queries,
            subjectType = subjectType,
            limit = 32,
            animeOnly = animeOnly,
            perPage = 12,
            allowNsfw = allowNsfw,
        )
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

    private suspend fun fetchTrendingEndpoint(
        tabId: Int,
        page: Int,
        perPage: Int,
        allowNsfw: Boolean,
    ): List<MediaItem> {
        val params = buildMap {
            put("page", page.toString())
            put("perPage", perPage.toString())
            if (tabId > 0) put("tabId", tabId.toString())
        }
        val data = httpClient.get(
            path = MediaApiConfig.TRENDING_PATH,
            params = params,
            serializer = H5SearchDataModel.serializer(),
            useCache = true,
        )
        return (data.items.ifEmpty { data.subjects.ifEmpty { data.list } })
            .map { it.toMediaItem() }
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && (allowNsfw || ContentSafetyFilter.isSafe(it)) }
            .distinctBy { it.id }
    }

    private suspend fun fetchFiltered(
        tabId: Int,
        sort: String,
        page: Int,
        perPage: Int,
        genre: String = "ALL",
        subjectTypeOverride: Int? = null,
        allowNsfw: Boolean = false,
    ): List<MediaItem> {
        val flatBody = buildJsonObject {
            put("page", page)
            put("perPage", perPage)
            if (tabId > 0) put("tabId", tabId)
            val ch = subjectTypeOverride ?: when (tabId) {
                MediaApiConfig.TabId.MOVIE.value -> 1
                MediaApiConfig.TabId.TV_SERIES.value -> 2
                MediaApiConfig.TabId.ANIME.value -> 10
                else -> 0
            }
            if (ch > 0) {
                put("channelId", ch)
                put("subjectType", ch)
            }
            if (sort.isNotBlank()) put("sort", sort)
            if (!genre.equals("ALL", ignoreCase = true) && genre.isNotBlank()) {
                put("genre", genre)
            }
        }.toString()

        val flatItems = runCatching {
            val data = httpClient.post(
                path = MediaApiConfig.FILTER_PATH,
                bodyJson = flatBody,
                serializer = H5SearchDataModel.serializer(),
            )
            (data.items.ifEmpty { data.subjects.ifEmpty { data.list } })
                .map { it.toMediaItem() }
                .filter { it.id.isNotBlank() && it.title.isNotBlank() && (allowNsfw || ContentSafetyFilter.isSafe(it)) }
                .distinctBy { it.id }
        }.getOrDefault(emptyList())

        if (flatItems.isNotEmpty()) return flatItems

        val nestedBody = buildJsonObject {
            put("tabId", tabId)
            put("filter", buildJsonObject {
                put("sort", sort)
                if (!genre.equals("ALL", ignoreCase = true)) put("genre", genre)
            })
            put("page", page)
            put("perPage", perPage)
        }.toString()

        return runCatching {
            val data = httpClient.post(
                path = MediaApiConfig.FILTER_PATH,
                bodyJson = nestedBody,
                serializer = H5SearchDataModel.serializer(),
            )
            (data.items.ifEmpty { data.subjects.ifEmpty { data.list } })
                .map { it.toMediaItem() }
                .filter { it.id.isNotBlank() && it.title.isNotBlank() && (allowNsfw || ContentSafetyFilter.isSafe(it)) }
                .distinctBy { it.id }
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchHomeOperatingFeed(
        tabId: Int? = null,
        allowNsfw: Boolean = false,
    ): HomeFeed {
        val params = if (tabId != null && tabId > 0) mapOf("tabId" to tabId.toString()) else emptyMap()
        val primaryData = runCatching {
            httpClient.get(
                path = MediaApiConfig.HOME_PATH,
                params = params,
                serializer = H5HomeDataModel.serializer(),
                useCache = true,
            )
        }.getOrNull()

        val homeData = if (
            tabId != null && tabId > 0 &&
            (primaryData == null || (primaryData.operatingList.isEmpty() && primaryData.items.isEmpty() && primaryData.subjects.isEmpty()))
        ) {
            runCatching {
                httpClient.get(
                    path = MediaApiConfig.TAB_OPERATING_PATH,
                    params = params,
                    serializer = H5HomeDataModel.serializer(),
                    useCache = true,
                )
            }.getOrNull() ?: primaryData ?: H5HomeDataModel()
        } else {
            primaryData ?: throw IllegalStateException("Home endpoint unavailable")
        }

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
        coroutineScope {
            val trending = async { runGuarded(5500L) { fetchTrendingEndpoint(0, 1, 14, allowNsfw) } ?: emptyList() }
            val fallback = async {
                fetchBySearchQueries(
                    queries = listOf("Solo Leveling", "Dune", "Breaking Bad"),
                    subjectType = MediaApiConfig.SubjectType.ALL,
                    limit = 16,
                    perPage = 10,
                    allowNsfw = allowNsfw,
                )
            }
            (trending.await() + fallback.await())
                .filter { allowNsfw || ContentSafetyFilter.isSafe(it) }
                .distinctBy { it.id }
                .take(20)
        }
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
        httpClient.clearCache()
    }

    fun clearFeedCacheOnly() {
        feedCache.clear()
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
