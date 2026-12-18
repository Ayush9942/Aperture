package com.aperture.app.domain.model

import kotlin.math.abs

data class LanguageOption(
    val code: String,
    val label: String,
    val aliases: List<String>,
)

object PlaybackPreferenceResolver {

    val qualityOptions: List<String> = listOf("Auto", "2160p", "1080p", "720p", "480p", "360p")

    val audioLanguageOptions: List<LanguageOption> = listOf(
        LanguageOption("auto", "Auto (Original)", listOf("auto", "original", "default")),
        LanguageOption("en", "English", listOf("en", "eng", "english")),
        LanguageOption("hi", "Hindi", listOf("hi", "hin", "hindi")),
        LanguageOption("ja", "Japanese", listOf("ja", "jp", "jpn", "japanese")),
        LanguageOption("ko", "Korean", listOf("ko", "kor", "korean")),
        LanguageOption("ta", "Tamil", listOf("ta", "tam", "tamil")),
        LanguageOption("te", "Telugu", listOf("te", "tel", "telugu")),
        LanguageOption("bn", "Bengali", listOf("bn", "ben", "bengali")),
        LanguageOption("es", "Spanish", listOf("es", "spa", "spanish", "espanol")),
        LanguageOption("zh", "Chinese", listOf("zh", "chi", "zho", "chinese", "mandarin")),
        LanguageOption("fr", "French", listOf("fr", "fra", "fre", "french")),
    )

    val subtitleLanguageOptions: List<LanguageOption> = listOf(
        LanguageOption("en", "English", listOf("en", "eng", "english")),
        LanguageOption("hi", "Hindi", listOf("hi", "hin", "hindi")),
        LanguageOption("ja", "Japanese", listOf("ja", "jp", "jpn", "japanese")),
        LanguageOption("ko", "Korean", listOf("ko", "kor", "korean")),
        LanguageOption("es", "Spanish", listOf("es", "spa", "spanish", "espanol")),
        LanguageOption("fr", "French", listOf("fr", "fra", "fre", "french")),
        LanguageOption("de", "German", listOf("de", "deu", "ger", "german")),
        LanguageOption("ar", "Arabic", listOf("ar", "ara", "arabic")),
        LanguageOption("id", "Indonesian", listOf("id", "ind", "indonesian")),
        LanguageOption("pt", "Portuguese", listOf("pt", "por", "portuguese")),
    )

    fun displayNameForAudio(codeOrName: String): String =
        findOption(codeOrName, audioLanguageOptions)?.label ?: codeOrName.uppercase()

    fun displayNameForSubtitle(codeOrName: String): String =
        findOption(codeOrName, subtitleLanguageOptions)?.label ?: codeOrName.uppercase()

    fun selectPreferredStreamIndex(
        streams: List<StreamSource>,
        preferredQuality: String,
    ): Int {
        if (streams.isEmpty()) return 0
        val normalized = preferredQuality.trim()
        if (normalized.isEmpty() || normalized.equals("Auto", ignoreCase = true)) {
            val adaptiveIdx = streams.indexOfFirst {
                it.format.equals("HLS", ignoreCase = true) ||
                    it.format.equals("DASH", ignoreCase = true) ||
                    it.url.contains(".m3u8", ignoreCase = true) ||
                    it.url.contains(".mpd", ignoreCase = true)
            }
            return if (adaptiveIdx >= 0) adaptiveIdx else 0
        }

        val targetRes = normalized.filter { it.isDigit() }.toIntOrNull() ?: return 0

        val exactIdx = streams.indexOfFirst { it.resolution == targetRes }
        if (exactIdx >= 0) return exactIdx

        // Closest resolution, preferring highest available <= targetRes on ties
        var bestIdx = 0
        var bestDistance = Int.MAX_VALUE
        streams.forEachIndexed { idx, stream ->
            val res = stream.resolution
            if (res <= 0) return@forEachIndexed
            val dist = abs(res - targetRes)
            val currentBestRes = streams[bestIdx].resolution
            val betterTie = dist == bestDistance &&
                ((res <= targetRes && currentBestRes > targetRes) ||
                    (res > currentBestRes && (res <= targetRes || currentBestRes > targetRes)))
            if (dist < bestDistance || betterTie) {
                bestDistance = dist
                bestIdx = idx
            }
        }
        return bestIdx
    }

    fun findPreferredDub(
        dubs: List<DubTrack>,
        preferredAudioLanguage: String,
    ): DubTrack? {
        if (dubs.isEmpty()) return null
        val pref = preferredAudioLanguage.trim().lowercase()
        if (pref.isEmpty() || pref == "auto") {
            return dubs.firstOrNull { it.isOriginal }
        }
        val option = findOption(pref, audioLanguageOptions)
        val tokens = option?.aliases ?: listOf(pref)
        return dubs.firstOrNull { dub ->
            matchesTokens(dub.languageCode, tokens) || matchesTokens(dub.languageName, tokens)
        }
    }

    fun selectPreferredSubtitleIndex(
        subtitles: List<SubtitleTrack>,
        enabled: Boolean,
        preferredSubtitleLanguage: String,
    ): Int {
        if (!enabled || subtitles.isEmpty()) return -1
        val pref = preferredSubtitleLanguage.trim().lowercase()
        if (pref.isNotEmpty()) {
            val option = findOption(pref, subtitleLanguageOptions)
            val tokens = option?.aliases ?: listOf(pref)
            val matched = subtitles.indexOfFirst { sub ->
                matchesTokens(sub.languageCode, tokens) || matchesTokens(sub.languageName, tokens)
            }
            if (matched >= 0) return matched
        }
        return 0
    }

    fun matchesLanguageLabel(
        candidateCodeOrLabel: String,
        preferredLanguage: String,
        isAudio: Boolean = true,
    ): Boolean {
        val pref = preferredLanguage.trim().lowercase()
        if (pref.isEmpty() || pref == "auto") return false
        val list = if (isAudio) audioLanguageOptions else subtitleLanguageOptions
        val option = findOption(pref, list)
        val tokens = option?.aliases ?: listOf(pref)
        return matchesTokens(candidateCodeOrLabel, tokens)
    }

    private fun findOption(raw: String, list: List<LanguageOption>): LanguageOption? {
        val lower = raw.trim().lowercase()
        if (lower.isEmpty()) return null
        return list.firstOrNull { opt ->
            opt.code == lower || opt.label.lowercase() == lower || opt.aliases.any { it == lower }
        }
    }

    private fun matchesTokens(rawValue: String, tokens: List<String>): Boolean {
        val clean = rawValue.trim().lowercase()
        if (clean.isEmpty()) return false
        val baseCode = clean.substringBefore('-').substringBefore('_')
        return tokens.any { tok ->
            clean == tok ||
                baseCode == tok ||
                (tok.length >= 3 && clean.contains(tok))
        }
    }
}
