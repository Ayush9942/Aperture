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
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
) {
    private data class CachedFeed(val feed: HomeFeed, val expiresAtMs: Long)
    private val feedCache = ConcurrentHashMap<MediaApiConfig.TabId, CachedFeed>()
    private val feedTtlMs = 5 * 60 * 1000L

    suspend fun initialize(): Result<Unit> = runCatching {
        httpClient.ensureInitialized(force = false)
    }.onFailure {
        appLogger.e("MediaRepository", "Initialize failed", it)
    }

    suspend fun getHomeFeed(
        tabId: MediaApiConfig.TabId,
        page: Int = 1,
        forceRefresh: Boolean = false,
    ): Result<HomeFeed> = runCatching {
        if (!forceRefresh && page == 1) {
            val cached = feedCache[tabId]
            if (cached != null && System.currentTimeMillis() < cached.expiresAtMs && cached.feed.sections.isNotEmpty()) {
                return@runCatching cached.feed
            }
        }

        val feed = when (tabId) {
            MediaApiConfig.TabId.ALL -> fetchAllHomeFeed()
            MediaApiConfig.TabId.MOVIE -> fetchMoviesFeed(page)
            MediaApiConfig.TabId.TV_SERIES -> fetchTvSeriesFeed(page)
            MediaApiConfig.TabId.ANIME -> fetchAnimeFeed(page)
        }

        if (feed.sections.isNotEmpty() || feed.featuredBanners.isNotEmpty()) {
            feedCache[tabId] = CachedFeed(feed, System.currentTimeMillis() + feedTtlMs)
        }
        feed
    }.onFailure {
        appLogger.e("MediaRepository", "getHomeFeed($tabId) failed", it)
    }

    private suspend fun fetchAllHomeFeed(): HomeFeed = coroutineScope {
        val homeDef = async { runCatching { fetchHomeOperatingFeed() }.getOrNull() }
        val trendingDef = async { runCatching { fetchTrendingEndpoint(0, 1, 20) }.getOrDefault(emptyList()) }
        val popAllDef = async { runCatching { fetchFiltered(0, "HOT", 1, 20) }.getOrDefault(emptyList()) }
        val newestDef = async { runCatching { fetchFiltered(0, "NEWEST", 1, 20) }.getOrDefault(emptyList()) }

        // Search-backed category enrichment so Home always showcases Movies, TV, Anime & genres
        val moviesDef = async {
            fetchBySearchQueries(
                queries = listOf("Avengers", "Dune", "Oppenheimer", "Inception"),
                subjectType = MediaApiConfig.SubjectType.MOVIES,
                limit = 20,
            )
        }
        val tvDef = async {
            fetchBySearchQueries(
                queries = listOf("Breaking Bad", "Stranger Things", "The Last of Us", "Wednesday"),
                subjectType = MediaApiConfig.SubjectType.TV_SERIES,
                limit = 20,
            )
        }
        val animeDef = async {
            fetchBySearchQueries(
                queries = listOf("Solo Leveling", "Attack on Titan", "Jujutsu Kaisen", "Demon Slayer"),
                subjectType = MediaApiConfig.SubjectType.ALL,
                limit = 20,
                animeOnly = true,
            )
        }
        val actionSciFiDef = async {
            fetchBySearchQueries(
                queries = listOf("Interstellar", "John Wick", "Spider-Man", "Mad Max"),
                subjectType = MediaApiConfig.SubjectType.ALL,
                limit = 20,
            )
        }
        val kDramaDef = async {
            fetchBySearchQueries(
                queries = listOf("Squid Game", "All of Us Are Dead", "Crash Landing", "Goblin"),
                subjectType = MediaApiConfig.SubjectType.TV_SERIES,
                limit = 18,
            )
        }

        val home = homeDef.await()
        val trending = (trendingDef.await() + popAllDef.await()).distinctBy { it.id }
        val newest = newestDef.await()
        val movies = moviesDef.await()
        val tv = tvDef.await()
        val anime = animeDef.await()
        val actionSciFi = actionSciFiDef.await()
        val kDrama = kDramaDef.await()

        val sections = buildList {
            if (trending.isNotEmpty()) add(HomeSection("Trending Right Now", trending))
            if (newest.isNotEmpty()) add(HomeSection("New Releases", newest))
            home?.sections.orEmpty().forEach { add(it) }
            if (movies.isNotEmpty()) add(HomeSection("Popular Movies", movies))
            if (tv.isNotEmpty()) add(HomeSection("Binge-Worthy TV Shows", tv))
            if (anime.isNotEmpty()) add(HomeSection("Trending Anime", anime))
            if (actionSciFi.isNotEmpty()) add(HomeSection("Action & Sci-Fi Hits", actionSciFi))
            if (kDrama.isNotEmpty()) add(HomeSection("K-Drama & Asian Hits", kDrama))
        }.distinctBy { it.title }

        val banners = home?.featuredBanners.orEmpty()
            .ifEmpty { (trending + movies + anime + tv).filter { it.posterUrl.isNotBlank() }.distinctBy { it.id }.take(7) }

        appLogger.i("MediaRepository", "Home feed loaded: banners=${banners.size}, sections=${sections.size}")
        HomeFeed(featuredBanners = banners, sections = sections)
    }

    private suspend fun fetchMoviesFeed(page: Int): HomeFeed = coroutineScope {
        val tabHomeDef = async { runCatching { fetchHomeOperatingFeed(MediaApiConfig.TabId.MOVIE.value) }.getOrNull() }
        val hotDef = async { runCatching { fetchFiltered(MediaApiConfig.TabId.MOVIE.value, "HOT", page, 24, subjectTypeOverride = 1) }.getOrDefault(emptyList()) }
        val newDef = async { runCatching { fetchFiltered(MediaApiConfig.TabId.MOVIE.value, "NEWEST", page, 24, subjectTypeOverride = 1) }.getOrDefault(emptyList()) }
        val ratedDef = async { runCatching { fetchFiltered(MediaApiConfig.TabId.MOVIE.value, "RATING", page, 24, subjectTypeOverride = 1) }.getOrDefault(emptyList()) }

        val popularMoviesDef = async {
            fetchBySearchQueries(
                queries = listOf("Dune", "Oppenheimer", "Deadpool", "Avatar", "Batman"),
                subjectType = MediaApiConfig.SubjectType.MOVIES,
                limit = 22,
            )
        }
        val actionMoviesDef = async {
            fetchBySearchQueries(
                queries = listOf("John Wick", "Mission Impossible", "Fast", "Gladiator", "Top Gun"),
                subjectType = MediaApiConfig.SubjectType.MOVIES,
                limit = 20,
            )
        }
        val sciFiMoviesDef = async {
            fetchBySearchQueries(
                queries = listOf("Interstellar", "Inception", "Matrix", "Blade Runner", "Arrival"),
                subjectType = MediaApiConfig.SubjectType.MOVIES,
                limit = 20,
            )
        }
        val thrillerHorrorDef = async {
            fetchBySearchQueries(
                queries = listOf("Conjuring", "Se7en", "Parasite", "Get Out", "Gone Girl"),
                subjectType = MediaApiConfig.SubjectType.MOVIES,
                limit = 20,
            )
        }
        val comedyRomanceDef = async {
            fetchBySearchQueries(
                queries = listOf("Barbie", "La La Land", "Superbad", "Hangover", "Anyone But You"),
                subjectType = MediaApiConfig.SubjectType.MOVIES,
                limit = 20,
            )
        }
        val animatedMoviesDef = async {
            fetchBySearchQueries(
                queries = listOf("Spider-Verse", "Spirited Away", "Your Name", "Inside Out", "Coco"),
                subjectType = MediaApiConfig.SubjectType.MOVIES,
                limit = 20,
            )
        }

        val tabHome = tabHomeDef.await()
        val hot = (hotDef.await() + popularMoviesDef.await()).distinctBy { it.id }
        val newest = newDef.await()
        val rated = ratedDef.await()
        val action = actionMoviesDef.await()
        val sciFi = sciFiMoviesDef.await()
        val thriller = thrillerHorrorDef.await()
        val comedy = comedyRomanceDef.await()
        val animated = animatedMoviesDef.await()

        val sections = buildList {
            if (hot.isNotEmpty()) add(HomeSection("Popular Movies", hot))
            if (newest.isNotEmpty()) add(HomeSection("New Movie Releases", newest))
            if (rated.isNotEmpty()) add(HomeSection("Top Rated Movies", rated))
            tabHome?.sections.orEmpty().forEach { add(it) }
            if (action.isNotEmpty()) add(HomeSection("Action & Adventure", action))
            if (sciFi.isNotEmpty()) add(HomeSection("Sci-Fi & Fantasy", sciFi))
            if (thriller.isNotEmpty()) add(HomeSection("Thriller, Mystery & Horror", thriller))
            if (comedy.isNotEmpty()) add(HomeSection("Comedy & Romance", comedy))
            if (animated.isNotEmpty()) add(HomeSection("Animated & Anime Films", animated))
        }.distinctBy { it.title }

        val banners = tabHome?.featuredBanners.orEmpty()
            .ifEmpty { hot.take(6).ifEmpty { action.take(6) } }

        HomeFeed(featuredBanners = banners, sections = sections)
    }

    private suspend fun fetchTvSeriesFeed(page: Int): HomeFeed = coroutineScope {
        val tabHomeDef = async { runCatching { fetchHomeOperatingFeed(MediaApiConfig.TabId.TV_SERIES.value) }.getOrNull() }
        val hotDef = async { runCatching { fetchFiltered(MediaApiConfig.TabId.TV_SERIES.value, "HOT", page, 24, subjectTypeOverride = 2) }.getOrDefault(emptyList()) }
        val newDef = async { runCatching { fetchFiltered(MediaApiConfig.TabId.TV_SERIES.value, "NEWEST", page, 24, subjectTypeOverride = 2) }.getOrDefault(emptyList()) }

        val popSeriesDef = async {
            fetchBySearchQueries(
                queries = listOf("Breaking Bad", "Game of Thrones", "Stranger Things", "The Boys", "House of the Dragon"),
                subjectType = MediaApiConfig.SubjectType.TV_SERIES,
                limit = 22,
            )
        }
        val crimeThrillerDef = async {
            fetchBySearchQueries(
                queries = listOf("True Detective", "Mindhunter", "Sherlock", "Dexter", "Better Call Saul"),
                subjectType = MediaApiConfig.SubjectType.TV_SERIES,
                limit = 20,
            )
        }
        val sciFiSeriesDef = async {
            fetchBySearchQueries(
                queries = listOf("Severance", "Dark", "Black Mirror", "The Last of Us", "Fallout"),
                subjectType = MediaApiConfig.SubjectType.TV_SERIES,
                limit = 20,
            )
        }
        val kDramaDef = async {
            fetchBySearchQueries(
                queries = listOf("Squid Game", "Alice in Borderland", "Vincenzo", "All of Us Are Dead", "Weak Hero"),
                subjectType = MediaApiConfig.SubjectType.TV_SERIES,
                limit = 20,
            )
        }
        val comedySeriesDef = async {
            fetchBySearchQueries(
                queries = listOf("The Office", "Friends", "The Bear", "Brooklyn Nine-Nine", "Ted Lasso"),
                subjectType = MediaApiConfig.SubjectType.TV_SERIES,
                limit = 20,
            )
        }

        val tabHome = tabHomeDef.await()
        val hot = (hotDef.await() + popSeriesDef.await()).distinctBy { it.id }
        val newest = newDef.await()
        val crime = crimeThrillerDef.await()
        val sciFi = sciFiSeriesDef.await()
        val kDrama = kDramaDef.await()
        val comedy = comedySeriesDef.await()

        val sections = buildList {
            if (hot.isNotEmpty()) add(HomeSection("Popular TV Shows", hot))
            if (newest.isNotEmpty()) add(HomeSection("New Episodes & Series", newest))
            tabHome?.sections.orEmpty().forEach { add(it) }
            if (crime.isNotEmpty()) add(HomeSection("Crime, Mystery & Thriller", crime))
            if (sciFi.isNotEmpty()) add(HomeSection("Sci-Fi & Fantasy Series", sciFi))
            if (kDrama.isNotEmpty()) add(HomeSection("K-Drama & Asian Series", kDrama))
            if (comedy.isNotEmpty()) add(HomeSection("Comedy & Drama", comedy))
        }.distinctBy { it.title }

        val banners = tabHome?.featuredBanners.orEmpty()
            .ifEmpty { hot.take(6).ifEmpty { sciFi.take(6) } }

        HomeFeed(featuredBanners = banners, sections = sections)
    }

    private suspend fun fetchAnimeFeed(page: Int): HomeFeed = coroutineScope {
        val tabHomeDef = async { runCatching { fetchHomeOperatingFeed(MediaApiConfig.TabId.ANIME.value) }.getOrNull() }
        val hotDef = async { runCatching { fetchFiltered(MediaApiConfig.TabId.ANIME.value, "HOT", page, 24, subjectTypeOverride = 10) }.getOrDefault(emptyList()) }
        val newDef = async { runCatching { fetchFiltered(MediaApiConfig.TabId.ANIME.value, "NEWEST", page, 24, subjectTypeOverride = 10) }.getOrDefault(emptyList()) }
        val eduAnimeDef = async { runCatching { fetchFiltered(MediaApiConfig.TabId.ANIME.value, "HOT", page, 24, subjectTypeOverride = 5) }.getOrDefault(emptyList()) }

        // Comprehensive Anime & Anime-Related catalog sections
        val trendingAnimeDef = async {
            fetchBySearchQueries(
                queries = listOf("Solo Leveling", "Jujutsu Kaisen", "Demon Slayer", "Attack on Titan", "Frieren", "Chainsaw Man"),
                subjectType = MediaApiConfig.SubjectType.ALL,
                limit = 24,
                animeOnly = true,
            )
        }
        val shonenActionDef = async {
            fetchBySearchQueries(
                queries = listOf("One Piece", "Naruto", "Bleach", "Hunter x Hunter", "Dragon Ball", "My Hero Academia"),
                subjectType = MediaApiConfig.SubjectType.ALL,
                limit = 24,
                animeOnly = true,
            )
        }
        val isekaiFantasyDef = async {
            fetchBySearchQueries(
                queries = listOf("Re:Zero", "Mushoku Tensei", "Overlord", "Reincarnated as a Slime", "Sword Art Online", "Konosuba"),
                subjectType = MediaApiConfig.SubjectType.ALL,
                limit = 22,
                animeOnly = true,
            )
        }
        val animeMoviesDef = async {
            fetchBySearchQueries(
                queries = listOf("Spirited Away", "Your Name", "Suzume", "Weathering with You", "Princess Mononoke", "Jujutsu Kaisen 0"),
                subjectType = MediaApiConfig.SubjectType.ALL,
                limit = 22,
                animeOnly = true,
            )
        }
        val darkSeinenDef = async {
            fetchBySearchQueries(
                queries = listOf("Death Note", "Vinland Saga", "Tokyo Ghoul", "Steins;Gate", "Berserk", "Cyberpunk Edgerunners"),
                subjectType = MediaApiConfig.SubjectType.ALL,
                limit = 22,
                animeOnly = true,
            )
        }
        val romanceSliceDef = async {
            fetchBySearchQueries(
                queries = listOf("Spy x Family", "Horimiya", "Kaguya-sama", "Violet Evergarden", "Your Lie in April", "Fruits Basket"),
                subjectType = MediaApiConfig.SubjectType.ALL,
                limit = 22,
                animeOnly = true,
            )
        }
        val mechaSciFiDef = async {
            fetchBySearchQueries(
                queries = listOf("Neon Genesis Evangelion", "Code Geass", "Cowboy Bebop", "Gundam", "Ghost in the Shell", "Dandadan"),
                subjectType = MediaApiConfig.SubjectType.ALL,
                limit = 20,
                animeOnly = true,
            )
        }
        val donghuaAnimatedDef = async {
            fetchBySearchQueries(
                queries = listOf("Arcane", "Link Click", "Scissor Seven", "Castlevania", "Blue Eye Samurai"),
                subjectType = MediaApiConfig.SubjectType.ALL,
                limit = 18,
                animeOnly = true,
            )
        }

        val tabHome = tabHomeDef.await()
        val apiAnime = (hotDef.await() + eduAnimeDef.await()).distinctBy { it.id }
        val trendingAnime = (apiAnime + trendingAnimeDef.await()).distinctBy { it.id }
        val newest = newDef.await()
        val shonen = shonenActionDef.await()
        val isekai = isekaiFantasyDef.await()
        val movies = animeMoviesDef.await()
        val seinen = darkSeinenDef.await()
        val romance = romanceSliceDef.await()
        val mecha = mechaSciFiDef.await()
        val donghua = donghuaAnimatedDef.await()

        val sections = buildList {
            if (trendingAnime.isNotEmpty()) add(HomeSection("Trending & Popular Anime", trendingAnime))
            if (newest.isNotEmpty()) add(HomeSection("New Anime Releases", newest))
            tabHome?.sections.orEmpty().forEach { add(it) }
            if (shonen.isNotEmpty()) add(HomeSection("Shonen & Action Anime", shonen))
            if (isekai.isNotEmpty()) add(HomeSection("Isekai & Fantasy", isekai))
            if (movies.isNotEmpty()) add(HomeSection("Anime Movies & Studio Ghibli", movies))
            if (seinen.isNotEmpty()) add(HomeSection("Dark, Seinen & Psychological", seinen))
            if (romance.isNotEmpty()) add(HomeSection("Romance & Slice of Life", romance))
            if (mecha.isNotEmpty()) add(HomeSection("Mecha & Sci-Fi Anime", mecha))
            if (donghua.isNotEmpty()) add(HomeSection("Donghua & Animated Series", donghua))
        }.distinctBy { it.title }

        val banners = tabHome?.featuredBanners.orEmpty()
            .ifEmpty { (trendingAnime.take(4) + movies.take(3)).distinctBy { it.id } }

        HomeFeed(featuredBanners = banners, sections = sections)
    }

    suspend fun browseSpecificCategory(
        tabId: MediaApiConfig.TabId,
        filterLabel: String,
    ): Result<List<MediaItem>> = runCatching {
        val queries: List<String>
        val subjectType: MediaApiConfig.SubjectType
        val animeOnly: Boolean

        when (tabId) {
            MediaApiConfig.TabId.ANIME -> {
                subjectType = MediaApiConfig.SubjectType.ALL
                animeOnly = true
                queries = when (filterLabel.lowercase()) {
                    "shonen" -> listOf("One Piece", "Naruto", "Bleach", "Jujutsu Kaisen", "Demon Slayer", "Hunter x Hunter", "Black Clover")
                    "action" -> listOf("Solo Leveling", "Attack on Titan", "Chainsaw Man", "Dragon Ball", "One Punch Man", "Mob Psycho")
                    "isekai" -> listOf("Re:Zero", "Mushoku Tensei", "Overlord", "Slime", "Sword Art Online", "Shield Hero", "Konosuba")
                    "fantasy" -> listOf("Frieren", "Fullmetal Alchemist", "Black Clover", "Fairy Tail", "Made in Abyss", "Magi")
                    "movies" -> listOf("Spirited Away", "Your Name", "Suzume", "Weathering with You", "Princess Mononoke", "Akira", "A Silent Voice")
                    "seinen" -> listOf("Vinland Saga", "Berserk", "Death Note", "Monster", "Tokyo Ghoul", "Parasyte", "Hellsing")
                    "romance" -> listOf("Horimiya", "Kaguya-sama", "Your Lie in April", "Fruits Basket", "Toradora", "Clannad", "Oshi no Ko")
                    "sci-fi" -> listOf("Steins;Gate", "Evangelion", "Code Geass", "Cowboy Bebop", "Cyberpunk Edgerunners", "Psycho-Pass")
                    "donghua" -> listOf("Link Click", "Scissor Seven", "Mo Dao Zu Shi", "Heaven Official's Blessing", "Fog Hill")
                    else -> listOf("Anime", "Solo Leveling", "Attack on Titan", "One Piece")
                }
            }
            MediaApiConfig.TabId.MOVIE -> {
                subjectType = MediaApiConfig.SubjectType.MOVIES
                animeOnly = false
                queries = when (filterLabel.lowercase()) {
                    "action" -> listOf("John Wick", "Mission Impossible", "Mad Max", "Gladiator", "Extraction", "Top Gun")
                    "sci-fi" -> listOf("Dune", "Interstellar", "Inception", "Blade Runner", "Matrix", "Arrival")
                    "horror" -> listOf("Conjuring", "Hereditary", "Talk to Me", "Smile", "Sinister", "It")
                    "thriller" -> listOf("Se7en", "Prisoners", "Zodiac", "Gone Girl", "Shutter Island", "Parasite")
                    "comedy" -> listOf("Deadpool", "Superbad", "Hangover", "Barbie", "Game Night", "Free Guy")
                    "romance" -> listOf("La La Land", "Notebook", "Past Lives", "Pride and Prejudice", "Anyone But You")
                    "animation" -> listOf("Spider-Verse", "Spirited Away", "Your Name", "Inside Out", "Toy Story", "Puss in Boots")
                    "crime" -> listOf("Godfather", "Goodfellas", "Departed", "Heat", "Scarface", "Batman")
                    else -> listOf("Oppenheimer", "Dune", "Avatar", "Avengers")
                }
            }
            MediaApiConfig.TabId.TV_SERIES -> {
                subjectType = MediaApiConfig.SubjectType.TV_SERIES
                animeOnly = false
                queries = when (filterLabel.lowercase()) {
                    "drama" -> listOf("Succession", "The Crown", "Chernobyl", "The Bear", "Better Call Saul", "Mad Men")
                    "crime" -> listOf("Breaking Bad", "True Detective", "Mindhunter", "Peaky Blinders", "Ozark", "Dexter")
                    "sci-fi" -> listOf("Severance", "Dark", "Stranger Things", "Fallout", "Black Mirror", "Westworld")
                    "comedy" -> listOf("The Office", "Friends", "Ted Lasso", "Brooklyn Nine-Nine", "Modern Family")
                    "k-drama" -> listOf("Squid Game", "All of Us Are Dead", "Vincenzo", "Goblin", "Alchemy of Souls", "Moving")
                    "thriller" -> listOf("You", "Mr. Robot", "Money Heist", "Reacher", "Jack Ryan", "Yellowjackets")
                    "fantasy" -> listOf("Game of Thrones", "House of the Dragon", "The Witcher", "Arcane", "Wednesday")
                    "docuseries" -> listOf("Planet Earth", "Formula 1", "Drive to Survive", "Our Planet", "The Last Dance")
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
                    "movies" -> listOf("Dune", "Oppenheimer", "Interstellar", "John Wick", "Spider-Man", "Avatar")
                    "tv shows" -> listOf("Breaking Bad", "Stranger Things", "The Last of Us", "Game of Thrones", "Severance")
                    "anime" -> listOf("Solo Leveling", "Attack on Titan", "Jujutsu Kaisen", "Demon Slayer", "One Piece", "Your Name")
                    "action" -> listOf("John Wick", "Extraction", "Mad Max", "Reacher", "Solo Leveling", "Top Gun")
                    "sci-fi" -> listOf("Interstellar", "Dune", "Dark", "Severance", "Cyberpunk", "Blade Runner")
                    "thriller" -> listOf("Se7en", "True Detective", "Parasite", "Squid Game", "Shutter Island")
                    "comedy" -> listOf("Deadpool", "The Office", "Barbie", "Spy x Family", "Ted Lasso")
                    "drama" -> listOf("Oppenheimer", "Succession", "The Bear", "Better Call Saul", "Violet Evergarden")
                    else -> listOf("Dune", "Breaking Bad", "Attack on Titan")
                }
            }
        }

        fetchBySearchQueries(
            queries = queries,
            subjectType = subjectType,
            limit = 36,
            animeOnly = animeOnly,
        )
    }

    private suspend fun fetchBySearchQueries(
        queries: List<String>,
        subjectType: MediaApiConfig.SubjectType,
        limit: Int,
        animeOnly: Boolean = false,
    ): List<MediaItem> = coroutineScope {
        val deferred = queries.map { q ->
            async {
                runCatching {
                    search(
                        query = q,
                        subjectType = subjectType,
                        page = 1,
                        perPage = 10,
                    ).getOrNull()?.items.orEmpty()
                }.getOrDefault(emptyList())
            }
        }
        val combined = deferred.awaitAll().flatten()
            .filter { it.id.isNotBlank() && it.title.isNotBlank() }
            .let { items ->
                if (animeOnly) {
                    items.filter { item ->
                        item.category == MediaCategory.ANIME ||
                            item.genres.any { g -> g.contains("anim", ignoreCase = true) } ||
                            item.country.contains("Japan", ignoreCase = true) ||
                            // Keep strong matches when backend omits genre tags in search DTO
                            item.genres.isEmpty()
                    }
                } else {
                    items
                }
            }
            .distinctBy { it.id }
            .take(limit)
        combined
    }

    private suspend fun fetchTrendingEndpoint(
        tabId: Int,
        page: Int,
        perPage: Int,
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
            .filter { it.id.isNotBlank() && it.title.isNotBlank() }
            .distinctBy { it.id }
    }

    private suspend fun fetchFiltered(
        tabId: Int,
        sort: String,
        page: Int,
        perPage: Int,
        genre: String = "ALL",
        subjectTypeOverride: Int? = null,
    ): List<MediaItem> {
        // 1. Try flat /subject/filter payload without "ALL" placeholder traps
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
                .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                .distinctBy { it.id }
        }.getOrDefault(emptyList())

        if (flatItems.isNotEmpty()) return flatItems

        // 2. Fallback to nested filter object without literal "ALL" wildcards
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
                .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                .distinctBy { it.id }
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchHomeOperatingFeed(tabId: Int? = null): HomeFeed {
        val params = if (tabId != null && tabId > 0) mapOf("tabId" to tabId.toString()) else emptyMap()
        val homeData = httpClient.get(
            path = MediaApiConfig.HOME_PATH,
            params = params,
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

        for (op in homeData.operatingList) {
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

            // Collect subjects regardless of op.type so no backend section is silently dropped
            val rawItems = (op.subjects + op.items + op.list + op.subjectList)
            if (rawItems.isNotEmpty()) {
                val items = rawItems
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

        val topLevelItems = (homeData.subjects + homeData.items)
            .map { it.toMediaItem() }
            .filter { it.id.isNotBlank() && it.title.isNotBlank() }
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
            val trending = async { runCatching { fetchTrendingEndpoint(0, 1, 14) }.getOrDefault(emptyList()) }
            val hot = async { runCatching { fetchFiltered(0, "HOT", 1, 10) }.getOrDefault(emptyList()) }
            val fallback = async {
                fetchBySearchQueries(
                    queries = listOf("Solo Leveling", "Dune", "Breaking Bad", "Attack on Titan"),
                    subjectType = MediaApiConfig.SubjectType.ALL,
                    limit = 16,
                )
            }
            (trending.await() + hot.await() + fallback.await()).distinctBy { it.id }.take(20)
        }
    }.getOrDefault(emptyList())

    suspend fun search(
        query: String,
        subjectType: MediaApiConfig.SubjectType = MediaApiConfig.SubjectType.ALL,
        page: Int = 1,
        perPage: Int = MediaApiConfig.DEFAULT_PER_PAGE,
    ): Result<SearchPage> = runCatching {
        val isAnimeQuery = subjectType == MediaApiConfig.SubjectType.ANIME ||
            subjectType == MediaApiConfig.SubjectType.EDUCATION

        val body = buildJsonObject {
            put("keyword", query.trim())
            put("page", page)
            put("perPage", perPage)
            // Don't restrict API to subjectType=10 for Anime because many anime series/films
            // are cataloged under subjectType 2 (TV), 1 (Movie), or 5 (Animation/Docs)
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
            .filter { item ->
                when {
                    subjectType == MediaApiConfig.SubjectType.ALL -> true
                    isAnimeQuery -> {
                        val genres = parseGenres(item.genre)
                        item.subjectType == 10 ||
                            item.subjectType == 5 ||
                            genres.any { g -> g.contains("anim", ignoreCase = true) } ||
                            item.countryName.contains("Japan", ignoreCase = true)
                    }
                    else -> item.subjectType == subjectType.value || item.subjectType == 0
                }
            }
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
        feedCache.clear()
        httpClient.clearCache()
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
            posterUrl = cover?.url.orEmpty(),
            backdropUrl = stills?.url?.ifBlank { cover?.url.orEmpty() } ?: cover?.url.orEmpty(),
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
        )
    }

    private fun extractYear(dateStr: String): String =
        if (dateStr.length >= 4 && dateStr.take(4).all { it.isDigit() }) dateStr.take(4) else ""

    private fun parseGenres(elem: JsonElement?): List<String> = when (elem) {
        is JsonArray -> elem.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }.filter { it.isNotEmpty() }
        is JsonPrimitive -> elem.content.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        else -> emptyList()
    }
}
