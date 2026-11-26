package com.telestudy.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey val chatId: Long,
    val originalTelegramTitle: String,
    val customTitle: String,
    val customCoverUri: String? = null,
    val viewMode: String = VIEW_MODE_MODULES,
    val dailyGoalMinutes: Int = 0,
    val todayStudiedMinutes: Int = 0,
    val todayStudiedEpochDay: Long = 0L,
    val totalDurationSeconds: Long = 0L,
    val watchedDurationSeconds: Long = 0L,
    val totalLessons: Int = 0,
    val completedLessons: Int = 0,
    val lastAccessedAt: Long = 0L
) {
    companion object {
        const val VIEW_MODE_MODULES = "MODULES"
        const val VIEW_MODE_LINEAR = "LINEAR"
    }
}
