package com.aperture.app.ui.screens.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.util.TypedValue
import android.view.Gravity
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import androidx.media3.ui.CaptionStyleCompat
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val savedResumeMs by viewModel.savedPositionMs.collectAsStateWithLifecycle()
    val isSwitchingEpisode by viewModel.isSwitchingEpisode.collectAsStateWithLifecycle()

    var activePayload by remember { mutableStateOf(payload) }
    var currentStreamIndex by remember {
        mutableIntStateOf(payload.initialStreamIndex.coerceIn(0, (payload.streams.size - 1).coerceAtLeast(0)))
    }
    val currentStream = activePayload.streams.getOrNull(currentStreamIndex)

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showUnlockHint by remember { mutableStateOf(false) }

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember { mutableStateOf<String?>(null) }

    var currentPosMs by remember { mutableLongStateOf(0L) }
    var bufferedPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedPercent by remember { mutableIntStateOf(0) }
    var showRemainingTime by remember { mutableStateOf(false) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosMs by remember { mutableLongStateOf(0L) }
    var isHorizontalSeeking by remember { mutableStateOf(false) }
    var horizontalSeekStartMs by remember { mutableLongStateOf(0L) }
    var horizontalSeekOffsetMs by remember { mutableLongStateOf(0L) }

    var playbackSpeed by remember { mutableFloatStateOf(prefs.defaultPlaybackSpeed) }
    var aspectMode by remember { mutableStateOf(PlayerAspectMode.FIT) }
    var isLandscape by remember { mutableStateOf(true) }
    var videoResolutionText by remember { mutableStateOf("") }

    var selectedSubtitleIndex by remember {
        mutableIntStateOf(if (prefs.subtitleEnabled && activePayload.subtitles.isNotEmpty()) 0 else -1)
    }
    var subtitleFontSizeSp by remember { mutableFloatStateOf(prefs.subtitleFontSizeSp) }
    var subtitleBgEnabled by remember { mutableStateOf(true) }

    var availableAudioTracks by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    var selectedAudioTrackIndex by remember { mutableIntStateOf(-1) }

    // Bottom sheets
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }

    // Sleep timer
    var sleepTimerOption by remember { mutableStateOf(SleepTimerOption.OFF) }
    var sleepRemainingSeconds by remember { mutableIntStateOf(0) }

    // Next episode countdown
    var nextEpisodeDismissed by remember { mutableStateOf(false) }
    var nextEpisodeCountdown by remember { mutableIntStateOf(0) }

    // Gesture HUD states
    var gestureHudLabel by remember { mutableStateOf<String?>(null) }
    var gestureHudFraction by remember { mutableFloatStateOf(0f) }
    var gestureHudIsBrightness by remember { mutableStateOf(true) }
    var doubleTapFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) } // isLeft to label
    var containerWidthPx by remember { mutableIntStateOf(1) }

    val pipSupported = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }
    val inPipMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        activity?.isInPictureInPictureMode == true
    } else false

    val isSeries = activePayload.season > 0
    val hasPrevEpisode = isSeries && activePayload.episode > 1
    val hasNextEpisode = isSeries && (
        activePayload.totalEpisodesInSeason == 0 ||
            activePayload.episode < activePayload.totalEpisodesInSeason
        )

    LaunchedEffect(activePayload) {
        nextEpisodeDismissed = false
        nextEpisodeCountdown = 0
        viewModel.loadResumePosition(activePayload, prefs.resumePlayback)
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

    // Pause cleanly on lifecycle ON_PAUSE (unless in PiP)
    DisposableEffect(lifecycleOwner, exoPlayer, inPipMode) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && !inPipMode) {
                viewModel.saveProgress(activePayload, exoPlayer.currentPosition, exoPlayer.duration)
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun buildMediaItem(url: String, subIndex: Int): MediaItem {
        val builder = MediaItem.Builder().setUri(url)
        val sub = activePayload.subtitles.getOrNull(subIndex)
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

    fun triggerEpisodeSwitch(targetEp: Int) {
        viewModel.saveProgress(activePayload, exoPlayer.currentPosition, exoPlayer.duration)
        viewModel.switchEpisode(
            current = activePayload,
            targetEpisode = targetEp,
            onResolved = { nextPayload ->
                currentPosMs = 0L
                activePayload = nextPayload
                currentStreamIndex = 0
                selectedSubtitleIndex = if (prefs.subtitleEnabled && nextPayload.subtitles.isNotEmpty()) 0 else -1
            },
            onError = { errMsg ->
                playbackError = errMsg
            },
        )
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
                    val fmt = exoPlayer.videoFormat
                    if (fmt != null && fmt.width > 0 && fmt.height > 0) {
                        videoResolutionText = "${fmt.width}x${fmt.height}"
                    }
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (sleepTimerOption == SleepTimerOption.END_OF_EPISODE) {
                        sleepTimerOption = SleepTimerOption.OFF
                        exoPlayer.pause()
                    } else if (hasNextEpisode && prefs.autoPlayNextEpisode && !nextEpisodeDismissed) {
                        triggerEpisodeSwitch(activePayload.episode + 1)
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audioList = mutableListOf<Pair<Int, String>>()
                tracks.groups.forEachIndexed { groupIdx, group ->
                    if (group.type == C.TRACK_TYPE_AUDIO) {
                        for (i in 0 until group.length) {
                            val fmt = group.getTrackFormat(i)
                            val label = fmt.label ?: fmt.language?.uppercase() ?: "Track ${audioList.size + 1}"
                            audioList.add(groupIdx to label)
                        }
                    }
                }
                availableAudioTracks = audioList
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                val msg = error.localizedMessage ?: "Playback failed"
                playbackError = msg
                viewModel.logPlaybackError("ExoPlayer error: $msg", error)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            viewModel.saveProgress(activePayload, exoPlayer.currentPosition, exoPlayer.duration)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Periodic position, buffered progress, sleep timer & next-episode countdown
    LaunchedEffect(isPlaying, isScrubbing, isHorizontalSeeking, sleepTimerOption) {
        var tickCount = 0
        while (true) {
            if (!isScrubbing && !isHorizontalSeeking) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                bufferedPosMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
                bufferedPercent = exoPlayer.bufferedPercentage
            }

            // Next episode countdown in last 12 seconds
            if (hasNextEpisode && prefs.autoPlayNextEpisode && !nextEpisodeDismissed && durationMs > 30_000L) {
                val remSec = ((durationMs - currentPosMs) / 1000L).toInt()
                nextEpisodeCountdown = if (remSec in 1..12) remSec else 0
            } else {
                nextEpisodeCountdown = 0
            }

            // Sleep timer countdown
            if (sleepTimerOption.minutes > 0 && sleepRemainingSeconds > 0 && isPlaying) {
                sleepRemainingSeconds--
                if (sleepRemainingSeconds == 0) {
                    sleepTimerOption = SleepTimerOption.OFF
                    exoPlayer.pause()
                }
            }

            tickCount++
            if (tickCount % 5 == 0 && isPlaying) {
                viewModel.saveProgress(activePayload, exoPlayer.currentPosition, exoPlayer.duration)
            }
            delay(1000L)
        }
    }

    // Auto-hide controls after inactivity
    val anySheetOpen = showAudioSheet || showSubtitleSheet || showSpeedSheet || showMoreSheet
    LaunchedEffect(controlsVisible, isPlaying, anySheetOpen, isLocked) {
        if (controlsVisible && isPlaying && !anySheetOpen && !isLocked) {
            delay(3500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(showUnlockHint) {
        if (showUnlockHint) {
            delay(2500L)
            showUnlockHint = false
        }
    }

    LaunchedEffect(gestureHudLabel) {
        if (gestureHudLabel != null) {
            delay(1100L)
            gestureHudLabel = null
        }
    }

    LaunchedEffect(doubleTapFeedback) {
        if (doubleTapFeedback != null) {
            delay(750L)
            doubleTapFeedback = null
        }
    }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(isLocked) {
                detectTapGestures(
                    onTap = {
                        if (isLocked) {
                            showUnlockHint = !showUnlockHint
                        } else {
                            controlsVisible = !controlsVisible
                        }
                    },
                    onDoubleTap = { offset ->
                        if (isLocked) return@detectTapGestures
                        if (offset.x < containerWidthPx / 2f) {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                            doubleTapFeedback = true to "-10s"
                        } else {
                            exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs.coerceAtLeast(Long.MAX_VALUE)))
                            doubleTapFeedback = false to "+10s"
                        }
                    },
                )
            }
            .pointerInput(isLocked, durationMs) {
                if (isLocked) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = {
                        isHorizontalSeeking = true
                        horizontalSeekStartMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                        horizontalSeekOffsetMs = 0L
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        if (durationMs <= 0L) return@detectHorizontalDragGestures
                        val deltaMs = ((dragAmount / containerWidthPx.toFloat()) * 90_000f).toLong()
                        horizontalSeekOffsetMs += deltaMs
                        scrubPosMs = (horizontalSeekStartMs + horizontalSeekOffsetMs).coerceIn(0L, durationMs)
                    },
                    onDragEnd = {
                        if (isHorizontalSeeking && durationMs > 0L) {
                            exoPlayer.seekTo(scrubPosMs)
                            currentPosMs = scrubPosMs
                        }
                        isHorizontalSeeking = false
                    },
                    onDragCancel = { isHorizontalSeeking = false },
                )
            }
            .pointerInput(isLocked) {
                if (isLocked) return@pointerInput
                detectVerticalDragGestures { change, dragAmount ->
                    change.consume()
                    val isLeft = change.position.x < containerWidthPx / 2f
                    val delta = -dragAmount / 520f
                    if (isLeft && activity != null) {
                        val lp = activity.window.attributes
                        val currentB = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                        val nextB = (currentB + delta).coerceIn(0.05f, 1.0f)
                        lp.screenBrightness = nextB
                        activity.window.attributes = lp
                        gestureHudIsBrightness = true
                        gestureHudFraction = nextB
                        gestureHudLabel = "${(nextB * 100).toInt()}%"
                    } else {
                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val step = if (delta > 0.03f) 1 else if (delta < -0.03f) -1 else 0
                        if (step != 0) {
                            val nextVol = (curVol + step).coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                            val frac = nextVol.toFloat() / maxVol.toFloat()
                            gestureHudIsBrightness = false
                            gestureHudFraction = frac
                            gestureHudLabel = "${(frac * 100).toInt()}%"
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
            update = { view ->
                view.resizeMode = aspectMode.resizeMode
                view.subtitleView?.apply {
                    setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleFontSizeSp)
                    val bgColor = if (subtitleBgEnabled) android.graphics.Color.argb(145, 0, 0, 0) else android.graphics.Color.TRANSPARENT
                    setStyle(
                        CaptionStyleCompat(
                            android.graphics.Color.WHITE,
                            bgColor,
                            android.graphics.Color.TRANSPARENT,
                            CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                            android.graphics.Color.BLACK,
                            null,
                        )
                    )
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if ((isBuffering || isSwitchingEpisode) && playbackError == null) {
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
                    Text("Playback Error", style = MaterialTheme.typography.titleLarge, color = ApertureColors.TextPrimary)
                    Text(playbackError.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = ApertureColors.TextSecondary)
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

        // Double-tap visual feedback
        doubleTapFeedback?.let { (isLeft, label) ->
            GlassPanel(
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .align(if (isLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 42.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (isLeft) Icons.Rounded.Replay10 else Icons.Rounded.Forward10,
                        contentDescription = null,
                        tint = ApertureColors.TextPrimary,
                    )
                    Text(label, style = MaterialTheme.typography.titleMedium, color = ApertureColors.TextPrimary)
                }
            }
        }

        // Horizontal Swipe Seek Preview Pill
        if (isHorizontalSeeking && durationMs > 0L) {
            GlassPanel(
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 60.dp),
            ) {
                val sign = if (horizontalSeekOffsetMs >= 0) "+" else "-"
                val absSec = kotlin.math.abs(horizontalSeekOffsetMs) / 1000L
                Text(
                    text = "${formatTime(scrubPosMs)}  ($sign${absSec}s)",
                    style = MaterialTheme.typography.titleMedium,
                    color = ApertureColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }

        // Volume / Brightness HUD
        if (gestureHudLabel != null) {
            GlassPanel(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 60.dp)
                    .width(170.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (gestureHudIsBrightness) Icons.Rounded.BrightnessHigh else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = ApertureColors.TextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(gestureHudLabel.orEmpty(), style = MaterialTheme.typography.labelMedium, color = ApertureColors.TextPrimary)
                    }
                    LinearProgressIndicator(
                        progress = { gestureHudFraction.coerceIn(0f, 1f) },
                        color = ApertureColors.AccentWhite,
                        trackColor = Color.White.copy(alpha = 0.2f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                    )
                }
            }
        }

        // Next Episode Countdown Overlay
        if (nextEpisodeCountdown > 0 && !inPipMode && !isLocked) {
            GlassPanel(
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = if (controlsVisible) 130.dp else 28.dp),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Next: Episode ${activePayload.episode + 1} in ${nextEpisodeCountdown}s",
                        style = MaterialTheme.typography.titleMedium,
                        color = ApertureColors.TextPrimary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { nextEpisodeDismissed = true }) {
                            Text("Cancel", color = ApertureColors.TextSecondary)
                        }
                        Button(
                            onClick = { triggerEpisodeSwitch(activePayload.episode + 1) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ApertureColors.AccentWhite,
                                contentColor = ApertureColors.PureBlack,
                            ),
                        ) {
                            Text("Play Next")
                        }
                    }
                }
            }
        }

        // Locked Screen Indicator & Unlock Pill
        AnimatedVisibility(
            visible = isLocked && showUnlockHint && !inPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp),
        ) {
            GlassPanel(
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable {
                        isLocked = false
                        showUnlockHint = false
                        controlsVisible = true
                    },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.LockOpen, contentDescription = "Unlock", tint = ApertureColors.AccentWhite, modifier = Modifier.size(18.dp))
                    Text("Screen Locked • Tap to Unlock", style = MaterialTheme.typography.labelMedium, color = ApertureColors.TextPrimary)
                }
            }
        }

        // Main Floating Glass Controls
        AnimatedVisibility(
            visible = controlsVisible && !isLocked && !inPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.65f),
                            0.3f to Color.Black.copy(alpha = 0.15f),
                            0.7f to Color.Black.copy(alpha = 0.15f),
                            1.0f to Color.Black.copy(alpha = 0.78f),
                        )
                    ),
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
                        GlassCircleButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            onClick = {
                                viewModel.saveProgress(activePayload, exoPlayer.currentPosition, exoPlayer.duration)
                                onBack()
                            },
                        )
                        Column {
                            Text(
                                text = activePayload.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = ApertureColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subInfo = buildList {
                                if (isSeries) add("S${activePayload.season} • E${activePayload.episode}")
                                currentStream?.qualityLabel?.let { add(it) }
                                if (sleepRemainingSeconds > 0) add("Sleep ${sleepRemainingSeconds / 60}m")
                            }.joinToString("  •  ")
                            if (subInfo.isNotBlank()) {
                                Text(subInfo, style = MaterialTheme.typography.labelSmall, color = ApertureColors.TextSecondary)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionChip(
                            icon = Icons.Rounded.Audiotrack,
                            label = "Audio",
                            onClick = { showAudioSheet = true },
                        )
                        GlassActionChip(
                            icon = Icons.Rounded.ClosedCaption,
                            label = activePayload.subtitles.getOrNull(selectedSubtitleIndex)?.languageCode?.uppercase() ?: "Sub",
                            onClick = { showSubtitleSheet = true },
                        )
                        GlassCircleButton(
                            icon = Icons.Rounded.MoreVert,
                            contentDescription = "More settings",
                            onClick = { showMoreSheet = true },
                        )
                    }
                }

                // Centre Transport Controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isSeries) {
                        GlassCircleButton(
                            icon = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous Episode",
                            enabled = hasPrevEpisode,
                            size = 46.dp,
                            onClick = { triggerEpisodeSwitch(activePayload.episode - 1) },
                        )
                    }

                    GlassCircleButton(
                        icon = Icons.Rounded.Replay10,
                        contentDescription = "Rewind 10s",
                        size = 52.dp,
                        onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                    )

                    IconButton(
                        onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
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

                    GlassCircleButton(
                        icon = Icons.Rounded.Forward10,
                        contentDescription = "Forward 10s",
                        size = 52.dp,
                        onClick = { exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs.coerceAtLeast(Long.MAX_VALUE))) },
                    )

                    if (isSeries) {
                        GlassCircleButton(
                            icon = Icons.Rounded.SkipNext,
                            contentDescription = "Next Episode",
                            enabled = hasNextEpisode,
                            size = 46.dp,
                            onClick = { triggerEpisodeSwitch(activePayload.episode + 1) },
                        )
                    }
                }

                // Bottom Glass Control Dock
                GlassPanel(
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        val displayPos = if (isScrubbing || isHorizontalSeeking) scrubPosMs else currentPosMs
                        val bufFraction = if (durationMs > 0L) (bufferedPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

                        Box(contentAlignment = Alignment.Center) {
                            LinearProgressIndicator(
                                progress = { bufFraction },
                                color = Color.White.copy(alpha = 0.28f),
                                trackColor = Color.White.copy(alpha = 0.10f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp)
                                    .height(3.dp)
                                    .clip(CircleShape),
                            )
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
                                    inactiveTrackColor = Color.Transparent,
                                ),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val timeText = if (showRemainingTime && durationMs > 0L) {
                                "-${formatTime((durationMs - displayPos).coerceAtLeast(0L))} / ${formatTime(durationMs)}"
                            } else {
                                "${formatTime(displayPos)} / ${formatTime(durationMs)}"
                            }
                            Text(
                                text = timeText,
                                style = MaterialTheme.typography.labelMedium,
                                color = ApertureColors.TextSecondary,
                                modifier = Modifier.clickable { showRemainingTime = !showRemainingTime },
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GlassActionChip(
                                    icon = Icons.Rounded.Speed,
                                    label = "${playbackSpeed}x",
                                    onClick = { showSpeedSheet = true },
                                )
                                GlassCircleButton(
                                    icon = Icons.Rounded.ScreenRotation,
                                    contentDescription = "Orientation",
                                    size = 34.dp,
                                    onClick = { isLandscape = !isLandscape },
                                )
                                GlassCircleButton(
                                    icon = Icons.Rounded.Lock,
                                    contentDescription = "Lock Screen",
                                    size = 34.dp,
                                    onClick = {
                                        isLocked = true
                                        controlsVisible = false
                                        showUnlockHint = true
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Bottom Sheets
    if (showAudioSheet) {
        AudioTrackSheet(
            tracks = availableAudioTracks,
            selectedIndex = selectedAudioTrackIndex,
            onSelect = { idx ->
                showAudioSheet = false
                selectedAudioTrackIndex = idx
                val groupIdx = availableAudioTracks.getOrNull(idx)?.first ?: return@AudioTrackSheet
                val group = exoPlayer.currentTracks.groups.getOrNull(groupIdx)?.mediaTrackGroup
                if (group != null) {
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setOverrideForType(TrackSelectionOverride(group, 0))
                        .build()
                }
            },
            onDismiss = { showAudioSheet = false },
        )
    }

    if (showSubtitleSheet) {
        SubtitleSheet(
            subtitles = activePayload.subtitles,
            selectedIndex = selectedSubtitleIndex,
            fontSizeSp = subtitleFontSizeSp,
            showBackground = subtitleBgEnabled,
            onSelectTrack = { idx ->
                showSubtitleSheet = false
                currentPosMs = exoPlayer.currentPosition
                selectedSubtitleIndex = idx
            },
            onFontSizeChange = { size ->
                subtitleFontSizeSp = size
                viewModel.updateSubtitleFontSize(size)
            },
            onToggleBackground = { subtitleBgEnabled = it },
            onDismiss = { showSubtitleSheet = false },
        )
    }

    if (showSpeedSheet) {
        SpeedSheet(
            currentSpeed = playbackSpeed,
            onSelectSpeed = { spd ->
                showSpeedSheet = false
                playbackSpeed = spd
                exoPlayer.setPlaybackSpeed(spd)
            },
            onDismiss = { showSpeedSheet = false },
        )
    }

    if (showMoreSheet) {
        MoreSettingsSheet(
            streams = activePayload.streams,
            currentStreamIndex = currentStreamIndex,
            aspectMode = aspectMode,
            sleepTimerOption = sleepTimerOption,
            pipSupported = pipSupported,
            bufferedPercent = bufferedPercent,
            videoResolutionText = videoResolutionText,
            onSelectQuality = { idx ->
                showMoreSheet = false
                currentPosMs = exoPlayer.currentPosition
                currentStreamIndex = idx
            },
            onSelectAspectMode = { mode ->
                aspectMode = mode
            },
            onSelectSleepTimer = { opt ->
                sleepTimerOption = opt
                sleepRemainingSeconds = if (opt.minutes > 0) opt.minutes * 60 else 0
            },
            onEnterPip = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                    val params = PictureInPictureParams.Builder()
                        .setAspectRatio(Rational(16, 9))
                        .build()
                    activity.enterPictureInPictureMode(params)
                }
            },
            onDismiss = { showMoreSheet = false },
        )
    }
}

@Composable
private fun GlassCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: androidx.compose.ui.unit.Dp = 40.dp,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(ApertureColors.GlassSurface)
            .border(0.75.dp, ApertureColors.GlassBorder, CircleShape),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) ApertureColors.TextPrimary else ApertureColors.TextTertiary.copy(alpha = 0.4f),
            modifier = Modifier.size(size * 0.52f),
        )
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
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, contentDescription = null, tint = ApertureColors.TextPrimary, modifier = Modifier.size(16.dp))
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
