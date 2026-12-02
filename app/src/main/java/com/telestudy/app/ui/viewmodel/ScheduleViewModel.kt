package com.telestudy.app.ui.viewmodel

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.lifecycle.ViewModel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.telestudy.app.data.local.entity.ScheduleSlotEntity
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.ui.model.ScheduleDayUiModel
import com.telestudy.app.ui.model.ScheduleSlotUiModel
import com.telestudy.app.ui.model.ScheduleUiState
import com.telestudy.app.ui.model.SubjectUiModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class ScheduleViewModel(
    private val repository: StudyRepository
) : ViewModel() {

    private val selectedSlotId = MutableStateFlow<Long?>(null)

    private val dayLabels = listOf(
        1 to "Seg",
        2 to "Ter",
        3 to "Qua",
        4 to "Qui",
        5 to "Sex",
        6 to "Sáb",
        7 to "Dom"
    )

    val uiState: StateFlow<ScheduleUiState> = combine(
        repository.observeScheduleSlots(),
        repository.observeSubjects(),
        repository.observeCourses(),
        selectedSlotId
    ) { slotRows, subjects, courses, selectedId ->
        val today = LocalDate.now()
        val todayDow = today.dayOfWeek.value
        val todayEpoch = today.toEpochDay()

        val allSlots = slotRows.map { item ->
            val colorHex = item.subject.colorHex
            ScheduleSlotUiModel(
                slotId = item.slot.id,
                dayOfWeek = item.slot.dayOfWeek,
                subjectId = item.subject.id,
                subjectName = item.subject.name,
                shortName = item.subject.shortName,
                colorHex = colorHex,
                targetMinutes = item.slot.targetMinutes,
                linkedCourseChatId = item.subject.linkedCourseChatId,
                isCompletedToday = item.slot.completedDateEpochDay == todayEpoch,
                isLightColor = Color(colorHex).luminance() > 0.5f
            )
        }

        val grouped = allSlots.groupBy { it.dayOfWeek }
        val days = dayLabels.map { (dow, label) ->
            ScheduleDayUiModel(
                dayOfWeek = dow,
                shortLabel = label,
                isToday = dow == todayDow,
                slots = grouped[dow].orEmpty().toImmutableList()
            )
        }.toImmutableList()

        val subjectModels = subjects.map {
            SubjectUiModel(
                id = it.id,
                name = it.name,
                shortName = it.shortName,
                colorHex = it.colorHex,
                linkedCourseChatId = it.linkedCourseChatId
            )
        }.toImmutableList()

        val selected = selectedId?.let { id -> allSlots.firstOrNull { it.slotId == id } }

        ScheduleUiState(
            days = days,
            subjects = subjectModels,
            courses = courses.map { it.toUiModel() }.toImmutableList(),
            selectedSlot = selected
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ScheduleUiState()
        )

    fun selectSlot(slotId: Long) {
        selectedSlotId.value = if (selectedSlotId.value == slotId) null else slotId
    }

    fun createSubject(name: String, shortName: String, colorHex: Long, linkedCourseChatId: Long?) {
        viewModelScope.launch {
            repository.createSubject(name, shortName, colorHex, linkedCourseChatId)
        }
    }

    fun addSlot(dayOfWeek: Int, subjectId: Long, targetMinutes: Int) {
        viewModelScope.launch {
            repository.addScheduleSlot(dayOfWeek, subjectId, targetMinutes)
        }
    }

    fun toggleSelectedCompleted(slot: ScheduleSlotUiModel) {
        viewModelScope.launch {
            val todayEpoch = LocalDate.now().toEpochDay()
            repository.toggleScheduleSlotCompleted(
                ScheduleSlotEntity(
                    id = slot.slotId,
                    dayOfWeek = slot.dayOfWeek,
                    subjectId = slot.subjectId,
                    orderIndex = 0,
                    targetMinutes = slot.targetMinutes,
                    completedDateEpochDay = if (slot.isCompletedToday) todayEpoch else null
                )
            )
        }
    }

    fun removeSlot(slotId: Long) {
        viewModelScope.launch {
            if (selectedSlotId.value == slotId) {
                selectedSlotId.value = null
            }
            repository.deleteScheduleSlot(slotId)
        }
    }

    class Factory(private val repository: StudyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ScheduleViewModel(repository) as T
        }
    }
}
