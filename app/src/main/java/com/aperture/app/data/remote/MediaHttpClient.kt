package com.aperture.app.data.remote

import com.aperture.app.data.remote.model.ApiEnvelope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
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

@Singleton
class MediaHttpClient @Inject constructor(
    val okHttpClient: OkHttpClient,
    val json: Json,
) {
    private val initMutex = Mutex()
    @Volatile
    private var runtimeToken: String? = null
    @Volatile
    var activeBase: String = MediaApiConfig.HOST_POOL.first()
        private set

    private data class CacheEntry(val dataJson: String, val expiresAtMs: Long)
    private val responseCache = ConcurrentHashMap<String, CacheEntry>()
    private val cacheTtlMs = 5 * 60 * 1000L

    fun clearCache() {
        responseCache.clear()
    }

    fun getCacheSizeBytes(): Long = responseCache.values.sumOf { it.dataJson.length.toLong() * 2L }

    suspend fun ensureInitialized(force: Boolean = false) {
        if (!force && !runtimeToken.isNullOrBlank()) return
        initMutex.withLock {
            if (!force && !runtimeToken.isNullOrBlank()) return@withLock
            runtimeToken = null
            withContext(Dispatchers.IO) {
                val url = MediaApiConfig.BOOTSTRAP_URL
                val headers = MediaCrypto.buildSignedHeaders(
                    method = "GET",
                    url = url,
                    accept = "application/json",
                    contentType = "application/json",
                    body = null,
                    includePlayMode = false,
                    authToken = null,
                )
                val reqBuilder = Request.Builder().url(url).get()
                headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    absorbXUser(resp.header("x-user"))
                }
            }
        }
    }

    suspend fun <T> get(
        path: String,
        params: Map<String, String> = emptyMap(),
        serializer: KSerializer<T>,
        useCache: Boolean = true,
        includePlayMode: Boolean = false,
        customHostPool: List<String>? = null,
    ): T {
        val fullPath = buildPathWithParams(path, params)
        if (useCache) {
            val cached = responseCache[fullPath]
            if (cached != null && System.currentTimeMillis() < cached.expiresAtMs) {
                return json.decodeFromString(serializer, cached.dataJson)
            }
        }
        ensureInitialized()
        val dataJson = try {
            executeWithFallback(
                method = "GET",
                pathAndQuery = fullPath,
                body = null,
                includePlayMode = includePlayMode,
                customHostPool = customHostPool,
            )
        } catch (e: ApiException) {
            if (e.message?.contains("HTTP 401") == true || e.message?.contains("HTTP 441") == true) {
                ensureInitialized(force = true)
                executeWithFallback(
                    method = "GET",
                    pathAndQuery = fullPath,
                    body = null,
                    includePlayMode = includePlayMode,
                    customHostPool = customHostPool,
                )
            } else {
                throw e
            }
        }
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
        ensureInitialized()
        val dataJson = try {
            executeWithFallback(
                method = "POST",
                pathAndQuery = fullPath,
                body = bodyJson,
                contentType = "application/json; charset=utf-8",
                includePlayMode = false,
                customHostPool = customHostPool,
            )
        } catch (e: ApiException) {
            if (e.message?.contains("HTTP 401") == true || e.message?.contains("HTTP 441") == true) {
                ensureInitialized(force = true)
                executeWithFallback(
                    method = "POST",
                    pathAndQuery = fullPath,
                    body = bodyJson,
                    contentType = "application/json; charset=utf-8",
                    includePlayMode = false,
                    customHostPool = customHostPool,
                )
            } else {
                throw e
            }
        }
        return json.decodeFromString(serializer, dataJson)
    }

    private suspend fun executeWithFallback(
        method: String,
        pathAndQuery: String,
        body: String?,
        accept: String = "application/json",
        contentType: String = "application/json",
        includePlayMode: Boolean = false,
        customHostPool: List<String>? = null,
    ): String = withContext(Dispatchers.IO) {
        val hosts = buildList {
            if (!customHostPool.isNullOrEmpty()) {
                addAll(customHostPool)
            } else {
                add(activeBase)
                MediaApiConfig.HOST_POOL.filterTo(this) { it != activeBase }
            }
        }

        var lastError: Throwable? = null
        var lastStatus: Int? = null
        var lastBody: String? = null

        for (base in hosts) {
            val cleanBase = base.trimEnd('/')
            val url = "$cleanBase$pathAndQuery"
            val headers = MediaCrypto.buildSignedHeaders(
                method = method,
                url = url,
                accept = accept,
                contentType = contentType,
                body = body,
                includePlayMode = includePlayMode,
                authToken = runtimeToken,
            )

            val requestBuilder = Request.Builder().url(url)
            headers.forEach { (k, v) -> requestBuilder.header(k, v) }

            if (method.equals("GET", ignoreCase = true)) {
                requestBuilder.get()
            } else {
                val mediaType = contentType.toMediaType()
                requestBuilder.post((body ?: "").toRequestBody(mediaType))
            }

            try {
                okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
                    absorbXUser(response.header("x-user"))
                    val code = response.code
                    val rawBody = response.body?.string().orEmpty()

                    if (code in MediaApiConfig.RETRY_STATUS_CODES) {
                        lastStatus = code
                        lastBody = rawBody
                        return@use
                    }

                    activeBase = cleanBase
                    if (!response.isSuccessful) {
                        throw ApiException("HTTP $code: ${rawBody.take(200)}")
                    }
                    return@withContext unwrapEnvelope(rawBody)
                }
            } catch (e: IOException) {
                lastError = e
            }
        }

        throw ApiException(
            "All media hosts failed (lastStatus=$lastStatus, body=${lastBody?.take(120)})",
            lastError,
        )
    }

    private fun absorbXUser(xUser: String?) {
        if (xUser.isNullOrBlank()) return
        runCatching {
            val elem = json.parseToJsonElement(xUser).jsonObject
            val token = elem["token"]?.jsonPrimitive?.content
            if (!token.isNullOrBlank()) {
                runtimeToken = token
            }
        }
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
}
