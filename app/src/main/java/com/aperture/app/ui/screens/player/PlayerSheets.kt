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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.ui.AspectRatioFrameLayout
import com.aperture.app.domain.model.StreamSource
import com.aperture.app.domain.model.SubtitleTrack
import com.aperture.app.ui.components.GlassPanel
import com.aperture.app.ui.theme.ApertureColors

enum class PlayerAspectMode(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    STRETCH("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH),
}

enum class SleepTimerOption(val label: String, val minutes: Int) {
    OFF("Off", 0),
    MIN_15("15 min", 15),
    MIN_30("30 min", 30),
    MIN_45("45 min", 45),
    MIN_60("60 min", 60),
    END_OF_EPISODE("End of Episode", -1),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioTrackSheet(
    tracks: List<Pair<Int, String>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ApertureColors.SurfaceDark,
        contentColor = ApertureColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Audio Track", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (tracks.isEmpty()) {
                Text(
                    text = "Using default stream audio track.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ApertureColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                tracks.forEachIndexed { idx, (_, label) ->
                    SheetOptionRow(
                        title = label,
                        selected = idx == selectedIndex || (selectedIndex == -1 && idx == 0),
                        onClick = { onSelect(idx) },
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtitleSheet(
    subtitles: List<SubtitleTrack>,
    selectedIndex: Int,
    fontSizeSp: Float,
    showBackground: Boolean,
    onSelectTrack: (Int) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onToggleBackground: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ApertureColors.SurfaceDark,
        contentColor = ApertureColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Subtitles & Appearance", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

            SheetOptionRow(
                title = "Off",
                selected = selectedIndex == -1,
                onClick = { onSelectTrack(-1) },
            )

            subtitles.forEachIndexed { idx, sub ->
                SheetOptionRow(
                    title = sub.languageName,
                    subtitle = sub.languageCode.uppercase(),
                    selected = idx == selectedIndex,
                    onClick = { onSelectTrack(idx) },
                )
            }

            HorizontalDivider(color = ApertureColors.GlassBorderSubtle)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Subtitle Size", style = MaterialTheme.typography.titleMedium, color = ApertureColors.TextPrimary)
                    Text("${fontSizeSp.toInt()}sp", style = MaterialTheme.typography.bodyMedium, color = ApertureColors.TextSecondary)
                }
                Slider(
                    value = fontSizeSp,
                    onValueChange = onFontSizeChange,
                    valueRange = 14f..28f,
                    colors = SliderDefaults.colors(
                        thumbColor = ApertureColors.AccentWhite,
                        activeTrackColor = ApertureColors.AccentWhite,
                    ),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Caption Background Box", style = MaterialTheme.typography.titleMedium, color = ApertureColors.TextPrimary)
                Switch(
                    checked = showBackground,
                    onCheckedChange = onToggleBackground,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ApertureColors.PureBlack,
                        checkedTrackColor = ApertureColors.AccentWhite,
                    ),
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
        containerColor = ApertureColors.SurfaceDark,
        contentColor = ApertureColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Playback Speed", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                speeds.forEach { spd ->
                    val selected = kotlin.math.abs(currentSpeed - spd) < 0.01f
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSpeed(spd) },
                        label = { Text("${spd}x") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ApertureColors.AccentWhite,
                            selectedLabelColor = ApertureColors.PureBlack,
                            containerColor = ApertureColors.Charcoal,
                            labelColor = ApertureColors.TextPrimary,
                        ),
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
    streams: List<StreamSource>,
    currentStreamIndex: Int,
    aspectMode: PlayerAspectMode,
    sleepTimerOption: SleepTimerOption,
    pipSupported: Boolean,
    bufferedPercent: Int,
    videoResolutionText: String,
    onSelectQuality: (Int) -> Unit,
    onSelectAspectMode: (PlayerAspectMode) -> Unit,
    onSelectSleepTimer: (SleepTimerOption) -> Unit,
    onEnterPip: () -> Unit,
    onDismiss: () -> Unit,
) {
    val currentStream = streams.getOrNull(currentStreamIndex)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ApertureColors.SurfaceDark,
        contentColor = ApertureColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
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
                    streams.forEachIndexed { idx, stream ->
                        val selected = idx == currentStreamIndex
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectQuality(idx) },
                            label = { Text("${stream.qualityLabel} (${stream.format})") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ApertureColors.AccentWhite,
                                selectedLabelColor = ApertureColors.PureBlack,
                                containerColor = ApertureColors.Charcoal,
                                labelColor = ApertureColors.TextPrimary,
                            ),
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
                        val selected = mode == aspectMode
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectAspectMode(mode) },
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ApertureColors.AccentWhite,
                                selectedLabelColor = ApertureColors.PureBlack,
                                containerColor = ApertureColors.Charcoal,
                                labelColor = ApertureColors.TextPrimary,
                            ),
                        )
                    }
                }
            }

            HorizontalDivider(color = ApertureColors.GlassBorderSubtle)

            // Sleep Timer
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetSectionHeader(Icons.Rounded.Timer, "Sleep Timer")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SleepTimerOption.entries.forEach { opt ->
                        val selected = opt == sleepTimerOption
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectSleepTimer(opt) },
                            label = { Text(opt.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ApertureColors.AccentWhite,
                                selectedLabelColor = ApertureColors.PureBlack,
                                containerColor = ApertureColors.Charcoal,
                                labelColor = ApertureColors.TextPrimary,
                            ),
                        )
                    }
                }
            }

            if (pipSupported) {
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                GlassPanel(
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            onDismiss()
                            onEnterPip()
                        },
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
                            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null, tint = ApertureColors.TextPrimary)
                            Text("Picture-in-Picture", style = MaterialTheme.typography.titleMedium, color = ApertureColors.TextPrimary)
                        }
                        Text("Open", style = MaterialTheme.typography.labelMedium, color = ApertureColors.TextSecondary)
                    }
                }
            }

            // Stream Info
            HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SheetSectionHeader(Icons.Rounded.Info, "Stream Info")
                val infoLine = buildList {
                    if (videoResolutionText.isNotBlank()) add("Video: $videoResolutionText")
                    if (currentStream != null) {
                        add("Format: ${currentStream.format}")
                        if (currentStream.codec.isNotBlank()) add("Codec: ${currentStream.codec}")
                        add("Source: ${currentStream.providerName}")
                    }
                    add("Buffer: $bufferedPercent%")
                }.joinToString("  •  ")
                Text(
                    text = infoLine,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ApertureColors.TextSecondary,
                )
            }

            Spacer(Modifier.height(20.dp))
        }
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
private fun SheetOptionRow(
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) ApertureColors.CharcoalElevated else ApertureColors.Charcoal)
            .border(
                BorderStroke(0.75.dp, if (selected) ApertureColors.AccentWhite else ApertureColors.GlassBorderSubtle),
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = ApertureColors.TextPrimary)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = ApertureColors.TextTertiary)
            }
        }
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = ApertureColors.AccentWhite)
        }
    }
}
