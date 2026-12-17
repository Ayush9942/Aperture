package com.aperture.app.data.provider

import com.aperture.app.data.local.ProviderDao
import com.aperture.app.data.local.ProviderEntity
import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.data.remote.MediaHttpClient
import com.aperture.app.data.remote.model.H5CaptionDataModel
import com.aperture.app.domain.model.ProviderResolutionResult
import com.aperture.app.domain.model.SkipSegment
import com.aperture.app.domain.model.SkipSegmentType
import com.aperture.app.domain.model.StreamSource
import com.aperture.app.domain.model.SubtitleTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

interface PlaybackProvider {
    val id: String
    val name: String
    suspend fun resolveStreams(
        subjectId: String,
        detailPath: String,
        season: Int,
        episode: Int,
        title: String,
    ): ProviderResolutionResult
}

class BuiltInMediaProvider(
    override val id: String,
    override val name: String,
    private val httpClient: MediaHttpClient,
) : PlaybackProvider {

    override suspend fun resolveStreams(
        subjectId: String,
        detailPath: String,
        season: Int,
        episode: Int,
        title: String,
    ): ProviderResolutionResult = runCatching {
        val streams = mutableListOf<StreamSource>()
        val subtitles = mutableListOf<SubtitleTrack>()

        val slug = detailPath.ifBlank { subjectId }
        val se = if (season > 0) season else 0
        val ep = if (episode > 0) episode else 0

        var playResult = runCatching {
            httpClient.resolvePlay(subjectId, slug, se, ep)
        }.getOrNull()

        // Fallback to movie se=0, ep=0 if episode query returned no resource
        if ((playResult == null || !playResult.data.hasResource) && (se != 0 || ep != 0)) {
            val fallback = runCatching {
                httpClient.resolvePlay(subjectId, slug, 0, 0)
            }.getOrNull()
            if (fallback != null && fallback.data.hasResource) {
                playResult = fallback
            }
        }

        val data = playResult?.data
        val referer = playResult?.referer.orEmpty()
        val streamHeaders = buildMap {
            put("User-Agent", MediaApiConfig.USER_AGENT)
            if (referer.isNotBlank()) put("Referer", referer)
        }

        if (data != null) {
            val allPlayStreams = data.streams + data.hls + data.dash
            allPlayStreams.filter { it.url.isNotBlank() }.forEach { s ->
                val normalizedUrl = if (s.url.startsWith("//")) "https:${s.url}" else s.url
                val resInt = s.resolutions.filter { it.isDigit() }.toIntOrNull() ?: 720
                streams.add(
                    StreamSource(
                        id = "${id}_${s.id}_${resInt}",
                        url = normalizedUrl,
                        qualityLabel = if (resInt > 0) "${resInt}p" else s.resolutions.ifBlank { "Auto" },
                        resolution = resInt,
                        format = s.format.ifBlank {
                            when {
                                normalizedUrl.contains(".m3u8") -> "HLS"
                                normalizedUrl.contains(".mpd") -> "DASH"
                                else -> "MP4"
                            }
                        },
                        sizeBytes = s.size.toLongOrNull() ?: 0L,
                        codec = s.codecName,
                        providerId = id,
                        providerName = name,
                        headers = streamHeaders,
                    )
                )
            }
        }

        val firstCaptionSource = data?.streams?.firstOrNull { it.id.isNotBlank() }
            ?: data?.dash?.firstOrNull { it.id.isNotBlank() }
            ?: data?.hls?.firstOrNull { it.id.isNotBlank() }
        val firstStreamId = firstCaptionSource?.id
        val firstStreamFormat = when {
            firstCaptionSource == null -> "MP4"
            firstCaptionSource.format.isNotBlank() -> firstCaptionSource.format
            data?.dash?.contains(firstCaptionSource) == true -> "DASH"
            data?.hls?.contains(firstCaptionSource) == true -> "HLS"
            else -> "MP4"
        }

        if (!firstStreamId.isNullOrBlank()) {
            val captionsData = runCatching {
                httpClient.get(
                    path = MediaApiConfig.CAPTION_PATH,
                    params = mapOf(
                        "format" to firstStreamFormat,
                        "id" to firstStreamId,
                        "subjectId" to subjectId,
                        "detailPath" to slug,
                    ),
                    serializer = H5CaptionDataModel.serializer(),
                    useCache = true,
                )
            }.getOrNull() ?: runCatching {
                httpClient.get(
                    path = MediaApiConfig.CAPTION_PATH,
                    params = mapOf(
                        "id" to firstStreamId,
                        "subjectId" to subjectId,
                        "detailPath" to slug,
                    ),
                    serializer = H5CaptionDataModel.serializer(),
                    useCache = true,
                )
            }.getOrNull()

            captionsData?.captions?.forEach { cap ->
                if (cap.url.isNotBlank()) {
                    val normalizedSubUrl = if (cap.url.startsWith("//")) "https:${cap.url}" else cap.url
                    subtitles.add(
                        SubtitleTrack(
                            id = cap.id,
                            languageCode = cap.lan,
                            languageName = cap.lanName.ifBlank { cap.lan.uppercase() },
                            url = normalizedSubUrl,
                            delayMs = cap.delay,
                        )
                    )
                }
            }
        }

        val dedupedStreams = streams
            .distinctBy { it.url }
            .sortedByDescending { it.resolution }

        val parsedSkipSegments = data?.skipSegments.orEmpty().mapNotNull { seg ->
            parseSkipSegment(seg.type, seg.startMs, seg.endMs, seg.startSec, seg.endSec, seg.label)
        }

        ProviderResolutionResult(
            providerId = id,
            providerName = name,
            streams = dedupedStreams,
            subtitles = subtitles.distinctBy { it.url },
            skipSegments = parsedSkipSegments,
            error = if (dedupedStreams.isEmpty()) "No playable streams returned" else null,
        )
    }.getOrElse { err ->
        ProviderResolutionResult(
            providerId = id,
            providerName = name,
            streams = emptyList(),
            subtitles = emptyList(),
            error = err.message ?: "Provider error",
        )
    }
}

