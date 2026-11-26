package com.telestudy.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.telestudy.app.data.local.entity.StudyLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyLogDao {
    @Query("SELECT * FROM study_logs ORDER BY dateEpochDay ASC")
    fun observeAllLogs(): Flow<List<StudyLogEntity>>

    @Query("SELECT * FROM study_logs ORDER BY dateEpochDay ASC")
    suspend fun getAllLogsSync(): List<StudyLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLogs(logs: List<StudyLogEntity>)

    @Query("SELECT * FROM study_logs WHERE dateEpochDay = :epochDay LIMIT 1")
    suspend fun getLog(epochDay: Long): StudyLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLog(log: StudyLogEntity)

    @Transaction
    suspend fun addActivity(epochDay: Long, addedMinutes: Int, addedLessons: Int) {
        if (addedMinutes <= 0 && addedLessons <= 0) return
        val existing = getLog(epochDay)
        val updated = StudyLogEntity(
            dateEpochDay = epochDay,
            minutesStudied = (existing?.minutesStudied ?: 0) + addedMinutes.coerceAtLeast(0),
            lessonsCompleted = (existing?.lessonsCompleted ?: 0) + addedLessons.coerceAtLeast(0)
        )
        upsertLog(updated)
    }
}
