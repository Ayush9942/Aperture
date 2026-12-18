package com.aperture.app.domain

import com.aperture.app.domain.model.CastMember
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.MediaItem
import com.aperture.app.domain.model.deduplicatedByName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CastAndSafetyTest {

    @Test
    fun deduplicatedByName_mergesDuplicateCastIgnoringCaseAndWhitespace() {
        val raw = listOf(
            CastMember(id = "1", name = "John  Doe", character = "", avatarUrl = null),
            CastMember(id = "2", name = "john doe", character = "Lead Hero", avatarUrl = "https://img/john.jpg"),
            CastMember(id = "3", name = "Jane Smith", character = "Pilot", avatarUrl = "https://img/jane.jpg"),
            CastMember(id = "4", name = "Jane Smith ", character = "Duplicate Role", avatarUrl = null),
            CastMember(id = "5", name = "   ", character = "Empty", avatarUrl = null),
        )

        val unique = raw.deduplicatedByName()
        assertEquals(2, unique.size)
        assertEquals("John Doe", unique[0].name)
        assertEquals("Lead Hero", unique[0].character)
        assertEquals("https://img/john.jpg", unique[0].avatarUrl)
        assertEquals("Jane Smith", unique[1].name)
        assertEquals("Pilot", unique[1].character)
        assertEquals("https://img/jane.jpg", unique[1].avatarUrl)
    }

    @Test
    fun contentSafetyFilter_blocksUnsafeSlugAndMetadata() {
        val unsafeBySlug = MediaItem(
            id = "99",
            title = "Late Night Show",
            detailPath = "uncensored-erotic-series-12345",
            posterUrl = "https://img/x.jpg",
        )
        assertFalse(ContentSafetyFilter.isSafe(unsafeBySlug))
        assertFalse(ContentSafetyFilter.isSafeMetadata("Late Night Show", "uncensored-erotic-series-12345"))
        assertFalse(ContentSafetyFilter.isSafeMetadata("Normal Title", contentRating = "R18+"))
        assertTrue(ContentSafetyFilter.isBlockedError("Playback blocked: NSFW / 18+ content is turned off in Settings."))
    }

    @Test
    fun contentSafetyFilter_allowsRegularTitles() {
        val safeItem = MediaItem(
            id = "10",
            title = "Interstellar",
            detailPath = "interstellar-2014-54321",
            posterUrl = "https://img/interstellar.jpg",
            genres = listOf("Sci-Fi", "Drama"),
            contentRating = "PG-13",
        )
        assertTrue(ContentSafetyFilter.isSafe(safeItem))
        assertTrue(ContentSafetyFilter.isSafeMetadata("Breaking Bad", "breaking-bad-12345", contentRating = "TV-MA"))
    }
}
