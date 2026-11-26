package com.telestudy.app.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import com.telestudy.app.data.local.entity.ScheduleSlotEntity
import com.telestudy.app.data.local.entity.StudySubjectEntity
import kotlinx.coroutines.flow.Flow

data class ScheduleSlotWithSubject(
    @Embedded val slot: ScheduleSlotEntity,
    @Relation(
        parentColumn = "subjectId",
        entityColumn = "id"
    )
    val subject: StudySubjectEntity
)

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM study_subjects ORDER BY name ASC")
    fun observeSubjects(): Flow<List<StudySubjectEntity>>

    @Query("SELECT * FROM study_subjects ORDER BY id ASC")
    suspend fun getAllSubjectsSync(): List<StudySubjectEntity>

    @Query("SELECT * FROM schedule_slots ORDER BY id ASC")
    suspend fun getAllSlotsSync(): List<ScheduleSlotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubjects(subjects: List<StudySubjectEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSlots(slots: List<ScheduleSlotEntity>)

    @Transaction
    @Query("SELECT * FROM schedule_slots ORDER BY dayOfWeek ASC, orderIndex ASC")
    fun observeSlotsWithSubjects(): Flow<List<ScheduleSlotWithSubject>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubject(subject: StudySubjectEntity): Long

    @Query("DELETE FROM study_subjects WHERE id = :subjectId")
    suspend fun deleteSubject(subjectId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSlot(slot: ScheduleSlotEntity): Long

    @Query("SELECT COALESCE(MAX(orderIndex), -1) + 1 FROM schedule_slots WHERE dayOfWeek = :dayOfWeek")
    suspend fun getNextOrderIndexForDay(dayOfWeek: Int): Int

    @Query("UPDATE schedule_slots SET completedDateEpochDay = :completedDateEpochDay WHERE id = :slotId")
    suspend fun updateSlotCompletion(slotId: Long, completedDateEpochDay: Long?)

    @Query("DELETE FROM schedule_slots WHERE id = :slotId")
    suspend fun deleteSlot(slotId: Long)
}
