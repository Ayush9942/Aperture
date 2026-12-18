package com.aperture.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackPreferenceResolverTest {

    private fun stream(res: Int, format: String = "MP4") = StreamSource(
        id = "s_$res",
        url = "https://cdn.example.com/$res.$format",
        qualityLabel = "${res}p",
        resolution = res,
        format = format,
        providerId = "p1",
        providerName = "Primary",
    )

    @Test
    fun `selectPreferredStreamIndex matches exact quality or closest available`() {
        val streams = listOf(stream(1080), stream(720), stream(480), stream(360))

        assertEquals(1, PlaybackPreferenceResolver.selectPreferredStreamIndex(streams, "720p"))
        assertEquals(2, PlaybackPreferenceResolver.selectPreferredStreamIndex(streams, "480p"))
        assertEquals(0, PlaybackPreferenceResolver.selectPreferredStreamIndex(streams, "2160p"))
    }

    @Test
    fun `selectPreferredStreamIndex Auto prefers adaptive HLS or DASH first`() {
        val streams = listOf(stream(1080, "MP4"), stream(720, "HLS"))
        assertEquals(1, PlaybackPreferenceResolver.selectPreferredStreamIndex(streams, "Auto"))
    }

    @Test
    fun `findPreferredDub resolves matching language dub by code or name`() {
        val dubs = listOf(
            DubTrack("id_orig", "Original", "en", isOriginal = true),
            DubTrack("id_hi", "Hindi", "hi", isOriginal = false),
            DubTrack("id_ja", "Japanese", "ja", isOriginal = false),
        )

        val hindi = PlaybackPreferenceResolver.findPreferredDub(dubs, "hi")
        assertNotNull(hindi)
        assertEquals("id_hi", hindi?.subjectId)

        val missing = PlaybackPreferenceResolver.findPreferredDub(dubs, "es")
        assertNull(missing)
    }

    @Test
    fun `selectPreferredSubtitleIndex respects enabled toggle and language aliases`() {
        val subs = listOf(
            SubtitleTrack("1", "es", "Spanish", "https://cdn.example.com/es.srt"),
            SubtitleTrack("2", "hi", "Hindi", "https://cdn.example.com/hi.srt"),
            SubtitleTrack("3", "en", "English", "https://cdn.example.com/en.srt"),
        )

        assertEquals(-1, PlaybackPreferenceResolver.selectPreferredSubtitleIndex(subs, enabled = false, "en"))
        assertEquals(1, PlaybackPreferenceResolver.selectPreferredSubtitleIndex(subs, enabled = true, "hi"))
        assertEquals(2, PlaybackPreferenceResolver.selectPreferredSubtitleIndex(subs, enabled = true, "English"))
        assertEquals(0, PlaybackPreferenceResolver.selectPreferredSubtitleIndex(subs, enabled = true, "fr"))
    }
}
