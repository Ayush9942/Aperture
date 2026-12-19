package com.aperture.app.ui.screens.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbSunny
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val accountSession by viewModel.accountSession.collectAsStateWithLifecycle()
    val cacheSize by viewModel.cacheSizeLabel.collectAsStateWithLifecycle()
    val logSize by viewModel.logSizeLabel.collectAsStateWithLifecycle()
    val logContent by viewModel.logContent.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current

    var showAddProviderDialog by remember { mutableStateOf(false) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showClearSearchesDialog by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    var showQualityMenu by remember { mutableStateOf(false) }
    var showAudioLanguageMenu by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showAspectMenu by remember { mutableStateOf(false) }
    var showSeekStepMenu by remember { mutableStateOf(false) }
    var showAutoHideMenu by remember { mutableStateOf(false) }
    var showSubtitleLanguageMenu by remember { mutableStateOf(false) }
    var showSubtitleSizeMenu by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ApertureColors.PureBlack)
            .statusBarsPadding(),
        contentPadding = PaddingValues(16.dp, 14.dp, 16.dp, 116.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = ApertureColors.TextPrimary,
                )
                Text(
                    text = statusBanner ?: "Customize playback, safety, subtitles, and storage",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (statusBanner != null) ApertureColors.AccentWhite else ApertureColors.TextTertiary,
                )
            }
        }

        // Optional Account & Multiple Watching Profiles
        item {
            AccountSection(
                session = accountSession,
                onSignInClick = { viewModel.signInWithGoogle(context) },
                onSignOutClick = { viewModel.signOut(context) },
                onSyncNow = viewModel::syncNow,
                onSelectProfile = viewModel::selectProfile,
                onCreateProfile = viewModel::createProfile,
                onUpdateProfile = viewModel::updateProfile,
                onDeleteProfile = viewModel::deleteProfile,
            )
        }

        // Playback Preferences
        item {
            SettingsSection(title = "Playback") {
                SettingsDropdownRow(
                    icon = Icons.Rounded.HighQuality,
                    title = "Preferred Quality",
                    subtitle = "Default resolution when starting playback",
                    value = prefs.preferredQuality,
                    expanded = showQualityMenu,
                    onOpen = { showQualityMenu = true },
                    onDismiss = { showQualityMenu = false },
                    options = PlaybackPreferenceResolver.qualityOptions,
                    onSelect = { q ->
                        showQualityMenu = false
                        viewModel.setPreferredQuality(q)
                    },
                    modifier = Modifier.testTag("settings_preferred_quality"),
                )
                SettingsDivider()
                SettingsDropdownRow(
                    icon = Icons.Rounded.RecordVoiceOver,
                    title = "Preferred Audio Language",
                    subtitle = "Auto-selected dub or track when available",
                    value = PlaybackPreferenceResolver.displayNameForAudio(prefs.preferredAudioLanguage),
                    expanded = showAudioLanguageMenu,
                    onOpen = { showAudioLanguageMenu = true },
                    onDismiss = { showAudioLanguageMenu = false },
                    options = PlaybackPreferenceResolver.audioLanguageOptions.map { it.label },
                    onSelect = { label ->
                        showAudioLanguageMenu = false
                        val code = PlaybackPreferenceResolver.audioLanguageOptions
                            .firstOrNull { it.label == label }?.code ?: "en"
                        viewModel.setPreferredAudioLanguage(code)
                    },
                    modifier = Modifier.testTag("settings_preferred_audio_language"),
                )
                SettingsDivider()
                SettingsDropdownRow(
                    icon = Icons.Rounded.Speed,
                    title = "Default Playback Speed",
                    value = "${prefs.defaultPlaybackSpeed}x",
                    expanded = showSpeedMenu,
                    onOpen = { showSpeedMenu = true },
                    onDismiss = { showSpeedMenu = false },
                    options = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f).map { "${it}x" },
                    onSelect = { label ->
                        showSpeedMenu = false
                        label.removeSuffix("x").toFloatOrNull()?.let(viewModel::setPlaybackSpeed)
                    },
                    modifier = Modifier.testTag("settings_playback_speed"),
                )
                SettingsDivider()
                SettingsDropdownRow(
                    icon = Icons.Rounded.AspectRatio,
                    title = "Default Aspect Ratio",
                    subtitle = "How videos fit the screen on launch",
                    value = prefs.defaultAspectMode,
                    expanded = showAspectMenu,
                    onOpen = { showAspectMenu = true },
                    onDismiss = { showAspectMenu = false },
                    options = listOf("Fit", "Fill", "Zoom", "Stretch"),
                    onSelect = { mode ->
                        showAspectMenu = false
                        viewModel.setDefaultAspectMode(mode)
                    },
                    modifier = Modifier.testTag("settings_default_aspect_mode"),
                )
                SettingsDivider()
                SettingsDropdownRow(
                    icon = Icons.Rounded.FastForward,
                    title = "Seek Step Duration",
                    subtitle = "Used by double-tap, skip buttons, and PiP",
                    value = "${prefs.seekStepSeconds}s",
                    expanded = showSeekStepMenu,
                    onOpen = { showSeekStepMenu = true },
                    onDismiss = { showSeekStepMenu = false },
                    options = listOf("5s", "10s", "15s", "30s"),
                    onSelect = { label ->
                        showSeekStepMenu = false
                        label.removeSuffix("s").toIntOrNull()?.let(viewModel::setSeekStepSeconds)
                    },
                    modifier = Modifier.testTag("settings_seek_step"),
                )
                SettingsDivider()
                val autoHideOptions = listOf(2000L to "2s", 3500L to "3.5s", 5000L to "5s", 8000L to "8s")
                val currentAutoHideLabel = autoHideOptions.firstOrNull { it.first == prefs.controlsAutoHideMs }?.second ?: "3.5s"
                SettingsDropdownRow(
                    icon = Icons.Rounded.Timer,
                    title = "Auto-Hide Controls",
                    subtitle = "Hide player overlay after inactivity",
                    value = currentAutoHideLabel,
                    expanded = showAutoHideMenu,
                    onOpen = { showAutoHideMenu = true },
                    onDismiss = { showAutoHideMenu = false },
                    options = autoHideOptions.map { it.second },
                    onSelect = { label ->
                        showAutoHideMenu = false
                        autoHideOptions.firstOrNull { it.second == label }?.first?.let(viewModel::setControlsAutoHideMs)
                    },
                    modifier = Modifier.testTag("settings_controls_auto_hide"),
                )
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Rounded.PictureInPictureAlt,
                    title = "Auto-Enter Picture-in-Picture",
                    subtitle = "Minimize into a playable floating window when leaving",
                    checked = prefs.autoEnterPip,
                    onCheckedChange = viewModel::setAutoEnterPip,
                    modifier = Modifier.testTag("settings_auto_enter_pip"),
                )
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Rounded.WbSunny,
                    title = "Keep Screen On",
                    subtitle = "Prevent the display from sleeping while playing",
                    checked = prefs.keepScreenOn,
                    onCheckedChange = viewModel::setKeepScreenOn,
                    modifier = Modifier.testTag("settings_keep_screen_on"),
                )
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Rounded.PlayCircleOutline,
                    title = "Resume Playback",
                    subtitle = "Continue from your last saved timestamp",
                    checked = prefs.resumePlayback,
                    onCheckedChange = viewModel::setResumePlayback,
                    modifier = Modifier.testTag("settings_resume_playback"),
                )
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Rounded.SkipNext,
                    title = "Auto-Play Next Episode",
                    subtitle = "Automatically advance in series and anime",
                    checked = prefs.autoPlayNextEpisode,
                    onCheckedChange = viewModel::setAutoPlayNext,
                    modifier = Modifier.testTag("settings_autoplay_next"),
                )
            }
        }

        // Player Gestures
        item {
            SettingsSection(title = "Gestures") {
                SettingsToggleRow(
                    icon = Icons.Rounded.VolumeUp,
                    title = "Volume Swipe Gesture",
                    subtitle = "Swipe up or down on the right side to adjust audio",
                    checked = prefs.volumeGestureEnabled,
                    onCheckedChange = viewModel::setVolumeGestureEnabled,
                    modifier = Modifier.testTag("settings_volume_gesture"),
                )
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Rounded.BrightnessMedium,
                    title = "Brightness Swipe Gesture",
                    subtitle = "Swipe up or down on the left side to adjust brightness",
                    checked = prefs.brightnessGestureEnabled,
                    onCheckedChange = viewModel::setBrightnessGestureEnabled,
                    modifier = Modifier.testTag("settings_brightness_gesture"),
                )
                SettingsDivider()
                SettingsToggleRow(
                    icon = Icons.Rounded.FastForward,
                    title = "Hold for 2x Speed",
                    subtitle = "Press and hold anywhere on the video to play at 2x",
                    checked = prefs.holdTo2xEnabled,
                    onCheckedChange = viewModel::setHoldTo2xEnabled,
                    modifier = Modifier.testTag("settings_hold_to_2x"),
                )
            }
        }

        // Subtitles
        item {
            SettingsSection(title = "Subtitles") {
                SettingsToggleRow(
                    icon = Icons.Rounded.ClosedCaption,
                    title = "Enable Subtitles by Default",
                    subtitle = "Auto-select matching captions when available",
                    checked = prefs.subtitleEnabled,
                    onCheckedChange = viewModel::setSubtitleEnabled,
                    modifier = Modifier.testTag("settings_subtitle_enabled"),
                )
                SettingsDivider()
                SettingsDropdownRow(
                    icon = Icons.Rounded.Translate,
                    title = "Preferred Subtitle Language",
                    value = PlaybackPreferenceResolver.displayNameForSubtitle(prefs.subtitleLanguage),
                    expanded = showSubtitleLanguageMenu,
                    onOpen = { showSubtitleLanguageMenu = true },
                    onDismiss = { showSubtitleLanguageMenu = false },
                    options = PlaybackPreferenceResolver.subtitleLanguageOptions.map { it.label },
                    onSelect = { label ->
                        showSubtitleLanguageMenu = false
                        val code = PlaybackPreferenceResolver.subtitleLanguageOptions
                            .firstOrNull { it.label == label }?.code ?: "en"
                        viewModel.setSubtitleLanguage(code)
                    },
                    modifier = Modifier.testTag("settings_subtitle_language"),
                )
                SettingsDivider()
                val sizeOptions = listOf(14f, 16f, 18f, 22f, 26f, 30f)
                SettingsDropdownRow(
                    icon = Icons.Rounded.FormatSize,
                    title = "Subtitle Text Size",
                    value = "${prefs.subtitleFontSizeSp.toInt()}sp",
                    expanded = showSubtitleSizeMenu,
                    onOpen = { showSubtitleSizeMenu = true },
                    onDismiss = { showSubtitleSizeMenu = false },
                    options = sizeOptions.map { "${it.toInt()}sp" },
                    onSelect = { label ->
                        showSubtitleSizeMenu = false
                        label.removeSuffix("sp").toFloatOrNull()?.let(viewModel::setSubtitleFontSize)
                    },
                    modifier = Modifier.testTag("settings_subtitle_size"),
                )
            }
        }

        // Content & Safety
        item {
            SettingsSection(title = "Content & Safety") {
                SettingsToggleRow(
                    icon = Icons.Rounded.Shield,
                    title = "Allow NSFW / 18+ Content",
                    subtitle = "When off, adult posters, search results, and playback are blocked",
                    checked = prefs.allowNsfwContent,
                    onCheckedChange = { enabled ->
                        viewModel.setAllowNsfwContent(enabled)
                        statusBanner = if (enabled) {
                            "NSFW / 18+ content enabled"
                        } else {
                            "Strict safety active — NSFW posters & playback blocked"
                        }
                    },
                    modifier = Modifier.testTag("settings_allow_nsfw_toggle"),
                )
            }
        }

        // Storage & Data
        item {
            SettingsSection(title = "Storage & Data") {
                SettingsValueRow(
                    icon = Icons.Rounded.Storage,
                    title = "Cached Images & Metadata",
                    subtitle = "Tap to recalculate size",
                    value = cacheSize,
                    onClick = viewModel::refreshCacheSize,
                    modifier = Modifier.testTag("settings_cache_size"),
                )
                SettingsDivider()
                SettingsValueRow(
                    icon = Icons.Rounded.CleaningServices,
                    title = "Clear Cache",
                    subtitle = "Remove cached posters and feed metadata",
                    value = "Clear",
                    onClick = {
                        viewModel.clearAllCaches()
                        statusBanner = "Cache cleared"
                    },
                    modifier = Modifier.testTag("settings_clear_cache"),
                )
                SettingsDivider()
                SettingsValueRow(
                    icon = Icons.Rounded.History,
                    title = "Clear Watch History",
                    subtitle = "Reset Continue Watching and watched progress",
                    value = "Reset",
                    valueColor = ApertureColors.ErrorRed,
                    onClick = { showClearHistoryDialog = true },
                    modifier = Modifier.testTag("settings_clear_history"),
                )
                SettingsDivider()
                SettingsValueRow(
                    icon = Icons.Rounded.SearchOff,
                    title = "Clear Recent Searches",
                    subtitle = "Remove saved search terms",
                    value = "Reset",
                    valueColor = ApertureColors.ErrorRed,
                    onClick = { showClearSearchesDialog = true },
                    modifier = Modifier.testTag("settings_clear_searches"),
                )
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
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = ApertureColors.TextSecondary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    TextButton(
                        onClick = { showAddProviderDialog = true },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            tint = ApertureColors.AccentWhite,
                            modifier = Modifier.size(18.dp),
                        )
                        Text("Add", color = ApertureColors.AccentWhite)
                    }
                }

                GlassPanel(shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        providers.forEachIndexed { idx, provider ->
                            if (idx > 0) SettingsDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SettingsLeadingIcon(Icons.Rounded.Dns)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = provider.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ApertureColors.TextPrimary,
                                    )
                                    Text(
                                        text = "${provider.type} • ${provider.baseUrl}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ApertureColors.TextTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (provider.id != "builtin_primary") {
                                        IconButton(onClick = { viewModel.removeProvider(provider.id) }) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Remove provider",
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

        // Diagnostics & Logs
        item {
            SettingsSection(title = "Diagnostics") {
                SettingsValueRow(
                    icon = Icons.Rounded.BugReport,
                    title = "App & Crash Logs",
                    subtitle = "Inspect or copy recent runtime logs",
                    value = logSize,
                    onClick = {
                        viewModel.refreshLogs()
                        showLogsDialog = true
                    },
                    modifier = Modifier.testTag("settings_view_logs"),
                )
            }
        }

        // About Aperture
        item {
            SettingsSection(title = "About") {
                SettingsValueRow(
                    icon = Icons.Rounded.Info,
                    title = "Aperture",
                    subtitle = "Android Media Platform",
                    value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    onClick = {},
                )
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

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = ApertureColors.CharcoalElevated,
            title = { Text("Clear watch history?", color = ApertureColors.TextPrimary) },
            text = {
                Text(
                    "This removes all saved timestamps and Continue Watching items from this device.",
                    color = ApertureColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearHistoryDialog = false
                    viewModel.clearWatchHistory()
                    statusBanner = "Watch history cleared"
                }) {
                    Text("Clear", color = ApertureColors.ErrorRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel", color = ApertureColors.TextSecondary)
                }
            },
        )
    }

    if (showClearSearchesDialog) {
        AlertDialog(
            onDismissRequest = { showClearSearchesDialog = false },
            containerColor = ApertureColors.CharcoalElevated,
            title = { Text("Clear recent searches?", color = ApertureColors.TextPrimary) },
            text = {
                Text(
                    "This removes all saved search suggestions from the Search tab.",
                    color = ApertureColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearSearchesDialog = false
                    viewModel.clearSearchHistory()
                    statusBanner = "Recent searches cleared"
                }) {
                    Text("Clear", color = ApertureColors.ErrorRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearSearchesDialog = false }) {
                    Text("Cancel", color = ApertureColors.TextSecondary)
                }
            },
        )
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
                    statusBanner = "Logs copied to clipboard"
                }) {
                    Text("Copy", color = ApertureColors.AccentWhite)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { viewModel.clearLogs() }) {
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
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = ApertureColors.TextSecondary,
            modifier = Modifier.padding(start = 4.dp),
        )
        GlassPanel(shape = RoundedCornerShape(18.dp)) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = ApertureColors.GlassBorderSubtle,
        modifier = Modifier.padding(start = 60.dp),
    )
}

@Composable
private fun SettingsLeadingIcon(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ApertureColors.CharcoalElevated)
            .border(0.5.dp, ApertureColors.GlassBorderSubtle, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ApertureColors.TextPrimary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsLeadingIcon(icon)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = ApertureColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ApertureColors.TextTertiary)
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
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    valueColor: Color = ApertureColors.TextSecondary,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsLeadingIcon(icon)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = ApertureColors.TextPrimary)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ApertureColors.TextTertiary)
            }
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = ApertureColors.CharcoalElevated,
            border = androidx.compose.foundation.BorderStroke(0.5.dp, ApertureColors.GlassBorderSubtle),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = valueColor,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun SettingsDropdownRow(
    icon: ImageVector,
    title: String,
    value: String,
    expanded: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    options: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        SettingsValueRow(
            icon = icon,
            title = title,
            subtitle = subtitle,
            value = value,
            onClick = onOpen,
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            containerColor = ApertureColors.CharcoalElevated,
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option,
                            color = if (option == value) ApertureColors.AccentWhite else ApertureColors.TextSecondary,
                            fontWeight = if (option == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = { onSelect(option) },
                )
            }
        }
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
