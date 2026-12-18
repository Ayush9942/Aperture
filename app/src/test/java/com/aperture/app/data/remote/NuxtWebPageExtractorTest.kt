package com.aperture.app.data.remote

import com.aperture.app.domain.model.MediaCategory
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class NuxtWebPageExtractorTest {

    @Test
    fun `extractSubjectsFromNuxt resolves dehydrated array references`() {
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }

        val html = """
            <html><body>
            <script type="application/json" id="__NUXT_DATA__">[
              {"data": 1},
              {
                "subjectId": 2,
                "detailPath": 3,
                "title": 4,
                "subjectType": 5,
                "cover": 6,
                "stills": 8,
                "releaseDate": 10,
                "imdbRatingValue": 11,
                "contentRating": 12,
                "genre": 13,
                "corner": 14,
                "description": 15
              },
              "987654",
              "solo-leveling-slug",
              "Solo Leveling",
              10,
              {"url": 7},
              "//cdn.example.com/poster.jpg",
              {"url": 9},
              "https://cdn.example.com/backdrop.jpg",
              "2024-01-07",
              "8.6",
              "TV-14",
              "Action,Animation,Fantasy",
              "HD",
              "Hunters battle monsters in dungeons."
            ]</script>
            </body></html>
        """.trimIndent()

        val items = NuxtWebPageExtractor.extractSubjectsFromNuxt(html, json)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("987654", item.id)
        assertEquals("solo-leveling-slug", item.detailPath)
        assertEquals("Solo Leveling", item.title)
        assertEquals(MediaCategory.ANIME, item.category)
        assertEquals("https://cdn.example.com/poster.jpg", item.posterUrl)
        assertEquals("https://cdn.example.com/backdrop.jpg", item.backdropUrl)
        assertEquals("2024", item.releaseYear)
        assertEquals("8.6", item.rating)
        assertEquals(listOf("Action", "Animation", "Fantasy"), item.genres)
    }
}
