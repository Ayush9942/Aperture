package com.aperture.app.ui.screens.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.aperture.app.data.download.MediaDownloadManager
import com.aperture.app.data.local.DownloadEntity
import com.aperture.app.domain.model.MediaDetail
import com.aperture.app.domain.model.StreamSource
import com.aperture.app.domain.model.SubtitleTrack
import com.aperture.app.ui.components.GlassPanel
import com.aperture.app.ui.theme.ApertureColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DownloadOptionsSheet(
    detail: MediaDetail,
    state: DetailsUiState,
    existingDownloads: List<DownloadEntity>,
    onDismiss: () -> Unit,
    onChangeSelection: (season: Int, episode: Int, dubSubjectId: String?, audioLabel: String?) -> Unit,
    onConfirmDownload: (
        episodes: List<Int>,
        season: Int,
        stream: StreamSource,
        audioLabel: String,
        subtitle: SubtitleTrack?,
    ) -> Unit,
) {
    val isSeries = detail.seasons.isNotEmpty() || detail.totalSeasons > 0
    val currentSeasonInfo = detail.seasons.firstOrNull { it.seasonNumber == state.downloadSeason }
        ?: detail.seasons.firstOrNull()
    val effectiveSeason = if (isSeries) (currentSeasonInfo?.seasonNumber ?: state.downloadSeason.coerceAtLeast(1)) else 0
    val totalEpisodes = (currentSeasonInfo?.totalEpisodes ?: 1).coerceAtLeast(1)

    var selectedEpisodes by remember(detail.item.id, effectiveSeason) {
        val seedEp = state.downloadEpisode.takeIf { it in 1..totalEpisodes } ?: 1
        mutableStateOf(if (isSeries) setOf(seedEp) else setOf(0))
    }

    val downloadedEpisodeSet = remember(existingDownloads, effectiveSeason) {
        existingDownloads
            .filter { it.season == effectiveSeason }
            .map { it.episode }
            .toSet()
    }

    val directStreams = remember(state.downloadStreams) {
        state.downloadStreams.filter { MediaDownloadManager.isDirectDownloadable(it) }
    }

    var selectedStreamId by remember(state.downloadStreams) {
        mutableStateOf(directStreams.firstOrNull()?.id.orEmpty())
    }
    LaunchedEffect(directStreams) {
        if (directStreams.none { it.id == selectedStreamId }) {
            selectedStreamId = directStreams.firstOrNull()?.id.orEmpty()
        }
    }

    var selectedSubtitleUrl by remember(state.downloadSubtitles) {
        val english = state.downloadSubtitles.firstOrNull {
            it.languageCode.equals("en", ignoreCase = true) ||
                it.languageName.contains("english", ignoreCase = true)
        }
        mutableStateOf(english?.url)
    }

    val chosenStream = directStreams.firstOrNull { it.id == selectedStreamId }
    val chosenSubtitle = selectedSubtitleUrl?.let { url ->
        state.downloadSubtitles.firstOrNull { it.url == url }
    }
    val folderDisplayName = remember(detail.item.title) {
        MediaDownloadManager.sanitizeSegment(detail.item.title, "Video")
    }

    ModalBottomSheet(
        onDismissRequest = { if (!state.isQueueingDownloads) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ApertureColors.SurfaceDark,
        contentColor = ApertureColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(
                    model = detail.item.posterUrl,
                    contentDescription = detail.item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 48.dp, height = 68.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ApertureColors.Charcoal)
                        .border(0.75.dp, ApertureColors.GlassBorderSubtle, RoundedCornerShape(8.dp)),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "Download Options",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = ApertureColors.TextPrimary,
                    )
                    Text(
                        text = detail.item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ApertureColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = ApertureColors.TextTertiary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "Downloads/Aperture/$folderDisplayName",
                            style = MaterialTheme.typography.labelSmall,
                            color = ApertureColors.TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Season & Episode selection for series/anime
            if (isSeries) {
                if (detail.seasons.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Season",
                            style = MaterialTheme.typography.titleSmall,
                            color = ApertureColors.TextSecondary,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(detail.seasons, key = { it.seasonNumber }) { season ->
                                val selected = season.seasonNumber == effectiveSeason
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        selectedEpisodes = setOf(1)
                                        onChangeSelection(
                                            season.seasonNumber,
                                            1,
                                            state.downloadSelectedDubId,
                                            state.downloadAudioLabel,
                                        )
                                    },
                                    label = { Text("Season ${season.seasonNumber}") },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("download_season_chip_${season.seasonNumber}"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ApertureColors.AccentWhite,
                                        selectedLabelColor = ApertureColors.PureBlack,
                                        containerColor = ApertureColors.Charcoal,
                                        labelColor = ApertureColors.TextSecondary,
                                    ),
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Episodes (${selectedEpisodes.size} selected)",
                            style = MaterialTheme.typography.titleSmall,
                            color = ApertureColors.TextSecondary,
                        )
                        if (totalEpisodes > 1) {
                            val allSelected = selectedEpisodes.size >= minOf(totalEpisodes, MAX_BATCH_SELECT)
                            TextButton(
                                onClick = {
                                    selectedEpisodes = if (allSelected) {
                                        setOf(state.downloadEpisode.takeIf { it in 1..totalEpisodes } ?: 1)
                                    } else {
                                        (1..minOf(totalEpisodes, MAX_BATCH_SELECT)).toSet()
                                    }
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("download_select_all_episodes_button"),
                            ) {
                                Text(
                                    text = if (allSelected) {
                                        "Reset"
                                    } else if (totalEpisodes > MAX_BATCH_SELECT) {
                                        "Select 1–$MAX_BATCH_SELECT"
                                    } else {
                                        "Select All"
                                    },
                                    color = ApertureColors.AccentWhite,
                                )
                            }
                        }
                    }

                    val epNumbers = remember(totalEpisodes) { (1..totalEpisodes).toList() }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                    ) {
                        items(epNumbers, key = { "dl_ep_${effectiveSeason}_$it" }) { epNum ->
                            val isSelected = epNum in selectedEpisodes
                            val alreadyDownloaded = epNum in downloadedEpisodeSet
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    val updated = if (isSelected && selectedEpisodes.size > 1) {
                                        selectedEpisodes - epNum
                                    } else if (isSelected) {
                                        selectedEpisodes
                                    } else {
                                        selectedEpisodes + epNum
                                    }
                                    selectedEpisodes = updated
                                    if (!isSelected && selectedEpisodes.size == 1) {
                                        onChangeSelection(
                                            effectiveSeason,
                                            epNum,
                                            state.downloadSelectedDubId,
                                            state.downloadAudioLabel,
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = if (alreadyDownloaded) "E$epNum ✓" else "E$epNum",
                                    )
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("download_episode_chip_$epNum"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ApertureColors.AccentWhite,
                                    selectedLabelColor = ApertureColors.PureBlack,
                                    containerColor = ApertureColors.Charcoal,
                                    labelColor = ApertureColors.TextSecondary,
                                ),
                            )
                        }
                    }
                }
            }

            // Audio / Dub selector
            if (detail.dubs.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Audio / Language",
                        style = MaterialTheme.typography.titleSmall,
                        color = ApertureColors.TextSecondary,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(detail.dubs, key = { "dl_dub_${it.subjectId}_${it.languageCode}" }) { dub ->
                            val selected = dub.subjectId == state.downloadSelectedDubId
                            val label = dub.languageName.ifBlank { dub.languageCode.uppercase() }
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        onChangeSelection(
                                            effectiveSeason,
                                            selectedEpisodes.firstOrNull() ?: 1,
                                            dub.subjectId,
                                            label,
                                        )
                                    }
                                },
                                label = { Text(label) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("download_dub_chip_${dub.languageCode.lowercase()}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ApertureColors.AccentWhite,
                                    selectedLabelColor = ApertureColors.PureBlack,
                                    containerColor = ApertureColors.Charcoal,
                                    labelColor = ApertureColors.TextSecondary,
                                ),
                            )
                        }
                    }
                }
            }

            // Quality selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Video Quality",
                    style = MaterialTheme.typography.titleSmall,
                    color = ApertureColors.TextSecondary,
                )

                if (state.isPreparingDownload) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = ApertureColors.AccentWhite,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Fetching available qualities & subtitles…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ApertureColors.TextSecondary,
                        )
                    }
                } else {
                    if (state.downloadError != null) {
                        Text(
                            text = state.downloadError,
                            style = MaterialTheme.typography.bodySmall,
                            color = ApertureColors.ErrorRed,
                        )
                    }

                    state.downloadStreams.forEach { stream ->
                        val isDirect = MediaDownloadManager.isDirectDownloadable(stream)
                        val isSelected = isDirect && stream.id == selectedStreamId
                        val sizeText = MediaDownloadManager.formatBytes(stream.sizeBytes)
                        val metaLine = buildList {
                            add(stream.format.ifBlank { "MP4" })
                            if (stream.codec.isNotBlank()) add(stream.codec)
                            if (sizeText.isNotBlank()) add(sizeText)
                            if (!isDirect) add("Streaming only")
                        }.joinToString(" • ")

                        GlassPanel(
                            shape = RoundedCornerShape(12.dp),
                            backgroundColor = if (isSelected) ApertureColors.CharcoalElevated else ApertureColors.Charcoal,
                            borderColor = if (isSelected) ApertureColors.AccentWhite else ApertureColors.GlassBorderSubtle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .alpha(if (isDirect) 1f else 0.45f)
                                .clip(RoundedCornerShape(12.dp))
                                .then(
                                    if (isDirect) {
                                        Modifier.clickable { selectedStreamId = stream.id }
                                    } else {
                                        Modifier
                                    },
                                )
                                .testTag("download_quality_option_${stream.qualityLabel.lowercase()}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stream.qualityLabel,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ApertureColors.TextPrimary,
                                    )
                                    Text(
                                        text = metaLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ApertureColors.TextSecondary,
                                    )
                                }
                                if (isDirect) {
                                    Icon(
                                        imageVector = if (isSelected) {
                                            Icons.Rounded.CheckCircle
                                        } else {
                                            Icons.Rounded.RadioButtonUnchecked
                                        },
                                        contentDescription = if (isSelected) "Selected" else "Select quality",
                                        tint = if (isSelected) ApertureColors.AccentWhite else ApertureColors.TextTertiary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Subtitle selector
            if (!state.isPreparingDownload && state.downloadStreams.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Subtitles,
                            contentDescription = null,
                            tint = ApertureColors.TextSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Subtitles (saved as .srt/.vtt beside video)",
                            style = MaterialTheme.typography.titleSmall,
                            color = ApertureColors.TextSecondary,
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = selectedSubtitleUrl == null,
                            onClick = { selectedSubtitleUrl = null },
                            label = { Text("None") },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("download_subtitle_none"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ApertureColors.AccentWhite,
                                selectedLabelColor = ApertureColors.PureBlack,
                                containerColor = ApertureColors.Charcoal,
                                labelColor = ApertureColors.TextSecondary,
                            ),
                        )
                        state.downloadSubtitles.forEach { sub ->
                            val selected = selectedSubtitleUrl == sub.url
                            FilterChip(
                                selected = selected,
                                onClick = { selectedSubtitleUrl = sub.url },
                                label = { Text(sub.languageName) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("download_subtitle_${sub.languageCode.lowercase().ifBlank { "track" }}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ApertureColors.AccentWhite,
                                    selectedLabelColor = ApertureColors.PureBlack,
                                    containerColor = ApertureColors.Charcoal,
                                    labelColor = ApertureColors.TextSecondary,
                                ),
                            )
                        }
                    }
                }
            }

            val totalEstimatedSize = remember(chosenStream, selectedEpisodes, isSeries) {
                val perFile = chosenStream?.sizeBytes ?: 0L
                val count = if (isSeries) selectedEpisodes.size else 1
                MediaDownloadManager.formatBytes(perFile * count)
            }
            val buttonLabel = when {
                state.isQueueingDownloads -> "Starting download…"
                isSeries && selectedEpisodes.size > 1 -> buildString {
                    append("Download ${selectedEpisodes.size} Episodes")
                    if (totalEstimatedSize.isNotBlank()) append(" • ~$totalEstimatedSize")
                }
                chosenStream != null -> buildString {
                    append("Download ${chosenStream.qualityLabel}")
                    if (totalEstimatedSize.isNotBlank()) append(" • $totalEstimatedSize")
                }
                else -> "Select a Downloadable Quality"
            }

            Button(
                onClick = {
                    val stream = chosenStream ?: return@Button
                    onConfirmDownload(
                        if (isSeries) selectedEpisodes.sorted() else listOf(0),
                        effectiveSeason,
                        stream,
                        state.downloadAudioLabel,
                        chosenSubtitle,
                    )
                },
                enabled = chosenStream != null && !state.isPreparingDownload && !state.isQueueingDownloads,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.dp, ApertureColors.PureBlack),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ApertureColors.AccentWhite,
                    contentColor = ApertureColors.PureBlack,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("download_confirm_button"),
            ) {
                if (state.isQueueingDownloads) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = ApertureColors.PureBlack,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = buttonLabel,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = "Files are saved in your public Downloads folder and can be played directly in VLC, MX Player, Files, or any video app.",
                style = MaterialTheme.typography.labelSmall,
                color = ApertureColors.TextTertiary,
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}

private const val MAX_BATCH_SELECT = 12
