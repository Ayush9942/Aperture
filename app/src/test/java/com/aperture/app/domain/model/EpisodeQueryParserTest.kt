package com.aperture.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeQueryParserTest {

    @Test
    fun `matches exact episode first and filters matching numbers in long anime`() {
        val result = EpisodeQueryParser.filterEpisodes(
            query = "21",
            availableSeasons = listOf(1),
            currentSeason = 1,
            totalEpisodes = 220,
        )
        assertNull(result.targetSeason)
        assertEquals(21, result.exactEpisode)
        assertEquals(21, result.filteredEpisodes.first())
        assertEquals(true, 121 in result.filteredEpisodes)
        assertEquals(true, 218 in result.filteredEpisodes)
        assertEquals(false, 15 in result.filteredEpisodes)
    }

    @Test
    fun `parses season and episode prefixes like ep 145 and s2e5`() {
        val epPrefix = EpisodeQueryParser.filterEpisodes(
            query = "ep 145",
            availableSeasons = listOf(1),
            currentSeason = 1,
            totalEpisodes = 220,
        )
        assertEquals(145, epPrefix.exactEpisode)
        assertEquals(listOf(145), epPrefix.filteredEpisodes)

        val seQuery = EpisodeQueryParser.filterEpisodes(
            query = "s2e5",
            availableSeasons = listOf(1, 2, 3),
            currentSeason = 1,
            totalEpisodes = 24,
        )
        assertEquals(2, seQuery.targetSeason)
        assertEquals(5, seQuery.exactEpisode)
        assertEquals(listOf(5, 15), seQuery.filteredEpisodes)
    }
}
