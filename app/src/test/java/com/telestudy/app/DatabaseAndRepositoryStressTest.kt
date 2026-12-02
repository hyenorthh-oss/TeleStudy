package com.telestudy.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.telestudy.app.data.backup.BackupManager
import com.telestudy.app.data.local.TeleStudyDatabase
import com.telestudy.app.data.local.entity.CourseEntity
import com.telestudy.app.data.local.entity.LessonEntity
import com.telestudy.app.data.local.entity.LessonNoteEntity
import com.telestudy.app.data.local.entity.ScheduleSlotEntity
import com.telestudy.app.data.local.entity.StudyLogEntity
import com.telestudy.app.data.local.entity.StudySubjectEntity
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.data.telegram.ModuleParser
import com.telestudy.app.ui.util.StreakCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DatabaseAndRepositoryStressTest {

    @get:Rule
    val testTimeout: Timeout = Timeout(45, TimeUnit.SECONDS)

    private lateinit var context: Context
    private lateinit var db: TeleStudyDatabase
    private lateinit var repository: StudyRepository
    private lateinit var backupManager: BackupManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TeleStudyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = StudyRepository(
            context = context,
            courseDao = db.courseDao(),
            lessonDao = db.lessonDao(),
            scheduleDao = db.scheduleDao(),
            studyLogDao = db.studyLogDao(),
            lessonNoteDao = db.lessonNoteDao(),
            database = db
        )
        backupManager = BackupManager(context, db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun singleQueryCourseStatsMatchesLegacyIndividualQueriesExactly() = runBlocking {
        val chatId = 4200L
        db.courseDao().upsertCourse(
            CourseEntity(chatId = chatId, originalTelegramTitle = "StatsParity", customTitle = "StatsParity")
        )
        val lessons = listOf(
            LessonEntity(1L, chatId, "M1", 0, "A1", "", 100L, fileId = 1, fileSize = 10L, lastPositionMs = 50_000L, isCompleted = false),
            LessonEntity(2L, chatId, "M1", 1, "A2", "", 200L, fileId = 2, fileSize = 10L, lastPositionMs = 10_000L, isCompleted = true),
            LessonEntity(3L, chatId, "M1", 2, "A3", "", 300L, fileId = 3, fileSize = 10L, lastPositionMs = 999_000L, isCompleted = false),
            LessonEntity(4L, chatId, "M2", 3, "A4", "", 400L, fileId = 4, fileSize = 10L, lastPositionMs = 0L, isCompleted = false)
        )
        db.lessonDao().upsertLessons(lessons)

        val tuple = db.lessonDao().getCourseStats(chatId)
        assertEquals(db.lessonDao().countTotalLessons(chatId), tuple.totalLessons)
        assertEquals(db.lessonDao().countCompletedLessons(chatId), tuple.completedLessons)
        assertEquals(db.lessonDao().sumTotalDurationSeconds(chatId), tuple.totalDurationSeconds)
        assertEquals(db.lessonDao().sumWatchedDurationSeconds(chatId), tuple.watchedDurationSeconds)

        // Also check empty course returns zeros
        val emptyTuple = db.lessonDao().getCourseStats(999999L)
        assertEquals(0, emptyTuple.totalLessons)
        assertEquals(0, emptyTuple.completedLessons)
        assertEquals(0L, emptyTuple.totalDurationSeconds)
        assertEquals(0L, emptyTuple.watchedDurationSeconds)
    }

    @Test
    fun massive5000LessonsAnd125TransactionalProgressUpdatesStress() = runBlocking {
        val courseCount = 10
        val lessonsPerCourse = 500
        val courses = (1..courseCount).map { c ->
            CourseEntity(
                chatId = c.toLong(),
                originalTelegramTitle = "Curso $c",
                customTitle = "Curso $c",
                totalLessons = lessonsPerCourse,
                totalDurationSeconds = lessonsPerCourse * 600L
            )
        }
        db.courseDao().insertCourses(courses)

        val allLessons = ArrayList<LessonEntity>(courseCount * lessonsPerCourse)
        var msgSeq = 1L
        for (c in 1..courseCount) {
            for (l in 0 until lessonsPerCourse) {
                allLessons.add(
                    LessonEntity(
                        messageId = msgSeq++,
                        chatId = c.toLong(),
                        moduleName = "Módulo ${(l / 25) + 1}",
                        orderIndex = l,
                        title = "Aula ${l + 1}",
                        caption = "Resumo da aula ${l + 1}",
                        durationSeconds = 600L,
                        fileId = msgSeq.toInt(),
                        fileSize = 10_000_000L
                    )
                )
            }
        }
        db.lessonDao().upsertLessons(allLessons)

        val startMs = System.currentTimeMillis()
        // 100 sequential progress updates (50 crossing 90% auto-complete)
        for (i in 1..100) {
            val pos = if (i % 2 == 0) 560_000L else 180_000L
            repository.saveLessonProgress(i.toLong(), pos, 600_000L)
        }
        // 25 concurrent progress updates across IO pool
        (101..125).map { id ->
            async(Dispatchers.IO) {
                repository.saveLessonProgress(id.toLong(), 550_000L, 600_000L)
            }
        }.awaitAll()
        val elapsedMs = System.currentTimeMillis() - startMs

        val course1 = db.courseDao().getCourse(1L)!!
        assertEquals(500, course1.totalLessons)
        assertEquals(75, course1.completedLessons) // 50 even from [1..100] + 25 from [101..125]
        println("BENCHMARK 5,000-lesson DB + 125 transactional progress updates: ${elapsedMs}ms")
        assertTrue("125 transactional updates took too long: ${elapsedMs}ms", elapsedMs < 8_000L)
    }

    @Test
    fun backupSerializationAndAtomicRestoreStressWith2000LessonsAnd500Notes() = runBlocking {
        val courses = (1..5).map { c ->
            CourseEntity(chatId = c.toLong(), originalTelegramTitle = "Backup $c", customTitle = "Backup $c")
        }
        db.courseDao().insertCourses(courses)

        val lessons = (1..2000).map { i ->
            val chatId = ((i - 1) / 400 + 1).toLong()
            LessonEntity(
                messageId = i.toLong(),
                chatId = chatId,
                moduleName = "Módulo ${(i % 10) + 1}",
                orderIndex = i,
                title = "Aula $i",
                caption = "Descrição $i",
                durationSeconds = 300L,
                fileId = i,
                fileSize = 1_000_000L,
                lastPositionMs = (i * 100L) % 300_000L,
                isCompleted = i % 3 == 0
            )
        }
        db.lessonDao().upsertLessons(lessons)

        val subjects = (1..20).map { s ->
            StudySubjectEntity(id = s.toLong(), name = "Matéria $s", shortName = "M$s", colorHex = 0xFF10B981L)
        }
        db.scheduleDao().insertSubjects(subjects)

        val slots = (1..70).map { slot ->
            ScheduleSlotEntity(
                id = slot.toLong(),
                dayOfWeek = ((slot - 1) % 7) + 1,
                subjectId = ((slot - 1) % 20 + 1).toLong(),
                orderIndex = slot,
                targetMinutes = 45
            )
        }
        db.scheduleDao().insertSlots(slots)

        val logs = (1..365).map { d ->
            StudyLogEntity(dateEpochDay = 19_000L + d, minutesStudied = 30 + (d % 90), lessonsCompleted = d % 4)
        }
        db.studyLogDao().insertLogs(logs)

        val notes = (1..500).map { n ->
            LessonNoteEntity(
                id = n.toLong(),
                lessonMessageId = ((n - 1) % 2000 + 1).toLong(),
                timestampMs = n * 500L,
                content = "Nota de revisão detalhada número $n",
                createdAt = 10_000L + n
            )
        }
        db.lessonNoteDao().insertNotes(notes)

        val startMs = System.currentTimeMillis()
        val (json, exportSummary) = backupManager.serializeDatabaseToJson()
        db.clearAllTables()
        val restoreSummary = backupManager.restoreDatabaseFromJson(json)
        val elapsedMs = System.currentTimeMillis() - startMs

        assertEquals(5, exportSummary.coursesCount)
        assertEquals(2000, exportSummary.lessonsCount)
        assertEquals(500, exportSummary.notesCount)
        assertEquals(exportSummary, restoreSummary)
        assertEquals(2000, db.lessonDao().getAllLessonsSync().size)
        assertEquals(500, db.lessonNoteDao().getAllNotesSync().size)
        println("BENCHMARK 2,000-lesson + 500-note backup export+restore: ${elapsedMs}ms")
        assertTrue("Backup round-trip took too long: ${elapsedMs}ms", elapsedMs < 5_000L)
    }

    @Test
    fun streakCalculator10Year3650DayStressBenchmark() {
        val today = 20_500L
        val logs = ArrayList<StudyLogEntity>(3650)
        // Older 120-day best streak
        for (d in 0 until 120) {
            logs.add(StudyLogEntity(dateEpochDay = today - 500L - d, minutesStudied = 45, lessonsCompleted = 1))
        }
        // Current 45-day streak ending today
        for (d in 0 until 45) {
            logs.add(StudyLogEntity(dateEpochDay = today - d, minutesStudied = 30, lessonsCompleted = 2))
        }
        // Rest of 3650 entries with zero activity
        for (d in 600 until 4085) {
            logs.add(StudyLogEntity(dateEpochDay = today - d, minutesStudied = 0, lessonsCompleted = 0))
        }

        val startNs = System.nanoTime()
        val summary = StreakCalculator.calculate(logs, todayEpochDay = today)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertEquals(45, summary.currentStreakDays)
        assertEquals(120, summary.bestStreakDays)
        assertEquals(120 * 45 + 45 * 30, summary.totalMinutes)
        assertEquals(120 + 45 * 2, summary.totalLessonsCompleted)
        println("BENCHMARK StreakCalculator 3,650 days: ${elapsedMs}ms")
        assertTrue("StreakCalculator took too long: ${elapsedMs}ms", elapsedMs < 300L)
    }

    @Test
    fun moduleParser5000MessagesThroughputAndAccuracy() {
        val messages = ArrayList<TdApi.Message>(5000)
        for (i in 5000 downTo 1) { // reverse order like TDLib GetChatHistory
            val msg = TdApi.Message().apply {
                id = i.toLong()
                content = if (i % 50 == 1) {
                    TdApi.MessageText(TdApi.FormattedText("Módulo ${(i / 50) + 1} - Tema", emptyArray()), null, null)
                } else {
                    val video = TdApi.Video(
                        300, 1920, 1080, "video_$i.mp4", "video/mp4",
                        false, true, null, null,
                        TdApi.File(i, 5_000_000L, 5_000_000L, null, null)
                    )
                    TdApi.MessageVideo(
                        video, emptyArray(), emptyArray(), null, 0,
                        TdApi.FormattedText("Aula $i", emptyArray()), false, false, false
                    )
                }
            }
            messages.add(msg)
        }

        val startNs = System.nanoTime()
        val parsed = ModuleParser.parseMessagesToLessons(
            chatId = 999L,
            rawMessages = messages,
            existingLessonsById = emptyMap()
        )
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertEquals(4900, parsed.lessons.size)
        assertEquals("Módulo 1 - Tema", parsed.lessons.first().moduleName)
        assertTrue(parsed.lessons.first().orderIndex == 0)
        assertTrue(parsed.lessons.last().orderIndex == 4899)
        println("BENCHMARK ModuleParser 5,000 messages: ${elapsedMs}ms")
        assertTrue("ModuleParser 5000 msgs took too long: ${elapsedMs}ms", elapsedMs < 1_000L)
    }
}
