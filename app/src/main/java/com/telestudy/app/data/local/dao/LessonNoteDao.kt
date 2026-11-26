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

    @Query(
        """
        SELECT lesson_notes.* FROM lesson_notes
        INNER JOIN lessons ON lesson_notes.lessonMessageId = lessons.messageId
        WHERE lessons.chatId = :chatId
        """
    )
    fun observeNotesForCourse(chatId: Long): Flow<List<LessonNoteEntity>>

    @Query("SELECT * FROM lesson_notes ORDER BY id ASC")
    suspend fun getAllNotesSync(): List<LessonNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotes(notes: List<LessonNoteEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: LessonNoteEntity): Long

    @Query("DELETE FROM lesson_notes WHERE id = :noteId")
    suspend fun deleteNote(noteId: Long)
}
