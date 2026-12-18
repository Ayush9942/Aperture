package com.aperture.app.domain.model

import com.aperture.app.data.remote.MediaApiConfig

object LocalGenreCatalog {

    val allGenres: List<String> = listOf(
        "All",
        "Trending",
        "Cinema",
        "Bollywood",
        "South Indian",
        "Hollywood",
        "K-Drama",
        "C-Drama",
        "Movies",
        "TV Shows",
        "Anime",
        "Action",
        "Adventure",
        "Animation",
        "Biography",
        "Comedy",
        "Crime",
        "Documentary",
        "Drama",
        "Family",
        "Fantasy",
        "History",
        "Horror",
        "Music",
        "Mystery",
        "Romance",
        "Sci-Fi",
        "Sport",
        "Thriller",
        "War",
        "Western",
    )

    val homeStructureTitles: List<String> = listOf(
        "Bollywood",
        "South Indian",
        "Hollywood",
        "Indian Drama",
        "Top Anime",
        "Original K-Dramas",
        "Original C-Dramas",
        "Original Western TV",
        "Popular Movies",
        "Popular TV Shows",
        "Popular Anime Series",
        "Documentaries",
    )

    fun filterChipsForTab(tabId: MediaApiConfig.TabId): List<String> = when (tabId) {
        MediaApiConfig.TabId.ALL -> allGenres
        MediaApiConfig.TabId.MOVIE -> listOf(
            "All", "Bollywood", "South Indian", "Hollywood", "Action", "Adventure",
            "Sci-Fi", "Horror", "Thriller", "Comedy", "Crime", "Drama", "Romance",
            "Mystery", "Fantasy", "Family", "Animation", "Documentary", "Biography",
            "History", "Music", "Sport", "War", "Western",
        )
        MediaApiConfig.TabId.TV_SERIES -> listOf(
            "All", "K-Drama", "C-Drama", "Indian Drama", "Original Western TV",
            "Short TV", "Drama", "Crime", "Sci-Fi", "Thriller", "Comedy", "Mystery",
            "Fantasy", "Romance", "Action", "Documentary", "Family",
        )
        MediaApiConfig.TabId.ANIME -> listOf(
            "All", "Shonen", "Isekai", "Seinen", "Donghua", "Movies",
            "Action", "Adventure", "Fantasy", "Sci-Fi", "Comedy", "Romance", "Mystery", "Drama",
        )
    }

    private val shonenKeywords = listOf(
        "one piece", "naruto", "bleach", "jujutsu", "demon slayer", "dragon ball",
        "my hero", "black clover", "hunter x hunter", "attack on titan", "chainsaw",
        "fire force", "blue lock", "haikyuu", "fairy tail", "boruto", "shonen",
    )

    private val isekaiKeywords = listOf(
        "re:zero", "overlord", "slime", "sword art", "mushoku", "konosuba",
        "shield hero", "isekai", "reincarnated", "another world", "solo leveling",
        "shangri-la", "eminence in shadow", "laid-back", "cheat",
    )

    private val seinenKeywords = listOf(
        "vinland", "berserk", "death note", "monster", "parasyte", "tokyo ghoul",
        "psycho-pass", "hellsing", "kingdom", "steins;gate", "fool night", "seinen",
    )

    private val donghuaKeywords = listOf(
        "link click", "scissor seven", "mo dao zu shi", "heaven official", "soul land",
        "battle through", "donghua", "arcane", "fog hill", "daily life of the immortal",
    )

    private val bollywoodIndicators = listOf(
        "[hindi]", "hindi", "bollywood", "ramayana", "drishyam", "mirzapur",
        "panchayat", "bigg boss", "roadies", "dhindora", "maan", "pyaar", "prem",
        "ghar", "maatr", "bhool", "stree", "jawan", "pathaan", "dangal",
    )

    private val southIndianIndicators = listOf(
        "[tamil]", "[telugu]", "[malayalam]", "[kannada]", "south indian",
        "bhogi", "kalinga", "saripodhaa", "mookuthi", "aadarsha", "pushpa",
        "kalki", "rrr", "baahubali", "kgf", "salaar", "leo", "vikram", "makal",
    )

