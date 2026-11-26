package com.telestudy.app.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.telestudy.app.data.local.TeleStudyDatabase
import com.telestudy.app.data.local.entity.CourseEntity
import com.telestudy.app.data.local.entity.LessonEntity
import com.telestudy.app.data.local.entity.LessonNoteEntity
import com.telestudy.app.data.local.entity.ScheduleSlotEntity
import com.telestudy.app.data.local.entity.StudyLogEntity
import com.telestudy.app.data.local.entity.StudySubjectEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupSummary(
    val coursesCount: Int,
    val lessonsCount: Int,
    val subjectsCount: Int,
    val slotsCount: Int,
    val logsCount: Int,
    val notesCount: Int
)

class BackupManager(
    private val context: Context,
    private val database: TeleStudyDatabase
) {
    suspend fun exportToUri(uri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val (jsonString, summary) = serializeDatabaseToJson()
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                    writer.write(jsonString)
                }
            } ?: error("Não foi possível abrir destino para salvar o backup.")
            summary
        }
    }

    suspend fun importFromUri(uri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } ?: error("Não foi possível ler o arquivo selecionado.")
            restoreDatabaseFromJson(raw)
        }
    }

    suspend fun serializeDatabaseToJson(): Pair<String, BackupSummary> = withContext(Dispatchers.IO) {
        val courses = database.courseDao().getAllCoursesSync()
        val lessons = database.lessonDao().getAllLessonsSync()
        val subjects = database.scheduleDao().getAllSubjectsSync()
        val slots = database.scheduleDao().getAllSlotsSync()
        val logs = database.studyLogDao().getAllLogsSync()
        val notes = database.lessonNoteDao().getAllNotesSync()

        val root = JSONObject().apply {
            put("app", "TeleStudy")
            put("schemaVersion", 1)
            put("exportedAt", System.currentTimeMillis())

            put("courses", JSONArray().apply {
                courses.forEach { c ->
                    put(JSONObject().apply {
                        put("chatId", c.chatId)
                        put("originalTelegramTitle", c.originalTelegramTitle)
                        put("customTitle", c.customTitle)
                        put("customCoverUri", c.customCoverUri ?: JSONObject.NULL)
                        put("viewMode", c.viewMode)
                        put("dailyGoalMinutes", c.dailyGoalMinutes)
                        put("todayStudiedMinutes", c.todayStudiedMinutes)
                        put("todayStudiedEpochDay", c.todayStudiedEpochDay)
                        put("totalDurationSeconds", c.totalDurationSeconds)
                        put("watchedDurationSeconds", c.watchedDurationSeconds)
                        put("totalLessons", c.totalLessons)
                        put("completedLessons", c.completedLessons)
                        put("lastAccessedAt", c.lastAccessedAt)
                    })
                }
            })

            put("lessons", JSONArray().apply {
                lessons.forEach { l ->
                    put(JSONObject().apply {
                        put("messageId", l.messageId)
                        put("chatId", l.chatId)
                        put("moduleName", l.moduleName)
                        put("orderIndex", l.orderIndex)
                        put("title", l.title)
                        put("caption", l.caption)
                        put("durationSeconds", l.durationSeconds)
                        put("thumbnailPath", l.thumbnailPath ?: JSONObject.NULL)
                        put("thumbnailFileId", l.thumbnailFileId)
                        put("fileId", l.fileId)
                        put("fileSize", l.fileSize)
                        put("lastPositionMs", l.lastPositionMs)
                        put("isCompleted", l.isCompleted)
                    })
                }
            })

            put("subjects", JSONArray().apply {
                subjects.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id)
                        put("name", s.name)
                        put("shortName", s.shortName)
                        put("colorHex", s.colorHex)
                        put("linkedCourseChatId", s.linkedCourseChatId ?: JSONObject.NULL)
                    })
                }
            })

            put("schedule_slots", JSONArray().apply {
                slots.forEach { slot ->
                    put(JSONObject().apply {
                        put("id", slot.id)
                        put("dayOfWeek", slot.dayOfWeek)
                        put("subjectId", slot.subjectId)
                        put("orderIndex", slot.orderIndex)
                        put("targetMinutes", slot.targetMinutes)
                        put("completedDateEpochDay", slot.completedDateEpochDay ?: JSONObject.NULL)
                    })
                }
            })

            put("study_logs", JSONArray().apply {
                logs.forEach { log ->
                    put(JSONObject().apply {
                        put("dateEpochDay", log.dateEpochDay)
                        put("minutesStudied", log.minutesStudied)
                        put("lessonsCompleted", log.lessonsCompleted)
                    })
                }
            })

            put("lesson_notes", JSONArray().apply {
                notes.forEach { n ->
                    put(JSONObject().apply {
                        put("id", n.id)
                        put("lessonMessageId", n.lessonMessageId)
                        put("timestampMs", n.timestampMs)
                        put("content", n.content)
                        put("createdAt", n.createdAt)
                    })
                }
            })
        }

        val summary = BackupSummary(
            coursesCount = courses.size,
            lessonsCount = lessons.size,
            subjectsCount = subjects.size,
            slotsCount = slots.size,
            logsCount = logs.size,
            notesCount = notes.size
        )

        root.toString(2) to summary
    }

    suspend fun restoreDatabaseFromJson(rawJson: String): BackupSummary = withContext(Dispatchers.IO) {
        val root = JSONObject(rawJson)
        require(root.optString("app") == "TeleStudy") { "Arquivo não pertence ao TeleStudy." }
        require(root.has("courses") && root.has("lessons")) { "Estrutura de backup inválida." }

        val coursesArr = root.getJSONArray("courses")
        val lessonsArr = root.getJSONArray("lessons")
        val subjectsArr = root.optJSONArray("subjects") ?: JSONArray()
        val slotsArr = root.optJSONArray("schedule_slots") ?: JSONArray()
        val logsArr = root.optJSONArray("study_logs") ?: JSONArray()
        val notesArr = root.optJSONArray("lesson_notes") ?: JSONArray()

        val courses = (0 until coursesArr.length()).map { i ->
            val o = coursesArr.getJSONObject(i)
            CourseEntity(
                chatId = o.getLong("chatId"),
                originalTelegramTitle = o.getString("originalTelegramTitle"),
                customTitle = o.getString("customTitle"),
                customCoverUri = o.optNullableString("customCoverUri"),
                viewMode = o.optString("viewMode", CourseEntity.VIEW_MODE_MODULES),
                dailyGoalMinutes = o.optInt("dailyGoalMinutes", 0),
                todayStudiedMinutes = o.optInt("todayStudiedMinutes", 0),
                todayStudiedEpochDay = o.optLong("todayStudiedEpochDay", 0L),
                totalDurationSeconds = o.optLong("totalDurationSeconds", 0L),
                watchedDurationSeconds = o.optLong("watchedDurationSeconds", 0L),
                totalLessons = o.optInt("totalLessons", 0),
                completedLessons = o.optInt("completedLessons", 0),
                lastAccessedAt = o.optLong("lastAccessedAt", 0L)
            )
        }

        val lessons = (0 until lessonsArr.length()).map { i ->
            val o = lessonsArr.getJSONObject(i)
            LessonEntity(
                messageId = o.getLong("messageId"),
                chatId = o.getLong("chatId"),
                moduleName = o.getString("moduleName"),
                orderIndex = o.getInt("orderIndex"),
                title = o.getString("title"),
                caption = o.optString("caption", ""),
                durationSeconds = o.optLong("durationSeconds", 0L),
                thumbnailPath = o.optNullableString("thumbnailPath"),
                thumbnailFileId = o.optInt("thumbnailFileId", 0),
                fileId = o.optInt("fileId", 0),
                fileSize = o.optLong("fileSize", 0L),
                lastPositionMs = o.optLong("lastPositionMs", 0L),
                isCompleted = o.optBoolean("isCompleted", false)
            )
        }

        val subjects = (0 until subjectsArr.length()).map { i ->
            val o = subjectsArr.getJSONObject(i)
            StudySubjectEntity(
                id = o.getLong("id"),
                name = o.getString("name"),
                shortName = o.getString("shortName"),
                colorHex = o.getLong("colorHex"),
                linkedCourseChatId = o.optNullableLong("linkedCourseChatId")
            )
        }

        val slots = (0 until slotsArr.length()).map { i ->
            val o = slotsArr.getJSONObject(i)
            ScheduleSlotEntity(
                id = o.getLong("id"),
                dayOfWeek = o.getInt("dayOfWeek"),
                subjectId = o.getLong("subjectId"),
                orderIndex = o.getInt("orderIndex"),
                targetMinutes = o.getInt("targetMinutes"),
                completedDateEpochDay = o.optNullableLong("completedDateEpochDay")
            )
        }

        val logs = (0 until logsArr.length()).map { i ->
            val o = logsArr.getJSONObject(i)
            StudyLogEntity(
                dateEpochDay = o.getLong("dateEpochDay"),
                minutesStudied = o.optInt("minutesStudied", 0),
                lessonsCompleted = o.optInt("lessonsCompleted", 0)
            )
        }

        val notes = (0 until notesArr.length()).map { i ->
            val o = notesArr.getJSONObject(i)
            LessonNoteEntity(
                id = o.getLong("id"),
                lessonMessageId = o.getLong("lessonMessageId"),
                timestampMs = o.getLong("timestampMs"),
                content = o.getString("content"),
                createdAt = o.optLong("createdAt", System.currentTimeMillis())
            )
        }

        database.withTransaction {
            database.clearAllTables()
            if (courses.isNotEmpty()) database.courseDao().insertCourses(courses)
            if (lessons.isNotEmpty()) database.lessonDao().upsertLessons(lessons)
            if (subjects.isNotEmpty()) database.scheduleDao().insertSubjects(subjects)
            if (slots.isNotEmpty()) database.scheduleDao().insertSlots(slots)
            if (logs.isNotEmpty()) database.studyLogDao().insertLogs(logs)
            if (notes.isNotEmpty()) database.lessonNoteDao().insertNotes(notes)
        }

        BackupSummary(
            coursesCount = courses.size,
            lessonsCount = lessons.size,
            subjectsCount = subjects.size,
            slotsCount = slots.size,
            logsCount = logs.size,
            notesCount = notes.size
        )
    }

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun JSONObject.optNullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else optLong(key)
}
