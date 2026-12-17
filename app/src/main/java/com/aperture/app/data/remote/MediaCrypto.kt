package com.aperture.app.data.remote

import android.util.Base64
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object MediaCrypto {

    private const val SIGNING_KEY_PRIMARY = "76iRl07s0xSN9jqmEWAt79EBJZulIQIsV64FZr2O"
    private const val SIGNING_KEY_ALT = "Xqn2nnO41/L92o1iuXhSLHTbXvY4Z5ZZ62m8mSLA"

    private val deviceId: String = UUID.randomUUID().toString().replace("-", "")
    private val gaid: String = UUID.randomUUID().toString()
    private const val VERSION_CODE = 50020046

    val userAgent: String =
        "com.community.oneroom/$VERSION_CODE (Linux; U; Android 13; en_US; 23078RKD5C; Build/TQ2A.230405.003; Cronet/135.0.7012.3)"

    val clientInfo: String =
        """{"package_name":"com.community.oneroom","version_name":"3.0.03.0529.03","version_code":$VERSION_CODE,"os":"android","os_version":"13","install_ch":"ps","device_id":"$deviceId","install_store":"ps","gaid":"$gaid","brand":"Redmi","model":"23078RKD5C","system_language":"en","net":"NETWORK_WIFI","region":"US","timezone":"Asia/Kolkata","sp_code":"40401","X-Play-Mode":"2"}"""

    fun md5Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("MD5").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun generateXClientToken(timestampMs: Long = System.currentTimeMillis()): String {
        val ts = timestampMs.toString()
        val reversedTs = ts.reversed()
        val hashVal = md5Hex(reversedTs.toByteArray(Charsets.UTF_8))
        return "$ts,$hashVal"
    }

    private fun sortedQueryString(rawUrl: String): String {
        val parsed = URL(rawUrl)
        val query = parsed.query ?: return ""
        if (query.isBlank()) return ""
        val pairs = query.split("&").mapNotNull { part ->
            if (part.isEmpty()) return@mapNotNull null
            val idx = part.indexOf('=')
            if (idx < 0) part to "" else part.substring(0, idx) to part.substring(idx + 1)
        }.groupBy({ it.first }, { it.second })

        val result = mutableListOf<String>()
        for (key in pairs.keys.sorted()) {
            for (value in pairs[key].orEmpty()) {
                result.add("$key=$value")
            }
        }
        return result.joinToString("&")
    }

    fun buildCanonicalString(
        method: String,
        accept: String?,
        contentType: String?,
        url: String,
        body: String?,
        timestampMs: Long,
    ): String {
        val parsed = URL(url)
        val path = parsed.path.orEmpty()
        val query = sortedQueryString(url)
        val canonicalUrl = if (query.isNotEmpty()) "$path?$query" else path

        val bodyBytes = body?.toByteArray(Charsets.UTF_8)
        val bodyHash: String
        val bodyLength: String
        if (bodyBytes != null) {
            val truncated = if (bodyBytes.size > MediaApiConfig.SIGNATURE_BODY_MAX_BYTES) {
                bodyBytes.copyOf(MediaApiConfig.SIGNATURE_BODY_MAX_BYTES)
            } else {
                bodyBytes
            }
            bodyHash = md5Hex(truncated)
            bodyLength = bodyBytes.size.toString()
        } else {
            bodyHash = ""
            bodyLength = ""
        }

        return buildString {
            append(method.uppercase()).append('\n')
            append(accept.orEmpty()).append('\n')
            append(contentType.orEmpty()).append('\n')
            append(bodyLength).append('\n')
            append(timestampMs).append('\n')
            append(bodyHash).append('\n')
            append(canonicalUrl)
        }
    }

    fun generateXTrSignature(
        method: String,
        accept: String?,
        contentType: String?,
        url: String,
        body: String? = null,
        useAltKey: Boolean = false,
        timestampMs: Long = System.currentTimeMillis(),
    ): String {
        val canonical = buildCanonicalString(method, accept, contentType, url, body, timestampMs)
        val secretB64 = if (useAltKey) SIGNING_KEY_ALT else SIGNING_KEY_PRIMARY
        val secretBytes = Base64.decode(secretB64, Base64.DEFAULT)
        val mac = Mac.getInstance("HmacMD5")
        mac.init(SecretKeySpec(secretBytes, "HmacMD5"))
        val digest = mac.doFinal(canonical.toByteArray(Charsets.UTF_8))
        val sigB64 = Base64.encodeToString(digest, Base64.NO_WRAP)
        return "$timestampMs|2|$sigB64"
    }

    fun buildSignedHeaders(
        method: String,
        url: String,
        accept: String = "application/json",
        contentType: String = "application/json",
        body: String? = null,
        includePlayMode: Boolean = false,
        authToken: String? = null,
    ): Map<String, String> {
        val ts = System.currentTimeMillis()
        val headers = linkedMapOf(
            "User-Agent" to userAgent,
            "Accept" to accept,
            "Content-Type" to contentType,
            "Connection" to "keep-alive",
            "X-Client-Token" to generateXClientToken(ts),
            "x-tr-signature" to generateXTrSignature(method, accept, contentType, url, body, false, ts),
            "X-Client-Info" to clientInfo,
            "X-Client-Status" to "0",
        )
        if (!authToken.isNullOrBlank()) {
            headers["Authorization"] = "Bearer $authToken"
        }
        if (includePlayMode) {
            headers["X-Play-Mode"] = "2"
        }
        return headers
    }
}
