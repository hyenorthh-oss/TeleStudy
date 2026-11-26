package com.telestudy.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.ui.model.LessonNoteUiModel
import com.telestudy.app.ui.model.PlayerUiState
import com.telestudy.app.ui.util.TimeFormatters
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LessonPlayerViewModel(
    private val chatId: Long,
    private val lessonMessageId: Long,
    private val repository: StudyRepository
) : ViewModel() {

    private data class PlayerRuntimeState(
        val playbackSpeed: Float = 1.0f,
        val isFullscreen: Boolean = false,
        val isTouchLocked: Boolean = false,
        val isInPipMode: Boolean = false,
        val studyTimerSeconds: Long = 0L,
        val currentPositionMs: Long = 0L,
        val durationMs: Long = 0L,
        val isPlaying: Boolean = false
    )

    private val runtime = MutableStateFlow(PlayerRuntimeState())
    private var studyTickerJob: Job? = null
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
            isPlaying = state.isPlaying
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = PlayerUiState()
        )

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
        viewModelScope.launch {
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
        viewModelScope.launch {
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

    fun setPipMode(inPip: Boolean) {
        runtime.update { it.copy(isInPipMode = inPip) }
    }

    fun addNote(timestampMs: Long, content: String) {
        viewModelScope.launch {
            repository.addLessonNote(lessonMessageId, timestampMs, content)
        }
    }

    fun deleteNote(noteId: Long) {
        viewModelScope.launch {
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
        studyTickerJob?.cancel()
        val snap = runtime.value
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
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
        private val repository: StudyRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LessonPlayerViewModel(chatId, lessonMessageId, repository) as T
        }
    }
}
