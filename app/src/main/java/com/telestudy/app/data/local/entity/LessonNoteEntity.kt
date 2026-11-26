package com.telestudy.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "lesson_notes",
    foreignKeys = [
        ForeignKey(
            entity = LessonEntity::class,
            parentColumns = ["messageId"],
            childColumns = ["lessonMessageId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["lessonMessageId", "timestampMs"])]
)
data class LessonNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val lessonMessageId: Long,
    val timestampMs: Long,
    val content: String,
    val createdAt: Long
)
