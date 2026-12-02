package com.telestudy.app.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.FileDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.telestudy.app.data.media.TdLibDataSource
import com.telestudy.app.data.telegram.TdLibManager
import com.telestudy.app.data.telegram.TdLibStreamBridge
import com.telestudy.app.player.ActiveMediaBridge
import com.telestudy.app.player.PlaybackService
import com.telestudy.app.ui.model.PlayerUiState
import com.telestudy.app.ui.theme.StudioCard
import com.telestudy.app.ui.theme.StudioIconButton
import com.telestudy.app.ui.theme.StudioPrimaryButton
import com.telestudy.app.ui.theme.StudioSecondaryButton
import com.telestudy.app.ui.theme.TabularNumericStyle
import com.telestudy.app.ui.theme.TeleStudyTheme
import com.telestudy.app.ui.theme.bounceClick
import com.telestudy.app.ui.util.TimeFormatters
import com.telestudy.app.ui.viewmodel.PlaybackClockState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(UnstableApi::class)
@Composable
fun LessonPlayerScreen(
    uiState: PlayerUiState,
    chatId: Long,
    lessonMessageId: Long,
    tdLibManager: TdLibStreamBridge?,
    onNavigateBack: () -> Unit,
    onNextLesson: (Long) -> Unit,
    onPlaybackSnapshot: (Long, Long, Boolean) -> Unit,
    onPersistProgress: (Long, Long) -> Unit,
    onPlayerError: (String) -> Unit,
    onRetryStream: () -> Unit,
    onMarkCompleted: (Boolean) -> Unit,
    onSpeedChanged: (Float) -> Unit,
    onFullscreenChanged: (Boolean) -> Unit,
    onToggleTouchLock: () -> Unit,
    onToggleBackgroundAudio: () -> Unit,
    onAddNote: (Long, String) -> Unit,
    onDeleteNote: (Long) -> Unit,
    onActivePlaybackChanged: (Boolean) -> Unit,
    playbackClockFlow: StateFlow<PlaybackClockState>? = null
) {
    val palette = TeleStudyTheme.palette
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findActivity() }
    val lesson = uiState.lesson
    val fallbackClockFlow = remember {
        MutableStateFlow(
            PlaybackClockState(
                currentPositionMs = uiState.currentPositionMs,
                durationMs = uiState.durationMs,
                studyTimerSeconds = uiState.studyTimerSeconds
            )
        )
    }
    if (playbackClockFlow == null) {
        SideEffect {
            val next = PlaybackClockState(
                currentPositionMs = uiState.currentPositionMs,
                durationMs = uiState.durationMs,
                studyTimerSeconds = uiState.studyTimerSeconds
            )
            if (fallbackClockFlow.value != next) {
                fallbackClockFlow.value = next
            }
        }
    }
    val effectiveClockFlow = playbackClockFlow ?: fallbackClockFlow

    var controlsVisible by remember { mutableStateOf(true) }
    var noteInput by remember { mutableStateOf("") }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    var retryToken by remember { mutableIntStateOf(0) }

    // Gesture states
    var playerBoxWidthPx by remember { mutableIntStateOf(0) }
    var isSpeedBoostActive by remember { mutableStateOf(false) }
    var seekFeedbackSide by remember { mutableStateOf<String?>(null) }
    var seekFeedbackSeq by remember { mutableIntStateOf(0) }

    val speeds = remember { listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f) }

    val exoPlayer = remember(context, chatId, lessonMessageId) {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 450, 1_200)
            .setBackBuffer(15_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)

        val builder = ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)

        if (tdLibManager != null) {
            builder.setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    TdLibDataSource.Factory(tdLibManager, chatId, lessonMessageId),
                    extractorsFactory
                )
            )
        } else {
            builder.setMediaSourceFactory(DefaultMediaSourceFactory(context, extractorsFactory))
        }

        builder.build().apply {
            setSeekParameters(SeekParameters.CLOSEST_SYNC)
        }
    }

    // Load media (instant local file fast-path, fallback file, or reactive streaming via TdLibDataSource)
    LaunchedEffect(
        lesson?.messageId,
        lesson?.fileId,
        uiState.fallbackLocalPath,
        uiState.isPreparingFallback,
        retryToken
    ) {
        val currentLesson = lesson ?: return@LaunchedEffect
        if (uiState.isPreparingFallback) return@LaunchedEffect

        val metadata = MediaMetadata.Builder()
            .setTitle(currentLesson.title)
            .setArtist(currentLesson.moduleName)
            .build()

        val directLocalPath = uiState.fallbackLocalPath ?: withContext(Dispatchers.IO) {
            if (currentLesson.fileId != 0) tdLibManager?.getCompletedLocalPathFast(currentLesson.fileId)
            else null
        }

        if (!directLocalPath.isNullOrBlank()) {
            val fileExists = withContext(Dispatchers.IO) { File(directLocalPath).exists() }
            if (fileExists) {
                val file = File(directLocalPath)
                val mediaItem = MediaItem.Builder()
                    .setUri(Uri.fromFile(file))
                    .setMediaMetadata(metadata)
                    .build()
                val mediaSource = ProgressiveMediaSource.Factory(
                    FileDataSource.Factory(),
                    DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
                ).createMediaSource(mediaItem)
                exoPlayer.setMediaSource(mediaSource)
                val resumePos = currentLesson.lastPositionMs
                if (resumePos > 2_000L && !currentLesson.isCompleted) {
                    exoPlayer.seekTo(resumePos)
                }
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
                uiState.nextLessonMessageId?.let { nextId ->
                    (tdLibManager as? TdLibManager)?.prefetchLessonStart(chatId, nextId, 0)
                }
                return@LaunchedEffect
            }
        }

        if (currentLesson.fileId != 0 && uiState.playerError == null) {
            val streamUri = TdLibDataSource.buildStreamUri(
                chatId = chatId,
                messageId = currentLesson.messageId,
                fileId = currentLesson.fileId
            )
            val mediaItem = MediaItem.Builder()
                .setUri(streamUri)
                .setMediaMetadata(metadata)
                .build()
            exoPlayer.setMediaItem(mediaItem)
            if (currentLesson.lastPositionMs > 2_000L && !currentLesson.isCompleted) {
                exoPlayer.seekTo(currentLesson.lastPositionMs)
            }
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
            uiState.nextLessonMessageId?.let { nextId ->
                (tdLibManager as? TdLibManager)?.prefetchLessonStart(chatId, nextId, 0)
            }
        }
    }

    // Apply normal speed or temporary 2.0x long-press boost
    LaunchedEffect(uiState.playbackSpeed, isSpeedBoostActive) {
        val targetSpeed = if (isSpeedBoostActive) 2.0f else uiState.playbackSpeed
        exoPlayer.playbackParameters = PlaybackParameters(targetSpeed)
    }

    // Auto-clear double-tap feedback badge
    LaunchedEffect(seekFeedbackSeq) {
        if (seekFeedbackSide != null) {
            delay(650L)
            seekFeedbackSide = null
        }
    }

    // Manage background audio MediaSessionService & auto-PiP state
    LaunchedEffect(uiState.isBackgroundAudioEnabled, uiState.isPlaying) {
        onActivePlaybackChanged(uiState.isPlaying && !uiState.isBackgroundAudioEnabled)
        if (uiState.isBackgroundAudioEnabled) {
            ActiveMediaBridge.attachPlayer(exoPlayer)
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, PlaybackService::class.java)
                )
            }
        } else {
            runCatching {
                context.stopService(Intent(context, PlaybackService::class.java))
            }
            ActiveMediaBridge.detachPlayer(exoPlayer)
        }
    }

    // Pause automatically on ON_STOP when background audio and PiP are disabled
    DisposableEffect(lifecycleOwner, uiState.isBackgroundAudioEnabled, uiState.isInPipMode) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP &&
                !uiState.isBackgroundAudioEnabled &&
                !uiState.isInPipMode
            ) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    BackHandler(enabled = true) {
        if (uiState.isFullscreen) {
            onFullscreenChanged(false)
        } else {
            onNavigateBack()
        }
    }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                onActivePlaybackChanged(isPlaying && !uiState.isBackgroundAudioEnabled)
                if (!isPlaying) {
                    onPersistProgress(exoPlayer.currentPosition, exoPlayer.duration)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                onActivePlaybackChanged(false)
                val detail = error.cause?.localizedMessage ?: error.localizedMessage ?: "Falha ao reproduzir vídeo."
                onPlayerError("Erro no player (${error.errorCodeName}): $detail")
            }
        }
        exoPlayer.addListener(listener)
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        onDispose {
            onActivePlaybackChanged(false)
            val savedPosition = exoPlayer.currentPosition.coerceAtLeast(0L)
            val savedDuration = exoPlayer.duration.coerceAtLeast(0L)
            onPersistProgress(savedPosition, savedDuration)

            exoPlayer.removeListener(listener)
            exoPlayer.playWhenReady = false
            playerViewRef?.player = null
            ActiveMediaBridge.detachPlayer(exoPlayer)
            runCatching {
                context.stopService(Intent(context, PlaybackService::class.java))
            }

            Handler(Looper.getMainLooper()).post {
                runCatching {
                    exoPlayer.stop()
                    exoPlayer.release()
                }
            }

            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.let { act ->
                val controller = WindowCompat.getInsetsController(act.window, view)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(uiState.isFullscreen, uiState.isInPipMode) {
        val act = activity ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(act.window, view)
        if (uiState.isFullscreen && !uiState.isInPipMode) {
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(exoPlayer, lesson?.messageId) {
        var tickCount = 0
        while (true) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.takeIf { it > 0L }
                ?: ((lesson?.durationSeconds ?: 0L) * 1000L)
            val playing = exoPlayer.isPlaying
            onPlaybackSnapshot(pos, dur, playing)

            tickCount++
            if (tickCount % 40 == 0 && lesson != null && (playing || pos > 0L)) {
                onPersistProgress(pos, dur)
            }
            delay(250L)
        }
    }

    LaunchedEffect(controlsVisible, uiState.isPlaying, uiState.isTouchLocked) {
        if (controlsVisible && uiState.isPlaying && !uiState.isTouchLocked) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    val lessonFallbackDurationMs = ((lesson?.durationSeconds ?: 0L) * 1000L)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (uiState.isFullscreen || uiState.isInPipMode) Color.Black else palette.background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (uiState.isFullscreen || uiState.isInPipMode) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier.aspectRatio(16f / 9f)
                    }
                )
                .background(Color.Black)
                .onSizeChanged { playerBoxWidthPx = it.width }
                .pointerInput(uiState.isTouchLocked) {
                    // Non-consuming release detector so 2.0x boost stops the instant the finger lifts.
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (isSpeedBoostActive && event.changes.all { !it.pressed }) {
                                isSpeedBoostActive = false
                            }
                        }
                    }
                }
                .pointerInput(uiState.isTouchLocked, playerBoxWidthPx) {
                    detectTapGestures(
                        onTap = {
                            controlsVisible = !controlsVisible
                        },
                        onDoubleTap = { offset ->
                            if (uiState.isTouchLocked) return@detectTapGestures
                            val isLeftHalf = playerBoxWidthPx > 0 && offset.x < playerBoxWidthPx / 2f
                            if (isLeftHalf) {
                                exoPlayer.seekBack()
                                seekFeedbackSide = "LEFT"
                            } else {
                                exoPlayer.seekForward()
                                seekFeedbackSide = "RIGHT"
                            }
                            seekFeedbackSeq++
                        },
                        onLongPress = {
                            if (!uiState.isTouchLocked) {
                                isSpeedBoostActive = true
                            }
                        }
                    )
                }
        ) {
            PlayerVideoSurface(
                exoPlayer = exoPlayer,
                onViewAttached = { playerViewRef = it }
            )

            // Discreet 2.0x long-press boost indicator at top of video
            androidx.compose.animation.AnimatedVisibility(
                visible = isSpeedBoostActive && !uiState.isInPipMode,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(0.75.dp, palette.accent.copy(alpha = 0.7f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "2.0x",
                        style = MaterialTheme.typography.labelLarge
                            .copy(fontWeight = FontWeight.Bold)
                            .merge(TabularNumericStyle),
                        color = Color.White
                    )
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Double-tap seek feedback (-10s / +10s)
            androidx.compose.animation.AnimatedVisibility(
                visible = seekFeedbackSide == "LEFT" && !uiState.isInPipMode,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 28.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay10,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "-10s",
                        style = MaterialTheme.typography.labelLarge.merge(TabularNumericStyle),
                        color = Color.White
                    )
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = seekFeedbackSide == "RIGHT" && !uiState.isInPipMode,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 28.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "+10s",
                        style = MaterialTheme.typography.labelLarge.merge(TabularNumericStyle),
                        color = Color.White
                    )
                    Icon(
                        imageVector = Icons.Rounded.Forward10,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (uiState.isPreparingFallback) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        color = palette.accent,
                        modifier = Modifier.size(30.dp),
                        strokeWidth = 2.5.dp
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = uiState.fallbackStatusText.ifBlank { "Preparando arquivo de vídeo..." },
                        style = MaterialTheme.typography.bodyMedium.merge(TabularNumericStyle),
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { uiState.fallbackProgress.coerceIn(0f, 1f) },
                        color = palette.accent,
                        trackColor = Color.White.copy(alpha = 0.2f),
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .clip(CircleShape)
                    )
                }
            } else if (uiState.playerError != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.82f))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = palette.danger,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = uiState.playerError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    StudioPrimaryButton(
                        text = "Tentar novamente",
                        icon = Icons.Rounded.Refresh,
                        onClick = {
                            onRetryStream()
                            retryToken++
                        }
                    )
                }
            }

            if (!uiState.isInPipMode) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = controlsVisible && !isSpeedBoostActive,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (uiState.isTouchLocked) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp)
                        ) {
                            StudioSecondaryButton(
                                text = "Desbloquear toque",
                                icon = Icons.Rounded.LockOpen,
                                onClick = onToggleTouchLock,
                                modifier = Modifier.align(Alignment.TopEnd)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StudioIconButton(
                                    icon = Icons.Rounded.ArrowBackIosNew,
                                    contentDescription = "Voltar",
                                    onClick = {
                                        if (uiState.isFullscreen) onFullscreenChanged(false)
                                        else onNavigateBack()
                                    },
                                    size = 36.dp,
                                    iconSize = 16.dp,
                                    containerColor = Color.Black.copy(alpha = 0.55f),
                                    borderColor = Color.White.copy(alpha = 0.2f),
                                    tint = Color.White
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = lesson?.title.orEmpty(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                // Background Audio (Podcast mode) toggle
                                StudioIconButton(
                                    icon = Icons.Rounded.Headphones,
                                    contentDescription = "Segundo Plano / Áudio",
                                    onClick = onToggleBackgroundAudio,
                                    size = 36.dp,
                                    iconSize = 18.dp,
                                    containerColor = if (uiState.isBackgroundAudioEnabled) {
                                        palette.accent
                                    } else {
                                        Color.Black.copy(alpha = 0.55f)
                                    },
                                    borderColor = if (uiState.isBackgroundAudioEnabled) {
                                        palette.accent
                                    } else {
                                        Color.White.copy(alpha = 0.2f)
                                    },
                                    tint = if (uiState.isBackgroundAudioEnabled) palette.onAccent else Color.White
                                )
                                Spacer(Modifier.width(6.dp))
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                                    StudioIconButton(
                                        icon = Icons.Rounded.PictureInPictureAlt,
                                        contentDescription = "Picture in Picture",
                                        onClick = { enterPip(activity) },
                                        size = 36.dp,
                                        iconSize = 18.dp,
                                        containerColor = Color.Black.copy(alpha = 0.55f),
                                        borderColor = Color.White.copy(alpha = 0.2f),
                                        tint = Color.White
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                StudioIconButton(
                                    icon = Icons.Rounded.Lock,
                                    contentDescription = "Bloquear toque",
                                    onClick = onToggleTouchLock,
                                    size = 36.dp,
                                    iconSize = 18.dp,
                                    containerColor = Color.Black.copy(alpha = 0.55f),
                                    borderColor = Color.White.copy(alpha = 0.2f),
                                    tint = Color.White
                                )
                            }

                            if (!uiState.isPreparingFallback && uiState.playerError == null) {
                                Row(
                                    modifier = Modifier.align(Alignment.Center),
                                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StudioIconButton(
                                        icon = Icons.Rounded.Replay10,
                                        contentDescription = "Voltar 10 segundos",
                                        onClick = { exoPlayer.seekBack() },
                                        size = 46.dp,
                                        iconSize = 24.dp,
                                        containerColor = Color.Black.copy(alpha = 0.6f),
                                        borderColor = Color.White.copy(alpha = 0.25f),
                                        tint = Color.White
                                    )
                                    StudioIconButton(
                                        icon = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (uiState.isPlaying) "Pausar" else "Reproduzir",
                                        onClick = {
                                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                        },
                                        size = 58.dp,
                                        iconSize = 32.dp,
                                        containerColor = palette.accent,
                                        borderColor = palette.accent,
                                        tint = palette.onAccent
                                    )
                                    StudioIconButton(
                                        icon = Icons.Rounded.Forward10,
                                        contentDescription = "Avançar 10 segundos",
                                        onClick = { exoPlayer.seekForward() },
                                        size = 46.dp,
                                        iconSize = 24.dp,
                                        containerColor = Color.Black.copy(alpha = 0.6f),
                                        borderColor = Color.White.copy(alpha = 0.25f),
                                        tint = Color.White
                                    )
                                }
                            }

                            PlayerBottomTimeline(
                                playbackClockFlow = effectiveClockFlow,
                                fallbackDurationMs = lessonFallbackDurationMs,
                                speeds = speeds,
                                activeSpeed = uiState.playbackSpeed,
                                isFullscreen = uiState.isFullscreen,
                                onSeekTo = { targetMs -> exoPlayer.seekTo(targetMs) },
                                onSpeedChanged = onSpeedChanged,
                                onToggleFullscreen = { onFullscreenChanged(!uiState.isFullscreen) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomCenter)
                            )
                        }
                    }
                }
            }
        }

        if (!uiState.isFullscreen && !uiState.isInPipMode) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "lesson_actions", contentType = "lesson_actions") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = lesson?.title ?: "Carregando aula...",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = lesson?.moduleName.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textMuted
                                )
                            }

                            StudyTimerChip(playbackClockFlow = effectiveClockFlow)
                        }

                        if (uiState.isBackgroundAudioEnabled) {
                            StudioCard(
                                containerColor = palette.accent.copy(alpha = 0.12f),
                                borderColor = palette.accent.copy(alpha = 0.4f),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Headphones,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Modo Áudio ativo: reprodução continua em segundo plano.",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = palette.textPrimary
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val completed = lesson?.isCompleted == true
                            StudioSecondaryButton(
                                text = if (completed) "Aula Concluída" else "Concluir Aula",
                                icon = Icons.Rounded.CheckCircle,
                                tint = if (completed) palette.accent else palette.textPrimary,
                                onClick = { onMarkCompleted(!completed) },
                                modifier = Modifier.weight(1f)
                            )
                            StudioPrimaryButton(
                                text = "Próxima Aula",
                                icon = Icons.Rounded.SkipNext,
                                enabled = uiState.nextLessonMessageId != null,
                                onClick = {
                                    uiState.nextLessonMessageId?.let(onNextLesson)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item(key = "notes_input", contentType = "notes_input") {
                    QuickNoteInputCard(
                        playbackClockFlow = effectiveClockFlow,
                        noteInput = noteInput,
                        onNoteInputChanged = { noteInput = it },
                        onSaveNote = {
                            val stamp = exoPlayer.currentPosition.coerceAtLeast(0L)
                            onAddNote(stamp, noteInput)
                            noteInput = ""
                        }
                    )
                }

                items(
                    items = uiState.notes,
                    key = { it.id },
                    contentType = { "lesson_note" }
                ) { note ->
                    StudioCard(
                        onClick = { exoPlayer.seekTo(note.timestampMs) },
                        contentPadding = PaddingValues(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.accent.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = note.timestampLabel,
                                    style = MaterialTheme.typography.labelMedium
                                        .copy(fontWeight = FontWeight.Bold)
                                        .merge(TabularNumericStyle),
                                    color = palette.accent
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = note.content,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            StudioIconButton(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = "Excluir nota",
                                onClick = { onDeleteNote(note.id) },
                                size = 30.dp,
                                iconSize = 15.dp,
                                tint = palette.textMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerVideoSurface(
    exoPlayer: ExoPlayer,
    onViewAttached: (PlayerView) -> Unit
) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                player = exoPlayer
                onViewAttached(this)
            }
        },
        update = { playerView ->
            onViewAttached(playerView)
            if (playerView.player !== exoPlayer) {
                playerView.player = exoPlayer
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun PlayerBottomTimeline(
    playbackClockFlow: StateFlow<PlaybackClockState>,
    fallbackDurationMs: Long,
    speeds: List<Float>,
    activeSpeed: Float,
    isFullscreen: Boolean,
    onSeekTo: (Long) -> Unit,
    onSpeedChanged: (Float) -> Unit,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = TeleStudyTheme.palette
    val clock by playbackClockFlow.collectAsStateWithLifecycle()
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val effectiveDurationMs = clock.durationMs.takeIf { it > 0L } ?: fallbackDurationMs
    val currentFraction = if (isScrubbing) {
        scrubFraction
    } else if (effectiveDurationMs > 0L) {
        (clock.currentPositionMs.toFloat() / effectiveDurationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val displayMs = if (isScrubbing) {
        (scrubFraction * effectiveDurationMs).toLong()
    } else {
        clock.currentPositionMs
    }

    Column(modifier = modifier) {
        Slider(
            value = currentFraction,
            onValueChange = { fraction ->
                isScrubbing = true
                scrubFraction = fraction
            },
            onValueChangeFinished = {
                val targetMs = (scrubFraction * effectiveDurationMs).toLong()
                onSeekTo(targetMs)
                isScrubbing = false
            },
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
            ),
            modifier = Modifier.height(28.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${TimeFormatters.formatTimestampMs(displayMs)} / ${TimeFormatters.formatTimestampMs(effectiveDurationMs)}",
                style = MaterialTheme.typography.labelMedium.merge(TabularNumericStyle),
                color = Color.White
            )

            Spacer(Modifier.width(10.dp))

            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(speeds, key = { it }) { speed ->
                    val active = activeSpeed == speed
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (active) palette.accent
                                else Color.Black.copy(alpha = 0.5f)
                            )
                            .bounceClick { onSpeedChanged(speed) }
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "${speed}x",
                            style = MaterialTheme.typography.labelSmall
                                .copy(fontWeight = FontWeight.SemiBold)
                                .merge(TabularNumericStyle),
                            color = if (active) palette.onAccent else Color.White
                        )
                    }
                }
            }

            Spacer(Modifier.width(8.dp))

            StudioIconButton(
                icon = if (isFullscreen) {
                    Icons.Rounded.FullscreenExit
                } else {
                    Icons.Rounded.Fullscreen
                },
                contentDescription = "Tela cheia",
                onClick = onToggleFullscreen,
                size = 34.dp,
                iconSize = 20.dp,
                containerColor = Color.Black.copy(alpha = 0.55f),
                borderColor = Color.White.copy(alpha = 0.2f),
                tint = Color.White
            )
        }
    }
}

@Composable
private fun StudyTimerChip(
    playbackClockFlow: StateFlow<PlaybackClockState>
) {
    val palette = TeleStudyTheme.palette
    val clock by playbackClockFlow.collectAsStateWithLifecycle()

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(palette.surfaceCard)
            .border(TeleStudyTheme.metrics.hairlineBorder, palette.border, CircleShape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Timer,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = TimeFormatters.formatTimerClock(clock.studyTimerSeconds),
            style = MaterialTheme.typography.labelLarge.merge(TabularNumericStyle),
            color = palette.textPrimary
        )
    }
}

@Composable
private fun QuickNoteInputCard(
    playbackClockFlow: StateFlow<PlaybackClockState>,
    noteInput: String,
    onNoteInputChanged: (String) -> Unit,
    onSaveNote: () -> Unit
) {
    val palette = TeleStudyTheme.palette
    val clock by playbackClockFlow.collectAsStateWithLifecycle()
    val currentStamp = TimeFormatters.formatTimestampMs(clock.currentPositionMs)

    StudioCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Anotações Rápidas",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            OutlinedTextField(
                value = noteInput,
                onValueChange = onNoteInputChanged,
                label = { Text("Adicionar nota em $currentStamp") },
                modifier = Modifier.fillMaxWidth()
            )
            StudioPrimaryButton(
                text = "Salvar nota em $currentStamp",
                icon = Icons.Rounded.Add,
                enabled = noteInput.isNotBlank(),
                onClick = onSaveNote,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun enterPip(activity: Activity) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .build()
        activity.enterPictureInPictureMode(params)
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
