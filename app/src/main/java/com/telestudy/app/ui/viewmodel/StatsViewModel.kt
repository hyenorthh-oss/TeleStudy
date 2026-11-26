package com.telestudy.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.ui.model.HeatmapCellUiModel
import com.telestudy.app.ui.model.StatsUiState
import com.telestudy.app.ui.util.StreakCalculator
import com.telestudy.app.ui.util.TimeFormatters
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

class StatsViewModel(
    repository: StudyRepository
) : ViewModel() {

    private val selectedEpochDay = MutableStateFlow<Long?>(null)
    private val dateFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    val uiState: StateFlow<StatsUiState> = combine(
        repository.observeStudyLogs(),
        selectedEpochDay
    ) { logs, selectedDay ->
        val today = LocalDate.now()
        val summary = StreakCalculator.calculate(logs, today.toEpochDay())
        val logsByDay = logs.associateBy { it.dateEpochDay }

        val currentWeekMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weeksCount = 16
        val startMonday = currentWeekMonday.minusWeeks((weeksCount - 1).toLong())

        val weeks = ArrayList<ImmutableList<HeatmapCellUiModel>>(weeksCount)
        var selectedCell: HeatmapCellUiModel? = null

        for (weekIdx in 0 until weeksCount) {
            val weekCells = ArrayList<HeatmapCellUiModel>(7)
            for (dayOffset in 0 until 7) {
                val date = startMonday.plusWeeks(weekIdx.toLong()).plusDays(dayOffset.toLong())
                val epoch = date.toEpochDay()
                val log = logsByDay[epoch]
                val minutes = log?.minutesStudied ?: 0
                val lessons = log?.lessonsCompleted ?: 0
                val level = when {
                    minutes == 0 && lessons == 0 -> 0
                    minutes < 25 -> 1
                    minutes < 60 -> 2
                    minutes < 120 -> 3
                    else -> 4
                }
                val cell = HeatmapCellUiModel(
                    epochDay = epoch,
                    dateLabel = date.format(dateFormatter),
                    minutesStudied = minutes,
                    lessonsCompleted = lessons,
                    level = level
                )
                if (selectedDay == epoch) selectedCell = cell
                weekCells.add(cell)
            }
            weeks.add(weekCells.toImmutableList())
        }

        StatsUiState(
            currentStreakDays = summary.currentStreakDays,
            bestStreakDays = summary.bestStreakDays,
            totalHoursText = TimeFormatters.formatHoursMinutes(summary.totalMinutes * 60L),
            totalLessonsCompleted = summary.totalLessonsCompleted,
            heatmapWeeks = weeks.toImmutableList(),
            selectedCell = selectedCell
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = StatsUiState()
        )

    fun selectCell(epochDay: Long) {
        selectedEpochDay.value = if (selectedEpochDay.value == epochDay) null else epochDay
    }

    class Factory(private val repository: StudyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return StatsViewModel(repository) as T
        }
    }
}
