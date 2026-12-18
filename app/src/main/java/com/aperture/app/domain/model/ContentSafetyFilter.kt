package com.aperture.app.domain.model

object ContentSafetyFilter {

    private val blockedRatings = setOf(
        "NC-17", "NC17", "X", "XXX", "R18", "R-18", "R18+", "M18", "18+",
        "ADULT", "ADULTS ONLY", "AO", "TV-AO", "EROTIC", "EROTICA", "HENTAI"
    )

    private val blockedRestrictLevels = blockedRatings + setOf("HIGH", "ADULT_ONLY")

    private val blockedGenreTokens = setOf(
        "erotic", "erotica", "eroge", "hentai", "ecchi", "adult", "adult only", "adults only",
        "xxx", "porn", "porno", "pornography", "nsfw", "softcore", "hardcore", "smut", "nudity",
        "18+", "r18", "r-18", "r18+", "nc-17", "nc17", "sex", "yaoi", "yuri", "doujinshi"
    )

    private val blockedTextRegex = Regex(
        pattern = """(?<![a-z0-9])(hentai|ecchi|erotic|erotica|eroticism|eroge|porn|porno|pornography|xxx|nsfw|softcore|hardcore|uncensored|nudity|nude|naked|stripper|striptease|strip club|playboy|penthouse|onlyfans|brazzers|xvideos|xnxx|pornhub|xhamster|jav|av idol|smut|fetish|bdsm|orgasm|orgy|brothel|prostitute|escort|seduction|seductive|kamasutra|kama sutra|sex|sexual|sexually|sexy|sensual|steamy|18\+|r18|r-18|r18\+|nc-17|nc17|adult only|adults only|uncensored 18|adult film|adult movie|adult anime|adult series|adult web series|18\+ web series|erotic thriller|erotic drama|erotic romance|erotic anime|ecchi anime|pink film|roman porno|gravure|ahegao|futanari|netorare|bakunyuu|oppai|paizuri|lolicon|shotacon|yaoi|yuri|doujinshi|doujin|milf|incest|threesome|foursome|gangbang|ullu|altbalaji|kooku|primeshots|primeplay|hotshots|fliz|nuefliks|kangan|voovi|hotx|besharams|mastram|gandii? baat|charmsukh|palang ?tod|chudai|suhagraa?t|antarvasna|siskiyaa?n|savita bhabhi|ragini mms|raagini mms|desi hot|hot web series|bold web series|boku no pico|bible black|redo of healer|interspecies reviewers|high school dxd|overflow|prison school|shimoneta|harem in the labyrinth|testament of sister new devil|valkyrie drive|seikon no qwaser|kiss x sis|yosuga no sora|peter grill|sekirei|to love-ru|to love ru|monster musume|hybrid x heart|masou gakuen|queen'?s blade|chained soldier|mato seihei|gushing over magical girls|mahou shoujo ni akogarete|world'?s end harem|shuumatsu no harem|365 days|fifty shades|nymphomaniac|emmanuelle|caligula|showgirls|blue is the warmest)(?![a-z0-9])""",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    fun isNsfwText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return blockedTextRegex.containsMatchIn(text)
    }

    fun isBlockedError(errorMessage: String?): Boolean {
        if (errorMessage.isNullOrBlank()) return false
        return errorMessage.contains("content safety", ignoreCase = true) ||
            errorMessage.contains("NSFW", ignoreCase = true) ||
            errorMessage.contains("18+ content", ignoreCase = true)
    }

    fun isSafeMetadata(
        title: String,
        detailPath: String = "",
        genresCsv: String = "",
        contentRating: String = "",
        restrictLevel: String = "",
        description: String = "",
    ): Boolean {
        val normRating = contentRating.trim().uppercase()
        val normRestrict = restrictLevel.trim().uppercase()
        if (normRating in blockedRatings || normRestrict in blockedRestrictLevels) return false
        if (genresCsv.isNotBlank()) {
            val genres = genresCsv.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            if (genres.any { it in blockedGenreTokens || blockedTextRegex.containsMatchIn(it) }) {
                return false
            }
        }
        val cleanSlug = detailPath.replace('-', ' ').replace('_', ' ')
        return !isNsfwText(title) &&
            !isNsfwText(cleanSlug) &&
            !isNsfwText(contentRating) &&
            !isNsfwText(description)
    }

    fun isSafe(item: MediaItem): Boolean {
        val normalizedRating = item.contentRating.trim().uppercase()
        val normalizedRestrict = item.restrictLevel.trim().uppercase()
        val normalizedBadge = item.cornerBadge.trim().uppercase()
        if (normalizedRating in blockedRatings ||
            normalizedRestrict in blockedRestrictLevels ||
            normalizedBadge in blockedRatings
        ) {
            return false
        }

        if (item.genres.any { genre ->
                val lower = genre.trim().lowercase()
                lower in blockedGenreTokens || blockedTextRegex.containsMatchIn(lower)
            }
        ) {
            return false
        }

        val cleanSlug = item.detailPath.replace('-', ' ').replace('_', ' ')
        if (isNsfwText(item.title) ||
            isNsfwText(cleanSlug) ||
            isNsfwText(item.description) ||
            isNsfwText(item.cornerBadge) ||
            isNsfwText(item.tags) ||
            isNsfwText(item.contentRating)
        ) {
            return false
        }

        return true
    }

    fun isSafe(detail: MediaDetail): Boolean {
        if (!isSafe(detail.item)) return false
        if (detail.contentRating.trim().uppercase() in blockedRatings) return false
        if (isNsfwText(detail.contentRating) || isNsfwText(detail.originalTitle)) return false
        return true
    }
}
