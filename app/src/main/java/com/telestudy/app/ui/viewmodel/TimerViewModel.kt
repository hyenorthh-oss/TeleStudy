package com.telestudy.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.ui.model.SubjectUiModel
import com.telestudy.app.ui.model.TimerMode
import com.telestudy.app.ui.model.TimerUiState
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

class TimerViewModel(
    private val repository: StudyRepository
) : ViewModel() {

    private data class TimerRuntime(
        val mode: TimerMode = TimerMode.POMODORO,
        val isRunning: Boolean = false,
        val elapsedSeconds: Long = 0L,
        val pomodoroTargetMinutes: Int = 25,
        val remainingSeconds: Long = 25 * 60L,
        val linkedCourseChatId: Long? = null,
        val linkedLabel: String = "Estudo livre"
    )

    private val runtime = MutableStateFlow(TimerRuntime())
    private var tickerJob: Job? = null

    val uiState: StateFlow<TimerUiState> = combine(
        runtime,
        repository.observeCourses(),
        repository.observeSubjects()
    ) { state, courses, subjects ->
        TimerUiState(
            mode = state.mode,
            isRunning = state.isRunning,
            elapsedSeconds = state.elapsedSeconds,
            pomodoroTargetMinutes = state.pomodoroTargetMinutes,
            remainingSeconds = state.remainingSeconds,
            linkedCourseChatId = state.linkedCourseChatId,
            linkedLabel = state.linkedLabel,
            courses = courses.map { it.toUiModel() }.toImmutableList(),
            subjects = subjects.map {
                SubjectUiModel(
                    id = it.id,
                    name = it.name,
                    shortName = it.shortName,
                    colorHex = it.colorHex,
                    linkedCourseChatId = it.linkedCourseChatId
                )
            }.toImmutableList()
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = TimerUiState()
        )

    fun setMode(mode: TimerMode) {
        if (runtime.value.isRunning) return
        runtime.update {
            it.copy(
                mode = mode,
                elapsedSeconds = 0L,
                remainingSeconds = it.pomodoroTargetMinutes * 60L
            )
        }
    }

    fun setPomodoroMinutes(minutes: Int) {
        if (runtime.value.isRunning) return
        val safe = minutes.coerceIn(5, 120)
        runtime.update {
            it.copy(
                pomodoroTargetMinutes = safe,
                remainingSeconds = safe * 60L,
                elapsedSeconds = 0L
            )
        }
    }

    fun linkToTarget(label: String, courseChatId: Long?) {
        runtime.update {
            it.copy(linkedLabel = label, linkedCourseChatId = courseChatId)
        }
    }

    fun startFocusSession(label: String, targetMinutes: Int, courseChatId: Long?) {
        tickerJob?.cancel()
        val safeMinutes = targetMinutes.coerceIn(5, 120)
        runtime.value = TimerRuntime(
            mode = TimerMode.POMODORO,
            isRunning = true,
            elapsedSeconds = 0L,
            pomodoroTargetMinutes = safeMinutes,
            remainingSeconds = safeMinutes * 60L,
            linkedCourseChatId = courseChatId,
            linkedLabel = label
        )
        startTicker()
    }

    fun toggleRunPause() {
        if (runtime.value.isRunning) {
            pause()
        } else {
            runtime.update { it.copy(isRunning = true) }
            startTicker()
        }
    }

    private fun pause() {
        tickerJob?.cancel()
        runtime.update { it.copy(isRunning = false) }
    }

    fun finishAndSave() {
        tickerJob?.cancel()
        val snapshot = runtime.value
        val minutes = (snapshot.elapsedSeconds / 60L).toInt()
        if (minutes > 0) {
            viewModelScope.launch {
                repository.recordStudiedMinutes(minutes, snapshot.linkedCourseChatId)
            }
        }
        runtime.update {
            it.copy(
                isRunning = false,
                elapsedSeconds = 0L,
                remainingSeconds = it.pomodoroTargetMinutes * 60L
            )
        }
    }

    fun reset() {
        tickerJob?.cancel()
        runtime.update {
            it.copy(
                isRunning = false,
                elapsedSeconds = 0L,
                remainingSeconds = it.pomodoroTargetMinutes * 60L
            )
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch(Dispatchers.Default) {
            while (true) {
                delay(1_000L)
                val current = runtime.value
                if (!current.isRunning) break

                if (current.mode == TimerMode.PROGRESSIVE) {
                    runtime.update { it.copy(elapsedSeconds = it.elapsedSeconds + 1L) }
                } else {
                    val nextRemaining = (current.remainingSeconds - 1L).coerceAtLeast(0L)
                    val nextElapsed = current.elapsedSeconds + 1L
                    if (nextRemaining == 0L) {
                        val minutesToSave = (nextElapsed / 60L).toInt().coerceAtLeast(1)
                        repository.recordStudiedMinutes(minutesToSave, current.linkedCourseChatId)
                        runtime.update {
                            it.copy(
                                isRunning = false,
                                elapsedSeconds = 0L,
                                remainingSeconds = it.pomodoroTargetMinutes * 60L
                            )
                        }
                        break
                    } else {
                        runtime.update {
                            it.copy(
                                elapsedSeconds = nextElapsed,
                                remainingSeconds = nextRemaining
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        tickerJob?.cancel()
    }

    class Factory(private val repository: StudyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TimerViewModel(repository) as T
        }
    }
}
