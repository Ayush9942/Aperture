package com.aperture.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaApiConfigTest {

    @Test
    fun `host pool is non-empty and api base uses https`() {
        assertTrue(MediaApiConfig.HOST_POOL.isNotEmpty())
        assertTrue(MediaApiConfig.API_BASE.startsWith("https://"))
        assertTrue(MediaApiConfig.API_BASES.isNotEmpty())
        assertTrue(MediaApiConfig.API_BASES.all { it.startsWith("https://") })
        assertTrue(MediaApiConfig.PLAYER_DOMAIN_FALLBACK.startsWith("https://"))
        assertEquals(0, MediaApiConfig.TabId.ALL.value)
        assertEquals(2, MediaApiConfig.TabId.MOVIE.value)
        assertEquals(5, MediaApiConfig.TabId.TV_SERIES.value)
        assertEquals(8, MediaApiConfig.TabId.ANIME.value)
    }
}