    fun matches(item: MediaItem, filterLabel: String, sectionTitle: String = ""): Boolean {
        val label = filterLabel.trim()
        if (label.equals("All", ignoreCase = true)) return true
        val lower = label.lowercase()
        val secLower = sectionTitle.lowercase()
        val titleLower = item.title.lowercase()
        val countryLower = item.country.lowercase()
        val tagsLower = item.tags.lowercase()

        if (secLower.isNotBlank() && secLower.contains(lower)) return true

        return when (lower) {
            "movies" -> item.category == MediaCategory.MOVIE
            "tv shows" -> item.category == MediaCategory.TV_SERIES
            "anime" -> item.category == MediaCategory.ANIME ||
                item.genres.any { it.contains("anim", ignoreCase = true) }
            "trending", "cinema" -> secLower.contains("trend") || secLower.contains("cinema") || secLower.contains("popular")
            "bollywood" -> secLower.contains("bollywood") ||
                countryLower.contains("india") ||
                bollywoodIndicators.any { titleLower.contains(it) || tagsLower.contains(it) }
            "south indian" -> secLower.contains("south indian") ||
                southIndianIndicators.any { titleLower.contains(it) || tagsLower.contains(it) }
            "hollywood" -> secLower.contains("hollywood") ||
                countryLower.contains("united states") || countryLower.contains("usa") || countryLower.contains("uk")
            "indian drama" -> secLower.contains("indian drama") ||
                (item.category == MediaCategory.TV_SERIES &&
                    (countryLower.contains("india") || bollywoodIndicators.any { titleLower.contains(it) }))
            "original western tv" -> secLower.contains("western") ||
                (item.category == MediaCategory.TV_SERIES &&
                    (countryLower.contains("united states") || countryLower.contains("usa") || countryLower.contains("uk")))
            "k-drama" -> secLower.contains("k-drama") ||
                countryLower.contains("korea") || tagsLower.contains("k-drama") || titleLower.contains("kdrama")
            "c-drama" -> secLower.contains("c-drama") ||
                countryLower.contains("china") || tagsLower.contains("c-drama") || titleLower.contains("cdrama")
            "short tv" -> secLower.contains("short tv") ||
                tagsLower.contains("short") || item.durationSeconds in 1..900
            "docuseries", "documentary" -> item.genres.any { it.contains("documentary", ignoreCase = true) } ||
                secLower.contains("doc")
            "shonen" -> shonenKeywords.any { titleLower.contains(it) } ||
                item.genres.any { it.equals("Action", ignoreCase = true) || it.equals("Adventure", ignoreCase = true) }
            "isekai" -> isekaiKeywords.any { titleLower.contains(it) } ||
                item.genres.any { it.equals("Fantasy", ignoreCase = true) }
            "seinen" -> seinenKeywords.any { titleLower.contains(it) } ||
                item.genres.any { it.equals("Thriller", ignoreCase = true) || it.equals("Mystery", ignoreCase = true) }
            "donghua" -> donghuaKeywords.any { titleLower.contains(it) } ||
                countryLower.contains("china")
            else -> item.genres.any { it.equals(label, ignoreCase = true) || it.contains(label, ignoreCase = true) } ||
                tagsLower.contains(lower) ||
                titleLower.contains(lower)
        }
    }

    fun buildFallbackSectionsForTab(
        tabId: MediaApiConfig.TabId,
        pool: List<MediaItem>,
    ): List<HomeSection> {
        val clean = pool.distinctBy { it.id }
        if (clean.isEmpty()) return emptyList()

        val candidates: List<Pair<String, (MediaItem) -> Boolean>> = when (tabId) {
            MediaApiConfig.TabId.ALL -> listOf(
                "Bollywood" to { matches(it, "Bollywood") },
                "South Indian" to { matches(it, "South Indian") },
                "Hollywood" to { matches(it, "Hollywood") },
                "Indian Drama" to { matches(it, "Indian Drama") },
                "Top Anime" to { matches(it, "Anime") },
                "Original K-Dramas" to { matches(it, "K-Drama") },
                "Original C-Dramas" to { matches(it, "C-Drama") },
                "Original Western TV" to { matches(it, "Original Western TV") },
                "Popular Movies" to { matches(it, "Movies") },
                "Popular TV Shows" to { matches(it, "TV Shows") },
                "Popular Anime Series" to { matches(it, "Anime") && it.category != MediaCategory.MOVIE },
                "Documentaries" to { matches(it, "Documentary") },
            )
            MediaApiConfig.TabId.MOVIE -> listOf(
                "Bollywood" to { matches(it, "Bollywood") },
                "South Indian" to { matches(it, "South Indian") },
                "Hollywood" to { matches(it, "Hollywood") },
                "Action & Adventure" to { matches(it, "Action") },
                "Sci-Fi & Fantasy" to { matches(it, "Sci-Fi") || matches(it, "Fantasy") },
                "Horror" to { matches(it, "Horror") },
                "Thriller & Mystery" to { matches(it, "Thriller") || matches(it, "Mystery") },
                "Comedy" to { matches(it, "Comedy") },
                "Crime" to { matches(it, "Crime") },
                "Romance" to { matches(it, "Romance") },
                "Anime & Animated Films" to { matches(it, "Animation") },
            )
            MediaApiConfig.TabId.TV_SERIES -> listOf(
                "K-Drama" to { matches(it, "K-Drama") },
                "C-Drama" to { matches(it, "C-Drama") },
                "Indian Drama" to { matches(it, "Indian Drama") },
                "Crime & Mystery" to { matches(it, "Crime") || matches(it, "Mystery") },
                "Sci-Fi & Fantasy Series" to { matches(it, "Sci-Fi") || matches(it, "Fantasy") },
                "Comedy Series" to { matches(it, "Comedy") },
                "Drama" to { matches(it, "Drama") },
                "Docuseries" to { matches(it, "Documentary") },
            )
            MediaApiConfig.TabId.ANIME -> listOf(
                "Shonen" to { matches(it, "Shonen") },
                "Isekai & Fantasy" to { matches(it, "Isekai") },
                "Seinen & Thriller" to { matches(it, "Seinen") },
                "Donghua" to { matches(it, "Donghua") },
                "Action Anime" to { matches(it, "Action") },
                "Comedy Anime" to { matches(it, "Comedy") },
                "Romance & Drama" to { matches(it, "Romance") || matches(it, "Drama") },
            )
        }

        return candidates.mapNotNull { (title, predicate) ->
            val matched = clean.filter(predicate).take(24)
            if (matched.size >= 3) HomeSection(title = title, items = matched) else null
        }
    }
}
