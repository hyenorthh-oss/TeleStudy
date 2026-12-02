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
import com.telestudy.app.ui.model.CourseUiModel
import com.telestudy.app.ui.model.LessonUiModel
import com.telestudy.app.ui.model.ModuleGroupUiModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

    // Stage 1: Heavy DB mapping & note grouping only run when DB rows actually change.
    private val baseCourseDataFlow = combine(
        repository.observeCourse(chatId).distinctUntilChanged(),
        repository.observeLessonsForCourse(chatId).distinctUntilChanged(),
        repository.observeNotesForCourse(chatId).distinctUntilChanged()
    ) { course, lessons, notes ->
        val notesByLesson = if (notes.isEmpty()) {
            emptyMap()
        } else {
            val grouped = HashMap<Long, StringBuilder>()
            for (note in notes) {
                val sb = grouped.getOrPut(note.lessonMessageId) { StringBuilder() }
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(note.content)
            }
            grouped.mapValues { it.value.toString() }
        }

        val lessonModels = ArrayList<LessonUiModel>(lessons.size)
        var firstResumeModule: String? = null
        var firstIncompleteModule: String? = null
        val uniqueModuleNames = LinkedHashSet<String>()

        for (entity in lessons) {
            val baseModel = entity.toUiModel()
            val noteText = notesByLesson[entity.messageId].orEmpty()
            val model = if (noteText.isEmpty()) baseModel else baseModel.copy(notesSearchText = noteText)
            lessonModels.add(model)
            uniqueModuleNames.add(model.moduleName)
            if (!model.isCompleted) {
                if (firstIncompleteModule == null) {
                    firstIncompleteModule = model.moduleName
                }
                if (firstResumeModule == null && model.lastPositionMs > 0L) {
                    firstResumeModule = model.moduleName
                }
            }
        }

        BaseCourseSnapshot(
            course = course?.toUiModel(),
            viewMode = course?.viewMode ?: CourseEntity.VIEW_MODE_MODULES,
            lessons = lessonModels,
            activeModuleName = firstResumeModule ?: firstIncompleteModule,
            uniqueModuleNames = uniqueModuleNames
        )
    }
        .onEach { snapshot ->
            val missingThumbs = ArrayList<Int>()
            val offlineCheckTargets = ArrayList<Pair<Long, Int>>()
            for (lesson in snapshot.lessons) {
                if (lesson.thumbnailPath == null && lesson.thumbnailFileId != 0) {
                    missingThumbs.add(lesson.thumbnailFileId)
                }
                if (lesson.fileId != 0) {
                    offlineCheckTargets.add(lesson.messageId to lesson.fileId)
                }
            }
            if (missingThumbs.isNotEmpty()) {
                tdLibManager?.requestThumbnailsBatch(missingThumbs)
            }
            if (offlineCheckTargets.isNotEmpty()) {
                offlineDownloadManager?.refreshExistingStatusesBatch(offlineCheckTargets)
            }
        }
        .flowOn(Dispatchers.Default)

    // Stage 2: Fast in-memory filtering, offline overlay, and module grouping.
    val uiState: StateFlow<CourseDetailUiState> = combine(
        baseCourseDataFlow,
        courseControlsFlow
    ) { base, controls ->
        val hasOfflineEntries = controls.offlineStates.isNotEmpty()
        val patchedLessons = if (!hasOfflineEntries) {
            base.lessons
        } else {
            base.lessons.map { lesson ->
                val offline = controls.offlineStates[lesson.messageId]
                if (offline != null &&
                    (lesson.offlineStatus != offline.status || lesson.offlineProgress != offline.progress)
                ) {
                    lesson.copy(
                        offlineStatus = offline.status,
                        offlineProgress = offline.progress
                    )
                } else {
                    lesson
                }
            }
        }

        val trimmedQuery = controls.query.trim()
        val filteredLessons = if (trimmedQuery.isEmpty()) {
            patchedLessons
        } else {
            patchedLessons.filter { lesson ->
                lesson.title.contains(trimmedQuery, ignoreCase = true) ||
                    lesson.moduleName.contains(trimmedQuery, ignoreCase = true) ||
                    lesson.notesSearchText.contains(trimmedQuery, ignoreCase = true)
            }
        }

        val groupedMap = filteredLessons.groupBy { it.moduleName }
        val orderedModuleNames = LinkedHashSet<String>(groupedMap.size + controls.customModules.size).apply {
            groupedMap.keys.forEach { add(it) }
            if (trimmedQuery.isEmpty()) {
                controls.customModules.forEach { add(it) }
            }
        }

        val moduleGroups = orderedModuleNames.map { moduleName ->
            val groupLessons = groupedMap[moduleName].orEmpty()
            var completed = 0
            for (l in groupLessons) {
                if (l.isCompleted) completed++
            }
            val total = groupLessons.size
            val progress = if (total > 0) completed.toFloat() / total.toFloat() else 0f
            val isExpanded = if (trimmedQuery.isNotEmpty()) {
                true
            } else {
                controls.overrides[moduleName] ?: (moduleName == base.activeModuleName)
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

        val allModuleNames = if (controls.customModules.isEmpty()) {
            base.uniqueModuleNames.toImmutableList()
        } else {
            LinkedHashSet<String>(base.uniqueModuleNames.size + controls.customModules.size).apply {
                addAll(base.uniqueModuleNames)
                addAll(controls.customModules)
            }.toImmutableList()
        }

        CourseDetailUiState(
            course = base.course,
            viewMode = base.viewMode,
            modules = moduleGroups,
            linearLessons = filteredLessons.toImmutableList(),
            customEmptyModules = allModuleNames,
            searchQuery = controls.query
        )
    }
        .flowOn(Dispatchers.Default)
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

    private data class BaseCourseSnapshot(
        val course: CourseUiModel?,
        val viewMode: String,
        val lessons: List<LessonUiModel>,
        val activeModuleName: String?,
        val uniqueModuleNames: Set<String>
    )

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
