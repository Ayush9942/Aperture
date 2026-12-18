package com.aperture.app.data.remote

import com.aperture.app.data.logging.AppLogger
import com.aperture.app.data.remote.model.ApiEnvelope
import com.aperture.app.data.remote.model.H5PlayDataModel
import kotlinx.coroutines.CancellationException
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
    private val homeFetchMutex = Mutex()
    private val hostTokens = ConcurrentHashMap<String, String>()
    private val tokenAttemptTimestamps = ConcurrentHashMap<String, Long>()
    private val tokenRetryCooldownMs = 2_500L

    // Circuit breaker per mirror host (mirrors upstream.py _host_failures)
    private data class HostFailure(val count: Int, val coolingUntilMs: Long)
    private val hostFailures = ConcurrentHashMap<String, HostFailure>()
    private val hostCooldownMs = 60_000L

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

    private data class PlayCacheEntry(val result: ResolvedPlayResult, val expiresAtMs: Long)
    private val streamCache = ConcurrentHashMap<String, PlayCacheEntry>()
    private val streamCacheTtlMs = 30_000L

    fun clearCache() {
        responseCache.clear()
        streamCache.clear()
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
            val token = fetchToken(host)
            if (token.isNotBlank()) {
                tokenAttemptTimestamps.remove(host)
            } else {
                tokenAttemptTimestamps[host] = System.currentTimeMillis()
            }
            token
        }
    }

    private suspend fun fetchToken(host: String): String = homeFetchMutex.withLock {
        hostTokens[host]?.let { return@withLock it }
        withContext(Dispatchers.IO) {
            val url = "${MediaApiConfig.API_BASE}${MediaApiConfig.HOME_PATH}?host=${encode(host)}"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", MediaApiConfig.USER_AGENT)
                .header("Referer", "https://$host/")
                .header("Origin", "https://$host")
                .header("X-Client-Info", """{"timezone":"Asia/Dhaka"}""")
                .header("X-Request-Lang", "en")
                .header("Accept", "application/json")
                .get()
                .build()

            try {
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use ""
                    val token = extractTokenFromHeaders(resp)
                    if (token.isNotBlank()) {
                        hostTokens[host] = token
                    }
                    val rawBody = resp.body?.string().orEmpty()
                    if (rawBody.isNotBlank()) {
                        runCatching { unwrapEnvelope(rawBody) }.onSuccess { unwrapped ->
                            responseCache[MediaApiConfig.HOME_PATH] = CacheEntry(
                                dataJson = unwrapped,
                                expiresAtMs = System.currentTimeMillis() + cacheTtlMs,
                            )
                            recordHostSuccess(host)
                        }
                    }
                    token
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                ""
            }
        }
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

    private fun orderedHosts(customHostPool: List<String>? = null): List<String> {
        val now = System.currentTimeMillis()
        val pool = if (!customHostPool.isNullOrEmpty()) {
            customHostPool
        } else {
            buildList {
                add(activeHost)
                MediaApiConfig.HOST_POOL.filterTo(this) { it != activeHost }
            }
        }
        val healthy = mutableListOf<String>()
        val cooling = mutableListOf<String>()
        for (rawHost in pool) {
            val clean = rawHost.removePrefix("https://").removePrefix("http://").trimEnd('/')
            val failure = hostFailures[clean]
            if (failure != null && failure.count >= 3 && now < failure.coolingUntilMs) {
                cooling.add(clean)
            } else {
                healthy.add(clean)
            }
        }
        return healthy + cooling
    }

    private fun recordHostFailure(host: String) {
        val current = hostFailures[host]?.count ?: 0
        hostFailures[host] = HostFailure(current + 1, System.currentTimeMillis() + hostCooldownMs)
    }

    private fun recordHostSuccess(host: String) {
        hostFailures.remove(host)
        activeHost = host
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
        val dataJson = if (fullPath == MediaApiConfig.HOME_PATH) {
            homeFetchMutex.withLock {
                if (useCache) {
                    val coalesced = responseCache[fullPath]
                    if (coalesced != null && System.currentTimeMillis() < coalesced.expiresAtMs) {
                        return@withLock coalesced.dataJson
                    }
                }
                executeWithFallback("GET", fullPath, body = null, customHostPool = customHostPool).also { fresh ->
                    responseCache[fullPath] = CacheEntry(fresh, System.currentTimeMillis() + cacheTtlMs)
                }
            }
        } else {
            executeWithFallback("GET", fullPath, body = null, customHostPool = customHostPool).also { fresh ->
                if (useCache) {
                    responseCache[fullPath] = CacheEntry(fresh, System.currentTimeMillis() + cacheTtlMs)
                }
            }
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
        val resolved = runCatching {
            val domainElem = get(
                path = MediaApiConfig.PLAYER_DOMAIN_PATH,
                serializer = JsonElement.serializer(),
                useCache = false,
            )
            (domainElem as? JsonPrimitive)?.content
        }.getOrNull()

        val clean = resolved?.takeIf { it.startsWith("http") }?.trimEnd('/')
            ?: MediaApiConfig.PLAYER_DOMAIN_FALLBACK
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
        val cacheKey = "${subjectId}_${detailPath}_${season}_${episode}"
        val cached = streamCache[cacheKey]
        if (cached != null && System.currentTimeMillis() < cached.expiresAtMs) {
            return@withContext cached.result
        }

        val domain = getPlayerDomain(forceRefresh = false)
        val encodedSlug = encode(detailPath)
        val encodedSubjectId = encode(subjectId)
        val referer = "$domain/spa/videoPlayPage/movies/$detailPath?id=$subjectId&type=/movie/detail&detailSe=$season&detailEp=$episode&lang=en"

        val hosts = orderedHosts().take(3)
        var lastError: Throwable? = null
        var lastStatus: Int? = null

        for (cleanHost in hosts) {
            var token = getBearerToken(cleanHost)
            val url = "${MediaApiConfig.API_BASE}${MediaApiConfig.PLAY_PATH}" +
                "?subjectId=$encodedSubjectId&se=$season&ep=$episode&detailPath=$encodedSlug&host=${encode(cleanHost)}"

            try {
                var resp = executePlayOnce(url, referer, token)
                val rotated = extractTokenFromHeaders(resp)
                if (rotated.isNotBlank()) {
                    hostTokens[cleanHost] = rotated
                    token = rotated
                }
                var raw = resp.body?.string().orEmpty()
                resp.close()

                val isAuthFail = resp.code == 401 ||
                    (resp.code == 400 && raw.contains("invalid token", ignoreCase = true))

                if (isAuthFail) {
                    hostTokens.remove(cleanHost)
                    tokenAttemptTimestamps[cleanHost] = System.currentTimeMillis()
                    token = fetchToken(cleanHost)
                    if (token.isNotBlank()) {
                        resp = executePlayOnce(url, referer, token)
                        val rotated2 = extractTokenFromHeaders(resp)
                        if (rotated2.isNotBlank()) hostTokens[cleanHost] = rotated2
                        raw = resp.body?.string().orEmpty()
                        resp.close()
                    }
                }

                if (!resp.isSuccessful) {
                    lastStatus = resp.code
                    recordHostFailure(cleanHost)
                    if (resp.code == 404 || resp.code == 400 || resp.code == 429) {
                        break
                    }
                    continue
                }

                val dataJson = unwrapEnvelope(raw)
                val data = json.decodeFromString(H5PlayDataModel.serializer(), dataJson)
                recordHostSuccess(cleanHost)
                val result = ResolvedPlayResult(data = data, referer = referer)
                streamCache[cacheKey] = PlayCacheEntry(result, System.currentTimeMillis() + streamCacheTtlMs)
                return@withContext result
            } catch (e: IOException) {
                lastError = e
                recordHostFailure(cleanHost)
                appLogger.w("MediaHttpClient", "resolvePlay failed on $cleanHost: ${e.message}")
            } catch (e: ApiException) {
                lastError = e
                recordHostFailure(cleanHost)
                appLogger.w("MediaHttpClient", "resolvePlay API error on $cleanHost: ${e.message}")
            }
        }

        val errMsg = "Player resolution failed (lastStatus=$lastStatus, msg=${lastError?.message})"
        appLogger.e("MediaHttpClient", errMsg, lastError)
        throw ApiException(errMsg, lastError)
    }

    private fun executePlayOnce(
        url: String,
        referer: String,
        token: String,
    ): okhttp3.Response {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", MediaApiConfig.USER_AGENT)
            .header("Referer", referer)
            .header("Accept", "application/json")
            .header("Accept-Language", "en-US,en;q=0.9")
            .get()
        if (token.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }
        return okHttpClient.newCall(reqBuilder.build()).execute()
    }

    private suspend fun executeWithFallback(
        method: String,
        pathAndQuery: String,
        body: String?,
        customHostPool: List<String>? = null,
    ): String = withContext(Dispatchers.IO) {
        val hosts = orderedHosts(customHostPool).take(2)

        var lastError: Throwable? = null
        var lastStatus: Int? = null
        var lastBody: String? = null

        for (cleanHost in hosts) {
            val urlWithHost = addHostParam("${MediaApiConfig.API_BASE}$pathAndQuery", cleanHost)
            val isHomeCall = pathAndQuery.substringBefore('?') == MediaApiConfig.HOME_PATH
            var token = if (isHomeCall) hostTokens[cleanHost].orEmpty() else getBearerToken(cleanHost)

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
                    recordHostFailure(cleanHost)
                    if (resp.code == 404 || resp.code == 400 || resp.code == 429) {
                        break
                    }
                    continue
                }

                recordHostSuccess(cleanHost)
                return@withContext unwrapEnvelope(rawBody)
            } catch (e: IOException) {
                lastError = e
                recordHostFailure(cleanHost)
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
            "${encode(k)}=${encode(v)}"
        }
        return if (path.contains('?')) "$path&$query" else "$path?$query"
    }

    private fun addHostParam(url: String, host: String): String {
        val idx = url.indexOf('?')
        if (idx < 0) return "$url?host=${encode(host)}"
        val base = url.substring(0, idx)
        val params = url.substring(idx + 1)
            .split("&")
            .filter { it.isNotBlank() && !it.startsWith("host=") }
        return if (params.isNotEmpty()) {
            "$base?${params.joinToString("&")}&host=${encode(host)}"
        } else {
            "$base?host=${encode(host)}"
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
