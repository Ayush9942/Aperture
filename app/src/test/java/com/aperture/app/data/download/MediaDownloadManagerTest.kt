package com.aperture.app.data.download

import com.aperture.app.domain.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaDownloadManagerTest {

    private fun stream(url: String, format: String) = StreamSource(
        id = "1",
        url = url,
        qualityLabel = "1080p",
        resolution = 1080,
        format = format,
        providerId = "builtin",
        providerName = "Built-in",
    )

    @Test
    fun isDirectDownloadable_acceptsMp4AndRejectsHlsDash() {
        assertTrue(MediaDownloadManager.isDirectDownloadable(stream("https://cdn.example.com/v.mp4?sig=1", "MP4")))
        assertTrue(MediaDownloadManager.isDirectDownloadable(stream("https://cdn.example.com/v.mkv", "MKV")))
        assertFalse(MediaDownloadManager.isDirectDownloadable(stream("https://cdn.example.com/master.m3u8", "HLS")))
        assertFalse(MediaDownloadManager.isDirectDownloadable(stream("https://cdn.example.com/manifest.mpd", "DASH")))
        assertFalse(MediaDownloadManager.isDirectDownloadable(stream("https://cdn.example.com/playlist.m3u8?token=x", "MP4")))
        assertFalse(MediaDownloadManager.isDirectDownloadable(stream("ftp://cdn.example.com/v.mp4", "MP4")))
    }

    @Test
    fun sanitizeSegment_stripsTraversalAndUnsafeChars() {
        assertEquals("Spider-Man Across", MediaDownloadManager.sanitizeSegment("../Spider-Man: Across*?", "Video"))
        assertEquals("Video", MediaDownloadManager.sanitizeSegment("...///", "Video"))
    }

    @Test
    fun buildVideoFileName_includesEpisodeAndQuality() {
        val seriesFile = MediaDownloadManager.buildVideoFileName(
            title = "Attack on Titan",
            season = 1,
            episode = 3,
            qualityLabel = "1080p",
            format = "MP4",
            url = "https://cdn.example.com/ep3.mp4?a=1",
        )
        assertEquals("Attack_on_Titan_S01E03_1080p.mp4", seriesFile)

        val movieFile = MediaDownloadManager.buildVideoFileName(
            title = "Dune: Part Two",
            season = 0,
            episode = 0,
            qualityLabel = "720p",
            format = "MKV",
            url = "https://cdn.example.com/dune",
        )
        assertEquals("Dune_Part_Two_720p.mkv", movieFile)
    }

    @Test
    fun subtitleExtensionAndMimeType_matchExpectedFormats() {
        assertEquals(".vtt", MediaDownloadManager.buildSubtitleExtension("https://cdn.example.com/en.vtt?x=1"))
        assertEquals(".ass", MediaDownloadManager.buildSubtitleExtension("https://cdn.example.com/en.ass"))
        assertEquals(".srt", MediaDownloadManager.buildSubtitleExtension("https://cdn.example.com/en.srt"))
        assertEquals("video/mp4", MediaDownloadManager.guessMimeType("movie.mp4"))
        assertEquals("video/x-matroska", MediaDownloadManager.guessMimeType("movie.mkv"))
    }

    @Test
    fun formatBytes_formatsReadableSizes() {
        assertEquals("", MediaDownloadManager.formatBytes(0L))
        assertEquals("512 B", MediaDownloadManager.formatBytes(512L))
        assertEquals("1.5 MB", MediaDownloadManager.formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("2.00 GB", MediaDownloadManager.formatBytes(2L * 1024L * 1024L * 1024L))
    }
}
