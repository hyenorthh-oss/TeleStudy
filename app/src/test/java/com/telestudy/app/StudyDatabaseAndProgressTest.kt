package com.telestudy.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.telestudy.app.data.local.TeleStudyDatabase
import com.telestudy.app.data.local.entity.CourseEntity
import com.telestudy.app.data.local.entity.LessonEntity
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.data.telegram.ModuleParser
import com.telestudy.app.ui.util.StreakCalculator
import com.telestudy.app.ui.viewmodel.CourseDetailViewModel
import com.telestudy.app.ui.viewmodel.toUiModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class StudyDatabaseAndProgressTest {

    private lateinit var context: Context
    private lateinit var db: TeleStudyDatabase
    private lateinit var repository: StudyRepository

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
            lessonNoteDao = db.lessonNoteDao()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun initialMetricsStartStrictlyAtZero() = runBlocking {
        val logs = repository.observeStudyLogs().first()
        val summary = StreakCalculator.calculate(logs)

        assertTrue(logs.isEmpty())
        assertEquals(0, summary.currentStreakDays)
        assertEquals(0, summary.bestStreakDays)
        assertEquals(0, summary.totalMinutes)
        assertEquals(0, summary.totalLessonsCompleted)

        val courses = repository.observeCourses().first()
        assertTrue(courses.isEmpty())
    }

    @Test
    fun roomPersistsLessonsCalculates90PercentCompletionAndUpdatesCourseStats() = runBlocking {
        val chatId = 1001L
        val lessons = (1..10).map { idx ->
            LessonEntity(
                messageId = idx.toLong(),
                chatId = chatId,
                moduleName = if (idx <= 5) "Módulo 01" else "Módulo 02",
                orderIndex = idx - 1,
                title = "Aula $idx",
                caption = "",
                durationSeconds = 100L,
                fileId = idx,
                fileSize = 1024L * 1024L
            )
        }
        db.courseDao().upsertCourse(
            CourseEntity(
                chatId = chatId,
                originalTelegramTitle = "Curso Teste",
                customTitle = "Curso Teste",
                totalDurationSeconds = 1000L,
                totalLessons = 10
            )
        )
        db.lessonDao().upsertLessons(lessons)

        // 50% watched -> should not auto-complete
        repository.saveLessonProgress(messageId = 1L, positionMs = 50_000L, durationMs = 100_000L)
        val partialLesson = db.lessonDao().getLesson(1L)!!
        assertFalse(partialLesson.isCompleted)
        assertEquals(50_000L, partialLesson.lastPositionMs)

        // 90% watched -> should auto-complete and log 1 completed lesson
        repository.saveLessonProgress(messageId = 1L, positionMs = 90_000L, durationMs = 100_000L)
        val completedLesson = db.lessonDao().getLesson(1L)!!
        assertTrue(completedLesson.isCompleted)

        val updatedCourse = db.courseDao().getCourse(chatId)!!.toUiModel()
        assertEquals(1, updatedCourse.completedLessons)
        assertEquals(10, updatedCourse.totalLessons)
        assertEquals(10, updatedCourse.completionPercent)

        val logs = repository.observeStudyLogs().first()
        val streak = StreakCalculator.calculate(logs, LocalDate.now().toEpochDay())
        assertEquals(1, streak.currentStreakDays)
        assertEquals(1, streak.totalLessonsCompleted)
    }

    @Test
    fun moduleParserGroupsHeadersAndHashtagsInChronologicalOrder() {
        val headerMsg = TdApi.Message().apply {
            id = 10L
            content = TdApi.MessageText(TdApi.FormattedText("Módulo 02 - Avançado", emptyArray()), null, null)
        }
        val video1 = TdApi.Video(
            120,
            1280,
            720,
            "aula1.mp4",
            "video/mp4",
            false,
            true,
            null,
            null,
            TdApi.File(501, 2048L, 2048L, null, null)
        )
        val videoMsg1 = TdApi.Message().apply {
            id = 5L
            content = TdApi.MessageVideo(
                video1,
                emptyArray(),
                emptyArray(),
                null,
                0,
                TdApi.FormattedText("Aula Intro", emptyArray()),
                false,
                false,
                false
            )
        }
        val video2 = TdApi.Video(
            240,
            1280,
            720,
            "aula2.mp4",
            "video/mp4",
            false,
            true,
            null,
            null,
            TdApi.File(502, 4096L, 4096L, null, null)
        )
        val videoMsg2 = TdApi.Message().apply {
            id = 15L
            content = TdApi.MessageVideo(
                video2,
                emptyArray(),
                emptyArray(),
                null,
                0,
                TdApi.FormattedText("Aula Avançada", emptyArray()),
                false,
                false,
                false
            )
        }

        // Pass newest-first like TDLib GetChatHistory
        val parsed = ModuleParser.parseMessagesToLessons(
            chatId = 99L,
            rawMessages = listOf(videoMsg2, headerMsg, videoMsg1),
            existingLessonsById = emptyMap()
        )

        assertEquals(2, parsed.lessons.size)
        assertEquals("Módulo 01", parsed.lessons[0].moduleName)
        assertEquals("Aula Intro", parsed.lessons[0].title)
        assertEquals("Módulo 02 - Avançado", parsed.lessons[1].moduleName)
        assertEquals("Aula Avançada", parsed.lessons[1].title)
    }

    @Test
    fun courseDetailViewModelCollapsesModulesExceptActiveLessonModule() = runBlocking {
        val chatId = 2002L
        db.courseDao().upsertCourse(
            CourseEntity(
                chatId = chatId,
                originalTelegramTitle = "Curso Grande",
                customTitle = "Curso Grande",
                totalLessons = 100,
                totalDurationSeconds = 100 * 600L
            )
        )
        val lessons = (1..100).map { i ->
            val modIdx = ((i - 1) / 20) + 1
            LessonEntity(
                messageId = i.toLong(),
                chatId = chatId,
                moduleName = "Módulo 0$modIdx",
                orderIndex = i - 1,
                title = "Aula $i",
                caption = "",
                durationSeconds = 600L,
                fileId = i,
                fileSize = 100_000L,
                // Active lesson in Módulo 03
                lastPositionMs = if (i == 45) 120_000L else 0L
            )
        }
        db.lessonDao().upsertLessons(lessons)

        val vm = CourseDetailViewModel(chatId = chatId, repository = repository)
        val state = vm.uiState.first { it.modules.isNotEmpty() }

        assertEquals(5, state.modules.size)
        assertEquals(100, state.linearLessons.size)
        assertFalse(state.modules[0].isExpanded)
        assertFalse(state.modules[1].isExpanded)
        assertTrue(state.modules[2].isExpanded) // Módulo 03
        assertFalse(state.modules[3].isExpanded)
        assertFalse(state.modules[4].isExpanded)
    }
}
