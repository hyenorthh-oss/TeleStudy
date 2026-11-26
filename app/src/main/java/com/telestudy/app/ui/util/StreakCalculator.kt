package com.telestudy.app.ui.util

import com.telestudy.app.data.local.entity.StudyLogEntity
import java.time.LocalDate

data class StreakSummary(
    val currentStreakDays: Int = 0,
    val bestStreakDays: Int = 0,
    val totalMinutes: Int = 0,
    val totalLessonsCompleted: Int = 0
)

object StreakCalculator {

    fun calculate(logs: List<StudyLogEntity>, todayEpochDay: Long = LocalDate.now().toEpochDay()): StreakSummary {
        if (logs.isEmpty()) return StreakSummary()

        var totalMinutes = 0
        var totalLessons = 0
        val activeDays = HashSet<Long>(logs.size)

        for (log in logs) {
            totalMinutes += log.minutesStudied
            totalLessons += log.lessonsCompleted
            if (log.minutesStudied > 0 || log.lessonsCompleted > 0) {
                activeDays.add(log.dateEpochDay)
            }
        }

        if (activeDays.isEmpty()) {
            return StreakSummary(
                currentStreakDays = 0,
                bestStreakDays = 0,
                totalMinutes = totalMinutes,
                totalLessonsCompleted = totalLessons
            )
        }

        var currentStreak = 0
        var cursor = when {
            activeDays.contains(todayEpochDay) -> todayEpochDay
            activeDays.contains(todayEpochDay - 1L) -> todayEpochDay - 1L
            else -> Long.MIN_VALUE
        }
        if (cursor != Long.MIN_VALUE) {
            while (activeDays.contains(cursor)) {
                currentStreak++
                cursor--
            }
        }

        val sortedDays = activeDays.sorted()
        var bestStreak = 0
        var run = 0
        var prev = Long.MIN_VALUE
        for (day in sortedDays) {
            run = if (day == prev + 1L) run + 1 else 1
            if (run > bestStreak) bestStreak = run
            prev = day
        }

        return StreakSummary(
            currentStreakDays = currentStreak,
            bestStreakDays = bestStreak,
            totalMinutes = totalMinutes,
            totalLessonsCompleted = totalLessons
        )
    }
}
