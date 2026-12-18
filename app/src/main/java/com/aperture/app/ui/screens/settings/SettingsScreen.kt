package com.aperture.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aperture.app.BuildConfig
import com.aperture.app.R
import com.aperture.app.domain.model.PlaybackPreferenceResolver
import com.aperture.app.ui.components.GlassPanel
import com.aperture.app.ui.theme.ApertureColors

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val cacheSize by viewModel.cacheSizeLabel.collectAsStateWithLifecycle()
    val logSize by viewModel.logSizeLabel.collectAsStateWithLifecycle()
    val logContent by viewModel.logContent.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current

    var showAddProviderDialog by remember { mutableStateOf(false) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var showAudioLanguageMenu by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showSubtitleLanguageMenu by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ApertureColors.PureBlack)
            .statusBarsPadding(),
        contentPadding = PaddingValues(16.dp, 14.dp, 16.dp, 110.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = ApertureColors.TextPrimary,
            )
        }

        // Appearance
        item {
            SettingsSection(title = "Appearance") {
                SettingsToggleRow(
                    title = "AMOLED Pure Black",
                    subtitle = "Use #000000 background across all screens",
                    checked = prefs.amoledBlackMode,
                    onCheckedChange = viewModel::setAmoledBlack,
                )
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                SettingsToggleRow(
                    title = "Liquid Glass Surfaces",
                    subtitle = "Subtle translucent panels and hairline borders",
                    checked = prefs.subtleBlurEnabled,
                    onCheckedChange = viewModel::setSubtleBlur,
                )
            }
        }

        // Content & Safety
        item {
            SettingsSection(title = "Content & Safety") {
                SettingsToggleRow(
                    title = "Allow NSFW / 18+ Content",
                    subtitle = "Show adult, erotic, ecchi, and 18+ movies, series, and anime",
                    checked = prefs.allowNsfwContent,
                    onCheckedChange = viewModel::setAllowNsfwContent,
                    modifier = Modifier.testTag("settings_allow_nsfw_toggle"),
                )
            }
        }

        // Playback Preferences
        item {
            SettingsSection(title = "Playback") {
                Box {
                    SettingsValueRow(
                        title = "Preferred Quality",
                        value = prefs.preferredQuality,
                        onClick = { showQualityMenu = true },
                        modifier = Modifier.testTag("settings_preferred_quality"),
                    )
                    DropdownMenu(
                        expanded = showQualityMenu,
                        onDismissRequest = { showQualityMenu = false },
                        containerColor = ApertureColors.CharcoalElevated,
                    ) {
                        PlaybackPreferenceResolver.qualityOptions.forEach { q ->
                            DropdownMenuItem(
                                text = { Text(q, color = ApertureColors.TextPrimary) },
                                onClick = {
                                    showQualityMenu = false
                                    viewModel.setPreferredQuality(q)
                                },
                            )
                        }
                    }
                }
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                Box {
                    SettingsValueRow(
                        title = "Preferred Audio Language",
                        value = PlaybackPreferenceResolver.displayNameForAudio(prefs.preferredAudioLanguage),
                        onClick = { showAudioLanguageMenu = true },
                        modifier = Modifier.testTag("settings_preferred_audio_language"),
                    )
                    DropdownMenu(
                        expanded = showAudioLanguageMenu,
                        onDismissRequest = { showAudioLanguageMenu = false },
                        containerColor = ApertureColors.CharcoalElevated,
                    ) {
                        PlaybackPreferenceResolver.audioLanguageOptions.forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(opt.label, color = ApertureColors.TextPrimary) },
                                onClick = {
                                    showAudioLanguageMenu = false
                                    viewModel.setPreferredAudioLanguage(opt.code)
                                },
                            )
                        }
                    }
                }
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                Box {
                    SettingsValueRow(
                        title = "Default Playback Speed",
                        value = "${prefs.defaultPlaybackSpeed}x",
                        onClick = { showSpeedMenu = true },
                    )
                    DropdownMenu(
                        expanded = showSpeedMenu,
                        onDismissRequest = { showSpeedMenu = false },
                        containerColor = ApertureColors.CharcoalElevated,
                    ) {
                        listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { spd ->
                            DropdownMenuItem(
                                text = { Text("${spd}x", color = ApertureColors.TextPrimary) },
                                onClick = {
                                    showSpeedMenu = false
                                    viewModel.setPlaybackSpeed(spd)
                                },
                            )
                        }
                    }
                }
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                SettingsToggleRow(
                    title = "Resume Playback",
                    subtitle = "Continue from your last saved timestamp",
                    checked = prefs.resumePlayback,
                    onCheckedChange = viewModel::setResumePlayback,
                )
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                SettingsToggleRow(
                    title = "Auto-Play Next Episode",
                    subtitle = "Automatically advance in series and anime",
                    checked = prefs.autoPlayNextEpisode,
                    onCheckedChange = viewModel::setAutoPlayNext,
                )
            }
        }

        // Subtitles
        item {
            SettingsSection(title = "Subtitles") {
                SettingsToggleRow(
                    title = "Enable Subtitles by Default",
                    subtitle = "Auto-select matching caption track when available",
                    checked = prefs.subtitleEnabled,
                    onCheckedChange = viewModel::setSubtitleEnabled,
                )
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                Box {
                    SettingsValueRow(
                        title = "Preferred Subtitle Language",
                        value = PlaybackPreferenceResolver.displayNameForSubtitle(prefs.subtitleLanguage),
                        onClick = { showSubtitleLanguageMenu = true },
                        modifier = Modifier.testTag("settings_subtitle_language"),
                    )
                    DropdownMenu(
                        expanded = showSubtitleLanguageMenu,
                        onDismissRequest = { showSubtitleLanguageMenu = false },
                        containerColor = ApertureColors.CharcoalElevated,
                    ) {
                        PlaybackPreferenceResolver.subtitleLanguageOptions.forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(opt.label, color = ApertureColors.TextPrimary) },
                                onClick = {
                                    showSubtitleLanguageMenu = false
                                    viewModel.setSubtitleLanguage(opt.code)
                                },
                            )
                        }
                    }
                }
            }
        }

        // External Playback Providers
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Playback Providers",
                        style = MaterialTheme.typography.titleMedium,
                        color = ApertureColors.TextSecondary,
                    )
                    TextButton(onClick = { showAddProviderDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = ApertureColors.AccentWhite)
                        Text("Add Provider", color = ApertureColors.AccentWhite)
                    }
                }

                GlassPanel(shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        providers.forEachIndexed { idx, provider ->
                            if (idx > 0) {
                                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = provider.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = ApertureColors.TextPrimary,
                                    )
                                    Text(
                                        text = "${provider.type} • ${provider.baseUrl}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ApertureColors.TextTertiary,
                                        maxLines = 1,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (provider.id != "builtin_primary") {
                                        IconButton(onClick = { viewModel.removeProvider(provider.id) }) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Remove",
                                                tint = ApertureColors.TextTertiary,
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = provider.isEnabled,
                                        onCheckedChange = { viewModel.setProviderEnabled(provider.id, it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = ApertureColors.PureBlack,
                                            checkedTrackColor = ApertureColors.AccentWhite,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Cache & Storage
        item {
            SettingsSection(title = "Cache & Storage") {
                SettingsValueRow(
                    title = "Cached Images & Metadata",
                    value = cacheSize,
                    onClick = viewModel::refreshCacheSize,
                )
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                SettingsValueRow(
                    title = "Clear Cache",
                    value = "Free space",
                    onClick = viewModel::clearAllCaches,
                )
            }
        }

        // App Logs & Crash Diagnostics
        item {
            SettingsSection(title = "Diagnostics & Logs") {
                SettingsValueRow(
                    title = "App & Crash Logs",
                    value = logSize,
                    onClick = {
                        viewModel.refreshLogs()
                        showLogsDialog = true
                    },
                )
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                SettingsValueRow(
                    title = "Clear Logs",
                    value = "Reset",
                    onClick = viewModel::clearLogs,
                )
            }
        }

        // About Aperture
        item {
            SettingsSection(title = "About Aperture") {
                SettingsValueRow(
                    title = "Version",
                    value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    onClick = {},
                )
                HorizontalDivider(color = ApertureColors.GlassBorderSubtle)
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Aperture — Android Media Platform",
                        style = MaterialTheme.typography.titleMedium,
                        color = ApertureColors.TextPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "All-in-one entertainment platform for discovering, organizing, and streaming movies, TV shows, and anime.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ApertureColors.TextSecondary,
                    )
                }
            }
        }

        // Developer Info
        item {
            SettingsSection(title = "Developer") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Ayush Ranjan",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = ApertureColors.TextPrimary,
                        )
                        Text(
                            text = "Creator & Developer",
                            style = MaterialTheme.typography.bodySmall,
                            color = ApertureColors.TextTertiary,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Top,
                    ) {
                        DeveloperSocialCircle(
                            iconRes = R.drawable.ic_social_telegram,
                            contentDescription = "Open Telegram @ayush9942",
                            label = "Telegram",
                            handle = "@ayush9942",
                            isAppLogo = false,
                            containerColor = Color(0xFF229ED9),
                            onClick = { runCatching { uriHandler.openUri("https://t.me/ayush9942") } },
                            modifier = Modifier.testTag("dev_link_telegram"),
                        )
                        DeveloperSocialCircle(
                            iconRes = R.drawable.ic_aperture_logo,
                            contentDescription = "Open Updates Channel @Ayuuu_Release",
                            label = "Updates",
                            handle = "@Ayuuu_Release",
                            isAppLogo = true,
                            containerColor = ApertureColors.PureBlack,
                            onClick = { runCatching { uriHandler.openUri("https://t.me/Ayuuu_Release") } },
                            modifier = Modifier.testTag("dev_link_updates"),
                        )
                        DeveloperSocialCircle(
                            iconRes = R.drawable.ic_social_github,
                            contentDescription = "Open GitHub Ayush9942",
                            label = "GitHub",
                            handle = "Ayush9942",
                            isAppLogo = false,
                            containerColor = Color(0xFF24292F),
                            onClick = { runCatching { uriHandler.openUri("https://github.com/Ayush9942") } },
                            modifier = Modifier.testTag("dev_link_github"),
                        )
                    }
                }
            }
        }
    }

    if (showAddProviderDialog) {
        AddProviderDialog(
            onDismiss = { showAddProviderDialog = false },
            onAdd = { name, url, type ->
                viewModel.addProvider(name, url, type)
                showAddProviderDialog = false
            },
        )
    }

    if (showLogsDialog) {
        AlertDialog(
            onDismissRequest = { showLogsDialog = false },
            containerColor = ApertureColors.CharcoalElevated,
            title = { Text("App & Crash Logs ($logSize)", color = ApertureColors.TextPrimary) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .background(ApertureColors.PureBlack, RoundedCornerShape(10.dp))
                        .padding(10.dp)
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = logContent,
                        color = ApertureColors.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(logContent))
                }) {
                    Text("Copy", color = ApertureColors.AccentWhite)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        viewModel.clearLogs()
                    }) {
                        Text("Clear", color = ApertureColors.ErrorRed)
                    }
                    TextButton(onClick = { showLogsDialog = false }) {
                        Text("Close", color = ApertureColors.TextSecondary)
                    }
                }
            },
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = ApertureColors.TextSecondary,
        )
        GlassPanel(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = ApertureColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = ApertureColors.TextTertiary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ApertureColors.PureBlack,
                checkedTrackColor = ApertureColors.AccentWhite,
            ),
        )
    }
}

