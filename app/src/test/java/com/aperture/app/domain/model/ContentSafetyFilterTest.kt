package com.aperture.app.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentSafetyFilterTest {

    private fun item(
        title: String,
        genres: List<String> = emptyList(),
        description: String = "",
        cornerBadge: String = "",
        contentRating: String = "",
        restrictLevel: String = "",
        tags: String = "",
    ) = MediaItem(
        id = title.lowercase().replace(" ", "_"),
        title = title,
        posterUrl = "https://example.com/poster.jpg",
        genres = genres,
        description = description,
        cornerBadge = cornerBadge,
        contentRating = contentRating,
        restrictLevel = restrictLevel,
        tags = tags,
    )

    @Test
    fun `allows mainstream movies series and anime`() {
        assertTrue(ContentSafetyFilter.isSafe(item("Solo Leveling", genres = listOf("Action", "Animation", "Fantasy"))))
        assertTrue(ContentSafetyFilter.isSafe(item("Attack on Titan", genres = listOf("Action", "Animation"))))
        assertTrue(ContentSafetyFilter.isSafe(item("Dune: Part Two", genres = listOf("Sci-Fi", "Adventure"), contentRating = "PG-13")))
        assertTrue(ContentSafetyFilter.isSafe(item("Breaking Bad", genres = listOf("Crime", "Drama"), contentRating = "TV-MA")))
        assertTrue(ContentSafetyFilter.isSafe(item("Interstellar", genres = listOf("Sci-Fi", "Drama"))))
        assertTrue(ContentSafetyFilter.isSafe(item("The Essex Serpent", genres = listOf("Drama", "Mystery"))))
        assertTrue(ContentSafetyFilter.isSafe(item("Sussex Chronicles", description = "A historical drama set in Sussex.")))
    }

    @Test
    fun `blocks nsfw genres ratings restrict levels tags and titles across movies series and anime`() {
        assertFalse(ContentSafetyFilter.isSafe(item("Some Anime", genres = listOf("Ecchi", "Comedy"))))
        assertFalse(ContentSafetyFilter.isSafe(item("Some OVA", genres = listOf("Hentai"))))
        assertFalse(ContentSafetyFilter.isSafe(item("Late Night Film", genres = listOf("Erotic", "Drama"))))
        assertFalse(ContentSafetyFilter.isSafe(item("Unrated Special", contentRating = "NC-17")))
        assertFalse(ContentSafetyFilter.isSafe(item("Restricted Film", restrictLevel = "HIGH")))
        assertFalse(ContentSafetyFilter.isSafe(item("Adult Film", restrictLevel = "ADULT")))
        assertFalse(ContentSafetyFilter.isSafe(item("Tagged Release", tags = "action, nsfw, fantasy")))
        assertFalse(ContentSafetyFilter.isSafe(item("Adult Release", cornerBadge = "18+")))
        assertFalse(ContentSafetyFilter.isSafe(item("High School DxD", genres = listOf("Action", "Fantasy"))))
        assertFalse(ContentSafetyFilter.isSafe(item("Redo of Healer", genres = listOf("Fantasy"))))
        assertFalse(ContentSafetyFilter.isSafe(item("365 Days", genres = listOf("Drama"))))
        assertFalse(ContentSafetyFilter.isSafe(item("Unknown Show", description = "Explicit nudity and softcore adult scenes.")))
    }

    @Test
    fun `blocks nsfw search terms and details`() {
        assertTrue(ContentSafetyFilter.isNsfwText("hentai"))
        assertTrue(ContentSafetyFilter.isNsfwText("best ecchi anime"))
        assertTrue(ContentSafetyFilter.isNsfwText("18+ web series"))
        assertFalse(ContentSafetyFilter.isNsfwText("Solo Leveling"))
        assertFalse(ContentSafetyFilter.isNsfwText("Spider-Man: Across the Spider-Verse"))

        val unsafeDetail = MediaDetail(
            item = item("Harmless Title"),
            contentRating = "R-18",
        )
        assertFalse(ContentSafetyFilter.isSafe(unsafeDetail))
    }
}
