package com.aperture.app.ui.screens.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.ui.AspectRatioFrameLayout
import com.aperture.app.domain.model.DubTrack
import com.aperture.app.domain.model.StreamSource
import com.aperture.app.domain.model.SubtitleTrack
import com.aperture.app.ui.theme.ApertureColors

enum class PlayerAspectMode(val label: String, val resizeMode: Int, val extraScale: Float = 1f) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT, 1f),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_ZOOM, 1f),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM, 1.18f),
    STRETCH("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL, 1f),
}

enum class SleepTimerOption(val label: String, val minutes: Int) {
    OFF("Off", 0),
    MIN_15("15 min", 15),
    MIN_30("30 min", 30),
    MIN_45("45 min", 45),
    MIN_60("60 min", 60),
    END_OF_EPISODE("End of Episode", -1),
}

enum class SubtitleBackgroundStyle(val label: String) {
    NONE("None"),
    TRANSLUCENT("Glass"),
    SOLID("Box"),
}

enum class SubtitleColorPreset(val label: String, val color: Color) {
    WHITE("White", Color.White),
    WARM_YELLOW("Yellow", Color(0xFFFFE082)),
    CYAN("Cyan", Color(0xFFB2EBF2)),
}

data class AudioTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val details: String,
    val isSelected: Boolean,
)

data class EmbeddedSubtitleOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val languageCode: String,
    val isSelected: Boolean,
)

