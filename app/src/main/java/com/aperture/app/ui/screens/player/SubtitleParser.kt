package com.aperture.app.ui.screens.player

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

object SubtitleParser {

    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val ASS_TAG_REGEX = Regex("\\{[^}]*\\}")
    private val TIME_ARROW_REGEX = Regex("""(\d{1,2}:)?\d{1,2}:\d{2}[.,]\d{1,3}\s*-->\s*(\d{1,2}:)?\d{1,2}:\d{2}[.,]\d{1,3}""")

    fun isAssOrSsaUrl(url: String): Boolean {
        val clean = url.substringBefore('?').lowercase()
        return clean.endsWith(".ass") || clean.endsWith(".ssa")
    }

    fun parse(rawContent: String): List<SubtitleCue> {
        if (rawContent.isBlank()) return emptyList()
        val normalized = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val lines = normalized.lines()
        val cues = ArrayList<SubtitleCue>(lines.size / 4)

        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()

            // Skip WEBVTT header, NOTE, STYLE, REGION blocks
            if (line.isEmpty() ||
                line.startsWith("WEBVTT", ignoreCase = true) ||
                line.startsWith("NOTE") ||
                line.startsWith("STYLE") ||
                line.startsWith("REGION")
            ) {
                if (line.startsWith("NOTE") || line.startsWith("STYLE") || line.startsWith("REGION")) {
                    i++
                    while (i < lines.size && lines[i].isNotBlank()) i++
                }
                i++
                continue
            }

            val timeLine = if (TIME_ARROW_REGEX.containsMatchIn(line)) {
                line
            } else if (i + 1 < lines.size && TIME_ARROW_REGEX.containsMatchIn(lines[i + 1].trim())) {
                i++
                lines[i].trim()
            } else {
                i++
                continue
            }

            val parts = timeLine.split("-->")
            if (parts.size < 2) {
                i++
                continue
            }
            val startMs = parseTimestampMs(parts[0].trim())
            val endToken = parts[1].trim().substringBefore(' ').substringBefore('\t')
            val endMs = parseTimestampMs(endToken)

            i++
            val textLines = mutableListOf<String>()
            while (i < lines.size && lines[i].isNotBlank()) {
                val cleaned = cleanCueLine(lines[i])
                if (cleaned.isNotEmpty()) {
                    textLines.add(cleaned)
                }
                i++
            }

            if (startMs >= 0L && endMs > startMs && textLines.isNotEmpty()) {
                cues.add(
                    SubtitleCue(
                        startMs = startMs,
                        endMs = endMs,
                        text = textLines.joinToString("\n"),
                    )
                )
            }
            i++
        }

        return cues.sortedBy { it.startMs }
    }

    fun findActiveText(cues: List<SubtitleCue>, positionMs: Long): String {
        if (cues.isEmpty()) return ""
        // Binary search for first cue whose startMs > positionMs, then scan backwards slightly for overlaps
        var low = 0
        var high = cues.size - 1
        var candidate = cues.size
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (cues[mid].startMs > positionMs) {
                candidate = mid
                high = mid - 1
            } else {
                low = mid + 1
            }
        }
        val active = mutableListOf<String>()
        var idx = (candidate - 1).coerceAtLeast(0)
        // Walk backwards across overlapping cues (bounded lookback for safety)
        var lookback = 0
        while (idx >= 0 && lookback < 16) {
            val cue = cues[idx]
            if (positionMs in cue.startMs until cue.endMs) {
                active.add(0, cue.text)
            } else if (cue.endMs < positionMs - 10_000L) {
                break
            }
            idx--
            lookback++
        }
        return active.joinToString("\n")
    }

    private fun parseTimestampMs(raw: String): Long {
        val clean = raw.replace(',', '.').trim()
        val segments = clean.split(':')
        return try {
            when (segments.size) {
                3 -> {
                    val hrs = segments[0].toLong()
                    val mins = segments[1].toLong()
                    val secParts = segments[2].split('.')
                    val secs = secParts[0].toLong()
                    val ms = secParts.getOrNull(1)?.padEnd(3, '0')?.take(3)?.toLong() ?: 0L
                    (hrs * 3600L + mins * 60L + secs) * 1000L + ms
                }
                2 -> {
                    val mins = segments[0].toLong()
                    val secParts = segments[1].split('.')
                    val secs = secParts[0].toLong()
                    val ms = secParts.getOrNull(1)?.padEnd(3, '0')?.take(3)?.toLong() ?: 0L
                    (mins * 60L + secs) * 1000L + ms
                }
                else -> -1L
            }
        } catch (_: NumberFormatException) {
            -1L
        }
    }

    private fun cleanCueLine(line: String): String {
        return line
            .replace(ASS_TAG_REGEX, "")
            .replace(HTML_TAG_REGEX, "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&nbsp;", " ")
            .trim()
    }
}