@Serializable
private data class CustomProviderResponse(
    val streams: List<CustomStreamEntry> = emptyList(),
    val subtitles: List<CustomSubtitleEntry> = emptyList(),
    val skipSegments: List<CustomSkipEntry> = emptyList(),
)

@Serializable
private data class CustomSkipEntry(
    val type: String = "",
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val startSec: Double = 0.0,
    val endSec: Double = 0.0,
    val label: String = "",
)

@Serializable
private data class CustomStreamEntry(
    val url: String = "",
    val quality: String = "Auto",
    val resolution: Int = 720,
    val format: String = "MP4",
)

@Serializable
private data class CustomSubtitleEntry(
    val url: String = "",
    val language: String = "en",
    val label: String = "English",
)

private fun parseSkipSegment(
    rawType: String,
    startMs: Long,
    endMs: Long,
    startSec: Double,
    endSec: Double,
    label: String,
): SkipSegment? {
    val resolvedStart = if (startMs > 0L) startMs else (startSec * 1000.0).toLong()
    val resolvedEnd = if (endMs > 0L) endMs else (endSec * 1000.0).toLong()
    if (resolvedEnd <= resolvedStart || resolvedEnd <= 0L) return null
    val segType = when (rawType.trim().lowercase()) {
        "intro", "op", "opening" -> SkipSegmentType.INTRO
        "recap" -> SkipSegmentType.RECAP
        "outro", "ed", "ending" -> SkipSegmentType.OUTRO
        "credits" -> SkipSegmentType.CREDITS
        else -> return null
    }
    return SkipSegment(
        type = segType,
        startMs = resolvedStart.coerceAtLeast(0L),
        endMs = resolvedEnd,
        label = label.ifBlank { segType.defaultLabel },
    )
}

