package com.aperture.app.data.provider

import com.aperture.app.data.local.ProviderDao
import com.aperture.app.data.local.ProviderEntity
import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.data.remote.MediaHttpClient
import com.aperture.app.data.remote.model.RootCaptionFileMetadata
import com.aperture.app.data.remote.model.RootDownloadableFilesDetailModel
import com.aperture.app.data.remote.model.RootPlayInfoModel
import com.aperture.app.domain.model.ProviderResolutionResult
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
        season: Int,
        episode: Int,
        title: String,
    ): ProviderResolutionResult
}

class BuiltInMediaProvider(
    override val id: String,
    override val name: String,
    private val httpClient: MediaHttpClient,
    private val customHosts: List<String>? = null,
) : PlaybackProvider {

    override suspend fun resolveStreams(
        subjectId: String,
        season: Int,
        episode: Int,
        title: String,
    ): ProviderResolutionResult = runCatching {
        val streams = mutableListOf<StreamSource>()
        val subtitles = mutableListOf<SubtitleTrack>()
        var primaryResourceId: String? = null

        // 1. Query play-info/v2 endpoint (with fallback to play-info)
        val playInfo = runCatching {
            httpClient.get(
                path = MediaApiConfig.PLAY_INFO_V2_PATH,
                params = mapOf(
                    "subjectId" to subjectId,
                    "se" to season.toString(),
                    "ep" to episode.toString(),
                ),
                serializer = RootPlayInfoModel.serializer(),
                useCache = false,
                includePlayMode = true,
                customHostPool = customHosts,
            )
        }.getOrNull() ?: runCatching {
            httpClient.get(
                path = MediaApiConfig.PLAY_INFO_PATH,
                params = mapOf(
                    "subjectId" to subjectId,
                    "se" to season.toString(),
                    "ep" to episode.toString(),
                ),
                serializer = RootPlayInfoModel.serializer(),
                useCache = false,
                includePlayMode = true,
                customHostPool = customHosts,
            )
        }.getOrNull()

        if (playInfo != null) {
            val streamHeaders = if (playInfo.signCookie.isNotBlank()) {
                mapOf("Cookie" to playInfo.signCookie)
            } else {
                emptyMap()
            }
            val allPlayStreams = playInfo.streams + playInfo.streamList + playInfo.hls + playInfo.dash
            allPlayStreams.filter { it.url.isNotBlank() }.forEach { s ->
                val resInt = s.resolutions.filter { it.isDigit() }.toIntOrNull() ?: 720
                streams.add(
                    StreamSource(
                        id = "${id}_pi_${s.id}_${resInt}",
                        url = s.url,
                        qualityLabel = if (resInt > 0) "${resInt}p" else s.resolutions.ifBlank { "Auto" },
                        resolution = resInt,
                        format = s.format.ifBlank { if (s.url.contains(".m3u8")) "HLS" else "MP4" },
                        sizeBytes = s.size.toLongOrNull() ?: 0L,
                        codec = s.codecName,
                        providerId = id,
                        providerName = name,
                        headers = streamHeaders,
                    )
                )
            }
        }

        // 2. Query resource/v2 endpoint (with fallback to resource) for direct streams + subtitles
        val resourceParams = buildMap {
            put("subjectId", subjectId)
            put("resolution", "0")
            put("page", "1")
            put("perPage", "20")
            put("all", "0")
            put("startPosition", "1")
            put("endPosition", "1")
            put("pagerMode", "2")
            put("isVip", "true")
            if (season > 0 || episode > 0) {
                put("se", season.toString())
                put("epFrom", episode.toString())
                put("epTo", episode.toString())
            }
        }
        val resourceDetail = runCatching {
            httpClient.get(
                path = MediaApiConfig.RESOURCE_V2_PATH,
                params = resourceParams,
                serializer = RootDownloadableFilesDetailModel.serializer(),
                useCache = false,
                customHostPool = customHosts,
            )
        }.getOrNull() ?: runCatching {
            httpClient.get(
                path = MediaApiConfig.RESOURCE_PATH,
                params = mapOf(
                    "subjectId" to subjectId,
                    "resolution" to "0",
                    "page" to "1",
                    "perPage" to "20",
                ),
                serializer = RootDownloadableFilesDetailModel.serializer(),
                useCache = false,
                customHostPool = customHosts,
            )
        }.getOrNull()

        if (resourceDetail != null) {
            val matchingFiles = if (season > 0 && episode > 0) {
                resourceDetail.list.filter { (it.se == season && it.ep == episode) || (it.se == 0 && it.ep == 0) }
                    .ifEmpty { resourceDetail.list }
            } else {
                resourceDetail.list
            }

            matchingFiles.forEach { file ->
                if (primaryResourceId == null && file.resourceId.isNotBlank()) {
                    primaryResourceId = file.resourceId
                }
                val streamUrl = file.resourceLink.ifBlank { file.sourceUrl }
                if (streamUrl.isNotBlank()) {
                    val res = if (file.resolution > 0) file.resolution else 720
                    streams.add(
                        StreamSource(
                            id = "${id}_res_${file.resourceId}_${res}",
                            url = streamUrl,
                            qualityLabel = "${res}p",
                            resolution = res,
                            format = if (streamUrl.contains(".m3u8")) "HLS" else "MP4",
                            sizeBytes = file.size,
                            codec = file.codecName,
                            providerId = id,
                            providerName = name,
                        )
                    )
                }
            }
        }

        // 3. Fetch external captions if we have a resourceId
        if (!primaryResourceId.isNullOrBlank()) {
            val captions = runCatching {
                httpClient.get(
                    path = MediaApiConfig.EXT_CAPTIONS_PATH,
                    params = mapOf(
                        "subjectId" to subjectId,
                        "resourceId" to primaryResourceId!!,
                    ),
                    serializer = RootCaptionFileMetadata.serializer(),
                    useCache = true,
                    customHostPool = customHosts,
                )
            }.getOrNull()

            captions?.extCaptions?.forEach { cap ->
                if (cap.url.isNotBlank()) {
                    subtitles.add(
                        SubtitleTrack(
                            id = cap.id,
                            languageCode = cap.lan,
                            languageName = cap.lanName.ifBlank { cap.lan.uppercase() },
                            url = cap.url,
                            delayMs = cap.delay,
                        )
                    )
                }
            }
        }

        val dedupedStreams = streams
            .distinctBy { it.url }
            .sortedByDescending { it.resolution }

        ProviderResolutionResult(
            providerId = id,
            providerName = name,
            streams = dedupedStreams,
            subtitles = subtitles.distinctBy { it.url },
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

class CustomJsonProvider(
    override val id: String,
    override val name: String,
    private val templateUrl: String,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) : PlaybackProvider {

    override suspend fun resolveStreams(
        subjectId: String,
        season: Int,
        episode: Int,
        title: String,
    ): ProviderResolutionResult = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedUrl = templateUrl
                .replace("{id}", subjectId)
                .replace("{subjectId}", subjectId)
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
                ProviderResolutionResult(
                    providerId = id,
                    providerName = name,
                    streams = streams,
                    subtitles = subs,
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
        season: Int,
        episode: Int,
        title: String,
    ): List<ProviderResolutionResult> = coroutineScope {
        ensureDefaultProviders()
        val enabled = providerDao.getEnabledProviders()
        enabled.map { entity ->
            async {
                val provider: PlaybackProvider = when (entity.type) {
                    "BUILTIN_PRIMARY" -> BuiltInMediaProvider(
                        id = entity.id,
                        name = entity.name,
                        httpClient = httpClient,
                    )
                    "CUSTOM_HOST" -> BuiltInMediaProvider(
                        id = entity.id,
                        name = entity.name,
                        httpClient = httpClient,
                        customHosts = listOf(entity.baseUrl),
                    )
                    else -> CustomJsonProvider(
                        id = entity.id,
                        name = entity.name,
                        templateUrl = entity.baseUrl,
                        okHttpClient = okHttpClient,
                        json = json,
                    )
                }
                provider.resolveStreams(subjectId, season, episode, title)
            }
        }.awaitAll()
    }
}
