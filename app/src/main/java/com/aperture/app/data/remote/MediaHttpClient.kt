package com.aperture.app.data.remote

import com.aperture.app.data.logging.AppLogger
import com.aperture.app.data.remote.model.ApiEnvelope
import com.aperture.app.data.remote.model.H5PlayDataModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

class ApiException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class ResolvedPlayResult(
    val data: H5PlayDataModel,
    val referer: String,
)

@Singleton
class MediaHttpClient @Inject constructor(
    val okHttpClient: OkHttpClient,
    val json: Json,
    private val appLogger: AppLogger,
) {
    private val tokenMutex = Mutex()
    private val hostTokens = ConcurrentHashMap<String, String>()
    private val tokenAttemptTimestamps = ConcurrentHashMap<String, Long>()
    private val tokenRetryCooldownMs = 30_000L

    @Volatile
    var activeHost: String = MediaApiConfig.HOST_POOL.first()
        private set

    @Volatile
    private var cachedPlayerDomain: String? = null
    @Volatile
    private var playerDomainExpiresAtMs: Long = 0L

    private data class CacheEntry(val dataJson: String, val expiresAtMs: Long)
    private val responseCache = ConcurrentHashMap<String, CacheEntry>()
    private val cacheTtlMs = 5 * 60 * 1000L

    fun clearCache() {
        responseCache.clear()
        cachedPlayerDomain = null
        playerDomainExpiresAtMs = 0L
    }

    fun getCacheSizeBytes(): Long = responseCache.values.sumOf { it.dataJson.length.toLong() * 2L }

    suspend fun ensureInitialized(force: Boolean = false) {
        if (force) {
            hostTokens.remove(activeHost)
            tokenAttemptTimestamps.remove(activeHost)
        }
        getBearerToken(activeHost)
    }

    private suspend fun getBearerToken(host: String): String {
        hostTokens[host]?.let { return it }
        val lastAttempt = tokenAttemptTimestamps[host]
        if (lastAttempt != null && System.currentTimeMillis() - lastAttempt < tokenRetryCooldownMs) {
            return ""
        }
        return tokenMutex.withLock {
            hostTokens[host]?.let { return@withLock it }
            val recheck = tokenAttemptTimestamps[host]
            if (recheck != null && System.currentTimeMillis() - recheck < tokenRetryCooldownMs) {
                return@withLock ""
            }
            tokenAttemptTimestamps[host] = System.currentTimeMillis()
            fetchToken(host)
        }
    }

    private suspend fun fetchToken(host: String): String = withContext(Dispatchers.IO) {
        val url = "${MediaApiConfig.API_BASE}${MediaApiConfig.HOME_PATH}?host=$host"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", MediaApiConfig.USER_AGENT)
            .header("Referer", "https://$host/")
            .header("Origin", "https://$host")
            .header("Accept", "application/json")
            .get()
            .build()

        runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val token = extractTokenFromHeaders(resp)
                if (token.isNotBlank()) {
                    hostTokens[host] = token
                }
                token
            }
        }.getOrDefault("")
    }

    private fun extractTokenFromHeaders(resp: okhttp3.Response): String {
        val xUser = resp.header("x-user")
        if (!xUser.isNullOrBlank()) {
            runCatching {
                val obj = json.parseToJsonElement(xUser).jsonObject
                val tok = obj["token"]?.jsonPrimitive?.content
                if (!tok.isNullOrBlank()) return tok
            }
        }
        for (cookie in resp.headers("set-cookie")) {
            val match = Regex("token=([^;]+)").find(cookie)
            if (match != null) return match.groupValues[1]
        }
        return ""
    }

    suspend fun <T> get(
        path: String,
        params: Map<String, String> = emptyMap(),
        serializer: KSerializer<T>,
        useCache: Boolean = true,
        customHostPool: List<String>? = null,
    ): T {
        val fullPath = buildPathWithParams(path, params)
        if (useCache) {
            val cached = responseCache[fullPath]
            if (cached != null && System.currentTimeMillis() < cached.expiresAtMs) {
                return json.decodeFromString(serializer, cached.dataJson)
            }
        }
        val dataJson = executeWithFallback("GET", fullPath, body = null, customHostPool = customHostPool)
        if (useCache) {
            responseCache[fullPath] = CacheEntry(dataJson, System.currentTimeMillis() + cacheTtlMs)
        }
        return json.decodeFromString(serializer, dataJson)
    }

    suspend fun <T> post(
        path: String,
        bodyJson: String,
        serializer: KSerializer<T>,
        params: Map<String, String> = emptyMap(),
        customHostPool: List<String>? = null,
    ): T {
        val fullPath = buildPathWithParams(path, params)
        val dataJson = executeWithFallback("POST", fullPath, body = bodyJson, customHostPool = customHostPool)
        return json.decodeFromString(serializer, dataJson)
    }

    suspend fun getPlayerDomain(forceRefresh: Boolean = false): String {
        val now = System.currentTimeMillis()
        val cached = cachedPlayerDomain
        if (!forceRefresh && !cached.isNullOrBlank() && now < playerDomainExpiresAtMs) {
            return cached
        }
        val domainElem = get(
            path = MediaApiConfig.PLAYER_DOMAIN_PATH,
            serializer = JsonElement.serializer(),
            useCache = false,
        )
        val raw = (domainElem as? JsonPrimitive)?.content ?: "https://netfilm.world"
        val clean = raw.trimEnd('/')
        cachedPlayerDomain = clean
        playerDomainExpiresAtMs = now + 5 * 60 * 1000L
        return clean
    }

    suspend fun resolvePlay(
        subjectId: String,
        detailPath: String,
        season: Int,
        episode: Int,
    ): ResolvedPlayResult = withContext(Dispatchers.IO) {
        val domain = getPlayerDomain(forceRefresh = false)
        val referer = "$domain/spa/videoPlayPage/movies/$detailPath?id=$subjectId&type=/movie/detail&detailSe=$season&detailEp=$episode&lang=en"
        val host = activeHost
        val token = getBearerToken(host)
        val url = "${MediaApiConfig.API_BASE}${MediaApiConfig.PLAY_PATH}" +
            "?subjectId=$subjectId&se=$season&ep=$episode&detailPath=$detailPath&host=$host"

        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", MediaApiConfig.USER_AGENT)
            .header("Referer", referer)
            .header("Accept", "application/json")
            .get()
        if (token.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }

        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val rotated = extractTokenFromHeaders(resp)
            if (rotated.isNotBlank()) hostTokens[host] = rotated
            if (!resp.isSuccessful) {
                throw ApiException("Player HTTP ${resp.code}")
            }
            val raw = resp.body?.string().orEmpty()
            val dataJson = unwrapEnvelope(raw)
            val data = json.decodeFromString(H5PlayDataModel.serializer(), dataJson)
            ResolvedPlayResult(data = data, referer = referer)
        }
    }

    private suspend fun executeWithFallback(
        method: String,
        pathAndQuery: String,
        body: String?,
        customHostPool: List<String>? = null,
    ): String = withContext(Dispatchers.IO) {
        val hosts = buildList {
            if (!customHostPool.isNullOrEmpty()) {
                addAll(customHostPool)
            } else {
                add(activeHost)
                MediaApiConfig.HOST_POOL.filterTo(this) { it != activeHost }
            }
        }.take(3)

        var lastError: Throwable? = null
        var lastStatus: Int? = null
        var lastBody: String? = null

        for (host in hosts) {
            val cleanHost = host.removePrefix("https://").removePrefix("http://").trimEnd('/')
            val urlWithHost = appendHostParam("${MediaApiConfig.API_BASE}$pathAndQuery", cleanHost)
            var token = getBearerToken(cleanHost)

            try {
                var resp = executeOnce(method, urlWithHost, body, cleanHost, token)
                val rotated = extractTokenFromHeaders(resp)
                if (rotated.isNotBlank()) {
                    hostTokens[cleanHost] = rotated
                    token = rotated
                }

                var rawBody = resp.body?.string().orEmpty()
                resp.close()

                val isAuthFail = resp.code == 401 ||
                    (resp.code == 400 && rawBody.contains("invalid token", ignoreCase = true))

                if (isAuthFail) {
                    hostTokens.remove(cleanHost)
                    tokenAttemptTimestamps[cleanHost] = System.currentTimeMillis()
                    token = fetchToken(cleanHost)
                    if (token.isNotBlank()) {
                        resp = executeOnce(method, urlWithHost, body, cleanHost, token)
                        val rotated2 = extractTokenFromHeaders(resp)
                        if (rotated2.isNotBlank()) hostTokens[cleanHost] = rotated2
                        rawBody = resp.body?.string().orEmpty()
                        resp.close()
                    }
                }

                if (!resp.isSuccessful) {
                    lastStatus = resp.code
                    lastBody = rawBody
                    // Fail fast when endpoint/payload is invalid or rate-limited
                    if (resp.code == 404 || resp.code == 400 || resp.code == 429) {
                        break
                    }
                    continue
                }

                activeHost = cleanHost
                return@withContext unwrapEnvelope(rawBody)
            } catch (e: IOException) {
                lastError = e
                appLogger.w("MediaHttpClient", "Host $cleanHost failed: ${e.message}")
            }
        }

        val errMsg = "All hosts failed (lastStatus=$lastStatus, body=${lastBody?.take(120)})"
        appLogger.e("MediaHttpClient", errMsg, lastError)
        throw ApiException(errMsg, lastError)
    }

    private fun executeOnce(
        method: String,
        url: String,
        body: String?,
        host: String,
        token: String,
    ): okhttp3.Response {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", MediaApiConfig.USER_AGENT)
            .header("Referer", "https://$host/")
            .header("Origin", "https://$host")
            .header("X-Client-Info", """{"timezone":"Asia/Dhaka"}""")
            .header("X-Request-Lang", "en")
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")

        if (token.isNotBlank()) {
            builder.header("Authorization", "Bearer $token")
        }

        if (method.equals("GET", ignoreCase = true)) {
            builder.get()
        } else {
            val mediaType = "application/json; charset=utf-8".toMediaType()
            builder.post((body ?: "").toRequestBody(mediaType))
        }
        return okHttpClient.newCall(builder.build()).execute()
    }

    private fun unwrapEnvelope(rawBody: String): String {
        val envelope = json.decodeFromString(ApiEnvelope.serializer(JsonElement.serializer()), rawBody)
        if (envelope.code != 0) {
            throw ApiException("API error ${envelope.code}: ${envelope.message}")
        }
        val data = envelope.data ?: throw ApiException("Missing data field in API response")
        return json.encodeToString(JsonElement.serializer(), data)
    }

    private fun buildPathWithParams(path: String, params: Map<String, String>): String {
        if (params.isEmpty()) return path
        val query = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return if (path.contains('?')) "$path&$query" else "$path?$query"
    }

    private fun appendHostParam(url: String, host: String): String {
        return if (url.contains('?')) "$url&host=$host" else "$url?host=$host"
    }
}
