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
import com.telestudy.app.data.telegram.OfflineDownloadGateway
import com.telestudy.app.data.telegram.OfflineDownloadManager
import com.telestudy.app.data.telegram.OfflineDownloadRequest
import com.telestudy.app.data.telegram.OfflineStatus
import com.telestudy.app.ui.viewmodel.CourseDetailViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TeleStudyV11FeaturesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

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
            lessonNoteDao = db.lessonNoteDao()
        )
        backupManager = BackupManager(context, db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun courseSearchFiltersByTitleModuleAndSavedNotes() = runBlocking {
        val chatId = 500L
        db.courseDao().upsertCourse(
            CourseEntity(
                chatId = chatId,
                originalTelegramTitle = "Matemática Completa",
                customTitle = "Matemática Completa",
                totalLessons = 3
            )
        )
        db.lessonDao().upsertLessons(
            listOf(
                LessonEntity(1L, chatId, "Álgebra", 0, "Equações de 1º Grau", "", 300L, fileId = 10, fileSize = 100L),
                LessonEntity(2L, chatId, "Geometria", 1, "Triângulos", "", 300L, fileId = 11, fileSize = 100L),
                LessonEntity(3L, chatId, "Cálculo", 2, "Limites", "", 300L, fileId = 12, fileSize = 100L)
            )
        )
        db.lessonNoteDao().insertNote(
            LessonNoteEntity(lessonMessageId = 2L, timestampMs = 15_000L, content = "Fórmula de Bhaskara e Pitágoras", createdAt = 1L)
        )

        val vm = CourseDetailViewModel(chatId = chatId, repository = repository)
        vm.uiState.first { it.linearLessons.size == 3 }

        // Search by note content
        vm.setSearchQuery("Pitágoras")
        val noteMatch = vm.uiState.first { it.linearLessons.size == 1 }
        assertEquals(2L, noteMatch.linearLessons.first().messageId)

        // Search by module name
        vm.setSearchQuery("Cálculo")
        val moduleMatch = vm.uiState.first { it.linearLessons.size == 1 && it.linearLessons.first().messageId == 3L }
        assertEquals("Limites", moduleMatch.linearLessons.first().title)

        // Search by lesson title
        vm.setSearchQuery("Equações")
        val titleMatch = vm.uiState.first { it.linearLessons.size == 1 && it.linearLessons.first().messageId == 1L }
        assertEquals("Álgebra", titleMatch.linearLessons.first().moduleName)
    }

    @Test
    fun offlineBatchQueueDownloadsSequentiallyOneAtATime() = runBlocking {
        val updates = MutableSharedFlow<TdApi.File>(extraBufferCapacity = 32)
        val activeDownloads = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val filesById = HashMap<Int, TdApi.File>()

        val gateway = object : OfflineDownloadGateway {
            override val fileUpdatesFlow: Flow<TdApi.File> = updates

            override suspend fun resolveFreshLessonFile(
                chatId: Long,
                messageId: Long,
                fallbackFileId: Int
            ): TdApi.File {
                val diskFile = tempFolder.newFile("lesson_$fallbackFileId.mp4")
                diskFile.writeBytes(ByteArray(100))
                val tdFile = TdApi.File(
                    fallbackFileId,
                    100L,
                    100L,
                    TdApi.LocalFile(diskFile.absolutePath, true, true, false, false, 0L, 0L, 0L),
                    null
                )
                filesById[fallbackFileId] = tdFile
                return tdFile
            }

            override suspend fun startPriorityDownload(fileId: Int, priority: Int): TdApi.File? {
                val concurrent = activeDownloads.incrementAndGet()
                maxConcurrent.set(maxOf(maxConcurrent.get(), concurrent))
                delay(40L)
                val existing = filesById[fileId]!!
                val completed = TdApi.File(
                    fileId,
                    100L,
                    100L,
                    TdApi.LocalFile(existing.local.path, true, true, false, true, 0L, 100L, 100L),
                    null
                )
                filesById[fileId] = completed
                activeDownloads.decrementAndGet()
                updates.emit(completed)
                return completed
            }

            override suspend fun getFileInfo(fileId: Int): TdApi.File? = filesById[fileId]
            override suspend fun deleteFile(fileId: Int) { filesById.remove(fileId) }
            override suspend fun cancelDownload(fileId: Int) {}
        }

        val manager = OfflineDownloadManager(gateway)
        val requests = listOf(
            OfflineDownloadRequest(1L, 101L, 201),
            OfflineDownloadRequest(1L, 102L, 202),
            OfflineDownloadRequest(1L, 103L, 203)
        )
        manager.enqueueBatch(requests)

        val finalMap = manager.states.first { map ->
            map.size == 3 && map.values.all { it.status == OfflineStatus.DOWNLOADED }
        }
        assertEquals(1, maxConcurrent.get())
        assertEquals(OfflineStatus.DOWNLOADED, finalMap[101L]?.status)
        assertEquals(OfflineStatus.DOWNLOADED, finalMap[102L]?.status)
        assertEquals(OfflineStatus.DOWNLOADED, finalMap[103L]?.status)
    }

    @Test
    fun backupSerializesAllRoomTablesAndRestoresAtomically() = runBlocking {
        db.courseDao().upsertCourse(
            CourseEntity(
                chatId = 900L,
                originalTelegramTitle = "Original",
                customTitle = "Curso Personalizado",
                viewMode = CourseEntity.VIEW_MODE_LINEAR,
                dailyGoalMinutes = 60,
                totalDurationSeconds = 1200L,
                watchedDurationSeconds = 600L,
                totalLessons = 2,
                completedLessons = 1
            )
        )
        db.lessonDao().upsertLessons(
            listOf(
                LessonEntity(10L, 900L, "Módulo Custom", 0, "Aula A", "cap", 600L, fileId = 55, fileSize = 500L, lastPositionMs = 600_000L, isCompleted = true),
                LessonEntity(11L, 900L, "Módulo Custom", 1, "Aula B", "cap", 600L, fileId = 56, fileSize = 500L, lastPositionMs = 120_000L, isCompleted = false)
            )
        )
        val subjectId = db.scheduleDao().insertSubject(
            StudySubjectEntity(id = 1L, name = "Física", shortName = "FÍS", colorHex = 0xFF10B981L, linkedCourseChatId = 900L)
        )
        db.scheduleDao().insertSlot(
            ScheduleSlotEntity(id = 1L, dayOfWeek = 2, subjectId = subjectId, orderIndex = 0, targetMinutes = 50, completedDateEpochDay = 20000L)
        )
        db.studyLogDao().upsertLog(StudyLogEntity(dateEpochDay = 20000L, minutesStudied = 50, lessonsCompleted = 1))
        db.lessonNoteDao().insertNote(LessonNoteEntity(id = 1L, lessonMessageId = 10L, timestampMs = 30_000L, content = "Ponto importante", createdAt = 1234L))

        val (json, exportSummary) = backupManager.serializeDatabaseToJson()
        assertEquals(1, exportSummary.coursesCount)
        assertEquals(2, exportSummary.lessonsCount)
        assertEquals(1, exportSummary.notesCount)

        // Wipe database completely
        db.clearAllTables()
        assertTrue(db.courseDao().getAllCoursesSync().isEmpty())
        assertTrue(db.lessonDao().getAllLessonsSync().isEmpty())

        // Restore from JSON
        val restoreSummary = backupManager.restoreDatabaseFromJson(json)
        assertEquals(1, restoreSummary.coursesCount)
        assertEquals(2, restoreSummary.lessonsCount)
        assertEquals(1, restoreSummary.subjectsCount)
        assertEquals(1, restoreSummary.slotsCount)
        assertEquals(1, restoreSummary.logsCount)
        assertEquals(1, restoreSummary.notesCount)

        val restoredCourse = db.courseDao().getCourse(900L)!!
        assertEquals("Curso Personalizado", restoredCourse.customTitle)
        assertEquals(60, restoredCourse.dailyGoalMinutes)

        val completedLessons = db.lessonDao().getCompletedLessons()
        assertEquals(1, completedLessons.size)
        assertEquals(10L, completedLessons.first().messageId)
        assertEquals("Ponto importante", db.lessonNoteDao().getAllNotesSync().first().content)
    }

    @Test
    fun completedLessonsQueryTargetsOnlyFinishedLessonsForSelectiveCacheClear() = runBlocking {
        val chatId = 321L
        db.courseDao().upsertCourse(
            CourseEntity(chatId = chatId, originalTelegramTitle = "Cache Test", customTitle = "Cache Test")
        )
        db.lessonDao().upsertLessons(
            listOf(
                LessonEntity(1L, chatId, "M1", 0, "Concluída 1", "", 100L, fileId = 701, fileSize = 100L, isCompleted = true),
                LessonEntity(2L, chatId, "M1", 1, "Em andamento", "", 100L, fileId = 702, fileSize = 100L, isCompleted = false),
                LessonEntity(3L, chatId, "M1", 2, "Concluída 2", "", 100L, fileId = 703, fileSize = 100L, isCompleted = true)
            )
        )

        val completedIds = db.lessonDao().getCompletedLessons().map { it.fileId }.toSet()
        assertEquals(setOf(701, 703), completedIds)
        assertFalse(completedIds.contains(702))
        // Progress remains untouched in Room
        assertEquals(3, db.lessonDao().getLessonsForCourse(chatId).size)
    }
}
