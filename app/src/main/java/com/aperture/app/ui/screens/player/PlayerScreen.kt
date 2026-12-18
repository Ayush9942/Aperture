package com.aperture.app.ui.screens.player

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Icon as AndroidIcon
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Rational
import android.util.TypedValue
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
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
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.aperture.app.R
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.PlaybackPreferenceResolver
import com.aperture.app.domain.model.StreamSource
import com.aperture.app.ui.screens.details.PlaybackLaunchPayload
import com.aperture.app.ui.theme.ApertureColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val ACTION_PIP_CONTROL = "com.aperture.app.ACTION_PIP_CONTROL"
private const val EXTRA_PIP_COMMAND = "pip_command"
private const val PIP_CMD_PLAY = 1
private const val PIP_CMD_PAUSE = 2
private const val PIP_CMD_REWIND = 3
private const val PIP_CMD_FORWARD = 4

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    payload: PlaybackLaunchPayload,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val componentActivity = context as? ComponentActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewConfig = LocalViewConfiguration.current

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val savedResumeMs by viewModel.savedPositionMs.collectAsStateWithLifecycle()
    val resumeLoaded by viewModel.resumeLoaded.collectAsStateWithLifecycle()
    val isSwitchingEpisode by viewModel.isSwitchingEpisode.collectAsStateWithLifecycle()
    val isSwitchingDub by viewModel.isSwitchingDub.collectAsStateWithLifecycle()
    val subtitleCues by viewModel.subtitleCues.collectAsStateWithLifecycle()
    val useExoFallbackSubtitle by viewModel.useExoFallbackSubtitle.collectAsStateWithLifecycle()

    var activePayload by remember { mutableStateOf(payload) }
    var currentStreamIndex by remember {
        mutableIntStateOf(
            payload.initialStreamIndex.coerceIn(0, (payload.streams.size - 1).coerceAtLeast(0))
        )
    }
    var isAutoQuality by remember {
        mutableStateOf(prefs.preferredQuality.equals("Auto", ignoreCase = true))
    }
    var selectedAbrHeight by remember { mutableStateOf<Int?>(null) }
    val currentStream = activePayload.streams.getOrNull(currentStreamIndex)

    var hasUserOverriddenQuality by remember { mutableStateOf(false) }
    var hasUserOverriddenSpeed by remember { mutableStateOf(false) }
    var hasUserOverriddenSubtitle by remember { mutableStateOf(false) }
    var hasUserOverriddenAspect by remember { mutableStateOf(false) }
    var autoAppliedAudioForUrl by remember { mutableStateOf<String?>(null) }
    var autoAppliedSubForUrl by remember { mutableStateOf<String?>(null) }
    var autoAppliedAbrForUrl by remember { mutableStateOf<String?>(null) }

    val isPlaybackBlocked = !prefs.allowNsfwContent &&
        !ContentSafetyFilter.isSafeMetadata(activePayload.title, activePayload.detailPath)
    val seekStepMs = (prefs.seekStepSeconds.coerceIn(5, 60)) * 1000L

    // Pending seek position preserved across quality/dub/fallback-subtitle switches
    var pendingSeekMs by remember { mutableLongStateOf(-1L) }

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showUnlockControls by remember { mutableStateOf(false) }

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
    var horizontalSeekOffsetMs by remember { mutableLongStateOf(0L) }

    var playbackSpeed by remember { mutableFloatStateOf(prefs.defaultPlaybackSpeed) }
    var aspectMode by remember {
        mutableStateOf(
            PlayerAspectMode.entries.firstOrNull {
                it.label.equals(prefs.defaultAspectMode, ignoreCase = true)
            } ?: PlayerAspectMode.FIT
        )
    }
    var isLandscape by remember { mutableStateOf(true) }

    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var videoFpsText by remember { mutableStateOf("") }

    // Subtitle states
    var selectedSidecarSubIndex by remember {
        mutableIntStateOf(
            PlaybackPreferenceResolver.selectPreferredSubtitleIndex(
                subtitles = activePayload.subtitles,
                enabled = prefs.subtitleEnabled,
                preferredSubtitleLanguage = prefs.subtitleLanguage,
            )
        )
    }
    var selectedEmbeddedSubTrack by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var subtitleDelayMs by remember { mutableLongStateOf(0L) }
    var subtitleFontSizeSp by remember { mutableFloatStateOf(prefs.subtitleFontSizeSp) }
    var subtitleBgStyle by remember { mutableStateOf(SubtitleBackgroundStyle.TRANSLUCENT) }
    var subtitleColorPreset by remember { mutableStateOf(SubtitleColorPreset.WHITE) }

    // Track lists from ExoPlayer
    var availableAudioTracks by remember { mutableStateOf<List<AudioTrackOption>>(emptyList()) }
    var availableEmbeddedSubs by remember { mutableStateOf<List<EmbeddedSubtitleOption>>(emptyList()) }
    var availableAbrHeights by remember { mutableStateOf<List<Int>>(emptyList()) }

    // Bottom sheets
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }

    // Sleep timer
    var sleepTimerOption by remember { mutableStateOf(SleepTimerOption.OFF) }
    var sleepRemainingSeconds by remember { mutableIntStateOf(0) }

    // Next episode countdown
    var nextEpisodeDismissed by remember { mutableStateOf(false) }
    var nextEpisodeCountdown by remember { mutableIntStateOf(0) }

    // Gesture & HUD states
    var gestureHudLabel by remember { mutableStateOf<String?>(null) }
    var gestureHudFraction by remember { mutableFloatStateOf(0f) }
    var gestureHudIsBrightness by remember { mutableStateOf(true) }
    var doubleTapFeedback by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var containerWidthPx by remember { mutableIntStateOf(1) }

    // Reactive Picture-in-Picture tracking
    val pipSupported = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }
    var inPipMode by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                activity?.isInPictureInPictureMode == true
            } else {
                false
            }
        )
    }

    DisposableEffect(componentActivity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { info ->
            inPipMode = info.isInPictureInPictureMode
        }
        componentActivity?.addOnPictureInPictureModeChangedListener(listener)
        onDispose {
            componentActivity?.removeOnPictureInPictureModeChangedListener(listener)
        }
    }

    val isSeries = activePayload.season > 0
    val hasPrevEpisode = isSeries && activePayload.episode > 1
    val hasNextEpisode = isSeries && (
        activePayload.totalEpisodesInSeason == 0 ||
            activePayload.episode < activePayload.totalEpisodesInSeason
        )

    // Sync saved user preferences when DataStore emits (unless manually changed in-session)
    LaunchedEffect(prefs.preferredQuality) {
        if (!hasUserOverriddenQuality) {
            isAutoQuality = prefs.preferredQuality.equals("Auto", ignoreCase = true)
        }
    }

    LaunchedEffect(prefs.defaultAspectMode) {
        if (!hasUserOverriddenAspect) {
            aspectMode = PlayerAspectMode.entries.firstOrNull {
                it.label.equals(prefs.defaultAspectMode, ignoreCase = true)
            } ?: PlayerAspectMode.FIT
        }
    }

    LaunchedEffect(prefs.subtitleFontSizeSp) {
        subtitleFontSizeSp = prefs.subtitleFontSizeSp
    }

    LaunchedEffect(prefs.subtitleEnabled, prefs.subtitleLanguage, activePayload.subtitles) {
        if (!hasUserOverriddenSubtitle && selectedEmbeddedSubTrack == null) {
            selectedSidecarSubIndex = PlaybackPreferenceResolver.selectPreferredSubtitleIndex(
                subtitles = activePayload.subtitles,
                enabled = prefs.subtitleEnabled,
                preferredSubtitleLanguage = prefs.subtitleLanguage,
            )
        }
    }

    // Load resume position when activePayload changes
    LaunchedEffect(activePayload.subjectId, activePayload.season, activePayload.episode) {
        nextEpisodeDismissed = false
        nextEpisodeCountdown = 0
        viewModel.loadResumePosition(activePayload, prefs.resumePlayback)
    }

    // Load sidecar subtitle cues whenever track changes
    val activeSidecarTrack = activePayload.subtitles.getOrNull(selectedSidecarSubIndex)
    LaunchedEffect(activeSidecarTrack?.url, currentStream?.headers) {
        if (selectedEmbeddedSubTrack == null) {
            viewModel.loadSubtitleTrack(activeSidecarTrack, currentStream?.headers.orEmpty())
        } else {
            viewModel.loadSubtitleTrack(null, emptyMap())
        }
    }

    // Orientation & immersive system bars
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

    val mediaDataSourceFactory = remember(context, okHttpDataSourceFactory) {
        DefaultDataSource.Factory(context, okHttpDataSourceFactory)
    }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(mediaDataSourceFactory))
            .build()
    }

    LaunchedEffect(prefs.defaultPlaybackSpeed) {
        if (!hasUserOverriddenSpeed) {
            playbackSpeed = prefs.defaultPlaybackSpeed
            exoPlayer.setPlaybackSpeed(prefs.defaultPlaybackSpeed)
        }
    }

    // Immediately halt and clear player if NSFW safety blocks playback
    LaunchedEffect(isPlaybackBlocked) {
        if (isPlaybackBlocked) {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            isPlaying = false
            isBuffering = false
            playbackError = "Playback blocked: NSFW / 18+ content is turned off in Settings."
        }
    }

    // Keep screen awake whenever video is actively playing or buffering (if enabled in Settings)
    val shouldKeepScreenOn = prefs.keepScreenOn && (isPlaying || isBuffering) && playbackError == null && !isPlaybackBlocked
    DisposableEffect(activity, shouldKeepScreenOn) {
        val window = activity?.window
        if (shouldKeepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // BroadcastReceiver for interactive Picture-in-Picture RemoteAction buttons
    DisposableEffect(context, exoPlayer, seekStepMs, isPlaybackBlocked) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != ACTION_PIP_CONTROL || isPlaybackBlocked) return
                when (intent.getIntExtra(EXTRA_PIP_COMMAND, 0)) {
                    PIP_CMD_PLAY -> {
                        exoPlayer.playWhenReady = true
                        exoPlayer.play()
                        isPlaying = true
                    }
                    PIP_CMD_PAUSE -> {
                        exoPlayer.playWhenReady = false
                        exoPlayer.pause()
                        isPlaying = false
                    }
                    PIP_CMD_REWIND -> {
                        val target = (exoPlayer.currentPosition - seekStepMs).coerceAtLeast(0L)
                        exoPlayer.seekTo(target)
                        currentPosMs = target
                    }
                    PIP_CMD_FORWARD -> {
                        val maxDur = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                        val target = (exoPlayer.currentPosition + seekStepMs).coerceAtMost(maxDur)
                        exoPlayer.seekTo(target)
                        currentPosMs = target
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(ACTION_PIP_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    // Keep PiP actions (Play/Pause/Seek) and auto-enter synced whenever playback state changes
    LaunchedEffect(activity, isPlaying, videoWidth, videoHeight, pipSupported, prefs.autoEnterPip, prefs.seekStepSeconds, isPlaybackBlocked) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null && pipSupported) {
            val params = buildPipParams(
                context = context,
                width = videoWidth,
                height = videoHeight,
                isPlaying = isPlaying,
                seekStepSeconds = prefs.seekStepSeconds,
                autoEnterEnabled = prefs.autoEnterPip && isPlaying && !isPlaybackBlocked,
            )
            runCatching { activity.setPictureInPictureParams(params) }
        }
    }

    DisposableEffect(activity, pipSupported) {
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null && pipSupported) {
                runCatching {
                    val builder = PictureInPictureParams.Builder().setActions(emptyList())
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        builder.setAutoEnterEnabled(false)
                    }
                    activity.setPictureInPictureParams(builder.build())
                }
            }
        }
    }

    // Lifecycle ON_PAUSE handling (keep playing if entering or currently inside PiP)
    DisposableEffect(lifecycleOwner, exoPlayer, inPipMode, activity) {
        val observer = LifecycleEventObserver { _, event ->
            val currentlyInPip = inPipMode || (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                    activity?.isInPictureInPictureMode == true
                )
            if (event == Lifecycle.Event.ON_PAUSE && !currentlyInPip) {
                viewModel.saveProgress(activePayload, exoPlayer.currentPosition, exoPlayer.duration)
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // System Back button handling
    BackHandler {
        when {
            showAudioSheet -> showAudioSheet = false
            showSubtitleSheet -> showSubtitleSheet = false
            showQualitySheet -> showQualitySheet = false
            showSpeedSheet -> showSpeedSheet = false
            showMoreSheet -> showMoreSheet = false
            isLocked -> showUnlockControls = true
            else -> {
                viewModel.saveProgress(activePayload, exoPlayer.currentPosition, exoPlayer.duration)
                onBack()
            }
        }
    }

    fun buildMediaItem(stream: StreamSource): MediaItem {
        val builder = MediaItem.Builder().setUri(Uri.parse(stream.url))
        // Only attach SubtitleConfiguration to ExoPlayer if falling back for ASS/SSA or unparsed track
        val sub = activePayload.subtitles.getOrNull(selectedSidecarSubIndex)
        if (sub != null && useExoFallbackSubtitle && selectedEmbeddedSubTrack == null) {
            val subUri = Uri.parse(sub.url)
            val resolvedType = if (subUri.scheme.equals("content", ignoreCase = true)) {
                runCatching { context.contentResolver.getType(subUri) }.getOrNull().orEmpty()
            } else {
                ""
            }
            val mime = when {
                resolvedType.contains("vtt", ignoreCase = true) || sub.url.contains(".vtt", ignoreCase = true) -> MimeTypes.TEXT_VTT
                resolvedType.contains("ssa", ignoreCase = true) || resolvedType.contains("ass", ignoreCase = true) ||
                    sub.url.contains(".ass", ignoreCase = true) || sub.url.contains(".ssa", ignoreCase = true) -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            val subConfig = MediaItem.SubtitleConfiguration.Builder(subUri)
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
                pendingSeekMs = 0L
                currentPosMs = 0L
                activePayload = nextPayload
                currentStreamIndex = nextPayload.initialStreamIndex.coerceIn(
                    0,
                    (nextPayload.streams.size - 1).coerceAtLeast(0),
                )
                isAutoQuality = prefs.preferredQuality.equals("Auto", ignoreCase = true)
                selectedAbrHeight = null
                selectedEmbeddedSubTrack = null
                hasUserOverriddenSubtitle = false
                autoAppliedAudioForUrl = null
                autoAppliedSubForUrl = null
                autoAppliedAbrForUrl = null
                selectedSidecarSubIndex = PlaybackPreferenceResolver.selectPreferredSubtitleIndex(
                    subtitles = nextPayload.subtitles,
                    enabled = prefs.subtitleEnabled,
                    preferredSubtitleLanguage = prefs.subtitleLanguage,
                )
            },
            onError = { errMsg -> playbackError = errMsg },
        )
    }

    // Prepare ExoPlayer once resume position is loaded or when stream / fallback subtitle changes
    val fallbackSubUrl = if (useExoFallbackSubtitle && selectedEmbeddedSubTrack == null) activeSidecarTrack?.url else null
    LaunchedEffect(currentStream?.url, fallbackSubUrl, resumeLoaded, isPlaybackBlocked) {
        if (isPlaybackBlocked) {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            isPlaying = false
            isBuffering = false
            playbackError = "Playback blocked: NSFW / 18+ content is turned off in Settings."
            return@LaunchedEffect
        }
        if (!resumeLoaded) return@LaunchedEffect
        val stream = currentStream ?: return@LaunchedEffect
        playbackError = null
        okHttpDataSourceFactory.setDefaultRequestProperties(stream.headers)
        val targetSeek = when {
            pendingSeekMs >= 0L -> pendingSeekMs
            else -> savedResumeMs
        }
        pendingSeekMs = -1L

        val wasPlaying = exoPlayer.playWhenReady || isPlaying
        exoPlayer.setMediaItem(buildMediaItem(stream))
        exoPlayer.prepare()
        if (targetSeek > 0L) {
            exoPlayer.seekTo(targetSeek)
        }
        exoPlayer.setPlaybackSpeed(playbackSpeed)
        exoPlayer.playWhenReady = wasPlaying
    }

    // Enable/disable ExoPlayer text renderer depending on whether embedded subtitle or fallback is active
    LaunchedEffect(useExoFallbackSubtitle, selectedEmbeddedSubTrack) {
        val paramsBuilder = exoPlayer.trackSelectionParameters.buildUpon()
        if (selectedEmbeddedSubTrack != null) {
            val (gIdx, tIdx) = selectedEmbeddedSubTrack!!
            val group = exoPlayer.currentTracks.groups.getOrNull(gIdx)?.mediaTrackGroup
            paramsBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            if (group != null) {
                paramsBuilder.setOverrideForType(TrackSelectionOverride(group, tIdx))
            }
        } else if (useExoFallbackSubtitle && activeSidecarTrack != null) {
            paramsBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            paramsBuilder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
        } else {
            paramsBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        }
        exoPlayer.trackSelectionParameters = paramsBuilder.build()
    }

    // ExoPlayer listener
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
                        videoWidth = fmt.width
                        videoHeight = fmt.height
                        videoFpsText = if (fmt.frameRate > 0f) "${fmt.frameRate.roundToInt()} fps" else ""
                    }
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (sleepTimerOption == SleepTimerOption.END_OF_EPISODE) {
                        sleepTimerOption = SleepTimerOption.OFF
                        sleepRemainingSeconds = 0
                        exoPlayer.pause()
                    } else if (hasNextEpisode && prefs.autoPlayNextEpisode && !nextEpisodeDismissed) {
                        triggerEpisodeSwitch(activePayload.episode + 1)
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audioList = mutableListOf<AudioTrackOption>()
                val embeddedSubList = mutableListOf<EmbeddedSubtitleOption>()
                val videoHeights = mutableSetOf<Int>()

                tracks.groups.forEachIndexed { groupIdx, group ->
                    when (group.type) {
                        C.TRACK_TYPE_AUDIO -> {
                            for (i in 0 until group.length) {
                                val fmt = group.getTrackFormat(i)
                                val lang = fmt.language?.uppercase().orEmpty()
                                val label = fmt.label?.takeIf { it.isNotBlank() }
                                    ?: lang.ifBlank { "Audio Track ${audioList.size + 1}" }
                                val channels = when (fmt.channelCount) {
                                    1 -> "Mono"
                                    2 -> "Stereo"
                                    6 -> "5.1"
                                    8 -> "7.1"
                                    else -> if (fmt.channelCount > 0) "${fmt.channelCount}ch" else ""
                                }
                                val details = listOfNotNull(
                                    lang.takeIf { it.isNotBlank() && it != label },
                                    channels.takeIf { it.isNotBlank() },
                                    fmt.codecs?.takeIf { it.isNotBlank() },
                                ).joinToString(" • ")
                                audioList.add(
                                    AudioTrackOption(
                                        groupIndex = groupIdx,
                                        trackIndex = i,
                                        label = label,
                                        details = details,
                                        isSelected = group.isTrackSelected(i),
                                    )
                                )
                            }
                        }
                        C.TRACK_TYPE_TEXT -> {
                            for (i in 0 until group.length) {
                                val fmt = group.getTrackFormat(i)
                                // Skip sidecar tracks injected via fallback SubtitleConfiguration
                                val label = fmt.label?.takeIf { it.isNotBlank() }
                                    ?: fmt.language?.uppercase()
                                    ?: "Caption ${embeddedSubList.size + 1}"
                                embeddedSubList.add(
                                    EmbeddedSubtitleOption(
                                        groupIndex = groupIdx,
                                        trackIndex = i,
                                        label = label,
                                        languageCode = fmt.language.orEmpty(),
                                        isSelected = group.isTrackSelected(i),
                                    )
                                )
                            }
                        }
                        C.TRACK_TYPE_VIDEO -> {
                            for (i in 0 until group.length) {
                                val fmt = group.getTrackFormat(i)
                                if (fmt.height > 0) videoHeights.add(fmt.height)
                            }
                        }
                    }
                }
                availableAudioTracks = audioList
                // Only expose embedded text tracks when not using sidecar fallback
                if (!useExoFallbackSubtitle) {
                    availableEmbeddedSubs = embeddedSubList
                }
                availableAbrHeights = videoHeights.sortedDescending()

                val streamUrl = currentStream?.url
                if (streamUrl != null &&
                    autoAppliedAudioForUrl != streamUrl &&
                    audioList.isNotEmpty()
                ) {
                    autoAppliedAudioForUrl = streamUrl
                    if (!prefs.preferredAudioLanguage.equals("auto", ignoreCase = true)) {
                        val matchedAudio = audioList.firstOrNull { track ->
                            PlaybackPreferenceResolver.matchesLanguageLabel(
                                track.label,
                                prefs.preferredAudioLanguage,
                                isAudio = true,
                            ) || PlaybackPreferenceResolver.matchesLanguageLabel(
                                track.details,
                                prefs.preferredAudioLanguage,
                                isAudio = true,
                            )
                        }
                        if (matchedAudio != null && !matchedAudio.isSelected) {
                            val group = tracks.groups.getOrNull(matchedAudio.groupIndex)?.mediaTrackGroup
                            if (group != null) {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(
                                        TrackSelectionOverride(group, matchedAudio.trackIndex)
                                    )
                                    .build()
                            }
                        }
                    }
                }

                if (streamUrl != null &&
                    autoAppliedSubForUrl != streamUrl &&
                    !useExoFallbackSubtitle &&
                    embeddedSubList.isNotEmpty()
                ) {
                    autoAppliedSubForUrl = streamUrl
                    if (!hasUserOverriddenSubtitle &&
                        prefs.subtitleEnabled &&
                        activePayload.subtitles.isEmpty() &&
                        selectedSidecarSubIndex < 0 &&
                        selectedEmbeddedSubTrack == null
                    ) {
                        val matchedSub = embeddedSubList.firstOrNull { sub ->
                            PlaybackPreferenceResolver.matchesLanguageLabel(
                                sub.languageCode,
                                prefs.subtitleLanguage,
                                isAudio = false,
                            ) || PlaybackPreferenceResolver.matchesLanguageLabel(
                                sub.label,
                                prefs.subtitleLanguage,
                                isAudio = false,
                            )
                        } ?: embeddedSubList.firstOrNull()
                        if (matchedSub != null) {
                            selectedEmbeddedSubTrack = matchedSub.groupIndex to matchedSub.trackIndex
                        }
                    }
                }

                if (streamUrl != null &&
                    autoAppliedAbrForUrl != streamUrl &&
                    availableAbrHeights.size > 1
                ) {
                    autoAppliedAbrForUrl = streamUrl
                    val prefRes = prefs.preferredQuality.filter { it.isDigit() }.toIntOrNull()
                    if (!hasUserOverriddenQuality && prefRes != null) {
                        val bestAbrHeight = availableAbrHeights.minByOrNull { abs(it - prefRes) }
                        if (bestAbrHeight != null) {
                            isAutoQuality = false
                            selectedAbrHeight = bestAbrHeight
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setMaxVideoSize(Int.MAX_VALUE, bestAbrHeight)
                                .build()
                        }
                    }
                }

                val fmt = exoPlayer.videoFormat
                if (fmt != null && fmt.width > 0 && fmt.height > 0) {
                    videoWidth = fmt.width
                    videoHeight = fmt.height
                    videoFpsText = if (fmt.frameRate > 0f) "${fmt.frameRate.roundToInt()} fps" else ""
                }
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

    // High-responsiveness position ticker (150ms when subtitles or controls are active, 500ms otherwise)
    LaunchedEffect(isPlaying, isScrubbing, isHorizontalSeeking, sleepTimerOption, subtitleCues.isNotEmpty(), controlsVisible) {
        var elapsedMs = 0L
        while (true) {
            if (!isScrubbing && !isHorizontalSeeking) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                bufferedPosMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
                bufferedPercent = exoPlayer.bufferedPercentage
            }

            if (hasNextEpisode && prefs.autoPlayNextEpisode && !nextEpisodeDismissed && durationMs > 30_000L) {
                val remSec = ((durationMs - currentPosMs) / 1000L).toInt()
                nextEpisodeCountdown = if (remSec in 1..12) remSec else 0
            } else {
                nextEpisodeCountdown = 0
            }

            val tickInterval = if (subtitleCues.isNotEmpty() || controlsVisible) 150L else 500L
            delay(tickInterval)
            elapsedMs += tickInterval

            if (elapsedMs >= 1000L) {
                val wholeSecs = (elapsedMs / 1000L).toInt()
                elapsedMs %= 1000L

                if (sleepTimerOption.minutes > 0 && sleepRemainingSeconds > 0 && isPlaying) {
                    sleepRemainingSeconds = (sleepRemainingSeconds - wholeSecs).coerceAtLeast(0)
                    if (sleepRemainingSeconds == 0) {
                        sleepTimerOption = SleepTimerOption.OFF
                        exoPlayer.pause()
                    }
                }
            }
        }
    }

    // Periodic watch-progress save every 5 seconds while playing
    LaunchedEffect(isPlaying, activePayload) {
        while (isPlaying) {
            delay(5000L)
            viewModel.saveProgress(activePayload, exoPlayer.currentPosition, exoPlayer.duration)
        }
    }

    // Auto-hide controls after inactivity
    val anySheetOpen = showAudioSheet || showSubtitleSheet || showQualitySheet || showSpeedSheet || showMoreSheet
    LaunchedEffect(controlsVisible, isPlaying, anySheetOpen, isLocked, isScrubbing, prefs.controlsAutoHideMs) {
        if (controlsVisible && isPlaying && !anySheetOpen && !isLocked && !isScrubbing) {
            delay(prefs.controlsAutoHideMs.coerceIn(1500L, 10_000L))
            controlsVisible = false
        }
    }

    LaunchedEffect(showUnlockControls) {
        if (showUnlockControls) {
            delay(2800L)
            showUnlockControls = false
        }
    }

    LaunchedEffect(gestureHudLabel) {
        if (gestureHudLabel != null) {
            delay(1000L)
            gestureHudLabel = null
        }
    }

    LaunchedEffect(doubleTapFeedback) {
        if (doubleTapFeedback != null) {
            delay(750L)
            doubleTapFeedback = null
        }
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(1600L)
            toastMessage = null
        }
    }

    // Build real available QualityOption list
    val qualityOptions = remember(activePayload.streams, availableAbrHeights) {
        buildList {
            if (activePayload.streams.isNotEmpty()) {
                add(
                    QualityOption(
                        id = "auto",
                        label = "Auto",
                        sublabel = "Best available adaptive quality",
                        isAuto = true,
                        streamIndex = 0,
                    )
                )
            }
            activePayload.streams.forEachIndexed { idx, stream ->
                val sizeMb = if (stream.sizeBytes > 0L) "${stream.sizeBytes / (1024 * 1024)} MB" else null
                val sub = listOfNotNull(
                    stream.format.takeIf { it.isNotBlank() },
                    stream.codec.takeIf { it.isNotBlank() },
                    sizeMb,
                    stream.providerName.takeIf { it.isNotBlank() },
                ).joinToString(" • ")
                add(
                    QualityOption(
                        id = "stream_${idx}_${stream.id}",
                        label = stream.qualityLabel,
                        sublabel = sub,
                        isAuto = false,
                        streamIndex = idx,
                    )
                )
            }
            // If current HLS/DASH stream exposes extra ABR heights not already in discrete list
            if (availableAbrHeights.size > 1) {
                availableAbrHeights.forEach { h ->
                    val label = "${h}p"
                    if (none { !it.isAuto && it.label.equals(label, ignoreCase = true) && it.streamIndex == currentStreamIndex }) {
                        add(
                            QualityOption(
                                id = "abr_$h",
                                label = "$label (Adaptive)",
                                sublabel = "Stream track variant",
                                isAuto = false,
                                streamIndex = currentStreamIndex,
                                abrMaxHeight = h,
                            )
                        )
                    }
                }
            }
        }
    }

    val selectedQualityId = when {
        isAutoQuality -> "auto"
        selectedAbrHeight != null -> "abr_${selectedAbrHeight}"
        else -> "stream_${currentStreamIndex}_${currentStream?.id.orEmpty()}"
    }

    val activeQualityBadge = when {
        isAutoQuality && videoHeight > 0 -> "Auto (${videoHeight}p)"
        isAutoQuality -> "Auto"
        selectedAbrHeight != null -> "${selectedAbrHeight}p"
        else -> currentStream?.qualityLabel.orEmpty()
    }

    // Active subtitle text (sidecar SRT/VTT with live delay)
    val activeSubtitleText by remember(subtitleCues, currentPosMs, subtitleDelayMs, activeSidecarTrack, selectedSidecarSubIndex, selectedEmbeddedSubTrack, useExoFallbackSubtitle) {
        derivedStateOf {
            if (selectedSidecarSubIndex < 0 || selectedEmbeddedSubTrack != null || useExoFallbackSubtitle) {
                ""
            } else {
                val trackDelay = activeSidecarTrack?.delayMs?.toLong() ?: 0L
                val effectiveTime = (currentPosMs + trackDelay + subtitleDelayMs).coerceAtLeast(0L)
                SubtitleParser.findActiveText(subtitleCues, effectiveTime)
            }
        }
    }

    // Active Skip Segment (only when real metadata timestamps exist and position falls inside)
    val activeSkipSegment by remember(activePayload.skipSegments, currentPosMs) {
        derivedStateOf {
            activePayload.skipSegments.firstOrNull { seg ->
                currentPosMs in seg.startMs until seg.endMs
            }
        }
    }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var volumeAccumulator by remember { mutableFloatStateOf(0f) }
    val gestureScope = rememberCoroutineScope()
    var isHolding2x by remember { mutableStateOf(false) }
    var speedBeforeHold2x by remember { mutableFloatStateOf(playbackSpeed) }
    var suppressNextTap by remember { mutableStateOf(false) }

    DisposableEffect(exoPlayer) {
        onDispose {
            if (isHolding2x) {
                exoPlayer.setPlaybackSpeed(speedBeforeHold2x)
            }
        }
    }

    LaunchedEffect(isPlaybackBlocked) {
        if (isPlaybackBlocked && isHolding2x) {
            isHolding2x = false
            exoPlayer.setPlaybackSpeed(speedBeforeHold2x)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
            .onSizeChanged { containerWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(isLocked, durationMs, prefs.seekStepSeconds) {
                detectTapGestures(
                    onTap = {
                        if (suppressNextTap) {
                            suppressNextTap = false
                            return@detectTapGestures
                        }
                        if (isLocked) {
                            showUnlockControls = !showUnlockControls
                        } else {
                            controlsVisible = !controlsVisible
                        }
                    },
                    onDoubleTap = { offset ->
                        if (isLocked) return@detectTapGestures
                        val isLeft = offset.x < containerWidthPx / 2f
                        val current = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val maxDur = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                        val target = if (isLeft) {
                            (current - seekStepMs).coerceAtLeast(0L)
                        } else {
                            (current + seekStepMs).coerceAtMost(maxDur)
                        }
                        exoPlayer.seekTo(target)
                        currentPosMs = target
                        val prev = doubleTapFeedback
                        val stepSec = prefs.seekStepSeconds.coerceIn(5, 60)
                        val nextSec = if (prev != null && prev.first == isLeft) prev.second + stepSec else stepSec
                        doubleTapFeedback = isLeft to nextSec
                    },
                )
            }
            .pointerInput(
                isLocked,
                durationMs,
                prefs.volumeGestureEnabled,
                prefs.brightnessGestureEnabled,
                prefs.holdTo2xEnabled,
                isPlaybackBlocked,
                inPipMode,
            ) {
                if (isLocked) return@pointerInput
                val touchSlop = viewConfig.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var axisLocked = 0 // 0 = undecided, 1 = horizontal, 2 = vertical
                    var seekStartMs = 0L
                    var seekOffsetMs = 0L
                    var activeHold2x = false
                    val isLeftSide = down.position.x < containerWidthPx / 2f
                    val verticalGestureAllowed = if (isLeftSide) {
                        prefs.brightnessGestureEnabled
                    } else {
                        prefs.volumeGestureEnabled
                    }

                    val holdJob = if (!isPlaybackBlocked && !inPipMode && prefs.holdTo2xEnabled) {
                        gestureScope.launch {
                            delay(viewConfig.longPressTimeoutMillis.coerceAtMost(400L))
                            if (axisLocked == 0 && !isLocked && !isPlaybackBlocked && exoPlayer.isPlaying) {
                                activeHold2x = true
                                suppressNextTap = true
                                speedBeforeHold2x = playbackSpeed
                                isHolding2x = true
                                exoPlayer.setPlaybackSpeed(2.0f)
                            }
                        }
                    } else {
                        null
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                holdJob?.cancel()
                                if (activeHold2x) {
                                    change.consume()
                                    isHolding2x = false
                                    exoPlayer.setPlaybackSpeed(speedBeforeHold2x)
                                    activeHold2x = false
                                } else if (axisLocked == 1 && durationMs > 0L) {
                                    exoPlayer.seekTo(scrubPosMs)
                                    currentPosMs = scrubPosMs
                                }
                                isHorizontalSeeking = false
                                volumeAccumulator = 0f
                                break
                            }

                            if (activeHold2x) {
                                change.consume()
                                continue
                            }

                            val delta = change.positionChange()
                            if (axisLocked == 0) {
                                totalDx += delta.x
                                totalDy += delta.y
                                if (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop) {
                                    holdJob?.cancel()
                                    if (abs(totalDx) > abs(totalDy)) {
                                        axisLocked = 1
                                        isHorizontalSeeking = true
                                        seekStartMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                                        seekOffsetMs = 0L
                                        horizontalSeekOffsetMs = 0L
                                    } else if (verticalGestureAllowed) {
                                        axisLocked = 2
                                        volumeAccumulator = 0f
                                    }
                                }
                            }

                            when (axisLocked) {
                                1 -> {
                                    change.consume()
                                    if (durationMs > 0L) {
                                        val sweepRangeMs = durationMs.coerceAtMost(150_000L).toFloat()
                                        val deltaMs = ((delta.x / containerWidthPx.toFloat()) * sweepRangeMs).toLong()
                                        seekOffsetMs += deltaMs
                                        horizontalSeekOffsetMs = seekOffsetMs
                                        scrubPosMs = (seekStartMs + seekOffsetMs).coerceIn(0L, durationMs)
                                    }
                                }
                                2 -> {
                                    if (!verticalGestureAllowed) continue
                                    change.consume()
                                    val fracDelta = -delta.y / 540f
                                    if (isLeftSide && activity != null) {
                                        val lp = activity.window.attributes
                                        val currentB = if (lp.screenBrightness < 0f) {
                                            readSystemBrightness(context)
                                        } else {
                                            lp.screenBrightness
                                        }
                                        val nextB = (currentB + fracDelta).coerceIn(0.02f, 1.0f)
                                        lp.screenBrightness = nextB
                                        activity.window.attributes = lp
                                        gestureHudIsBrightness = true
                                        gestureHudFraction = nextB
                                        gestureHudLabel = "${(nextB * 100).roundToInt()}%"
                                    } else if (!isLeftSide) {
                                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        volumeAccumulator += fracDelta * maxVol
                                        val step = volumeAccumulator.toInt()
                                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                        if (step != 0) {
                                            volumeAccumulator -= step
                                            val nextVol = (curVol + step).coerceIn(0, maxVol)
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                                            val frac = nextVol.toFloat() / maxVol.toFloat()
                                            gestureHudIsBrightness = false
                                            gestureHudFraction = frac
                                            gestureHudLabel = "${(frac * 100).roundToInt()}%"
                                        } else if (gestureHudLabel == null) {
                                            val frac = curVol.toFloat() / maxVol.toFloat()
                                            gestureHudIsBrightness = false
                                            gestureHudFraction = frac
                                            gestureHudLabel = "${(frac * 100).roundToInt()}%"
                                        }
                                    }
                                }
                            }
                        }
                    } finally {
                        holdJob?.cancel()
                        if (activeHold2x) {
                            isHolding2x = false
                            exoPlayer.setPlaybackSpeed(speedBeforeHold2x)
                        }
                    }
                }
            },
    ) {
        // Video Surface
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    setKeepContentOnPlayerReset(true)
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { view ->
                view.keepScreenOn = shouldKeepScreenOn
                view.resizeMode = aspectMode.resizeMode
                view.subtitleView?.apply {
                    setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleFontSizeSp)
                    val bgColor = when (subtitleBgStyle) {
                        SubtitleBackgroundStyle.NONE -> android.graphics.Color.TRANSPARENT
                        SubtitleBackgroundStyle.TRANSLUCENT -> android.graphics.Color.argb(145, 0, 0, 0)
                        SubtitleBackgroundStyle.SOLID -> android.graphics.Color.argb(220, 0, 0, 0)
                    }
                    val txtColor = when (subtitleColorPreset) {
                        SubtitleColorPreset.WHITE -> android.graphics.Color.WHITE
                        SubtitleColorPreset.WARM_YELLOW -> android.graphics.Color.rgb(255, 224, 130)
                        SubtitleColorPreset.CYAN -> android.graphics.Color.rgb(178, 235, 242)
                    }
                    setStyle(
                        CaptionStyleCompat(
                            txtColor,
                            bgColor,
                            android.graphics.Color.TRANSPARENT,
                            CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                            android.graphics.Color.BLACK,
                            null,
                        )
                    )
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = aspectMode.extraScale
                    scaleY = aspectMode.extraScale
                },
        )

        // Synced SRT / VTT Subtitle Overlay (no ExoPlayer reload when toggling or shifting delay)
        if (!inPipMode) {
            SyncedSubtitleOverlay(
                text = activeSubtitleText,
                fontSizeSp = subtitleFontSizeSp,
                backgroundStyle = subtitleBgStyle,
                textColor = subtitleColorPreset.color,
                controlsVisible = controlsVisible && !isLocked,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // Loading / Buffering indicator
        if ((isBuffering || isSwitchingEpisode || isSwitchingDub) && playbackError == null) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(40.dp),
            )
        }

        // Error / Safety Block overlay
        if (playbackError != null) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = if (isPlaybackBlocked) "Content Blocked" else "Playback Error",
                        style = MaterialTheme.typography.titleLarge,
                        color = ApertureColors.TextPrimary,
                    )
                    Text(
                        text = playbackError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ApertureColors.TextSecondary,
                    )
                    if (isPlaybackBlocked) {
                        Button(
                            onClick = onBack,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black,
                            ),
                        ) {
                            Text("Go Back")
                        }
                    } else {
                        Button(
                            onClick = {
                                playbackError = null
                                exoPlayer.prepare()
                                exoPlayer.playWhenReady = true
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black,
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

        // Gesture Feedback Overlays
        if (!inPipMode && !isLocked) {
            GestureFeedbackOverlays(
                doubleTapState = doubleTapFeedback,
                isHorizontalSeeking = isHorizontalSeeking,
                scrubPosMs = scrubPosMs,
                horizontalSeekOffsetMs = horizontalSeekOffsetMs,
                durationMs = durationMs,
                gestureHudLabel = gestureHudLabel,
                gestureHudFraction = gestureHudFraction,
                gestureHudIsBrightness = gestureHudIsBrightness,
                toastMessage = toastMessage,
            )
        }

        // Hold-to-2x Speed Floating Indicator
        AnimatedVisibility(
            visible = isHolding2x && !inPipMode && !isLocked,
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(150)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 18.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.72f),
                border = BorderStroke(0.75.dp, ApertureColors.GlassBorder),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "2× Speed",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                    )
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = "Playing at 2x speed",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        // Skip Intro / Recap / Outro / Credits Pill (only when real metadata matches current position)
        if (!inPipMode && !isLocked && nextEpisodeCountdown == 0) {
            SkipSegmentOverlay(
                segment = activeSkipSegment,
                controlsVisible = controlsVisible,
                onSkip = { seg ->
                    exoPlayer.seekTo(seg.endMs)
                    currentPosMs = seg.endMs
                    toastMessage = "Skipped ${seg.type.name.lowercase().replaceFirstChar { it.uppercase() }}"
                },
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }

        // Next Episode Countdown Card
        if (nextEpisodeCountdown > 0 && !inPipMode && !isLocked) {
            NextEpisodeCountdownCard(
                nextEpisodeNumber = activePayload.episode + 1,
                countdownSeconds = nextEpisodeCountdown,
                controlsVisible = controlsVisible,
                onCancel = { nextEpisodeDismissed = true },
                onPlayNext = { triggerEpisodeSwitch(activePayload.episode + 1) },
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }

        // Screen Lock Overlay
        if (!inPipMode) {
            ScreenLockOverlay(
                isLocked = isLocked,
                showUnlockControls = showUnlockControls,
                onUnlock = {
                    isLocked = false
                    showUnlockControls = false
                    controlsVisible = true
                },
                onTapLockBadge = {
                    showUnlockControls = !showUnlockControls
                },
            )
        }

        // Main Player Controls (Top Bar + Centre Transport + Bottom Bar)
        AnimatedVisibility(
            visible = controlsVisible && !isLocked && !inPipMode,
            enter = fadeIn(animationSpec = tween(180)),
            exit = fadeOut(animationSpec = tween(220)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.72f),
                            0.25f to Color.Black.copy(alpha = 0.16f),
                            0.72f to Color.Black.copy(alpha = 0.16f),
                            1.0f to Color.Black.copy(alpha = 0.82f),
                        )
                    ),
            ) {
                val subInfo = buildList {
                    if (isSeries) add("S${activePayload.season} • E${activePayload.episode}")
                    if (videoWidth > 0 && videoHeight > 0) {
                        add("${videoHeight}p")
                    } else {
                        currentStream?.qualityLabel?.let { add(it) }
                    }
                    if (sleepRemainingSeconds > 0) {
                        val mins = (sleepRemainingSeconds + 59) / 60
                        add("Sleep ${mins}m")
                    } else if (sleepTimerOption == SleepTimerOption.END_OF_EPISODE) {
                        add("Sleep at end")
                    }
                }.joinToString("  •  ")

                PlayerTopBar(
                    title = activePayload.title,
                    subtitleInfo = subInfo,
                    qualityLabel = activeQualityBadge,
                    subtitleActive = selectedSidecarSubIndex >= 0 || selectedEmbeddedSubTrack != null,
                    onBack = {
                        viewModel.saveProgress(activePayload, exoPlayer.currentPosition, exoPlayer.duration)
                        onBack()
                    },
                    onAudioClick = { showAudioSheet = true },
                    onSubtitleClick = { showSubtitleSheet = true },
                    onQualityClick = { showQualitySheet = true },
                    onMoreClick = { showMoreSheet = true },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                PlayerCenterControls(
                    isPlaying = isPlaying,
                    isSeries = isSeries,
                    hasPrevEpisode = hasPrevEpisode,
                    hasNextEpisode = hasNextEpisode,
                    onPrevEpisode = { triggerEpisodeSwitch(activePayload.episode - 1) },
                    onRewind10 = {
                        val target = (exoPlayer.currentPosition - seekStepMs).coerceAtLeast(0L)
                        exoPlayer.seekTo(target)
                        currentPosMs = target
                    },
                    onPlayPause = {
                        if (isPlaybackBlocked) return@PlayerCenterControls
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    },
                    onForward10 = {
                        val maxDur = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                        val target = (exoPlayer.currentPosition + seekStepMs).coerceAtMost(maxDur)
                        exoPlayer.seekTo(target)
                        currentPosMs = target
                    },
                    onNextEpisode = { triggerEpisodeSwitch(activePayload.episode + 1) },
                    modifier = Modifier.align(Alignment.Center),
                )

                PlayerBottomBar(
                    displayPosMs = if (isScrubbing || isHorizontalSeeking) scrubPosMs else currentPosMs,
                    bufferedPosMs = bufferedPosMs,
                    durationMs = durationMs,
                    showRemainingTime = showRemainingTime,
                    isScrubbing = isScrubbing,
                    playbackSpeed = playbackSpeed,
                    aspectMode = aspectMode,
                    pipSupported = pipSupported,
                    onToggleRemainingTime = { showRemainingTime = !showRemainingTime },
                    onScrubStartOrChange = { fraction ->
                        isScrubbing = true
                        scrubPosMs = (fraction * durationMs).toLong().coerceIn(0L, durationMs.coerceAtLeast(0L))
                    },
                    onScrubFinish = {
                        exoPlayer.seekTo(scrubPosMs)
                        currentPosMs = scrubPosMs
                        isScrubbing = false
                    },
                    onSpeedClick = { showSpeedSheet = true },
                    onLockClick = {
                        isLocked = true
                        controlsVisible = false
                        showUnlockControls = true
                    },
                    onAspectClick = {
                        hasUserOverriddenAspect = true
                        val entries = PlayerAspectMode.entries
                        val next = entries[(aspectMode.ordinal + 1) % entries.size]
                        aspectMode = next
                        toastMessage = "Aspect: ${next.label}"
                    },
                    onOrientationClick = { isLandscape = !isLandscape },
                    onPipClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null && !isPlaybackBlocked) {
                            val params = buildPipParams(
                                context = context,
                                width = videoWidth,
                                height = videoHeight,
                                isPlaying = isPlaying,
                                seekStepSeconds = prefs.seekStepSeconds,
                                autoEnterEnabled = prefs.autoEnterPip && isPlaying && !isPlaybackBlocked,
                            )
                            activity.enterPictureInPictureMode(params)
                        }
                    },
                    onMoreClick = { showMoreSheet = true },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }

    // Bottom Sheets
    if (showAudioSheet) {
        AudioTrackSheet(
            tracks = availableAudioTracks,
            dubs = activePayload.dubs,
            activeSubjectId = activePayload.subjectId,
            isSwitchingDub = isSwitchingDub,
            onSelectTrack = { track ->
                showAudioSheet = false
                autoAppliedAudioForUrl = currentStream?.url
                val group = exoPlayer.currentTracks.groups.getOrNull(track.groupIndex)?.mediaTrackGroup
                if (group != null) {
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setOverrideForType(TrackSelectionOverride(group, track.trackIndex))
                        .build()
                    toastMessage = "Audio: ${track.label}"
                }
            },
            onSelectDub = { dub ->
                val savedPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                viewModel.switchDubTrack(
                    current = activePayload,
                    dub = dub,
                    onResolved = { nextPayload ->
                        showAudioSheet = false
                        pendingSeekMs = savedPos
                        currentPosMs = savedPos
                        activePayload = nextPayload
                        currentStreamIndex = nextPayload.initialStreamIndex.coerceIn(
                            0,
                            (nextPayload.streams.size - 1).coerceAtLeast(0),
                        )
                        isAutoQuality = prefs.preferredQuality.equals("Auto", ignoreCase = true)
                        selectedAbrHeight = null
                        autoAppliedAbrForUrl = null
                        autoAppliedAudioForUrl = nextPayload.streams.getOrNull(currentStreamIndex)?.url
                        toastMessage = "Audio: ${dub.languageName}"
                    },
                    onError = { err ->
                        showAudioSheet = false
                        toastMessage = err
                    },
                )
            },
            onDismiss = { showAudioSheet = false },
        )
    }

    if (showSubtitleSheet) {
        SubtitleSheet(
            subtitles = activePayload.subtitles,
            embeddedSubtitles = availableEmbeddedSubs,
            selectedSidecarIndex = selectedSidecarSubIndex,
            selectedEmbeddedTrack = selectedEmbeddedSubTrack,
            subtitleDelayMs = subtitleDelayMs,
            fontSizeSp = subtitleFontSizeSp,
            backgroundStyle = subtitleBgStyle,
            colorPreset = subtitleColorPreset,
            delayControlsSupported = selectedSidecarSubIndex >= 0 && selectedEmbeddedSubTrack == null && !useExoFallbackSubtitle,
            onSelectOff = {
                hasUserOverriddenSubtitle = true
                selectedSidecarSubIndex = -1
                selectedEmbeddedSubTrack = null
                showSubtitleSheet = false
            },
            onSelectSidecar = { idx ->
                hasUserOverriddenSubtitle = true
                if (useExoFallbackSubtitle) {
                    pendingSeekMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                }
                selectedEmbeddedSubTrack = null
                selectedSidecarSubIndex = idx
                showSubtitleSheet = false
            },
            onSelectEmbedded = { emb ->
                hasUserOverriddenSubtitle = true
                selectedSidecarSubIndex = -1
                selectedEmbeddedSubTrack = emb.groupIndex to emb.trackIndex
                showSubtitleSheet = false
            },
            onAdjustDelayMs = { delta ->
                subtitleDelayMs = (subtitleDelayMs + delta).coerceIn(-10_000L, 10_000L)
            },
            onResetDelay = { subtitleDelayMs = 0L },
            onFontSizeChange = { size ->
                subtitleFontSizeSp = size
                viewModel.updateSubtitleFontSize(size)
            },
            onSelectBackgroundStyle = { subtitleBgStyle = it },
            onSelectColorPreset = { subtitleColorPreset = it },
            onDismiss = { showSubtitleSheet = false },
        )
    }

    fun applyQualityOption(option: QualityOption) {
        hasUserOverriddenQuality = true
        val currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (option.isAuto) {
            isAutoQuality = true
            selectedAbrHeight = null
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearVideoSizeConstraints()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .build()
            if (currentStreamIndex != 0) {
                pendingSeekMs = currentPos
                currentStreamIndex = 0
            }
            toastMessage = "Quality: Auto"
        } else if (option.abrMaxHeight != null) {
            isAutoQuality = false
            selectedAbrHeight = option.abrMaxHeight
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setMaxVideoSize(Int.MAX_VALUE, option.abrMaxHeight)
                .build()
            toastMessage = "Quality: ${option.abrMaxHeight}p"
        } else {
            isAutoQuality = false
            selectedAbrHeight = null
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearVideoSizeConstraints()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .build()
            if (currentStreamIndex != option.streamIndex) {
                pendingSeekMs = currentPos
                currentStreamIndex = option.streamIndex
            }
            toastMessage = "Quality: ${option.label}"
        }
    }

    if (showQualitySheet) {
        QualitySheet(
            options = qualityOptions,
            selectedOptionId = selectedQualityId,
            onSelectOption = { opt ->
                showQualitySheet = false
                applyQualityOption(opt)
            },
            onDismiss = { showQualitySheet = false },
        )
    }

    if (showSpeedSheet) {
        SpeedSheet(
            currentSpeed = playbackSpeed,
            onSelectSpeed = { spd ->
                hasUserOverriddenSpeed = true
                playbackSpeed = spd
                exoPlayer.setPlaybackSpeed(spd)
            },
            onDismiss = { showSpeedSheet = false },
        )
    }

    if (showMoreSheet) {
        val activeAudioLabel = availableAudioTracks.firstOrNull { it.isSelected }?.label.orEmpty()
        MoreSettingsSheet(
            qualityOptions = qualityOptions,
            selectedQualityId = selectedQualityId,
            currentStream = currentStream,
            aspectMode = aspectMode,
            sleepTimerOption = sleepTimerOption,
            sleepRemainingSeconds = sleepRemainingSeconds,
            pipSupported = pipSupported,
            bufferedPercent = bufferedPercent,
            videoResolutionText = if (videoWidth > 0 && videoHeight > 0) "${videoWidth}x${videoHeight}" else "",
            videoFpsText = videoFpsText,
            activeAudioLabel = activeAudioLabel,
            onSelectQuality = { opt ->
                showMoreSheet = false
                applyQualityOption(opt)
            },
            onSelectAspectMode = { mode ->
                hasUserOverriddenAspect = true
                aspectMode = mode
                toastMessage = "Aspect: ${mode.label}"
            },
            onSelectSleepTimer = { opt ->
                sleepTimerOption = opt
                sleepRemainingSeconds = if (opt.minutes > 0) opt.minutes * 60 else 0
                toastMessage = if (opt == SleepTimerOption.OFF) "Sleep timer off" else "Sleep timer: ${opt.label}"
            },
            onEnterPip = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null && !isPlaybackBlocked) {
                    val params = buildPipParams(
                        context = context,
                        width = videoWidth,
                        height = videoHeight,
                        isPlaying = isPlaying,
                        seekStepSeconds = prefs.seekStepSeconds,
                        autoEnterEnabled = prefs.autoEnterPip && isPlaying && !isPlaybackBlocked,
                    )
                    activity.enterPictureInPictureMode(params)
                }
            },
            onDismiss = { showMoreSheet = false },
        )
    }
}

