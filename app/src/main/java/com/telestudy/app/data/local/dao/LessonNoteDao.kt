package com.telestudy.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.telestudy.app.data.local.entity.LessonNoteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LessonNoteDao {
    @Query("SELECT * FROM lesson_notes WHERE lessonMessageId = :lessonMessageId ORDER BY timestampMs ASC, createdAt ASC")
    fun observeNotesForLesson(lessonMessageId: Long): Flow<List<LessonNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: LessonNoteEntity): Long

    @Query("DELETE FROM lesson_notes WHERE id = :noteId")
    suspend fun deleteNote(noteId: Long)
}
