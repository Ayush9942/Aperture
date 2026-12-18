package com.aperture.app.domain.model

data class EpisodeSearchMatch(
    val targetSeason: Int? = null,
    val exactEpisode: Int? = null,
    val filteredEpisodes: List<Int> = emptyList(),
)

object EpisodeQueryParser {

    private val seasonEpisodeRegex = Regex(
        """(?i)(?:s|season\s*)(\d{1,3})\s*[:x\s.-]*\s*(?:ep|episode|e)\s*#?(\d{1,4})|(\d{1,3})x(\d{1,4})"""
    )
    private val episodeOnlyRegex = Regex(
        """(?i)^(?:ep|episode|e|#)?\s*(\d{1,4})$"""
    )

    fun filterEpisodes(
        query: String,
        availableSeasons: List<Int>,
        currentSeason: Int,
        totalEpisodes: Int,
    ): EpisodeSearchMatch {
        val safeTotal = totalEpisodes.coerceAtLeast(1)
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return EpisodeSearchMatch(
                filteredEpisodes = (1..safeTotal).toList(),
            )
        }

        val seMatch = seasonEpisodeRegex.find(trimmed)
        if (seMatch != null) {
            val sStr = seMatch.groupValues[1].ifEmpty { seMatch.groupValues[3] }
            val eStr = seMatch.groupValues[2].ifEmpty { seMatch.groupValues[4] }
            val parsedSeason = sStr.toIntOrNull()
            val parsedEp = eStr.toIntOrNull()
            val validSeason = parsedSeason?.takeIf { it in availableSeasons }
            val exact = parsedEp?.takeIf { it in 1..safeTotal }
            val matches = if (parsedEp != null) {
                buildEpisodeList(parsedEp.toString(), safeTotal, exact)
            } else {
                (1..safeTotal).toList()
            }
            return EpisodeSearchMatch(
                targetSeason = validSeason,
                exactEpisode = exact,
                filteredEpisodes = matches,
            )
        }

        val epMatch = episodeOnlyRegex.find(trimmed)
        val digits = epMatch?.groupValues?.getOrNull(1) ?: trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) {
            return EpisodeSearchMatch(filteredEpisodes = emptyList())
        }

        val num = digits.toIntOrNull()
        val exact = num?.takeIf { it in 1..safeTotal }
        return EpisodeSearchMatch(
            targetSeason = null,
            exactEpisode = exact,
            filteredEpisodes = buildEpisodeList(digits, safeTotal, exact),
        )
    }

    private fun buildEpisodeList(digits: String, total: Int, exact: Int?): List<Int> {
        val substringMatches = (1..total).filter { ep ->
            ep.toString().contains(digits)
        }
        return if (exact != null && exact in substringMatches) {
            listOf(exact) + substringMatches.filter { it != exact }
        } else {
            substringMatches
        }
    }
}
