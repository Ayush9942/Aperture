package com.aperture.app.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleParserTest {

    @Test
    fun `parses srt cues and finds active text accurately`() {
        val srt = """
            1
            00:00:01,500 --> 00:00:04,000
            <i>Hello</i> world!

            2
            00:00:05,000 --> 00:00:08,250
            Second line
            with break
        """.trimIndent()

        val cues = SubtitleParser.parse(srt)
        assertEquals(2, cues.size)
        assertEquals("Hello world!", cues[0].text)
        assertEquals(1500L, cues[0].startMs)
        assertEquals(4000L, cues[0].endMs)

        assertEquals("", SubtitleParser.findActiveText(cues, 1000L))
        assertEquals("Hello world!", SubtitleParser.findActiveText(cues, 2000L))
        assertEquals("", SubtitleParser.findActiveText(cues, 4500L))
        assertEquals("Second line\nwith break", SubtitleParser.findActiveText(cues, 6000L))
    }

    @Test
    fun `parses webvtt cues with short timestamps`() {
        val vtt = """
            WEBVTT

            NOTE comment block

            00:10.200 --> 00:14.800 align:center
            Opening line
        """.trimIndent()

        val cues = SubtitleParser.parse(vtt)
        assertEquals(1, cues.size)
        assertEquals(10200L, cues[0].startMs)
        assertEquals(14800L, cues[0].endMs)
        assertEquals("Opening line", SubtitleParser.findActiveText(cues, 12000L))
    }
}
