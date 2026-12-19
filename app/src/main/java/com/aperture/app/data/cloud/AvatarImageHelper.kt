package com.aperture.app.data.cloud

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

object AvatarImageHelper {
    private const val TARGET_SIZE_PX = 128
    private const val MAX_DATA_URI_LENGTH = 50_000
    private val VALID_PREFIXES = listOf(
        "data:image/jpeg;base64,",
        "data:image/png;base64,",
        "data:image/webp;base64,",
    )

    suspend fun encodePickerUriToDataUri(
        context: Context,
        uri: Uri,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val decoded = decodeSoftwareBitmap(context, uri)
                ?: error("Unable to read selected image. Please try another picture.")

            val safeBitmap = if (decoded.config == Bitmap.Config.HARDWARE) {
                decoded.copy(Bitmap.Config.ARGB_8888, false).also { decoded.recycle() }
            } else {
                decoded
            }

            val cropSize = min(safeBitmap.width, safeBitmap.height)
            if (cropSize <= 0) {
                safeBitmap.recycle()
                error("Selected image has invalid dimensions.")
            }

            val cropX = max(0, (safeBitmap.width - cropSize) / 2)
            val cropY = max(0, (safeBitmap.height - cropSize) / 2)
            val square = Bitmap.createBitmap(safeBitmap, cropX, cropY, cropSize, cropSize)
            if (square !== safeBitmap) safeBitmap.recycle()

            val scaled = if (cropSize != TARGET_SIZE_PX) {
                Bitmap.createScaledBitmap(square, TARGET_SIZE_PX, TARGET_SIZE_PX, true).also {
                    if (it !== square) square.recycle()
                }
            } else {
                square
            }

            val output = ByteArrayOutputStream()
            var quality = 72
            var encodedUri: String
            do {
                output.reset()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, output)
                val b64 = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
                encodedUri = "data:image/jpeg;base64,$b64"
                quality -= 10
            } while (encodedUri.length > MAX_DATA_URI_LENGTH && quality >= 28)

            scaled.recycle()

            if (encodedUri.length > MAX_DATA_URI_LENGTH) {
                error("Image is too large after compression. Please pick a simpler image.")
            }
            encodedUri
        }
    }

    private fun decodeSoftwareBitmap(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val modern = runCatching {
                val source = ImageDecoder.createSource(resolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                    val w = info.size.width
                    val h = info.size.height
                    val minSide = min(w, h)
                    if (minSide > TARGET_SIZE_PX * 3) {
                        val scale = (TARGET_SIZE_PX * 2).toFloat() / minSide.toFloat()
                        decoder.setTargetSize(
                            max(TARGET_SIZE_PX, (w * scale).toInt()),
                            max(TARGET_SIZE_PX, (h * scale).toInt()),
                        )
                    }
                }
            }.getOrNull()
            if (modern != null) return modern
        }

        // Fallback for API 26-27 or unusual providers
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return@runCatching null

            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) return@runCatching null

            var sampleSize = 1
            while ((srcW / sampleSize) > TARGET_SIZE_PX * 3 || (srcH / sampleSize) > TARGET_SIZE_PX * 3) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }.getOrNull()
    }

    fun isBase64DataUri(value: String): Boolean {
        if (value.length > 120_000) return false
        val prefix = VALID_PREFIXES.firstOrNull { value.startsWith(it) } ?: return false
        return value.length > prefix.length
    }

    fun decodeAvatarBitmap(value: String): ImageBitmap? {
        val prefix = VALID_PREFIXES.firstOrNull { value.startsWith(it) } ?: return null
        val payload = value.substring(prefix.length)
        if (payload.isEmpty()) return null
        return runCatching {
            val bytes = Base64.decode(payload, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    fun estimatedKilobytes(dataUri: String): Int {
        val prefix = VALID_PREFIXES.firstOrNull { dataUri.startsWith(it) } ?: return 0
        val b64Len = (dataUri.length - prefix.length).coerceAtLeast(0)
        return ((b64Len * 3) / 4 / 1024).coerceAtLeast(1)
    }

    fun sanitizeRemotePhotoUrl(url: String?): String {
        val trimmed = url?.trim().orEmpty()
        return if (trimmed.startsWith("https://") && trimmed.length <= 120_000) trimmed else ""
    }
}