private fun readSystemBrightness(context: Context): Float {
    return runCatching {
        val sysVal = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        (sysVal / 255f).coerceIn(0.05f, 1.0f)
    }.getOrDefault(0.5f)
}

private fun computeValidPipRational(width: Int, height: Int): Rational {
    if (width <= 0 || height <= 0) return Rational(16, 9)
    val ratio = width.toFloat() / height.toFloat()
    return when {
        ratio > 2.35f -> Rational(235, 100)
        ratio < 0.45f -> Rational(45, 100)
        else -> Rational(width, height)
    }
}

private fun buildPipPendingIntent(context: Context, requestCode: Int, command: Int): PendingIntent {
    val intent = Intent(ACTION_PIP_CONTROL)
        .setPackage(context.packageName)
        .putExtra(EXTRA_PIP_COMMAND, command)
    return PendingIntent.getBroadcast(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
private fun buildPipParams(
    context: Context,
    width: Int,
    height: Int,
    isPlaying: Boolean,
    seekStepSeconds: Int,
    autoEnterEnabled: Boolean,
): PictureInPictureParams {
    val stepLabel = seekStepSeconds.coerceIn(5, 60)
    val rewindAction = RemoteAction(
        AndroidIcon.createWithResource(context, R.drawable.ic_pip_rewind),
        "Rewind ${stepLabel}s",
        "Rewind ${stepLabel} seconds",
        buildPipPendingIntent(context, PIP_CMD_REWIND, PIP_CMD_REWIND),
    )
    val playPauseAction = if (isPlaying) {
        RemoteAction(
            AndroidIcon.createWithResource(context, R.drawable.ic_pip_pause),
            "Pause",
            "Pause video",
            buildPipPendingIntent(context, PIP_CMD_PAUSE, PIP_CMD_PAUSE),
        )
    } else {
        RemoteAction(
            AndroidIcon.createWithResource(context, R.drawable.ic_pip_play),
            "Play",
            "Play video",
            buildPipPendingIntent(context, PIP_CMD_PLAY, PIP_CMD_PLAY),
        )
    }
    val forwardAction = RemoteAction(
        AndroidIcon.createWithResource(context, R.drawable.ic_pip_forward),
        "Forward ${stepLabel}s",
        "Forward ${stepLabel} seconds",
        buildPipPendingIntent(context, PIP_CMD_FORWARD, PIP_CMD_FORWARD),
    )
    val builder = PictureInPictureParams.Builder()
        .setAspectRatio(computeValidPipRational(width, height))
        .setActions(listOf(rewindAction, playPauseAction, forwardAction))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        builder.setAutoEnterEnabled(autoEnterEnabled)
        builder.setSeamlessResizeEnabled(true)
    }
    return builder.build()
}

