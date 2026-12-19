package com.aperture.app.data.cloud

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

object AvatarImageHelper {
    private const val TARGET_SIZE_PX = 160
    private const val MAX_DATA_URI_LENGTH = 110_000
    private val DATA_URI_REGEX = Regex("^data:image/(jpeg|png);base64,([A-Za-z0-9+/=]+)$")

    suspend fun encodePickerUriToDataUri(
        context: Context,
        uri: Uri,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: error("Unable to open selected image")

            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) error("Invalid image file")

            var sampleSize = 1
            while ((srcW / sampleSize) > TARGET_SIZE_PX * 2 || (srcH / sampleSize) > TARGET_SIZE_PX * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: error("Unable to decode selected image")

            val cropSize = min(decoded.width, decoded.height)
            val cropX = max(0, (decoded.width - cropSize) / 2)
            val cropY = max(0, (decoded.height - cropSize) / 2)
            val square = Bitmap.createBitmap(decoded, cropX, cropY, cropSize, cropSize)
            if (square !== decoded) decoded.recycle()

            val scaled = if (cropSize != TARGET_SIZE_PX) {
                Bitmap.createScaledBitmap(square, TARGET_SIZE_PX, TARGET_SIZE_PX, true).also {
                    if (it !== square) square.recycle()
                }
            } else {
                square
            }

            val output = ByteArrayOutputStream()
            var quality = 78
            var encodedUri: String
            do {
                output.reset()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, output)
                val b64 = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
                encodedUri = "data:image/jpeg;base64,$b64"
                quality -= 10
            } while (encodedUri.length > MAX_DATA_URI_LENGTH && quality >= 35)

            scaled.recycle()

            if (encodedUri.length > MAX_DATA_URI_LENGTH) {
                error("Image is still too large after compression. Please pick another picture.")
            }
            encodedUri
        }
    }

    fun isBase64DataUri(value: String): Boolean = DATA_URI_REGEX.matches(value)

    fun decodeAvatarBitmap(value: String): ImageBitmap? {
        val match = DATA_URI_REGEX.matchEntire(value) ?: return null
        return runCatching {
            val bytes = Base64.decode(match.groupValues[2], Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    fun sanitizeRemotePhotoUrl(url: String?): String {
        val trimmed = url?.trim().orEmpty()
        return if (trimmed.startsWith("https://") && trimmed.length <= 120_000) trimmed else ""
    }
}
