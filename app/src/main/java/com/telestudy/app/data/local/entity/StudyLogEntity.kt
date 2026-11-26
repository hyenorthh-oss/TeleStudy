package com.telestudy.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "study_logs")
data class StudyLogEntity(
    @PrimaryKey val dateEpochDay: Long,
    val minutesStudied: Int = 0,
    val lessonsCompleted: Int = 0
)
