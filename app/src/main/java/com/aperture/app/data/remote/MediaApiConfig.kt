package com.aperture.app.data.remote

object MediaApiConfig {
    val HOST_POOL: List<String> = listOf(
        "https://apig.inmoviebox.com",
        "https://api3.aoneroom.com",
        "https://api4.aoneroom.com",
        "https://api5.aoneroom.com",
        "https://api6.aoneroom.com",
        "https://api4sg.aoneroom.com",
        "https://api6sg.aoneroom.com",
        "https://api.inmoviebox.com",
    )

    const val BOOTSTRAP_URL =
        "https://apig.inmoviebox.com/wefeed-mobile-bff/tab/ranking-list?tabId=0&categoryType=4516404531735022304&page=1&perPage=1"

    const val MAIN_PAGE_PATH = "/wefeed-mobile-bff/tab-operating"
    const val SEARCH_PATH = "/wefeed-mobile-bff/subject-api/search"
    const val SEARCH_PATH_V2 = "/wefeed-mobile-bff/subject-api/search/v2"
    const val SUBJECT_GET_PATH = "/wefeed-mobile-bff/subject-api/get"
    const val SEASON_INFO_PATH = "/wefeed-mobile-bff/subject-api/season-info"
    const val PLAY_INFO_PATH = "/wefeed-mobile-bff/subject-api/play-info"
    const val PLAY_INFO_V2_PATH = "/wefeed-mobile-bff/subject-api/play-info/v2"
    const val RESOURCE_PATH = "/wefeed-mobile-bff/subject-api/resource"
    const val RESOURCE_V2_PATH = "/wefeed-mobile-bff/subject-api/resource/v2"
    const val EXT_CAPTIONS_PATH = "/wefeed-mobile-bff/subject-api/get-ext-captions"

    val RETRY_STATUS_CODES: Set<Int> = setOf(403, 407, 429, 500, 502, 503, 504)
    const val SIGNATURE_BODY_MAX_BYTES = 102_400
    const val DEFAULT_PER_PAGE = 20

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