@Composable
private fun SettingsValueRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = ApertureColors.TextPrimary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = ApertureColors.TextSecondary)
    }
}

@Composable
private fun AddProviderDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, url: String, type: String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("CUSTOM_JSON") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ApertureColors.CharcoalElevated,
        title = { Text("Add Playback Provider", color = ApertureColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Provider Name") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Endpoint URL or Template") },
                    placeholder = { Text("https://.../stream?id={id}&s={season}&e={episode}") },
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("CUSTOM_JSON" to "JSON Endpoint", "CUSTOM_HOST" to "Compatible Host").forEach { (key, label) ->
                        FilterChip(
                            selected = type == key,
                            onClick = { type = key },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ApertureColors.AccentWhite,
                                selectedLabelColor = ApertureColors.PureBlack,
                            ),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(name, url, type) }) {
                Text("Add", color = ApertureColors.AccentWhite)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ApertureColors.TextSecondary)
            }
        },
    )
}

@Composable
private fun DeveloperSocialCircle(
    iconRes: Int,
    contentDescription: String,
    label: String,
    handle: String,
    isAppLogo: Boolean,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 80.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(containerColor)
                .border(0.75.dp, ApertureColors.GlassBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (isAppLogo) {
                Image(
                    painter = painterResource(id = iconRes),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = contentDescription,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = ApertureColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = handle,
                style = MaterialTheme.typography.labelSmall,
                color = ApertureColors.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
