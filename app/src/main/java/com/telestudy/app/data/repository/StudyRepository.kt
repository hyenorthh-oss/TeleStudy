package com.telestudy.app.data.repository

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.telestudy.app.data.local.TeleStudyDatabase
import com.telestudy.app.data.local.dao.CourseDao
import com.telestudy.app.data.local.dao.LessonDao
import com.telestudy.app.data.local.dao.LessonNoteDao
import com.telestudy.app.data.local.dao.ScheduleDao
import com.telestudy.app.data.local.dao.ScheduleSlotWithSubject
import com.telestudy.app.data.local.dao.StudyLogDao
import com.telestudy.app.data.local.entity.CourseEntity
import com.telestudy.app.data.local.entity.LessonEntity
import com.telestudy.app.data.local.entity.LessonNoteEntity
import com.telestudy.app.data.local.entity.ScheduleSlotEntity
import com.telestudy.app.data.local.entity.StudyLogEntity
import com.telestudy.app.data.local.entity.StudySubjectEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

class StudyRepository(
    private val context: Context,
    private val courseDao: CourseDao,
    private val lessonDao: LessonDao,
    private val scheduleDao: ScheduleDao,
    private val studyLogDao: StudyLogDao,
    private val lessonNoteDao: LessonNoteDao,
    private val database: TeleStudyDatabase? = null
) {
    fun observeCourses(): Flow<List<CourseEntity>> = courseDao.observeCourses()

    fun observeCourse(chatId: Long): Flow<CourseEntity?> = courseDao.observeCourse(chatId)

    fun observeLessonsForCourse(chatId: Long): Flow<List<LessonEntity>> =
        lessonDao.observeLessonsForCourse(chatId)

    fun observeLesson(messageId: Long): Flow<LessonEntity?> = lessonDao.observeLesson(messageId)

    fun observeNotesForLesson(messageId: Long): Flow<List<LessonNoteEntity>> =
        lessonNoteDao.observeNotesForLesson(messageId)

    fun observeNotesForCourse(chatId: Long): Flow<List<LessonNoteEntity>> =
        lessonNoteDao.observeNotesForCourse(chatId)

    fun observeSubjects(): Flow<List<StudySubjectEntity>> = scheduleDao.observeSubjects()

    fun observeScheduleSlots(): Flow<List<ScheduleSlotWithSubject>> =
        scheduleDao.observeSlotsWithSubjects()

    fun observeStudyLogs(): Flow<List<StudyLogEntity>> = studyLogDao.observeAllLogs()

    suspend fun refreshDailyCourseCountersIfNeeded() = withContext(Dispatchers.IO) {
        val today = LocalDate.now().toEpochDay()
        courseDao.resetStaleDailyMinutes(today)
    }

    suspend fun updateCourseCustomization(
        chatId: Long,
        newTitle: String,
        pickedCoverUri: Uri?,
        keepExistingCover: Boolean
    ) = withContext(Dispatchers.IO) {
        val existing = courseDao.getCourse(chatId) ?: return@withContext
        val resolvedCoverPath = when {
            pickedCoverUri != null -> copyCoverToInternalStorage(chatId, pickedCoverUri)
            keepExistingCover -> existing.customCoverUri
            else -> null
        }
        val cleanTitle = newTitle.trim().ifBlank { existing.originalTelegramTitle }
        courseDao.updateCustomization(chatId, cleanTitle, resolvedCoverPath)
    }

    private fun copyCoverToInternalStorage(chatId: Long, sourceUri: Uri): String? {
        return runCatching {
            val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
            val dest = File(coversDir, "cover_${chatId}_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            dest.absolutePath
        }.getOrNull()
    }

    suspend fun updateCourseViewMode(chatId: Long, viewMode: String) = withContext(Dispatchers.IO) {
        courseDao.updateViewMode(chatId, viewMode)
    }

    suspend fun updateCourseDailyGoal(chatId: Long, goalMinutes: Int) = withContext(Dispatchers.IO) {
        courseDao.updateDailyGoal(chatId, goalMinutes.coerceAtLeast(0))
    }

    suspend fun deleteCourse(chatId: Long) = withContext(Dispatchers.IO) {
        courseDao.deleteCourse(chatId)
    }

    suspend fun renameModule(chatId: Long, oldName: String, newName: String) =
        withContext(Dispatchers.IO) {
            val clean = newName.trim()
            if (clean.isNotEmpty() && clean != oldName) {
                lessonDao.renameModule(chatId, oldName, clean)
            }
        }

    suspend fun moveLessonToModule(messageId: Long, targetModuleName: String) =
        withContext(Dispatchers.IO) {
            val clean = targetModuleName.trim()
            if (clean.isNotEmpty()) {
                lessonDao.moveLessonToModule(messageId, clean)
            }
        }

    suspend fun saveLessonProgress(
        messageId: Long,
        positionMs: Long,
        durationMs: Long,
        forceComplete: Boolean? = null
    ) = withContext(Dispatchers.IO) {
        val block: suspend () -> Unit = {
            val lesson = lessonDao.getLesson(messageId)
            if (lesson != null) {
                val safePosition = positionMs.coerceAtLeast(0L)
                val effectiveDurationMs = durationMs.takeIf { it > 0L } ?: (lesson.durationSeconds * 1000L)
                val reachedThreshold = effectiveDurationMs > 0L &&
                    safePosition >= (effectiveDurationMs * 0.90).toLong()

                val newlyCompleted = when (forceComplete) {
                    true -> true
                    false -> false
                    null -> lesson.isCompleted || reachedThreshold
                }

                lessonDao.updateProgress(messageId, safePosition, newlyCompleted)
                recalculateCourseStats(lesson.chatId, touchTimestamp = System.currentTimeMillis())

                if (!lesson.isCompleted && newlyCompleted) {
                    studyLogDao.addActivity(
                        epochDay = LocalDate.now().toEpochDay(),
                        addedMinutes = 0,
                        addedLessons = 1
                    )
                }
            }
        }
        if (database != null) {
            database.withTransaction { block() }
        } else {
            block()
        }
    }

    suspend fun recordStudiedMinutes(minutes: Int, linkedCourseChatId: Long? = null) =
        withContext(Dispatchers.IO) {
            if (minutes <= 0) return@withContext
            val today = LocalDate.now().toEpochDay()
            val block: suspend () -> Unit = {
                studyLogDao.addActivity(epochDay = today, addedMinutes = minutes, addedLessons = 0)
                if (linkedCourseChatId != null) {
                    courseDao.addTodayStudiedMinutes(
                        chatId = linkedCourseChatId,
                        minutes = minutes,
                        todayEpochDay = today,
                        timestampMs = System.currentTimeMillis()
                    )
                }
            }
            if (database != null) {
                database.withTransaction { block() }
            } else {
                block()
            }
        }

    private suspend fun recalculateCourseStats(chatId: Long, touchTimestamp: Long) {
        val stats = lessonDao.getCourseStats(chatId)
        courseDao.updateStats(
            chatId = chatId,
            totalLessons = stats.totalLessons,
            completedLessons = stats.completedLessons,
            totalDurationSeconds = stats.totalDurationSeconds,
            watchedDurationSeconds = stats.watchedDurationSeconds,
            touchTimestamp = touchTimestamp
        )
    }

    suspend fun addLessonNote(lessonMessageId: Long, timestampMs: Long, content: String) =
        withContext(Dispatchers.IO) {
            val clean = content.trim()
            if (clean.isEmpty()) return@withContext
            lessonNoteDao.insertNote(
                LessonNoteEntity(
                    lessonMessageId = lessonMessageId,
                    timestampMs = timestampMs.coerceAtLeast(0L),
                    content = clean,
                    createdAt = System.currentTimeMillis()
                )
            )
        }

    suspend fun deleteLessonNote(noteId: Long) = withContext(Dispatchers.IO) {
        lessonNoteDao.deleteNote(noteId)
    }

    suspend fun createSubject(
        name: String,
        shortName: String,
        colorHex: Long,
        linkedCourseChatId: Long?
    ) = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val cleanShort = shortName.trim().uppercase().take(4).ifBlank {
            cleanName.take(3).uppercase()
        }
        if (cleanName.isEmpty()) return@withContext
        scheduleDao.insertSubject(
            StudySubjectEntity(
                name = cleanName,
                shortName = cleanShort,
                colorHex = colorHex,
                linkedCourseChatId = linkedCourseChatId
            )
        )
    }

    suspend fun addScheduleSlot(dayOfWeek: Int, subjectId: Long, targetMinutes: Int) =
        withContext(Dispatchers.IO) {
            val nextOrder = scheduleDao.getNextOrderIndexForDay(dayOfWeek)
            scheduleDao.insertSlot(
                ScheduleSlotEntity(
                    dayOfWeek = dayOfWeek.coerceIn(1, 7),
                    subjectId = subjectId,
                    orderIndex = nextOrder,
                    targetMinutes = targetMinutes.coerceIn(5, 600)
                )
            )
        }

    suspend fun toggleScheduleSlotCompleted(slot: ScheduleSlotEntity) =
        withContext(Dispatchers.IO) {
            val today = LocalDate.now().toEpochDay()
            val newValue = if (slot.completedDateEpochDay == today) null else today
            scheduleDao.updateSlotCompletion(slot.id, newValue)
        }

    suspend fun deleteScheduleSlot(slotId: Long) = withContext(Dispatchers.IO) {
        scheduleDao.deleteSlot(slotId)
    }
}
