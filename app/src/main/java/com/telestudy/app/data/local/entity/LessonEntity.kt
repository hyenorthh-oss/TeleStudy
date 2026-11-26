package com.telestudy.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "lessons",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["chatId"],
            childColumns = ["chatId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["chatId", "orderIndex"]),
        Index(value = ["thumbnailFileId"])
    ]
)
data class LessonEntity(
    @PrimaryKey val messageId: Long,
    val chatId: Long,
    val moduleName: String,
    val orderIndex: Int,
    val title: String,
    val caption: String,
    val durationSeconds: Long,
    val thumbnailPath: String? = null,
    val thumbnailFileId: Int = 0,
    val fileId: Int,
    val fileSize: Long,
    val lastPositionMs: Long = 0L,
    val isCompleted: Boolean = false
)
