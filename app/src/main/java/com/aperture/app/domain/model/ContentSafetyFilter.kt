package com.aperture.app.domain.model

object ContentSafetyFilter {

    private val blockedRatings = setOf(
        "NC-17", "NC17", "X", "XXX", "R18", "R-18", "18+", "ADULT", "AO", "TV-AO", "EROTIC"
    )

    private val blockedRestrictLevels = blockedRatings + setOf("HIGH")

    private val blockedGenreTokens = setOf(
        "erotic", "erotica", "eroge", "hentai", "ecchi", "adult", "xxx", "porn",
        "pornography", "nsfw", "softcore", "hardcore", "smut", "nudity",
        "18+", "r18", "r-18", "sex", "yaoi", "yuri", "harem", "doujinshi"
    )

    private val blockedTextRegex = Regex(
        pattern = """(?<![a-z0-9])(hentai|ecchi|erotic|erotica|eroticism|eroge|porn|porno|pornography|xxx|nsfw|softcore|hardcore|uncensored|nudity|nude|naked|stripper|striptease|strip club|playboy|penthouse|onlyfans|brazzers|xvideos|pornhub|jav|av idol|smut|fetish|bdsm|orgasm|orgy|brothel|prostitute|escort|seduction|seductive|kamasutra|kama sutra|sex|sexual|sexually|sexy|sensual|steamy|18\+|r18|r-18|nc-17|nc17|adult only|adults only|uncensored 18|adult film|adult anime|adult series|pink film|roman porno|gravure|ahegao|futanari|netorare|bakunyuu|oppai|paizuri|lolicon|shotacon|yaoi|yuri|doujinshi|ullu|altbalaji|kooku|mastram|gandii baat|gandi baat|charmsukh|palang tod|boku no pico|bible black|redo of healer|interspecies reviewers|high school dxd|overflow|prison school|shimoneta|harem in the labyrinth|testament of sister new devil|valkyrie drive|seikon no qwaser|kiss x sis|yosuga no sora|peter grill|sekirei|to love-ru|to love ru|monster musume|hybrid x heart|masou gakuen|queen's blade|queens blade|chained soldier|mato seihei|gushing over magical girls|mahou shoujo ni akogarete|world's end harem|shuumatsu no harem|365 days|fifty shades|nymphomaniac|emmanuelle|caligula|showgirls|blue is the warmest)(?![a-z0-9])""",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    fun isNsfwText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return blockedTextRegex.containsMatchIn(text)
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

        if (isNsfwText(item.title) ||
            isNsfwText(item.description) ||
            isNsfwText(item.cornerBadge) ||
            isNsfwText(item.tags)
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
