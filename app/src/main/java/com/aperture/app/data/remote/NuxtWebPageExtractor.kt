package com.aperture.app.data.remote

import com.aperture.app.data.logging.AppLogger
import com.aperture.app.domain.model.MediaCategory
import com.aperture.app.domain.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NuxtWebPageExtractor @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val appLogger: AppLogger,
) {
    private data class CachedPage(val items: List<MediaItem>, val expiresAtMs: Long)

    private val pageCache = ConcurrentHashMap<String, CachedPage>()
    private val cacheTtlMs = 5 * 60 * 1000L

    fun clearCache() {
        pageCache.clear()
    }

    suspend fun fetchWebRoute(route: MediaApiConfig.WebRoute): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val cached = pageCache[route.path]
            if (cached != null && now < cached.expiresAtMs) {
                return@withContext cached.items
            }

            runCatching {
                val req = Request.Builder()
                    .url("${MediaApiConfig.WEB_BASE}${route.path}")
                    .header("User-Agent", MediaApiConfig.USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml")
                    .get()
                    .build()

                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val html = resp.body?.string().orEmpty()
                    val items = extractSubjectsFromNuxt(html)
                    if (items.isNotEmpty()) {
                        pageCache[route.path] = CachedPage(items, now + cacheTtlMs)
                    }
                    items
                }
            }.onFailure { err ->
                appLogger.w("NuxtWebPageExtractor", "fetchWebRoute(${route.path}) failed: ${err.message}")
            }.getOrDefault(emptyList())
        }

    internal fun extractSubjectsFromNuxt(html: String): List<MediaItem> =
        Companion.extractSubjectsFromNuxt(html, json)

    companion object {
        private val NUXT_SCRIPT_REGEX =
            Regex("""<script[^>]*id="__NUXT_DATA__"[^>]*>([\s\S]*?)</script>""")

        fun extractSubjectsFromNuxt(html: String, json: Json): List<MediaItem> {
            val match = NUXT_SCRIPT_REGEX.find(html) ?: return emptyList()
            val rawJson = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (rawJson.isEmpty()) return emptyList()

            val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() as? JsonArray
                ?: return emptyList()

            val subjects = mutableListOf<MediaItem>()
            val seen = HashSet<String>()

            for (element in root) {
                val rec = element as? JsonObject ?: continue
                if (!rec.containsKey("subjectId") || !rec.containsKey("title")) continue

                val sid = resolveString(root, rec["subjectId"]).trim()
                val title = resolveString(root, rec["title"]).trim()
                if (sid.isEmpty() || title.isEmpty() || !seen.add(sid)) continue

                val slug = resolveString(root, rec["detailPath"]).trim()
                val subjectType = resolveInt(root, rec["subjectType"])

                val coverObj = resolveElement(root, rec["cover"]) as? JsonObject
                val coverUrl = normalizeUrl(resolveString(root, coverObj?.get("url")))
                val stillsObj = resolveElement(root, rec["stills"]) as? JsonObject
                val stillsUrl = normalizeUrl(resolveString(root, stillsObj?.get("url")))
                    .ifBlank { coverUrl }

                val releaseDate = resolveString(root, rec["releaseDate"])
                val rating = resolveString(root, rec["imdbRatingValue"])
                val contentRating = resolveString(root, rec["contentRating"])
                val restrictLevel = resolveString(root, rec["restrictLevel"])
                val tags = resolveString(root, rec["tag"])
                val corner = resolveString(root, rec["corner"])
                val description = resolveString(root, rec["description"])
                val parsedGenres = resolveGenres(root, rec["genre"])

                val resolvedCategory = when {
                    subjectType == 10 || subjectType == 5 -> MediaCategory.ANIME
                    subjectType == 0 && parsedGenres.any { it.contains("anim", ignoreCase = true) } -> MediaCategory.ANIME
                    else -> MediaCategory.fromSubjectType(subjectType)
                }

                subjects.add(
                    MediaItem(
                        id = sid,
                        detailPath = slug,
                        title = title,
                        posterUrl = coverUrl,
                        backdropUrl = stillsUrl,
                        releaseYear = if (releaseDate.length >= 4 && releaseDate.take(4).all { it.isDigit() }) {
                            releaseDate.take(4)
                        } else "",
                        releaseDate = releaseDate,
                        rating = rating,
                        genres = parsedGenres,
                        category = resolvedCategory,
                        description = description,
                        cornerBadge = corner,
                        hasResource = true,
                        contentRating = contentRating,
                        restrictLevel = restrictLevel,
                        tags = tags,
                    )
                )
            }
            return subjects
        }

        private fun resolveElement(arr: JsonArray, value: JsonElement?): JsonElement? {
            val prim = value as? JsonPrimitive ?: return value
            if (!prim.isString) {
                val idx = prim.intOrNull
                if (idx != null && idx in arr.indices) {
                    return arr[idx]
                }
            }
            return value
        }

        private fun resolveString(arr: JsonArray, value: JsonElement?): String {
            val resolved = resolveElement(arr, value)
            val prim = resolved as? JsonPrimitive ?: return ""
            return prim.content
        }

        private fun resolveInt(arr: JsonArray, value: JsonElement?): Int {
            val resolved = resolveElement(arr, value)
            val prim = resolved as? JsonPrimitive ?: return 0
            return prim.intOrNull ?: prim.content.toIntOrNull() ?: 0
        }

        private fun resolveGenres(arr: JsonArray, value: JsonElement?): List<String> {
            return when (val resolved = resolveElement(arr, value)) {
                is JsonArray -> resolved.mapNotNull { elem ->
                    resolveString(arr, elem).trim().takeIf { it.isNotEmpty() }
                }
                is JsonPrimitive -> resolved.content.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                else -> emptyList()
            }
        }

        private fun normalizeUrl(raw: String): String =
            if (raw.startsWith("//")) "https:$raw" else raw
    }
}