data class QualityOption(
    val id: String,
    val label: String,
    val sublabel: String,
    val isAuto: Boolean,
    val streamIndex: Int,
    val abrMaxHeight: Int? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioTrackSheet(
    tracks: List<AudioTrackOption>,
    dubs: List<DubTrack>,
    activeSubjectId: String,
    isSwitchingDub: Boolean,
    onSelectTrack: (AudioTrackOption) -> Unit,
    onSelectDub: (DubTrack) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0C0D10),
        contentColor = ApertureColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetHeaderRow(icon = Icons.Rounded.Audiotrack, title = "Audio & Language")

            if (tracks.isNotEmpty()) {
                Text(
                    text = "Stream Audio Tracks",
                    style = MaterialTheme.typography.labelLarge,
                    color = ApertureColors.TextSecondary,
                )
                tracks.forEach { track ->
                    SheetOptionRow(
                        title = track.label,
                        subtitle = track.details.takeIf { it.isNotBlank() },
                        selected = track.isSelected,
                        onClick = { onSelectTrack(track) },
                    )
                }
            } else {
                Text(
                    text = "Using default stream audio track.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ApertureColors.TextSecondary,
                )
            }

            if (dubs.size > 1) {
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = null,
                            tint = ApertureColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Dubbed Versions",
                            style = MaterialTheme.typography.labelLarge,
                            color = ApertureColors.TextSecondary,
                        )
                    }
                    if (isSwitchingDub) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp,
                        )
                    }
                }
                dubs.forEach { dub ->
                    val isSelected = dub.subjectId == activeSubjectId
                    val sub = buildList {
                        if (dub.languageCode.isNotBlank()) add(dub.languageCode.uppercase())
                        if (dub.isOriginal) add("Original")
                    }.joinToString(" • ")
                    SheetOptionRow(
                        title = dub.languageName.ifBlank { dub.languageCode.uppercase() },
                        subtitle = sub.takeIf { it.isNotBlank() },
                        selected = isSelected,
                        onClick = { if (!isSwitchingDub) onSelectDub(dub) },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SubtitleSheet(
    subtitles: List<SubtitleTrack>,
    embeddedSubtitles: List<EmbeddedSubtitleOption>,
    selectedSidecarIndex: Int,
    selectedEmbeddedTrack: Pair<Int, Int>?,
    subtitleDelayMs: Long,
    fontSizeSp: Float,
    backgroundStyle: SubtitleBackgroundStyle,
    colorPreset: SubtitleColorPreset,
    delayControlsSupported: Boolean,
    onSelectOff: () -> Unit,
    onSelectSidecar: (Int) -> Unit,
    onSelectEmbedded: (EmbeddedSubtitleOption) -> Unit,
    onAdjustDelayMs: (Long) -> Unit,
    onResetDelay: () -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onSelectBackgroundStyle: (SubtitleBackgroundStyle) -> Unit,
    onSelectColorPreset: (SubtitleColorPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    val isOff = selectedSidecarIndex == -1 && selectedEmbeddedTrack == null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0C0D10),
        contentColor = ApertureColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetHeaderRow(icon = Icons.Rounded.Subtitles, title = "Subtitles & Appearance")

            SheetOptionRow(
                title = "Off",
                selected = isOff,
                onClick = onSelectOff,
            )

            if (subtitles.isNotEmpty()) {
                Text(
                    text = "Available Subtitles",
                    style = MaterialTheme.typography.labelLarge,
                    color = ApertureColors.TextSecondary,
                )
                subtitles.forEachIndexed { idx, sub ->
                    SheetOptionRow(
                        title = sub.languageName,
                        subtitle = sub.languageCode.uppercase(),
                        selected = idx == selectedSidecarIndex && selectedEmbeddedTrack == null,
                        onClick = { onSelectSidecar(idx) },
                    )
                }
            }

            if (embeddedSubtitles.isNotEmpty()) {
                Text(
                    text = "Embedded Captions",
                    style = MaterialTheme.typography.labelLarge,
                    color = ApertureColors.TextSecondary,
                )
                embeddedSubtitles.forEach { emb ->
                    val selected = selectedEmbeddedTrack == (emb.groupIndex to emb.trackIndex)
                    SheetOptionRow(
                        title = emb.label,
                        subtitle = emb.languageCode.uppercase().takeIf { it.isNotBlank() },
                        selected = selected,
                        onClick = { onSelectEmbedded(emb) },
                    )
                }
            }

            if (delayControlsSupported) {
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Subtitle Delay", style = MaterialTheme.typography.titleMedium, color = ApertureColors.TextPrimary)
                        val sec = subtitleDelayMs / 1000f
                        val label = when {
                            subtitleDelayMs > 0L -> "+%.1fs".format(sec)
                            subtitleDelayMs < 0L -> "%.1fs".format(sec)
                            else -> "0.0s"
                        }
                        Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StepDelayChip("-0.5s") { onAdjustDelayMs(-500L) }
                        StepDelayChip("-0.1s") { onAdjustDelayMs(-100L) }
                        TextButton(
                            onClick = onResetDelay,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp), tint = ApertureColors.TextSecondary)
                            Spacer(Modifier.width(4.dp))
                            Text("Reset", color = ApertureColors.TextSecondary)
                        }
                        StepDelayChip("+0.1s") { onAdjustDelayMs(100L) }
                        StepDelayChip("+0.5s") { onAdjustDelayMs(500L) }
                    }
                }
            }

            HorizontalDivider(color = ApertureColors.GlassBorderSubtle)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Text Size", style = MaterialTheme.typography.titleMedium, color = ApertureColors.TextPrimary)
                    Text("${fontSizeSp.toInt()}sp", style = MaterialTheme.typography.bodyMedium, color = ApertureColors.TextSecondary)
                }
                Slider(
                    value = fontSizeSp,
                    onValueChange = onFontSizeChange,
                    valueRange = 14f..30f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                    ),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Background Style", style = MaterialTheme.typography.titleMedium, color = ApertureColors.TextPrimary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SubtitleBackgroundStyle.entries.forEach { style ->
                        FilterChip(
                            selected = style == backgroundStyle,
                            onClick = { onSelectBackgroundStyle(style) },
                            label = { Text(style.label) },
                            colors = expressiveChipColors(),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Text Color", style = MaterialTheme.typography.titleMedium, color = ApertureColors.TextPrimary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SubtitleColorPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = preset == colorPreset,
                            onClick = { onSelectColorPreset(preset) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(preset.color)
                                        .border(0.75.dp, Color.White.copy(alpha = 0.4f), CircleShape),
                                )
                            },
                            label = { Text(preset.label) },
                            colors = expressiveChipColors(),
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QualitySheet(
    options: List<QualityOption>,
    selectedOptionId: String,
    onSelectOption: (QualityOption) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0C0D10),
        contentColor = ApertureColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SheetHeaderRow(icon = Icons.Rounded.HighQuality, title = "Video Quality")
            options.forEach { opt ->
                SheetOptionRow(
                    title = opt.label,
                    subtitle = opt.sublabel.takeIf { it.isNotBlank() },
                    selected = opt.id == selectedOptionId,
                    onClick = { onSelectOption(opt) },
                )
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeedSheet(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0C0D10),
        contentColor = ApertureColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Playback Speed", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    text = formatSpeedLabel(currentSpeed),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }

            // Fine adjustment stepper
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { onSelectSpeed((currentSpeed - 0.05f).coerceIn(0.25f, 2.0f)) },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(ApertureColors.CharcoalElevated),
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Slower", tint = Color.White)
                }

                TextButton(
                    onClick = { onSelectSpeed(1.0f) },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Text("Reset 1.0x", color = ApertureColors.TextSecondary)
                }

                IconButton(
                    onClick = { onSelectSpeed((currentSpeed + 0.05f).coerceIn(0.25f, 2.0f)) },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(ApertureColors.CharcoalElevated),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Faster", tint = Color.White)
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                speeds.forEach { spd ->
                    val selected = kotlin.math.abs(currentSpeed - spd) < 0.01f
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSpeed(spd) },
                        label = { Text(formatSpeedLabel(spd)) },
                        colors = expressiveChipColors(),
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MoreSettingsSheet(
    qualityOptions: List<QualityOption>,
    selectedQualityId: String,
    currentStream: StreamSource?,
    aspectMode: PlayerAspectMode,
    sleepTimerOption: SleepTimerOption,
    sleepRemainingSeconds: Int,
    pipSupported: Boolean,
    bufferedPercent: Int,
    videoResolutionText: String,
    videoFpsText: String,
    activeAudioLabel: String,
    onSelectQuality: (QualityOption) -> Unit,
    onSelectAspectMode: (PlayerAspectMode) -> Unit,
    onSelectSleepTimer: (SleepTimerOption) -> Unit,
    onEnterPip: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0C0D10),
        contentColor = ApertureColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Playback Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

            // Quality
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetSectionHeader(Icons.Rounded.HighQuality, "Video Quality")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    qualityOptions.forEach { opt ->
                        FilterChip(
                            selected = opt.id == selectedQualityId,
                            onClick = { onSelectQuality(opt) },
                            label = { Text(opt.label) },
                            colors = expressiveChipColors(),
                        )
                    }
                }
            }

            HorizontalDivider(color = ApertureColors.GlassBorderSubtle)

            // Aspect Ratio
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetSectionHeader(Icons.Rounded.AspectRatio, "Aspect Ratio")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlayerAspectMode.entries.forEach { mode ->
                        FilterChip(
                            selected = mode == aspectMode,
                            onClick = { onSelectAspectMode(mode) },
                            label = { Text(mode.label) },
                            colors = expressiveChipColors(),
                        )
                    }
                }
            }

            HorizontalDivider(color = ApertureColors.GlassBorderSubtle)

            // Sleep Timer
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SheetSectionHeader(Icons.Rounded.Timer, "Sleep Timer")
                    if (sleepRemainingSeconds > 0) {
                        Text(
                            text = formatPlayerTime(sleepRemainingSeconds * 1000L),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SleepTimerOption.entries.forEach { opt ->
                        FilterChip(
                            selected = opt == sleepTimerOption,
                            onClick = { onSelectSleepTimer(opt) },
                            label = { Text(opt.label) },
                            colors = expressiveChipColors(),
                        )
                    }
                }
            }

            if (pipSupported) {
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                LiquidGlassSurface(
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            onDismiss()
                            onEnterPip()
                        }
                        .testTag("sheet_pip_action"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null, tint = Color.White)
                            Text("Picture-in-Picture", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        }
                        Text("Enter", style = MaterialTheme.typography.labelLarge, color = ApertureColors.TextSecondary)
                    }
                }
            }

            // Stream & Playback Info
            HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SheetSectionHeader(Icons.Rounded.Info, "Stream & Playback Info")
                val infoParts = buildList {
                    if (videoResolutionText.isNotBlank()) add("Video: $videoResolutionText")
                    if (videoFpsText.isNotBlank()) add(videoFpsText)
                    if (currentStream != null) {
                        add("Format: ${currentStream.format}")
                        if (currentStream.codec.isNotBlank()) add("Codec: ${currentStream.codec}")
                        add("Provider: ${currentStream.providerName}")
                    }
                    if (activeAudioLabel.isNotBlank()) add("Audio: $activeAudioLabel")
                    add("Buffered: $bufferedPercent%")
                }
                Text(
                    text = infoParts.joinToString("  •  "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = ApertureColors.TextSecondary,
                )
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SheetHeaderRow(icon: ImageVector, title: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SheetSectionHeader(icon: ImageVector, title: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = ApertureColors.TextSecondary, modifier = Modifier.size(18.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = ApertureColors.TextPrimary)
    }
}

@Composable
private fun StepDelayChip(label: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(ApertureColors.CharcoalElevated)
            .border(0.75.dp, ApertureColors.GlassBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@Composable
private fun SheetOptionRow(
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val borderBrush = Brush.verticalGradient(
        colors = if (selected) {
            listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.3f))
        } else {
            listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.05f))
        }
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color(0xFF1E2028) else ApertureColors.Charcoal)
            .border(BorderStroke(0.75.dp, borderBrush), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = ApertureColors.TextTertiary)
            }
        }
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color.White)
        }
    }
}

@Composable
private fun expressiveChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = Color.White,
    selectedLabelColor = Color.Black,
    containerColor = ApertureColors.CharcoalElevated,
    labelColor = ApertureColors.TextPrimary,
)
