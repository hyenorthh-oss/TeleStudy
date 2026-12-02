package com.telestudy.app.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.data.telegram.TdLibManager
import com.telestudy.app.data.telegram.VideoStreamPreparation
import com.telestudy.app.ui.model.LessonNoteUiModel
import com.telestudy.app.ui.model.PlayerUiState
import com.telestudy.app.ui.util.TimeFormatters
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

@Immutable
data class PlaybackClockState(
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val studyTimerSeconds: Long = 0L
)

class LessonPlayerViewModel(
    private val chatId: Long,
    private val lessonMessageId: Long,
    private val repository: StudyRepository,
    private val tdLibManager: TdLibManager? = null
) : ViewModel() {

    private data class PlayerRuntimeState(
        val playbackSpeed: Float = 1.0f,
        val isFullscreen: Boolean = false,
        val isTouchLocked: Boolean = false,
        val isInPipMode: Boolean = false,
        val isPlaying: Boolean = false,
        val isBackgroundAudioEnabled: Boolean = false,
        val fallbackLocalPath: String? = null,
        val isPreparingFallback: Boolean = false,
        val fallbackProgress: Float = 0f,
        val fallbackStatusText: String = "",
        val playerError: String? = null
    )

    private val runtime = MutableStateFlow(PlayerRuntimeState())
    private val _clockState = MutableStateFlow(PlaybackClockState())
    val clockState: StateFlow<PlaybackClockState> = _clockState.asStateFlow()

    private var studyTickerJob: Job? = null
    private var fallbackDownloadJob: Job? = null
    private var unpersistedStudySeconds = 0
    @Volatile
    private var lastPersistedPositionMs = -1L
    @Volatile
    private var prefetchedNextLessonId: Long? = null

    private data class BaseLessonSnapshot(
        val lesson: com.telestudy.app.ui.model.LessonUiModel? = null,
        val nextLessonMessageId: Long? = null,
        val notes: kotlinx.collections.immutable.ImmutableList<LessonNoteUiModel> =
            kotlinx.collections.immutable.persistentListOf()
    )

    private val baseLessonDataFlow = combine(
        repository.observeLesson(lessonMessageId),
        repository.observeLessonsForCourse(chatId),
        repository.observeNotesForLesson(lessonMessageId)
    ) { currentLesson, courseLessons, notes ->
        val currentIdx = courseLessons.indexOfFirst { it.messageId == lessonMessageId }
        val nextLesson = if (currentIdx >= 0 && currentIdx + 1 < courseLessons.size) {
            courseLessons[currentIdx + 1]
        } else {
            null
        }
        val nextId = nextLesson?.messageId
        if (nextLesson != null && nextLesson.fileId != 0 && prefetchedNextLessonId != nextLesson.messageId) {
            prefetchedNextLessonId = nextLesson.messageId
            tdLibManager?.prefetchLessonHeader(chatId, nextLesson.messageId, nextLesson.fileId)
        }
        val noteModels = notes.map {
            LessonNoteUiModel(
                id = it.id,
                timestampMs = it.timestampMs,
                timestampLabel = TimeFormatters.formatTimestampMs(it.timestampMs),
                content = it.content
            )
        }.toImmutableList()

        BaseLessonSnapshot(
            lesson = currentLesson?.toUiModel(),
            nextLessonMessageId = nextId,
            notes = noteModels
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<PlayerUiState> = combine(
        baseLessonDataFlow,
        runtime
    ) { base, state ->
        val clockSnap = _clockState.value
        PlayerUiState(
            lesson = base.lesson,
            nextLessonMessageId = base.nextLessonMessageId,
            notes = base.notes,
            playbackSpeed = state.playbackSpeed,
            isFullscreen = state.isFullscreen,
            isTouchLocked = state.isTouchLocked,
            isInPipMode = state.isInPipMode,
            studyTimerSeconds = clockSnap.studyTimerSeconds,
            currentPositionMs = clockSnap.currentPositionMs,
            durationMs = clockSnap.durationMs,
            isPlaying = state.isPlaying,
            isBackgroundAudioEnabled = state.isBackgroundAudioEnabled,
            fallbackLocalPath = state.fallbackLocalPath,
            isPreparingFallback = state.isPreparingFallback,
            fallbackProgress = state.fallbackProgress,
            fallbackStatusText = state.fallbackStatusText,
            playerError = state.playerError
        )
    }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = PlayerUiState()
        )

    fun onPlaybackError(errorMessage: String) {
        val current = runtime.value
        if (current.fallbackLocalPath == null && !current.isPreparingFallback && tdLibManager != null) {
            startFullDownloadFallback()
        } else {
            runtime.update {
                it.copy(
                    isPreparingFallback = false,
                    playerError = errorMessage
                )
            }
        }
    }

    fun retryPlayback() {
        fallbackDownloadJob?.cancel()
        runtime.update {
            it.copy(
                fallbackLocalPath = null,
                isPreparingFallback = false,
                fallbackProgress = 0f,
                fallbackStatusText = "",
                playerError = null
            )
        }
    }

    private fun startFullDownloadFallback() {
        val manager = tdLibManager ?: return
        fallbackDownloadJob?.cancel()
        fallbackDownloadJob = viewModelScope.launch(Dispatchers.IO) {
            runtime.update {
                it.copy(
                    isPreparingFallback = true,
                    fallbackProgress = 0f,
                    fallbackStatusText = "Preparando arquivo de vídeo... 0%",
                    playerError = null
                )
            }
            val lesson = repository.observeLesson(lessonMessageId).filterNotNull().first()
            manager.downloadFullFileForFallback(
                chatId = chatId,
                messageId = lessonMessageId,
                fallbackFileId = lesson.fileId
            ).collect { prep ->
                when (prep) {
                    is VideoStreamPreparation.Buffering -> {
                        val frac = if (prep.targetBytes > 0L) {
                            (prep.downloadedBytes.toFloat() / prep.targetBytes.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        runtime.update {
                            it.copy(
                                isPreparingFallback = true,
                                fallbackProgress = frac,
                                fallbackStatusText = prep.statusMessage,
                                playerError = null
                            )
                        }
                    }

                    is VideoStreamPreparation.Ready -> {
                        runtime.update {
                            it.copy(
                                isPreparingFallback = false,
                                fallbackProgress = 1f,
                                fallbackLocalPath = prep.localPath,
                                playerError = null
                            )
                        }
                    }

                    is VideoStreamPreparation.Failed -> {
                        runtime.update {
                            it.copy(
                                isPreparingFallback = false,
                                playerError = prep.message
                            )
                        }
                    }
                }
            }
        }
    }

    fun onPlaybackSnapshot(positionMs: Long, durationMs: Long, isPlaying: Boolean) {
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)
        val prevClock = _clockState.value
        if (prevClock.currentPositionMs != safePos || prevClock.durationMs != safeDur) {
            _clockState.update {
                it.copy(
                    currentPositionMs = safePos,
                    durationMs = safeDur
                )
            }
        }
        if (runtime.value.isPlaying != isPlaying) {
            runtime.update { it.copy(isPlaying = isPlaying) }
        }
        if (isPlaying && studyTickerJob?.isActive != true) {
            startStudyTicker()
        } else if (!isPlaying && studyTickerJob?.isActive == true) {
            studyTickerJob?.cancel()
        }
    }

    fun persistProgress(positionMs: Long, durationMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        if (lastPersistedPositionMs >= 0L && abs(safePos - lastPersistedPositionMs) < 1_000L) {
            return
        }
        lastPersistedPositionMs = safePos
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveLessonProgress(
                messageId = lessonMessageId,
                positionMs = safePos,
                durationMs = durationMs,
                forceComplete = null
            )
        }
    }

    fun markCompleted(completed: Boolean) {
        val snap = _clockState.value
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveLessonProgress(
                messageId = lessonMessageId,
                positionMs = snap.currentPositionMs,
                durationMs = snap.durationMs,
                forceComplete = completed
            )
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        runtime.update { it.copy(playbackSpeed = speed) }
    }

    fun setFullscreen(fullscreen: Boolean) {
        runtime.update { it.copy(isFullscreen = fullscreen) }
    }

    fun toggleTouchLock() {
        runtime.update { it.copy(isTouchLocked = !it.isTouchLocked) }
    }

    fun toggleBackgroundAudio() {
        runtime.update { it.copy(isBackgroundAudioEnabled = !it.isBackgroundAudioEnabled) }
    }

    fun setPipMode(inPip: Boolean) {
        runtime.update { it.copy(isInPipMode = inPip) }
    }

    fun addNote(timestampMs: Long, content: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.addLessonNote(lessonMessageId, timestampMs, content)
        }
    }

    fun deleteNote(noteId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteLessonNote(noteId)
        }
    }

    private fun startStudyTicker() {
        studyTickerJob?.cancel()
        studyTickerJob = viewModelScope.launch(Dispatchers.Default) {
            while (runtime.value.isPlaying) {
                delay(1_000L)
                if (!runtime.value.isPlaying) break
                _clockState.update { it.copy(studyTimerSeconds = it.studyTimerSeconds + 1L) }
                unpersistedStudySeconds++
                if (unpersistedStudySeconds >= 60) {
                    val mins = unpersistedStudySeconds / 60
                    unpersistedStudySeconds %= 60
                    repository.recordStudiedMinutes(mins, chatId)
                }
            }
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    public override fun onCleared() {
        super.onCleared()
        fallbackDownloadJob?.cancel()
        studyTickerJob?.cancel()
        val snap = _clockState.value
        GlobalScope.launch(Dispatchers.IO) {
            repository.saveLessonProgress(
                messageId = lessonMessageId,
                positionMs = snap.currentPositionMs,
                durationMs = snap.durationMs,
                forceComplete = null
            )
        }
    }

    class Factory(
        private val chatId: Long,
        private val lessonMessageId: Long,
        private val repository: StudyRepository,
        private val tdLibManager: TdLibManager? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LessonPlayerViewModel(chatId, lessonMessageId, repository, tdLibManager) as T
        }
    }
}
