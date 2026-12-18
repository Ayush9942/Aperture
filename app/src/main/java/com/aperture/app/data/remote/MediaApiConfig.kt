package com.aperture.app.data.remote

object MediaApiConfig {
    const val API_BASE = "https://h5-api.aoneroom.com/wefeed-h5api-bff"
    const val WEB_BASE = "https://movieboxhd.net"

    val API_BASES: List<String> = listOf(API_BASE)

    const val PLAYER_DOMAIN_FALLBACK = "https://netfilm.world"

    val HOST_POOL: List<String> = listOf(
        "movieboxhd.net",
        "moviebox.ph",
        "movie-box.co",
        "movieboxonline.net",
        "123moviesfree.club",
        "sflix.film",
        "netnaija.film",
    )

    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/148.0.0.0 Safari/537.36"

    const val HOME_PATH = "/home"
    const val SEARCH_PATH = "/subject/search"
    const val SEARCH_SUGGEST_PATH = "/subject/search-suggest"
    const val DETAIL_PATH = "/detail"
    const val FILTER_PATH = "/subject/filter"
    const val TRENDING_PATH = "/subject/trending"
    const val PLAYER_DOMAIN_PATH = "/media-player/get-domain"
    const val PLAY_PATH = "/subject/play"
    const val CAPTION_PATH = "/subject/caption"

    enum class WebRoute(val path: String) {
        HOME("/"),
        MOVIES("/web/movie"),
        TV_SERIES("/web/tv-series"),
        ANIMATED_SERIES("/web/animated-series"),
        SHORT_TV("/web/short-tv"),
        SPORTS("/sports"),
        RECENTLY_UPDATED("/recently-updated"),
    }

    const val DEFAULT_PER_PAGE = 24

    val SUPPORTED_GENRES: List<String> = listOf(
        "ALL", "Action", "Adventure", "Animation", "Biography", "Comedy",
        "Crime", "Documentary", "Drama", "Family", "Fantasy", "History",
        "Horror", "Music", "Mystery", "Romance", "Sci-Fi", "Sport",
        "Thriller", "War", "Western",
    )

    enum class TabId(val value: Int) {
        ALL(0),
        MOVIE(2),
        TV_SERIES(5),
        ANIME(8),
    }

    enum class SubjectType(val value: Int, val label: String) {
        ALL(0, "All"),
        MOVIES(1, "Movies"),
        TV_SERIES(2, "TV Shows"),
        EDUCATION(5, "Anime & Docs"),
        MUSIC(6, "Music"),
        SHORT_TV(7, "Short TV"),
        ANIME(10, "Anime"),
        OTHER(8, "Other");

        companion object {
            fun fromInt(value: Int): SubjectType =
                entries.firstOrNull { it.value == value } ?: ALL
        }
    }
}
