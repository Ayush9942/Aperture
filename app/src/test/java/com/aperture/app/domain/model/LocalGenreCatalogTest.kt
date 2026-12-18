package com.aperture.app.domain.model

import com.aperture.app.data.remote.MediaApiConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalGenreCatalogTest {

    private fun sample(
        title: String,
        genres: List<String> = emptyList(),
        category: MediaCategory = MediaCategory.MOVIE,
        country: String = "",
    ) = MediaItem(
        id = title.lowercase().replace(" ", "_"),
        title = title,
        posterUrl = "https://example.com/poster.jpg",
        genres = genres,
        category = category,
        country = country,
    )

    @Test
    fun `matches regional genres anime subgenres and standard genres locally`() {
        val ramayana = sample("Ramayana [Hindi]", genres = listOf("Action", "Drama"), country = "India")
        val signal = sample("Signal", genres = listOf("Crime", "Mystery"), category = MediaCategory.TV_SERIES, country = "Korea")
        val naruto = sample("Naruto", genres = listOf("Animation", "Action", "Adventure"), category = MediaCategory.ANIME)

        assertTrue(LocalGenreCatalog.matches(ramayana, "Bollywood"))
        assertTrue(LocalGenreCatalog.matches(ramayana, "Action"))
        assertTrue(LocalGenreCatalog.matches(signal, "K-Drama"))
        assertTrue(LocalGenreCatalog.matches(naruto, "Shonen"))
        assertTrue(LocalGenreCatalog.matches(naruto, "Anime"))
        assertFalse(LocalGenreCatalog.matches(ramayana, "K-Drama"))
    }

    @Test
    fun `filterChipsForTab includes coded regional and standard genres`() {
        val homeChips = LocalGenreCatalog.filterChipsForTab(MediaApiConfig.TabId.ALL)
        assertTrue("Bollywood" in homeChips)
        assertTrue("South Indian" in homeChips)
        assertTrue("K-Drama" in homeChips)
        assertTrue("Sci-Fi" in homeChips)
    }
}
