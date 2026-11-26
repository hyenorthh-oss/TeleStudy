package com.telestudy.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.telestudy.app.data.local.entity.CourseEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CourseDao {
    @Query("SELECT * FROM courses ORDER BY lastAccessedAt DESC, customTitle ASC")
    fun observeCourses(): Flow<List<CourseEntity>>

    @Query("SELECT * FROM courses WHERE chatId = :chatId LIMIT 1")
    fun observeCourse(chatId: Long): Flow<CourseEntity?>

    @Query("SELECT * FROM courses WHERE chatId = :chatId LIMIT 1")
    suspend fun getCourse(chatId: Long): CourseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCourse(course: CourseEntity)

    @Query("UPDATE courses SET customTitle = :customTitle, customCoverUri = :customCoverUri WHERE chatId = :chatId")
    suspend fun updateCustomization(chatId: Long, customTitle: String, customCoverUri: String?)

    @Query("UPDATE courses SET viewMode = :viewMode WHERE chatId = :chatId")
    suspend fun updateViewMode(chatId: Long, viewMode: String)

    @Query("UPDATE courses SET dailyGoalMinutes = :dailyGoalMinutes WHERE chatId = :chatId")
    suspend fun updateDailyGoal(chatId: Long, dailyGoalMinutes: Int)

    @Query(
        """
        UPDATE courses
        SET todayStudiedMinutes = CASE WHEN todayStudiedEpochDay = :todayEpochDay THEN todayStudiedMinutes + :minutes ELSE :minutes END,
            todayStudiedEpochDay = :todayEpochDay,
            lastAccessedAt = :timestampMs
        WHERE chatId = :chatId
        """
    )
    suspend fun addTodayStudiedMinutes(
        chatId: Long,
        minutes: Int,
        todayEpochDay: Long,
        timestampMs: Long
    )

    @Query(
        """
        UPDATE courses
        SET todayStudiedMinutes = 0,
            todayStudiedEpochDay = :todayEpochDay
        WHERE todayStudiedEpochDay != :todayEpochDay AND todayStudiedMinutes != 0
        """
    )
    suspend fun resetStaleDailyMinutes(todayEpochDay: Long)

    @Query(
        """
        UPDATE courses
        SET totalLessons = :totalLessons,
            completedLessons = :completedLessons,
            totalDurationSeconds = :totalDurationSeconds,
            watchedDurationSeconds = :watchedDurationSeconds,
            lastAccessedAt = CASE WHEN :touchTimestamp > 0 THEN :touchTimestamp ELSE lastAccessedAt END
        WHERE chatId = :chatId
        """
    )
    suspend fun updateStats(
        chatId: Long,
        totalLessons: Int,
        completedLessons: Int,
        totalDurationSeconds: Long,
        watchedDurationSeconds: Long,
        touchTimestamp: Long
    )

    @Query("SELECT * FROM courses ORDER BY lastAccessedAt DESC, customTitle ASC")
    suspend fun getAllCoursesSync(): List<CourseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCourses(courses: List<CourseEntity>)

    @Query("DELETE FROM courses WHERE chatId = :chatId")
    suspend fun deleteCourse(chatId: Long)
}
