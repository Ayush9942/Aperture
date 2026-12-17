package com.aperture.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaCryptoTest {

    @Test
    fun `generateXClientToken formats timestamp and reversed md5`() {
        val ts = 1700000000000L
        val token = MediaCrypto.generateXClientToken(ts)
        val parts = token.split(",")
        assertEquals(2, parts.size)
        assertEquals("1700000000000", parts[0])
        assertEquals(32, parts[1].length)
    }

    @Test
    fun `buildCanonicalString sorts query parameters`() {
        val canonical = MediaCrypto.buildCanonicalString(
            method = "GET",
            accept = "application/json",
            contentType = "application/json",
            url = "https://example.com/path?z=1&a=2",
            body = null,
            timestampMs = 1700000000000L,
        )
        assertTrue(canonical.endsWith("/path?a=2&z=1"))
    }
}
