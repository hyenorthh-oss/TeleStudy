package com.telestudy.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.telestudy.app.data.local.entity.CourseEntity
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.data.telegram.OfflineDownloadManager
import com.telestudy.app.data.telegram.OfflineDownloadRequest
import com.telestudy.app.data.telegram.OfflineStatus
import com.telestudy.app.data.telegram.TdLibManager
import com.telestudy.app.ui.model.CourseDetailUiState
import com.telestudy.app.ui.model.LessonUiModel
import com.telestudy.app.ui.model.ModuleGroupUiModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CourseDetailViewModel(
    private val chatId: Long,
    private val repository: StudyRepository,
    private val tdLibManager: TdLibManager? = null,
    private val offlineDownloadManager: OfflineDownloadManager? = null
) : ViewModel() {

    private val emptyModules = MutableStateFlow<List<String>>(emptyList())
    private val moduleExpansionOverrides = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val searchQuery = MutableStateFlow("")

    private val offlineStatesFlow = offlineDownloadManager?.states ?: flowOf(emptyMap())

    private val courseControlsFlow = combine(
        emptyModules,
        moduleExpansionOverrides,
        searchQuery,
        offlineStatesFlow
    ) { custom, overrides, query, offlineStates ->
        CourseControlsBundle(custom, overrides, query, offlineStates)
    }

    val uiState: StateFlow<CourseDetailUiState> = combine(
        repository.observeCourse(chatId),
        repository.observeLessonsForCourse(chatId),
        repository.observeNotesForCourse(chatId),
        courseControlsFlow
    ) { course, lessons, notes, controls ->
        withContext(Dispatchers.Default) {
            val notesByLesson = notes.groupBy { it.lessonMessageId }
                .mapValues { (_, list) -> list.joinToString(" ") { it.content } }

            val lessonModels = lessons.map { entity ->
                val offline = controls.offlineStates[entity.messageId]
                entity.toUiModel().copy(
                    offlineStatus = offline?.status ?: OfflineStatus.NONE,
                    offlineProgress = offline?.progress ?: 0f,
                    notesSearchText = notesByLesson[entity.messageId].orEmpty()
                )
            }

            val trimmedQuery = controls.query.trim()
            val filteredLessons = if (trimmedQuery.isEmpty()) {
                lessonModels
            } else {
                lessonModels.filter { lesson ->
                    lesson.title.contains(trimmedQuery, ignoreCase = true) ||
                        lesson.moduleName.contains(trimmedQuery, ignoreCase = true) ||
                        lesson.notesSearchText.contains(trimmedQuery, ignoreCase = true)
                }
            }

            val groupedMap = filteredLessons.groupBy { it.moduleName }
            val activeModuleName = lessonModels
                .firstOrNull { !it.isCompleted && it.lastPositionMs > 0L }
                ?.moduleName
                ?: lessonModels.firstOrNull { !it.isCompleted }?.moduleName

            val orderedModuleNames = LinkedHashSet<String>().apply {
                groupedMap.keys.forEach { add(it) }
                if (trimmedQuery.isEmpty()) {
                    controls.customModules.forEach { add(it) }
                }
            }

            val moduleGroups = orderedModuleNames.map { moduleName ->
                val groupLessons = groupedMap[moduleName].orEmpty()
                val completed = groupLessons.count { it.isCompleted }
                val total = groupLessons.size
                val progress = if (total > 0) completed.toFloat() / total.toFloat() else 0f
                val isExpanded = if (trimmedQuery.isNotEmpty()) {
                    true
                } else {
                    controls.overrides[moduleName] ?: (moduleName == activeModuleName)
                }
                ModuleGroupUiModel(
                    moduleName = moduleName,
                    lessons = groupLessons.toImmutableList(),
                    completedCount = completed,
                    totalCount = total,
                    progressFraction = progress,
                    isExpanded = isExpanded
                )
            }.toImmutableList()

            val allModuleNames = LinkedHashSet<String>().apply {
                lessonModels.forEach { add(it.moduleName) }
                controls.customModules.forEach { add(it) }
            }.toImmutableList()

            CourseDetailUiState(
                course = course?.toUiModel(),
                viewMode = course?.viewMode ?: CourseEntity.VIEW_MODE_MODULES,
                modules = moduleGroups,
                linearLessons = filteredLessons.toImmutableList(),
                customEmptyModules = allModuleNames,
                searchQuery = controls.query
            )
        }
    }
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = CourseDetailUiState()
        )

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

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

    fun refreshOfflineStatus(lesson: LessonUiModel) {
        if (lesson.fileId != 0) {
            offlineDownloadManager?.refreshExistingStatus(lesson.messageId, lesson.fileId)
        }
    }

    fun downloadSingleLesson(lesson: LessonUiModel) {
        offlineDownloadManager?.enqueueLesson(chatId, lesson.messageId, lesson.fileId)
    }

    fun downloadBatchFromLesson(startLesson: LessonUiModel, nextCount: Int) {
        val allLessons = uiState.value.linearLessons
        val startIndex = allLessons.indexOfFirst { it.messageId == startLesson.messageId }
        if (startIndex < 0) {
            downloadSingleLesson(startLesson)
            return
        }
        val endIndexExclusive = (startIndex + 1 + nextCount.coerceAtLeast(0)).coerceAtMost(allLessons.size)
        val requests = allLessons.subList(startIndex, endIndexExclusive).map { lesson ->
            OfflineDownloadRequest(
                chatId = chatId,
                messageId = lesson.messageId,
                fileId = lesson.fileId
            )
        }
        offlineDownloadManager?.enqueueBatch(requests)
    }

    fun removeOfflineLesson(lesson: LessonUiModel) {
        offlineDownloadManager?.removeOfflineOrCancel(lesson.messageId, lesson.fileId)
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

    private data class CourseControlsBundle(
        val customModules: List<String>,
        val overrides: Map<String, Boolean>,
        val query: String,
        val offlineStates: Map<Long, com.telestudy.app.data.telegram.OfflineDownloadState>
    )

    class Factory(
        private val chatId: Long,
        private val repository: StudyRepository,
        private val tdLibManager: TdLibManager? = null,
        private val offlineDownloadManager: OfflineDownloadManager? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CourseDetailViewModel(
                chatId = chatId,
                repository = repository,
                tdLibManager = tdLibManager,
                offlineDownloadManager = offlineDownloadManager
            ) as T
        }
    }
}
