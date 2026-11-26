package com.telestudy.app.ui.viewmodel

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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
        val studyTimerSeconds: Long = 0L,
        val currentPositionMs: Long = 0L,
        val durationMs: Long = 0L,
        val isPlaying: Boolean = false,
        val isBackgroundAudioEnabled: Boolean = false,
        val fallbackLocalPath: String? = null,
        val isPreparingFallback: Boolean = false,
        val fallbackProgress: Float = 0f,
        val fallbackStatusText: String = "",
        val playerError: String? = null
    )

    private val runtime = MutableStateFlow(PlayerRuntimeState())
    private var studyTickerJob: Job? = null
    private var fallbackDownloadJob: Job? = null
    private var unpersistedStudySeconds = 0

    val uiState: StateFlow<PlayerUiState> = combine(
        repository.observeLesson(lessonMessageId),
        repository.observeLessonsForCourse(chatId),
        repository.observeNotesForLesson(lessonMessageId),
        runtime
    ) { currentLesson, courseLessons, notes, state ->
        val currentIdx = courseLessons.indexOfFirst { it.messageId == lessonMessageId }
        val nextId = if (currentIdx >= 0 && currentIdx + 1 < courseLessons.size) {
            courseLessons[currentIdx + 1].messageId
        } else {
            null
        }
        val noteModels = notes.map {
            LessonNoteUiModel(
                id = it.id,
                timestampMs = it.timestampMs,
                timestampLabel = TimeFormatters.formatTimestampMs(it.timestampMs),
                content = it.content
            )
        }.toImmutableList()

        PlayerUiState(
            lesson = currentLesson?.toUiModel(),
            nextLessonMessageId = nextId,
            notes = noteModels,
            playbackSpeed = state.playbackSpeed,
            isFullscreen = state.isFullscreen,
            isTouchLocked = state.isTouchLocked,
            isInPipMode = state.isInPipMode,
            studyTimerSeconds = state.studyTimerSeconds,
            currentPositionMs = state.currentPositionMs,
            durationMs = state.durationMs,
            isPlaying = state.isPlaying,
            isBackgroundAudioEnabled = state.isBackgroundAudioEnabled,
            fallbackLocalPath = state.fallbackLocalPath,
            isPreparingFallback = state.isPreparingFallback,
            fallbackProgress = state.fallbackProgress,
            fallbackStatusText = state.fallbackStatusText,
            playerError = state.playerError
        )
    }
        .flowOn(Dispatchers.Default)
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
        runtime.update {
            it.copy(
                currentPositionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L),
                isPlaying = isPlaying
            )
        }
        if (isPlaying && studyTickerJob?.isActive != true) {
            startStudyTicker()
        } else if (!isPlaying && studyTickerJob?.isActive == true) {
            studyTickerJob?.cancel()
        }
    }

    fun persistProgress(positionMs: Long, durationMs: Long) {
        CoroutineScope(Dispatchers.IO).launch {
            repository.saveLessonProgress(
                messageId = lessonMessageId,
                positionMs = positionMs,
                durationMs = durationMs,
                forceComplete = null
            )
        }
    }

    fun markCompleted(completed: Boolean) {
        val pos = runtime.value.currentPositionMs
        val dur = runtime.value.durationMs
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveLessonProgress(
                messageId = lessonMessageId,
                positionMs = pos,
                durationMs = dur,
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
                runtime.update { it.copy(studyTimerSeconds = it.studyTimerSeconds + 1L) }
                unpersistedStudySeconds++
                if (unpersistedStudySeconds >= 60) {
                    val mins = unpersistedStudySeconds / 60
                    unpersistedStudySeconds %= 60
                    repository.recordStudiedMinutes(mins, chatId)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        fallbackDownloadJob?.cancel()
        studyTickerJob?.cancel()
        val snap = runtime.value
        CoroutineScope(Dispatchers.IO).launch {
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
