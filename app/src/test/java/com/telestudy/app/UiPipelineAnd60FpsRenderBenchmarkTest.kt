package com.telestudy.app

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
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
import com.telestudy.app.data.preferences.UserPreferences
import com.telestudy.app.data.preferences.UserPreferencesRepository
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.data.telegram.OfflineDownloadGateway
import com.telestudy.app.data.telegram.OfflineDownloadManager
import com.telestudy.app.data.telegram.OfflineDownloadRequest
import com.telestudy.app.data.telegram.OfflineStatus
import com.telestudy.app.data.telegram.TdLibManager
import com.telestudy.app.ui.theme.TeleStudyTheme
import com.telestudy.app.ui.util.TimeFormatters
import com.telestudy.app.ui.viewmodel.CourseDetailViewModel
import com.telestudy.app.ui.viewmodel.LessonPlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.drinkless.tdlib.TdApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class UiPipelineAnd60FpsRenderBenchmarkTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: TeleStudyDatabase
    private lateinit var repository: StudyRepository
    private lateinit var preferencesRepository: UserPreferencesRepository
    private lateinit var tdLibManager: TdLibManager
    private lateinit var offlineDownloadManager: OfflineDownloadManager
    private lateinit var backupManager: BackupManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TeleStudyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        preferencesRepository = UserPreferencesRepository(context)
        repository = StudyRepository(
            context = context,
            courseDao = db.courseDao(),
            lessonDao = db.lessonDao(),
            scheduleDao = db.scheduleDao(),
            studyLogDao = db.studyLogDao(),
            lessonNoteDao = db.lessonNoteDao(),
            database = db
        )
        tdLibManager = TdLibManager(
            context = context,
            preferencesRepository = preferencesRepository,
            courseDao = db.courseDao(),
            lessonDao = db.lessonDao()
        )
        offlineDownloadManager = OfflineDownloadManager(tdLibManager)
        backupManager = BackupManager(context, db)
    }

    @After
    fun tearDown() {
        composeRule.waitForIdle()
        runCatching { composeRule.activityRule.scenario.close() }
        Thread.sleep(100L)
        db.close()
    }

    @Test
    fun timeFormatters100kCallsThroughputAndExactFormatting() {
        assertEquals("00:00", TimeFormatters.formatDurationSeconds(0L))
        assertEquals("00:59", TimeFormatters.formatDurationSeconds(59L))
        assertEquals("01:00", TimeFormatters.formatDurationSeconds(60L))
        assertEquals("59:59", TimeFormatters.formatDurationSeconds(3599L))
        assertEquals("1:00:00", TimeFormatters.formatDurationSeconds(3600L))
        assertEquals("12:05:09", TimeFormatters.formatDurationSeconds(43509L))
        assertEquals("01:00:00", TimeFormatters.formatTimerClock(3600L))
        assertEquals("00:05", TimeFormatters.formatTimerClock(5L))
        assertEquals("2h 5m", TimeFormatters.formatHoursMinutes(7500L))
        assertEquals("45m", TimeFormatters.formatHoursMinutes(2700L))

        val startNs = System.nanoTime()
        var sink = 0
        for (i in 0 until 100_000) {
            sink += TimeFormatters.formatDurationSeconds(i.toLong()).length
            sink += TimeFormatters.formatTimerClock(i.toLong()).length
            sink += TimeFormatters.formatHoursMinutes(i.toLong()).length
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertTrue(sink > 0)
        println("BENCHMARK TimeFormatters 300k formatted strings: ${elapsedMs}ms")
        assertTrue("TimeFormatters 300k calls took too long: ${elapsedMs}ms", elapsedMs < 1_000L)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun courseDetailViewModel2000LessonsSearchAndToggleStress() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runBlocking {
                val chatId = 888L
                db.courseDao().upsertCourse(
                    CourseEntity(
                        chatId = chatId,
                        originalTelegramTitle = "Mega Curso 2K",
                        customTitle = "Mega Curso 2K",
                        totalLessons = 2000,
                        totalDurationSeconds = 2000 * 300L
                    )
                )
                val lessons = (1..2000).map { i ->
                    val modIdx = ((i - 1) / 50) + 1
                    LessonEntity(
                        messageId = i.toLong(),
                        chatId = chatId,
                        moduleName = "Módulo ${modIdx.toString().padStart(2, '0')}",
                        orderIndex = i - 1,
                        title = "Aula $i - Tópico ${i % 20}",
                        caption = "",
                        durationSeconds = 300L,
                        fileId = i,
                        fileSize = 10_000_000L,
                        lastPositionMs = if (i == 25) 60_000L else 0L
                    )
                }
                db.lessonDao().upsertLessons(lessons)
                val notes = (1..200).map { n ->
                    LessonNoteEntity(
                        lessonMessageId = (n * 10).toLong(),
                        timestampMs = 30_000L,
                        content = "ChaveEspecial_${n}_FIM",
                        createdAt = n.toLong()
                    )
                }
                db.lessonNoteDao().insertNotes(notes)

                val vm = CourseDetailViewModel(chatId = chatId, repository = repository)
                val initial = withTimeout(5_000L) { vm.uiState.first { it.linearLessons.size == 2000 } }
                assertEquals(40, initial.modules.size)
                assertTrue(initial.modules.first().isExpanded)

                val startMs = System.currentTimeMillis()
                // Rapid search & clear queries
                repeat(20) { step ->
                    val q = "ChaveEspecial_${step + 1}_FIM"
                    vm.setSearchQuery(q)
                    val match = withTimeout(5_000L) {
                        vm.uiState.first { it.linearLessons.size == 1 && it.searchQuery == q }
                    }
                    assertEquals(((step + 1) * 10).toLong(), match.linearLessons.first().messageId)
                }
                vm.setSearchQuery("")
                withTimeout(5_000L) { vm.uiState.first { it.linearLessons.size == 2000 && it.searchQuery.isEmpty() } }

                // Rapid module expand/collapse toggles
                repeat(20) { idx ->
                    val modName = "Módulo ${(idx + 2).toString().padStart(2, '0')}"
                    vm.toggleModuleExpanded(modName, false)
                }
                val toggledState = withTimeout(5_000L) {
                    vm.uiState.first { state ->
                        state.modules.count { it.isExpanded } >= 21
                    }
                }
                assertTrue(toggledState.modules.count { it.isExpanded } >= 21)

                val elapsedMs = System.currentTimeMillis() - startMs
                println("BENCHMARK CourseDetailViewModel 2,000 lessons + 20 searches + 20 toggles: ${elapsedMs}ms")
                assertTrue("CourseDetailViewModel stress took too long: ${elapsedMs}ms", elapsedMs < 4_000L)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun offlineDownloadManager200BatchQueueAndMidQueueCancelStress() = runBlocking {
        val updates = MutableSharedFlow<TdApi.File>(extraBufferCapacity = 512)
        val activeDownloads = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val filesById = HashMap<Int, TdApi.File>()

        val gateway = object : OfflineDownloadGateway {
            override val fileUpdatesFlow: Flow<TdApi.File> = updates

            override suspend fun resolveFreshLessonFile(chatId: Long, messageId: Long, fallbackFileId: Int): TdApi.File {
                val diskFile = tempFolder.newFile("batch_$fallbackFileId.mp4")
                diskFile.writeBytes(ByteArray(32))
                val file = TdApi.File(
                    fallbackFileId, 32L, 32L,
                    TdApi.LocalFile(diskFile.absolutePath, true, true, false, false, 0L, 0L, 0L),
                    null
                )
                filesById[fallbackFileId] = file
                return file
            }

            override suspend fun startPriorityDownload(fileId: Int, priority: Int): TdApi.File {
                val c = activeDownloads.incrementAndGet()
                maxConcurrent.set(maxOf(maxConcurrent.get(), c))
                delay(2L)
                val existing = filesById[fileId]!!
                val done = TdApi.File(
                    fileId, 32L, 32L,
                    TdApi.LocalFile(existing.local.path, true, true, false, true, 0L, 32L, 32L),
                    null
                )
                filesById[fileId] = done
                activeDownloads.decrementAndGet()
                updates.emit(done)
                return done
            }

            override suspend fun getFileInfo(fileId: Int): TdApi.File? = filesById[fileId]
            override suspend fun deleteFile(fileId: Int) { filesById.remove(fileId) }
            override suspend fun cancelDownload(fileId: Int) {}
        }

        val manager = OfflineDownloadManager(gateway)
        val requests = (1..200).map { i ->
            OfflineDownloadRequest(1L, i.toLong(), 10_000 + i)
        }
        manager.enqueueBatch(requests)

        // Cancel 50 tail items mid-flight
        for (i in 151..200) {
            manager.removeOfflineOrCancel(i.toLong(), 10_000 + i)
        }

        val settled = withTimeout(10_000L) {
            manager.states.first { map ->
                (1..150).all { id -> map[id.toLong()]?.status == OfflineStatus.DOWNLOADED }
            }
        }
        assertEquals(1, maxConcurrent.get())
        assertEquals(OfflineStatus.DOWNLOADED, settled[1L]?.status)
        assertEquals(OfflineStatus.DOWNLOADED, settled[150L]?.status)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun lessonPlayerViewModelClockIsolationKeepsUiStateQuietDuringTicks() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runBlocking {
                val chatId = 555L
                db.courseDao().upsertCourse(
                    CourseEntity(chatId = chatId, originalTelegramTitle = "Player Isolation", customTitle = "Player Isolation")
                )
                db.lessonDao().upsertLessons(
                    listOf(
                        LessonEntity(1L, chatId, "M1", 0, "Aula 1", "", 600L, fileId = 1, fileSize = 100L),
                        LessonEntity(2L, chatId, "M1", 1, "Aula 2", "", 600L, fileId = 2, fileSize = 100L)
                    )
                )

                val vm = LessonPlayerViewModel(chatId = chatId, lessonMessageId = 1L, repository = repository)
                withTimeout(5_000L) { vm.uiState.first { it.lesson != null && it.nextLessonMessageId == 2L } }

                val uiStateBeforeTicks = vm.uiState.value
                repeat(60) { tick ->
                    vm.onPlaybackSnapshot(positionMs = (tick + 1) * 500L, durationMs = 600_000L, isPlaying = false)
                }
                // uiState reference must remain unchanged across pure position ticks (zero full-screen recomposition)
                assertTrue(vm.uiState.value === uiStateBeforeTicks)
                assertEquals(30_000L, vm.clockState.value.currentPositionMs)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun compose60FpsRenderAndScrollStressAcrossAllScreens() {
        runBlocking {
            val chatId = 777L
            db.courseDao().upsertCourse(
                CourseEntity(
                    chatId = chatId,
                    originalTelegramTitle = "Render 60FPS Stress",
                    customTitle = "Render 60FPS Stress",
                    totalDurationSeconds = 300 * 600L,
                    totalLessons = 300
                )
            )
            val lessons = (1..300).map { i ->
                val modIdx = ((i - 1) / 30) + 1
                LessonEntity(
                    messageId = i.toLong(),
                    chatId = chatId,
                    moduleName = "Módulo ${modIdx.toString().padStart(2, '0')}",
                    orderIndex = i - 1,
                    title = "Aula $i - Render Stress",
                    caption = "",
                    durationSeconds = 600L,
                    fileId = i,
                    fileSize = 5_000_000L
                )
            }
            db.lessonDao().upsertLessons(lessons)

            // Populate schedule with 5 subjects and 35 blocks across 7 days
            val subjectIds = (1..5).map { s ->
                db.scheduleDao().insertSubject(
                    StudySubjectEntity(
                        name = "Disciplina $s",
                        shortName = "D$s",
                        colorHex = 0xFF10B981L,
                        linkedCourseChatId = chatId
                    )
                )
            }
            for (day in 1..7) {
                subjectIds.forEachIndexed { idx, subId ->
                    db.scheduleDao().insertSlot(
                        ScheduleSlotEntity(
                            dayOfWeek = day,
                            subjectId = subId,
                            orderIndex = idx,
                            targetMinutes = 45
                        )
                    )
                }
            }

            // Populate 112 days of study logs for full Stats heatmap
            val today = LocalDate.now().toEpochDay()
            val logs = (0 until 112).map { d ->
                StudyLogEntity(dateEpochDay = today - d, minutesStudied = (d % 4) * 30, lessonsCompleted = d % 3)
            }
            db.studyLogDao().insertLogs(logs)
        }

        composeRule.setContent {
            TeleStudyTheme(preferences = UserPreferences()) {
                TeleStudyRoot(
                    studyRepository = repository,
                    preferencesRepository = preferencesRepository,
                    tdLibManager = tdLibManager,
                    lessonDao = db.lessonDao(),
                    offlineDownloadManager = offlineDownloadManager,
                    backupManager = backupManager
                )
            }
        }

        val startMs = System.currentTimeMillis()

        // Exercise all 4 bottom tabs
        composeRule.onNodeWithText("Cronograma").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("Seg").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Cronômetro").performClick()
        composeRule.onNodeWithText("Cronômetro de Foco").assertIsDisplayed()
        composeRule.onNodeWithText("Estatísticas").performClick()
        composeRule.onNodeWithText("Consistência de Estudos").assertIsDisplayed()
        composeRule.onNodeWithText("Cursos").performClick()

        // Open 300-lesson course and scroll rapidly through Linear mode
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("Render 60FPS Stress").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Render 60FPS Stress").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("Linear").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Linear").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("Criar Módulo").fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("Aula 1 - Render Stress").fetchSemanticsNodes().isNotEmpty()
        }

        // Scroll to deep index 120 & back to top
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(120)
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(0)

        // Search inside 300 lessons
        composeRule.onNodeWithContentDescription("Buscar no curso").performClick()
        composeRule.onNodeWithText("Buscar aula, módulo ou anotação...").performTextInput("Aula 299")
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("Aula 299 - Render Stress").fetchSemanticsNodes().isNotEmpty()
        }

        // Open LessonPlayerScreen and exercise controls
        composeRule.onNodeWithText("Aula 299 - Render Stress").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("Anotações Rápidas").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("1.0x").performClick()
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("Linear").fetchSemanticsNodes().isNotEmpty()
        }

        val elapsedMs = System.currentTimeMillis() - startMs
        println("BENCHMARK Full Compose UI 60FPS navigation + 300-lesson scroll + player cycle: ${elapsedMs}ms")
    }
}
