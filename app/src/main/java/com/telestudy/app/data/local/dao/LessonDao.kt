package com.telestudy.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.telestudy.app.data.local.entity.LessonEntity
import kotlinx.coroutines.flow.Flow

data class CourseStatsTuple(
    val totalLessons: Int,
    val completedLessons: Int,
    val totalDurationSeconds: Long,
    val watchedDurationSeconds: Long
)

@Dao
interface LessonDao {
    @Query("SELECT * FROM lessons WHERE chatId = :chatId ORDER BY orderIndex ASC")
    fun observeLessonsForCourse(chatId: Long): Flow<List<LessonEntity>>

    @Query("SELECT * FROM lessons WHERE chatId = :chatId ORDER BY orderIndex ASC")
    suspend fun getLessonsForCourse(chatId: Long): List<LessonEntity>

    @Query("SELECT * FROM lessons WHERE messageId = :messageId LIMIT 1")
    fun observeLesson(messageId: Long): Flow<LessonEntity?>

    @Query("SELECT * FROM lessons WHERE messageId = :messageId LIMIT 1")
    suspend fun getLesson(messageId: Long): LessonEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLessons(lessons: List<LessonEntity>)

    @Query("SELECT * FROM lessons ORDER BY chatId ASC, orderIndex ASC")
    suspend fun getAllLessonsSync(): List<LessonEntity>

    @Query("SELECT * FROM lessons WHERE isCompleted = 1")
    suspend fun getCompletedLessons(): List<LessonEntity>

    @Query("SELECT fileId FROM lessons WHERE fileId != 0")
    suspend fun getAllLessonFileIds(): List<Int>

    @Query("UPDATE lessons SET lastPositionMs = :lastPositionMs, isCompleted = :isCompleted WHERE messageId = :messageId")
    suspend fun updateProgress(messageId: Long, lastPositionMs: Long, isCompleted: Boolean)

    @Query("UPDATE lessons SET thumbnailPath = :thumbnailPath WHERE thumbnailFileId = :thumbnailFileId AND thumbnailFileId != 0")
    suspend fun updateThumbnailPathByFileId(thumbnailFileId: Int, thumbnailPath: String)

    @Query("UPDATE lessons SET fileId = :fileId, fileSize = :fileSize WHERE messageId = :messageId")
    suspend fun updateFileMetadata(messageId: Long, fileId: Int, fileSize: Long)

    @Query("UPDATE lessons SET moduleName = :newModuleName WHERE chatId = :chatId AND moduleName = :oldModuleName")
    suspend fun renameModule(chatId: Long, oldModuleName: String, newModuleName: String)

    @Query("UPDATE lessons SET moduleName = :newModuleName WHERE messageId = :messageId")
    suspend fun moveLessonToModule(messageId: Long, newModuleName: String)

    @Query(
        """
        SELECT
            COUNT(*) AS totalLessons,
            COALESCE(SUM(CASE WHEN isCompleted = 1 THEN 1 ELSE 0 END), 0) AS completedLessons,
            COALESCE(SUM(durationSeconds), 0) AS totalDurationSeconds,
            COALESCE(SUM(
                CASE
                    WHEN isCompleted = 1 THEN durationSeconds
                    WHEN (lastPositionMs / 1000) > durationSeconds THEN durationSeconds
                    ELSE (lastPositionMs / 1000)
                END
            ), 0) AS watchedDurationSeconds
        FROM lessons
        WHERE chatId = :chatId
        """
    )
    suspend fun getCourseStats(chatId: Long): CourseStatsTuple

    @Query("SELECT COUNT(*) FROM lessons WHERE chatId = :chatId")
    suspend fun countTotalLessons(chatId: Long): Int

    @Query("SELECT COUNT(*) FROM lessons WHERE chatId = :chatId AND isCompleted = 1")
    suspend fun countCompletedLessons(chatId: Long): Int

    @Query("SELECT COALESCE(SUM(durationSeconds), 0) FROM lessons WHERE chatId = :chatId")
    suspend fun sumTotalDurationSeconds(chatId: Long): Long

    @Query(
        """
        SELECT COALESCE(SUM(
            CASE
                WHEN isCompleted = 1 THEN durationSeconds
                WHEN (lastPositionMs / 1000) > durationSeconds THEN durationSeconds
                ELSE (lastPositionMs / 1000)
            END
        ), 0)
        FROM lessons
        WHERE chatId = :chatId
        """
    )
    suspend fun sumWatchedDurationSeconds(chatId: Long): Long
}
