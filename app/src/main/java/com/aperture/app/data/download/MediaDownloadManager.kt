package com.aperture.app.data.download

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import com.aperture.app.data.local.DownloadDao
import com.aperture.app.data.local.DownloadEntity
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.MediaDetail
import com.aperture.app.domain.model.StreamSource
import com.aperture.app.domain.model.SubtitleTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class DownloadStatus {
    PENDING,
    RUNNING,
    PAUSED,
    SUCCESSFUL,
    FAILED,
}

data class DownloadItemUi(
    val entity: DownloadEntity,
    val status: DownloadStatus,
    val progressPercent: Int,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val reason: Int = 0,
) {
    val isActive: Boolean
        get() = status == DownloadStatus.PENDING ||
            status == DownloadStatus.RUNNING ||
            status == DownloadStatus.PAUSED
}

@Singleton
class MediaDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadDao: DownloadDao,
) {
    private val downloadManager: DownloadManager?
        get() = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager

    suspend fun enqueueDownload(
        detail: MediaDetail,
        season: Int,
        episode: Int,
        stream: StreamSource,
        audioLabel: String,
        subtitle: SubtitleTrack?,
        allowNsfwContent: Boolean,
        subjectIdOverride: String? = null,
    ): Result<DownloadEntity> = withContext(Dispatchers.IO) {
        val item = detail.item
        if (!allowNsfwContent && !ContentSafetyFilter.isSafe(detail)) {
            return@withContext Result.failure(
                SecurityException("Download blocked: NSFW / 18+ content is turned off in Settings."),
            )
        }

        if (!isDirectDownloadable(stream)) {
            return@withContext Result.failure(
                IllegalArgumentException("This source is streaming-only (${stream.format}). Pick a direct MP4/MKV quality."),
            )
        }

        val dm = downloadManager ?: return@withContext Result.failure(
            IllegalStateException("System Download Manager is unavailable on this device."),
        )

        val videoUri = runCatching { Uri.parse(stream.url.trim()) }.getOrNull()
        val scheme = videoUri?.scheme?.lowercase(Locale.ROOT)
        if (videoUri == null || (scheme != "http" && scheme != "https")) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid download URL."),
            )
        }

        val folderName = sanitizeSegment(item.title, fallback = "Video")
        val fileName = buildVideoFileName(
            title = item.title,
            season = season,
            episode = episode,
            qualityLabel = stream.qualityLabel,
            format = stream.format,
            url = stream.url,
        )
        val relativeDir = "Aperture/$folderName"
        val relativePath = "$relativeDir/$fileName"
        val baseName = fileName.substringBeforeLast('.')

        val displayTitle = buildString {
            append(item.title.ifBlank { "Aperture Video" })
            if (season > 0 && episode > 0) {
                append(" • S${season}E${episode.toString().padStart(2, '0')}")
            }
            if (stream.qualityLabel.isNotBlank()) {
                append(" (${stream.qualityLabel})")
            }
        }

        val videoDownloadId = try {
            val request = DownloadManager.Request(videoUri)
                .setTitle(displayTitle)
                .setDescription(
                    if (subtitle != null) {
                        "Saving with ${subtitle.languageName} subtitles"
                    } else {
                        "Saving to Downloads/$relativeDir"
                    },
                )
                .setMimeType(guessMimeType(fileName))
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, relativePath)

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                request.allowScanningByMediaScanner()
            }

            stream.headers.forEach { (key, value) ->
                if (key.isNotBlank() && value.isNotBlank()) {
                    request.addRequestHeader(key, value)
                }
            }

            dm.enqueue(request)
        } catch (err: Exception) {
            return@withContext Result.failure(
                IllegalStateException(err.message ?: "Unable to start download."),
            )
        }

        var subtitleDownloadId = -1L
        if (subtitle != null && subtitle.url.isNotBlank()) {
            val subUri = runCatching { Uri.parse(subtitle.url.trim()) }.getOrNull()
            val subScheme = subUri?.scheme?.lowercase(Locale.ROOT)
            if (subUri != null && (subScheme == "http" || subScheme == "https")) {
                val subExt = buildSubtitleExtension(subtitle.url)
                val subFileName = "$baseName$subExt"
                val subRelativePath = "$relativeDir/$subFileName"
                runCatching {
                    val subRequest = DownloadManager.Request(subUri)
                        .setTitle("$displayTitle • ${subtitle.languageName} Subtitles")
                        .setDescription("Subtitle file saved beside video")
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                        .setAllowedOverMetered(true)
                        .setAllowedOverRoaming(true)
                        .setDestinationInExternalPublicDir(
                            Environment.DIRECTORY_DOWNLOADS,
                            subRelativePath,
                        )
                    stream.headers.forEach { (key, value) ->
                        if (key.isNotBlank() && value.isNotBlank()) {
                            subRequest.addRequestHeader(key, value)
                        }
                    }
                    subtitleDownloadId = dm.enqueue(subRequest)
                }
            }
        }

        val entity = DownloadEntity(
            downloadId = videoDownloadId,
            subjectId = subjectIdOverride?.ifBlank { item.id } ?: item.id,
            detailPath = item.detailPath,
            title = item.title,
            posterUrl = item.posterUrl,
            backdropUrl = item.backdropUrl,
            categoryValue = item.category.subjectTypeValue,
            season = season.coerceAtLeast(0),
            episode = episode.coerceAtLeast(0),
            qualityLabel = stream.qualityLabel.ifBlank { stream.format },
            audioLabel = audioLabel.trim(),
            subtitleLabel = subtitle?.languageName?.trim().orEmpty(),
            subtitleDownloadId = subtitleDownloadId,
            relativePath = relativePath,
            fileName = fileName,
            sizeBytes = stream.sizeBytes.coerceAtLeast(0L),
            createdAtMs = System.currentTimeMillis(),
        )
        downloadDao.insert(entity)
        Result.success(entity)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeDownloads(): Flow<List<DownloadItemUi>> =
        downloadDao.observeAll().flatMapLatest { entities ->
            if (entities.isEmpty()) {
                flowOf(emptyList())
            } else {
                flow {
                    while (true) {
                        val snapshot = querySnapshot(entities)
                        emit(snapshot)
                        val hasActive = snapshot.any { it.isActive }
                        if (!hasActive) break
                        delay(POLL_INTERVAL_MS)
                    }
                }.flowOn(Dispatchers.IO)
            }
        }

    fun observeSubjectDownloads(subjectId: String): Flow<List<DownloadEntity>> =
        downloadDao.observeForSubject(subjectId)

    fun buildInAppPlaybackPayload(entity: DownloadEntity): com.aperture.app.ui.screens.details.PlaybackLaunchPayload? {
        val dm = downloadManager ?: return null
        val videoUri = runCatching { dm.getUriForDownloadedFile(entity.downloadId) }.getOrNull()
            ?: return null
        val subtitleUri = if (entity.subtitleDownloadId > 0L) {
            runCatching { dm.getUriForDownloadedFile(entity.subtitleDownloadId) }.getOrNull()
        } else {
            null
        }
        val formatLabel = entity.fileName.substringAfterLast('.', "MP4").uppercase(Locale.ROOT)
        val resolutionInt = entity.qualityLabel.filter { it.isDigit() }.toIntOrNull() ?: 0
        val stream = StreamSource(
            id = "download_${entity.downloadId}",
            url = videoUri.toString(),
            qualityLabel = entity.qualityLabel.ifBlank { formatLabel },
            resolution = resolutionInt,
            format = formatLabel,
            sizeBytes = entity.sizeBytes,
            codec = "Offline",
            providerId = "offline_download",
            providerName = "Downloaded",
            headers = emptyMap(),
        )
        val subtitles = if (subtitleUri != null) {
            val langName = entity.subtitleLabel.ifBlank { "Subtitles" }
            val langCode = langName.take(2).lowercase(Locale.ROOT)
            listOf(
                SubtitleTrack(
                    id = "download_sub_${entity.subtitleDownloadId}",
                    languageCode = langCode,
                    languageName = langName,
                    url = subtitleUri.toString(),
                ),
            )
        } else {
            emptyList()
        }
        return com.aperture.app.ui.screens.details.PlaybackLaunchPayload(
            subjectId = entity.subjectId,
            detailPath = entity.detailPath,
            title = entity.title,
            posterUrl = entity.posterUrl,
            backdropUrl = entity.backdropUrl,
            categoryValue = entity.categoryValue,
            season = entity.season,
            episode = entity.episode,
            totalEpisodesInSeason = 0,
            streams = listOf(stream),
            subtitles = subtitles,
            initialStreamIndex = 0,
        )
    }

    fun openWithExternalPlayer(entity: DownloadEntity): Boolean {
        val dm = downloadManager ?: return false
        val uri = runCatching { dm.getUriForDownloadedFile(entity.downloadId) }.getOrNull()
            ?: return false
        val mime = guessMimeType(entity.fileName)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(viewIntent, "Play ${entity.title} with…").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrElse { false }
    }

    suspend fun removeDownload(entity: DownloadEntity) = withContext(Dispatchers.IO) {
        val dm = downloadManager
        if (dm != null) {
            runCatching { dm.remove(entity.downloadId) }
            if (entity.subtitleDownloadId > 0L) {
                runCatching { dm.remove(entity.subtitleDownloadId) }
            }
        }
        downloadDao.deleteById(entity.downloadId)
    }

    private fun querySnapshot(entities: List<DownloadEntity>): List<DownloadItemUi> {
        val dm = downloadManager ?: return entities.map { entity ->
            DownloadItemUi(
                entity = entity,
                status = DownloadStatus.FAILED,
                progressPercent = 0,
                bytesDownloaded = 0L,
                totalBytes = entity.sizeBytes,
            )
        }

        val statusMap = HashMap<Long, DownloadQueryState>(entities.size)
        val ids = entities.map { it.downloadId }.toLongArray()
        val query = DownloadManager.Query().setFilterById(*ids)
        runCatching {
            dm.query(query)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DownloadManager.COLUMN_ID)
                val statusCol = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val downloadedCol = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val totalCol = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val reasonCol = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)

                while (cursor.moveToNext()) {
                    if (idCol < 0 || statusCol < 0) continue
                    val id = cursor.getLong(idCol)
                    val rawStatus = cursor.getInt(statusCol)
                    val downloaded = if (downloadedCol >= 0) cursor.getLong(downloadedCol).coerceAtLeast(0L) else 0L
                    val total = if (totalCol >= 0) cursor.getLong(totalCol).coerceAtLeast(0L) else 0L
                    val reason = if (reasonCol >= 0) cursor.getInt(reasonCol) else 0
                    val status = when (rawStatus) {
                        DownloadManager.STATUS_PENDING -> DownloadStatus.PENDING
                        DownloadManager.STATUS_RUNNING -> DownloadStatus.RUNNING
                        DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                        DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.SUCCESSFUL
                        else -> DownloadStatus.FAILED
                    }
                    statusMap[id] = DownloadQueryState(status, downloaded, total, reason)
                }
            }
        }

        return entities.map { entity ->
            val st = statusMap[entity.downloadId]
            if (st == null) {
                DownloadItemUi(
                    entity = entity,
                    status = DownloadStatus.FAILED,
                    progressPercent = 0,
                    bytesDownloaded = 0L,
                    totalBytes = entity.sizeBytes,
                    reason = -1,
                )
            } else {
                val effectiveTotal = if (st.totalBytes > 0L) st.totalBytes else entity.sizeBytes
                val percent = when {
                    st.status == DownloadStatus.SUCCESSFUL -> 100
                    effectiveTotal > 0L -> ((st.bytesDownloaded * 100L) / effectiveTotal).toInt().coerceIn(0, 99)
                    else -> 0
                }
                DownloadItemUi(
                    entity = entity,
                    status = st.status,
                    progressPercent = percent,
                    bytesDownloaded = st.bytesDownloaded,
                    totalBytes = effectiveTotal,
                    reason = st.reason,
                )
            }
        }
    }

    private data class DownloadQueryState(
        val status: DownloadStatus,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val reason: Int,
    )

    companion object {
        private const val POLL_INTERVAL_MS = 1200L

        fun isDirectDownloadable(stream: StreamSource): Boolean {
            val fmt = stream.format.trim().uppercase(Locale.ROOT)
            val cleanUrl = stream.url.trim().substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
            if (fmt == "HLS" || fmt == "DASH" || fmt == "M3U8" || fmt == "MPD") return false
            if (cleanUrl.endsWith(".m3u8") || cleanUrl.endsWith(".mpd")) return false
            return cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")
        }

        fun sanitizeSegment(raw: String, fallback: String): String {
            val cleaned = raw
                .replace("..", " ")
                .replace(Regex("[\\\\/:*?\"<>|]"), " ")
                .replace(Regex("[^\\p{L}\\p{N}._ -]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .trim('.', ' ', '_')
                .take(72)
            return cleaned.ifBlank { fallback }
        }

        fun buildVideoFileName(
            title: String,
            season: Int,
            episode: Int,
            qualityLabel: String,
            format: String,
            url: String,
        ): String {
            val base = sanitizeSegment(title, fallback = "ApertureVideo").replace(' ', '_')
            val episodePart = if (season > 0 && episode > 0) {
                "_S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
            } else {
                ""
            }
            val qualityPart = sanitizeSegment(qualityLabel, fallback = "").replace(' ', '_')
                .takeIf { it.isNotBlank() }?.let { "_$it" }.orEmpty()
            val ext = resolveVideoExtension(format, url)
            return "$base$episodePart$qualityPart.$ext"
        }

        fun buildSubtitleExtension(url: String): String {
            val clean = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
            return when {
                clean.endsWith(".vtt") -> ".vtt"
                clean.endsWith(".ass") -> ".ass"
                else -> ".srt"
            }
        }

        fun guessMimeType(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            else -> "video/*"
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return ""
            val kb = 1024.0
            val mb = kb * 1024.0
            val gb = mb * 1024.0
            return when {
                bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
                bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
                bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
                else -> "$bytes B"
            }
        }

        private fun resolveVideoExtension(format: String, url: String): String {
            val cleanUrl = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
            val fromUrl = when {
                cleanUrl.endsWith(".mkv") -> "mkv"
                cleanUrl.endsWith(".webm") -> "webm"
                cleanUrl.endsWith(".mov") -> "mov"
                cleanUrl.endsWith(".avi") -> "avi"
                cleanUrl.endsWith(".mp4") -> "mp4"
                else -> null
            }
            if (fromUrl != null) return fromUrl
            return when (format.trim().uppercase(Locale.ROOT)) {
                "MKV" -> "mkv"
                "WEBM" -> "webm"
                "MOV" -> "mov"
                "AVI" -> "avi"
                else -> "mp4"
            }
        }
    }
}
