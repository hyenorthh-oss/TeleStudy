package com.telestudy.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.telestudy.app.data.local.entity.CourseEntity
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.data.telegram.TdLibManager
import com.telestudy.app.ui.model.CourseDetailUiState
import com.telestudy.app.ui.model.ModuleGroupUiModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CourseDetailViewModel(
    private val chatId: Long,
    private val repository: StudyRepository,
    private val tdLibManager: TdLibManager? = null
) : ViewModel() {

    private val emptyModules = MutableStateFlow<List<String>>(emptyList())
    private val moduleExpansionOverrides = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    val uiState: StateFlow<CourseDetailUiState> = combine(
        repository.observeCourse(chatId),
        repository.observeLessonsForCourse(chatId),
        emptyModules,
        moduleExpansionOverrides
    ) { course, lessons, customModules, overrides ->
        withContext(Dispatchers.IO) {
            val lessonModels = lessons.map { it.toUiModel() }
            val groupedMap = lessonModels.groupBy { it.moduleName }

            val activeModuleName = lessonModels
                .firstOrNull { !it.isCompleted && it.lastPositionMs > 0L }
                ?.moduleName
                ?: lessonModels.firstOrNull { !it.isCompleted }?.moduleName

            val orderedModuleNames = LinkedHashSet<String>().apply {
                groupedMap.keys.forEach { add(it) }
                customModules.forEach { add(it) }
            }

            val moduleGroups = orderedModuleNames.map { moduleName ->
                val groupLessons = groupedMap[moduleName].orEmpty()
                val completed = groupLessons.count { it.isCompleted }
                val total = groupLessons.size
                val progress = if (total > 0) completed.toFloat() / total.toFloat() else 0f
                val isExpanded = overrides[moduleName] ?: (moduleName == activeModuleName)
                ModuleGroupUiModel(
                    moduleName = moduleName,
                    lessons = groupLessons.toImmutableList(),
                    completedCount = completed,
                    totalCount = total,
                    progressFraction = progress,
                    isExpanded = isExpanded
                )
            }.toImmutableList()

            CourseDetailUiState(
                course = course?.toUiModel(),
                viewMode = course?.viewMode ?: CourseEntity.VIEW_MODE_MODULES,
                modules = moduleGroups,
                linearLessons = lessonModels.toImmutableList(),
                customEmptyModules = orderedModuleNames.toImmutableList()
            )
        }
    }
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = CourseDetailUiState()
        )

    fun toggleModuleExpanded(moduleName: String, currentlyExpanded: Boolean) {
        moduleExpansionOverrides.update { current ->
            current + (moduleName to !currentlyExpanded)
        }
    }

    fun requestThumbnail(thumbnailFileId: Int) {
        if (thumbnailFileId != 0) {
            tdLibManager?.requestThumbnail(thumbnailFileId)
        }
    }

    fun setViewMode(mode: String) {
        viewModelScope.launch {
            repository.updateCourseViewMode(chatId, mode)
        }
    }

    fun createModule(moduleName: String) {
        val clean = moduleName.trim()
        if (clean.isEmpty()) return
        emptyModules.update { current ->
            if (current.contains(clean)) current else current + clean
        }
        moduleExpansionOverrides.update { current -> current + (clean to true) }
    }

    fun renameModule(oldName: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty() || clean == oldName) return
        emptyModules.update { list ->
            list.map { if (it == oldName) clean else it }
        }
        moduleExpansionOverrides.update { map ->
            val wasExpanded = map[oldName]
            if (wasExpanded != null) (map - oldName) + (clean to wasExpanded) else map
        }
        viewModelScope.launch {
            repository.renameModule(chatId, oldName, clean)
        }
    }

    fun moveLessonToModule(messageId: Long, targetModuleName: String) {
        viewModelScope.launch {
            repository.moveLessonToModule(messageId, targetModuleName)
        }
    }

    class Factory(
        private val chatId: Long,
        private val repository: StudyRepository,
        private val tdLibManager: TdLibManager? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CourseDetailViewModel(chatId, repository, tdLibManager) as T
        }
    }
}
