package com.telestudy.app

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.telestudy.app.data.backup.BackupManager
import com.telestudy.app.data.local.TeleStudyDatabase
import com.telestudy.app.data.local.entity.CourseEntity
import com.telestudy.app.data.local.entity.LessonEntity
import com.telestudy.app.data.local.entity.LessonNoteEntity
import com.telestudy.app.data.preferences.UserPreferences
import com.telestudy.app.data.preferences.UserPreferencesRepository
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.data.telegram.OfflineDownloadManager
import com.telestudy.app.data.telegram.TdLibManager
import com.telestudy.app.ui.theme.TeleStudyTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TeleStudyNavigationUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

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
            lessonNoteDao = db.lessonNoteDao()
        )
        tdLibManager = TdLibManager(
            context = context,
            preferencesRepository = preferencesRepository,
            courseDao = db.courseDao(),
            lessonDao = db.lessonDao()
        )
        offlineDownloadManager = OfflineDownloadManager(tdLibManager)
        backupManager = BackupManager(context, db)

        runBlocking {
            val chatId = 777L
            db.courseDao().upsertCourse(
                CourseEntity(
                    chatId = chatId,
                    originalTelegramTitle = "Engenharia Android",
                    customTitle = "Engenharia Android",
                    totalDurationSeconds = 100 * 600L,
                    totalLessons = 100
                )
            )
            val lessons = (1..100).map { i ->
                val modIdx = ((i - 1) / 25) + 1
                LessonEntity(
                    messageId = i.toLong(),
                    chatId = chatId,
                    moduleName = "Módulo 0$modIdx",
                    orderIndex = i - 1,
                    title = "Aula $i - Performance",
                    caption = "",
                    durationSeconds = 600L,
                    fileId = i,
                    fileSize = 2_000_000L
                )
            }
            db.lessonDao().upsertLessons(lessons)
            db.lessonNoteDao().insertNote(
                LessonNoteEntity(
                    lessonMessageId = 75L,
                    timestampMs = 45_000L,
                    content = "Revisar coroutines dispatcher",
                    createdAt = 1000L
                )
            )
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
    }

    @After
    fun tearDown() {
        composeRule.waitForIdle()
        runCatching {
            composeRule.activityRule.scenario.close()
        }
        Thread.sleep(150L)
        db.close()
    }

    @Test
    fun bottomTabsNavigateSmoothlyAcrossAllFourScreens() {
        composeRule.onNodeWithText("TeleStudy").assertIsDisplayed()

        composeRule.onNodeWithText("Cronograma").performClick()
        composeRule.onNodeWithText("Matéria").assertIsDisplayed()

        composeRule.onNodeWithText("Cronômetro").performClick()
        composeRule.onNodeWithText("Cronômetro de Foco").assertIsDisplayed()

        composeRule.onNodeWithText("Estatísticas").performClick()
        composeRule.onNodeWithText("Consistência de Estudos").assertIsDisplayed()

        composeRule.onNodeWithText("Cursos").performClick()
        composeRule.onNodeWithText("Engenharia Android").assertIsDisplayed()
    }

    @Test
    fun openCourseWith100LessonsSearchByNoteAndBackNavigateFromPlayer() {
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Engenharia Android").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Engenharia Android").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Módulo 01").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Aula 1 - Performance").assertIsDisplayed()

        // Test fast in-course search matching saved note in Aula 75
        composeRule.onNodeWithContentDescription("Buscar no curso").performClick()
        composeRule.onNodeWithText("Buscar aula, módulo ou anotação...").performTextInput("dispatcher")
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Aula 75 - Performance").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Aula 75 - Performance").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Limpar busca").performClick()
        composeRule.onNodeWithContentDescription("Buscar no curso").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Aula 1 - Performance").fetchSemanticsNodes().isNotEmpty()
        }

        // Open LessonPlayerScreen
        composeRule.onNodeWithText("Aula 1 - Performance").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Anotações Rápidas").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Segundo Plano / Áudio").assertIsDisplayed()

        // Top back button returns immediately to CourseDetailScreen
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Criar Módulo").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Criar Módulo").assertIsDisplayed()

        // Re-open lesson, enter fullscreen, press system back -> portrait, press system back -> CourseDetailScreen
        composeRule.onNodeWithText("Aula 1 - Performance").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Anotações Rápidas").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithContentDescription("Tela cheia").performClick()
        composeRule.onNodeWithText("Anotações Rápidas").assertDoesNotExist()

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Anotações Rápidas").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Criar Módulo").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Criar Módulo").assertIsDisplayed()
    }
}
