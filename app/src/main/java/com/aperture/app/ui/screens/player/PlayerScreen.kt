package com.aperture.app.ui.screens.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.aperture.app.ui.components.GlassPanel
import com.aperture.app.ui.screens.details.PlaybackLaunchPayload
import com.aperture.app.ui.theme.ApertureColors
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    payload: PlaybackLaunchPayload,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val savedResumeMs by viewModel.savedPositionMs.collectAsStateWithLifecycle()

    var currentStreamIndex by remember { mutableIntStateOf(payload.initialStreamIndex.coerceIn(0, (payload.streams.size - 1).coerceAtLeast(0))) }
    val currentStream = payload.streams.getOrNull(currentStreamIndex)

    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosMs by remember { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableFloatStateOf(prefs.defaultPlaybackSpeed) }
    var isLandscape by remember { mutableStateOf(true) }

    var selectedSubtitleIndex by remember { mutableIntStateOf(if (prefs.subtitleEnabled && payload.subtitles.isNotEmpty()) 0 else -1) }
    var availableAudioTracks by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    var selectedAudioTrackIndex by remember { mutableIntStateOf(-1) }

    var showQualityMenu by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showSubtitleMenu by remember { mutableStateOf(false) }
    var showAudioMenu by remember { mutableStateOf(false) }

    // Gesture HUD states
    var gestureHudLabel by remember { mutableStateOf<String?>(null) }
    var gestureHudIsBrightness by remember { mutableStateOf(true) }
    var containerWidthPx by remember { mutableIntStateOf(1) }

    LaunchedEffect(payload) {
        viewModel.loadResumePosition(payload, prefs.resumePlayback)
    }

    // Orientation & System bars
    DisposableEffect(isLandscape) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        activity?.requestedOrientation = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        onDispose {
            if (window != null) {
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    val okHttpDataSourceFactory = remember(context) {
        OkHttpDataSource.Factory(viewModel.okHttpClient)
    }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(okHttpDataSourceFactory))
            .build()
    }

    fun buildMediaItem(url: String, subIndex: Int): MediaItem {
        val builder = MediaItem.Builder().setUri(url)
        val sub = payload.subtitles.getOrNull(subIndex)
        if (sub != null) {
            val mime = when {
                sub.url.contains(".vtt", ignoreCase = true) -> MimeTypes.TEXT_VTT
                sub.url.contains(".ass", ignoreCase = true) || sub.url.contains(".ssa", ignoreCase = true) -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            val subConfig = MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setMimeType(mime)
                .setLanguage(sub.languageCode)
                .setLabel(sub.languageName)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            builder.setSubtitleConfigurations(listOf(subConfig))
        }
        return builder.build()
    }

    // Load or switch stream / subtitle
    LaunchedEffect(currentStream?.url, selectedSubtitleIndex, savedResumeMs) {
        val stream = currentStream ?: return@LaunchedEffect
        playbackError = null
        okHttpDataSourceFactory.setDefaultRequestProperties(stream.headers)
        val resumeAt = if (currentPosMs > 0L) currentPosMs else savedResumeMs
        exoPlayer.setMediaItem(buildMediaItem(stream.url, selectedSubtitleIndex))
        exoPlayer.prepare()
        if (resumeAt > 0L) {
            exoPlayer.seekTo(resumeAt)
        }
        exoPlayer.setPlaybackSpeed(playbackSpeed)
        exoPlayer.playWhenReady = true
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audioList = mutableListOf<Pair<Int, String>>()
                tracks.groups.forEachIndexed { groupIdx, group ->
                    if (group.type == C.TRACK_TYPE_AUDIO) {
                        for (i in 0 until group.length) {
                            val fmt = group.getTrackFormat(i)
                            val label = fmt.label ?: fmt.language ?: "Track ${audioList.size + 1}"
                            audioList.add(groupIdx to label)
                        }
                    }
                }
                availableAudioTracks = audioList
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playbackError = error.localizedMessage ?: "Playback failed"
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            viewModel.saveProgress(
                payload = payload,
                positionMs = exoPlayer.currentPosition,
                durationMs = exoPlayer.duration,
            )
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Periodic position update & progress save
    LaunchedEffect(isPlaying, isScrubbing) {
        var tickCount = 0
        while (true) {
            if (!isScrubbing) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
            }
            tickCount++
            if (tickCount % 5 == 0 && isPlaying) {
                viewModel.saveProgress(payload, exoPlayer.currentPosition, exoPlayer.duration)
            }
            delay(1000L)
        }
    }

    // Auto-hide controls
    LaunchedEffect(controlsVisible, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(3500L)
            controlsVisible = false
        }
    }

    // Auto-hide gesture HUD
    LaunchedEffect(gestureHudLabel) {
        if (gestureHudLabel != null) {
            delay(1100L)
            gestureHudLabel = null
        }
    }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { controlsVisible = !controlsVisible },
                    onDoubleTap = { offset ->
                        if (offset.x < containerWidthPx / 2f) {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                        } else {
                            exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs.coerceAtLeast(Long.MAX_VALUE)))
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, dragAmount ->
                    change.consume()
                    val isLeft = change.position.x < containerWidthPx / 2f
                    val delta = -dragAmount / 550f
                    if (isLeft && activity != null) {
                        val lp = activity.window.attributes
                        val currentB = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                        val nextB = (currentB + delta).coerceIn(0.05f, 1.0f)
                        lp.screenBrightness = nextB
                        activity.window.attributes = lp
                        gestureHudIsBrightness = true
                        gestureHudLabel = "${(nextB * 100).toInt()}%"
                    } else {
                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val step = if (delta > 0.03f) 1 else if (delta < -0.03f) -1 else 0
                        if (step != 0) {
                            val nextVol = (curVol + step).coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                            gestureHudIsBrightness = false
                            gestureHudLabel = "${((nextVol.toFloat() / maxVol) * 100).toInt()}%"
                        }
                    }
                }
            },
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    setKeepContentOnPlayerReset(true)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (isBuffering && playbackError == null) {
            CircularProgressIndicator(
                color = ApertureColors.AccentWhite,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (playbackError != null) {
            GlassPanel(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Playback Error",
                        style = MaterialTheme.typography.titleLarge,
                        color = ApertureColors.TextPrimary,
                    )
                    Text(
                        text = playbackError ?: "Unable to play stream",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ApertureColors.TextSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                playbackError = null
                                exoPlayer.prepare()
                                exoPlayer.playWhenReady = true
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ApertureColors.AccentWhite,
                                contentColor = ApertureColors.PureBlack,
                            ),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry")
                        }
                    }
                }
            }
        }

        // Volume / Brightness HUD
        if (gestureHudLabel != null) {
            GlassPanel(
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (gestureHudIsBrightness) Icons.Rounded.BrightnessHigh else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = ApertureColors.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = gestureHudLabel.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = ApertureColors.TextPrimary,
                    )
                }
            }
        }

        // Floating Glass Controls
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f)),
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        IconButton(
                            onClick = {
                                viewModel.saveProgress(payload, exoPlayer.currentPosition, exoPlayer.duration)
                                onBack()
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(ApertureColors.GlassSurface)
                                .border(0.75.dp, ApertureColors.GlassBorder, CircleShape),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = ApertureColors.TextPrimary,
                            )
                        }
                        Column {
                            Text(
                                text = payload.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = ApertureColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (payload.season > 0 && payload.episode > 0) {
                                Text(
                                    text = "Season ${payload.season} • Episode ${payload.episode}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ApertureColors.TextSecondary,
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Quality Menu
                        Box {
                            GlassActionChip(
                                icon = Icons.Rounded.HighQuality,
                                label = currentStream?.qualityLabel ?: "Auto",
                                onClick = { showQualityMenu = true },
                            )
                            DropdownMenu(
                                expanded = showQualityMenu,
                                onDismissRequest = { showQualityMenu = false },
                                containerColor = ApertureColors.CharcoalElevated,
                            ) {
                                payload.streams.forEachIndexed { idx, stream ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${stream.qualityLabel} (${stream.providerName})",
                                                color = if (idx == currentStreamIndex) ApertureColors.AccentWhite else ApertureColors.TextSecondary,
                                            )
                                        },
                                        onClick = {
                                            showQualityMenu = false
                                            currentPosMs = exoPlayer.currentPosition
                                            currentStreamIndex = idx
                                        },
                                    )
                                }
                            }
                        }

                        // Subtitles Menu
                        if (payload.subtitles.isNotEmpty()) {
                            Box {
                                GlassActionChip(
                                    icon = Icons.Rounded.ClosedCaption,
                                    label = payload.subtitles.getOrNull(selectedSubtitleIndex)?.languageCode?.uppercase() ?: "OFF",
                                    onClick = { showSubtitleMenu = true },
                                )
                                DropdownMenu(
                                    expanded = showSubtitleMenu,
                                    onDismissRequest = { showSubtitleMenu = false },
                                    containerColor = ApertureColors.CharcoalElevated,
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Off", color = ApertureColors.TextSecondary) },
                                        onClick = {
                                            showSubtitleMenu = false
                                            currentPosMs = exoPlayer.currentPosition
                                            selectedSubtitleIndex = -1
                                        },
                                    )
                                    payload.subtitles.forEachIndexed { idx, sub ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = sub.languageName,
                                                    color = if (idx == selectedSubtitleIndex) ApertureColors.AccentWhite else ApertureColors.TextSecondary,
                                                )
                                            },
                                            onClick = {
                                                showSubtitleMenu = false
                                                currentPosMs = exoPlayer.currentPosition
                                                selectedSubtitleIndex = idx
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        // Audio Track Menu
                        if (availableAudioTracks.size > 1) {
                            Box {
                                GlassActionChip(
                                    icon = Icons.Rounded.Audiotrack,
                                    label = "Audio",
                                    onClick = { showAudioMenu = true },
                                )
                                DropdownMenu(
                                    expanded = showAudioMenu,
                                    onDismissRequest = { showAudioMenu = false },
                                    containerColor = ApertureColors.CharcoalElevated,
                                ) {
                                    availableAudioTracks.forEachIndexed { idx, (groupIdx, label) ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = label,
                                                    color = if (idx == selectedAudioTrackIndex) ApertureColors.AccentWhite else ApertureColors.TextSecondary,
                                                )
                                            },
                                            onClick = {
                                                showAudioMenu = false
                                                selectedAudioTrackIndex = idx
                                                val group = exoPlayer.currentTracks.groups.getOrNull(groupIdx)?.mediaTrackGroup
                                                if (group != null) {
                                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                        .buildUpon()
                                                        .setOverrideForType(TrackSelectionOverride(group, 0))
                                                        .build()
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Center Play / Pause / Seek
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(ApertureColors.GlassSurface)
                            .border(0.75.dp, ApertureColors.GlassBorder, CircleShape),
                    ) {
                        Icon(Icons.Rounded.Replay10, contentDescription = "Back 10s", tint = ApertureColors.TextPrimary, modifier = Modifier.size(28.dp))
                    }

                    IconButton(
                        onClick = {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        },
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(ApertureColors.AccentWhite),
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = ApertureColors.PureBlack,
                            modifier = Modifier.size(36.dp),
                        )
                    }

                    IconButton(
                        onClick = { exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs.coerceAtLeast(Long.MAX_VALUE))) },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(ApertureColors.GlassSurface)
                            .border(0.75.dp, ApertureColors.GlassBorder, CircleShape),
                    ) {
                        Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10s", tint = ApertureColors.TextPrimary, modifier = Modifier.size(28.dp))
                    }
                }

                // Bottom Scrubber & Speed / Orientation
                GlassPanel(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        val displayPos = if (isScrubbing) scrubPosMs else currentPosMs
                        Slider(
                            value = if (durationMs > 0) (displayPos.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                            onValueChange = { fraction ->
                                isScrubbing = true
                                scrubPosMs = (fraction * durationMs).toLong()
                            },
                            onValueChangeFinished = {
                                exoPlayer.seekTo(scrubPosMs)
                                currentPosMs = scrubPosMs
                                isScrubbing = false
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = ApertureColors.AccentWhite,
                                activeTrackColor = ApertureColors.AccentWhite,
                                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                            ),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${formatTime(displayPos)} / ${formatTime(durationMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ApertureColors.TextSecondary,
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box {
                                    GlassActionChip(
                                        icon = Icons.Rounded.Speed,
                                        label = "${playbackSpeed}x",
                                        onClick = { showSpeedMenu = true },
                                    )
                                    DropdownMenu(
                                        expanded = showSpeedMenu,
                                        onDismissRequest = { showSpeedMenu = false },
                                        containerColor = ApertureColors.CharcoalElevated,
                                    ) {
                                        listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                            DropdownMenuItem(
                                                text = { Text("${spd}x", color = ApertureColors.TextPrimary) },
                                                onClick = {
                                                    showSpeedMenu = false
                                                    playbackSpeed = spd
                                                    exoPlayer.setPlaybackSpeed(spd)
                                                },
                                            )
                                        }
                                    }
                                }

                                IconButton(
                                    onClick = { isLandscape = !isLandscape },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                        contentDescription = "Orientation",
                                        tint = ApertureColors.TextPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = ApertureColors.GlassSurface,
        modifier = Modifier
            .border(0.75.dp, ApertureColors.GlassBorder, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = ApertureColors.TextPrimary, modifier = Modifier.size(15.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = ApertureColors.TextPrimary)
        }
    }
}

private fun formatTime(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSecs = ms / 1000L
    val hrs = totalSecs / 3600L
    val mins = (totalSecs % 3600L) / 60L
    val secs = totalSecs % 60L
    return if (hrs > 0) {
        "%d:%02d:%02d".format(hrs, mins, secs)
    } else {
        "%02d:%02d".format(mins, secs)
    }
}
