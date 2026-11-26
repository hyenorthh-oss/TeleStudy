package com.telestudy.app.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.data.telegram.ImportProgressState
import com.telestudy.app.data.telegram.TdLibManager
import com.telestudy.app.data.telegram.TelegramChatSummary
import com.telestudy.app.ui.model.CoursesUiState
import com.telestudy.app.ui.util.StreakCalculator
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CoursesViewModel(
    private val repository: StudyRepository,
    private val tdLibManager: TdLibManager
) : ViewModel() {

    private val availableChats = MutableStateFlow<List<TelegramChatSummary>>(emptyList())
    private val isLoadingChats = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            repository.refreshDailyCourseCountersIfNeeded()
        }
    }

    private val authCombinedFlow = combine(
        tdLibManager.authState,
        tdLibManager.authError,
        availableChats,
        isLoadingChats,
        tdLibManager.importProgress
    ) { auth, error, chats, loading, importProg ->
        AuthAndPickerBundle(auth, error, chats, loading, importProg)
    }

    val uiState: StateFlow<CoursesUiState> = combine(
        repository.observeCourses(),
        repository.observeStudyLogs(),
        authCombinedFlow
    ) { courses, logs, picker ->
        val courseModels = courses.map { it.toUiModel() }.toImmutableList()
        val streak = StreakCalculator.calculate(logs).currentStreakDays
        CoursesUiState(
            courses = courseModels,
            streakDays = streak,
            authState = picker.authState,
            authError = picker.authError,
            availableChats = picker.chats.toImmutableList(),
            isLoadingChats = picker.isLoading,
            importProgress = picker.importProgress
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = CoursesUiState()
        )

    fun searchChats(query: String = "") {
        viewModelScope.launch {
            isLoadingChats.value = true
            availableChats.value = tdLibManager.loadChannelsAndGroups(query)
            isLoadingChats.value = false
        }
    }

    fun importCourse(chat: TelegramChatSummary, onImported: () -> Unit) {
        viewModelScope.launch {
            val result = tdLibManager.importCourseFromChat(chat)
            if (result.isSuccess) {
                onImported()
            }
        }
    }

    fun updateCourseCustomization(
        chatId: Long,
        newTitle: String,
        pickedCoverUri: Uri?,
        keepExistingCover: Boolean
    ) {
        viewModelScope.launch {
            repository.updateCourseCustomization(chatId, newTitle, pickedCoverUri, keepExistingCover)
        }
    }

    fun updateDailyGoal(chatId: Long, goalMinutes: Int) {
        viewModelScope.launch {
            repository.updateCourseDailyGoal(chatId, goalMinutes)
        }
    }

    fun deleteCourse(chatId: Long) {
        viewModelScope.launch {
            repository.deleteCourse(chatId)
        }
    }

    fun submitApiParameters(apiId: Int, apiHash: String) {
        viewModelScope.launch { tdLibManager.submitApiParameters(apiId, apiHash) }
    }

    fun submitPhone(phone: String) {
        viewModelScope.launch { tdLibManager.submitPhoneNumber(phone) }
    }

    fun submitCode(code: String) {
        viewModelScope.launch { tdLibManager.submitAuthCode(code) }
    }

    fun submitPassword(password: String) {
        viewModelScope.launch { tdLibManager.submitPassword(password) }
    }

    private data class AuthAndPickerBundle(
        val authState: com.telestudy.app.data.telegram.TdAuthState,
        val authError: String?,
        val chats: List<TelegramChatSummary>,
        val isLoading: Boolean,
        val importProgress: ImportProgressState
    )

    class Factory(
        private val repository: StudyRepository,
        private val tdLibManager: TdLibManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CoursesViewModel(repository, tdLibManager) as T
        }
    }
}