class CustomJsonProvider(
    override val id: String,
    override val name: String,
    private val templateUrl: String,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) : PlaybackProvider {

    override suspend fun resolveStreams(
        subjectId: String,
        detailPath: String,
        season: Int,
        episode: Int,
        title: String,
    ): ProviderResolutionResult = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedUrl = templateUrl
                .replace("{id}", subjectId)
                .replace("{subjectId}", subjectId)
                .replace("{slug}", detailPath)
                .replace("{season}", season.toString())
                .replace("{episode}", episode.toString())
                .replace("{title}", java.net.URLEncoder.encode(title, "UTF-8"))

            val req = Request.Builder().url(resolvedUrl).get().build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ProviderResolutionResult(
                        providerId = id,
                        providerName = name,
                        streams = emptyList(),
                        subtitles = emptyList(),
                        error = "HTTP ${resp.code}",
                    )
                }
                val body = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString(CustomProviderResponse.serializer(), body)
                val streams = parsed.streams.filter { it.url.isNotBlank() }.mapIndexed { idx, entry ->
                    StreamSource(
                        id = "${id}_custom_$idx",
                        url = entry.url,
                        qualityLabel = entry.quality,
                        resolution = entry.resolution,
                        format = entry.format,
                        providerId = id,
                        providerName = name,
                    )
                }
                val subs = parsed.subtitles.filter { it.url.isNotBlank() }.mapIndexed { idx, sub ->
                    SubtitleTrack(
                        id = "${id}_sub_$idx",
                        languageCode = sub.language,
                        languageName = sub.label,
                        url = sub.url,
                    )
                }
                val skipSegs = parsed.skipSegments.mapNotNull { seg ->
                    parseSkipSegment(seg.type, seg.startMs, seg.endMs, seg.startSec, seg.endSec, seg.label)
                }
                ProviderResolutionResult(
                    providerId = id,
                    providerName = name,
                    streams = streams,
                    subtitles = subs,
                    skipSegments = skipSegs,
                )
            }
        }.getOrElse { err ->
            ProviderResolutionResult(
                providerId = id,
                providerName = name,
                streams = emptyList(),
                subtitles = emptyList(),
                error = err.message ?: "Custom provider error",
            )
        }
    }
}

@Singleton
class PlaybackProviderManager @Inject constructor(
    private val providerDao: ProviderDao,
    private val httpClient: MediaHttpClient,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    fun observeProviders(): Flow<List<ProviderEntity>> = providerDao.observeProviders()

    suspend fun ensureDefaultProviders() {
        if (providerDao.count() == 0) {
            providerDao.upsert(
                ProviderEntity(
                    id = "builtin_primary",
                    name = "Aperture Primary",
                    baseUrl = MediaApiConfig.HOST_POOL.first(),
                    type = "BUILTIN_PRIMARY",
                    isEnabled = true,
                    priority = 0,
                )
            )
        }
    }

    suspend fun addProvider(name: String, baseUrl: String, type: String) {
        val cleanId = "custom_${System.currentTimeMillis()}"
        providerDao.upsert(
            ProviderEntity(
                id = cleanId,
                name = name.trim(),
                baseUrl = baseUrl.trim(),
                type = type,
                isEnabled = true,
                priority = 10,
            )
        )
    }

    suspend fun setProviderEnabled(id: String, enabled: Boolean) {
        providerDao.setEnabled(id, enabled)
    }

    suspend fun removeProvider(id: String) {
        if (id == "builtin_primary") return
        providerDao.delete(id)
    }

    suspend fun resolveAll(
        subjectId: String,
        detailPath: String,
        season: Int,
        episode: Int,
        title: String,
    ): List<ProviderResolutionResult> = coroutineScope {
        ensureDefaultProviders()
        val enabled = providerDao.getEnabledProviders()
        enabled.map { entity ->
            async {
                val provider: PlaybackProvider = when (entity.type) {
                    "BUILTIN_PRIMARY", "CUSTOM_HOST" -> BuiltInMediaProvider(
                        id = entity.id,
                        name = entity.name,
                        httpClient = httpClient,
                    )
                    else -> CustomJsonProvider(
                        id = entity.id,
                        name = entity.name,
                        templateUrl = entity.baseUrl,
                        okHttpClient = okHttpClient,
                        json = json,
                    )
                }
                provider.resolveStreams(subjectId, detailPath, season, episode, title)
            }
        }.awaitAll()
    }
}
