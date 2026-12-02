package com.telestudy.app

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.telestudy.app.data.backup.BackupManager
import com.telestudy.app.data.local.dao.LessonDao
import com.telestudy.app.data.preferences.UserPreferences
import com.telestudy.app.data.preferences.UserPreferencesRepository
import com.telestudy.app.data.repository.StudyRepository
import com.telestudy.app.data.telegram.OfflineDownloadManager
import com.telestudy.app.data.telegram.TdLibManager
import com.telestudy.app.ui.screens.AppearanceAccountScreen
import com.telestudy.app.ui.screens.CourseDetailScreen
import com.telestudy.app.ui.screens.CoursesScreen
import com.telestudy.app.ui.screens.LessonPlayerScreen
import com.telestudy.app.ui.screens.ScheduleScreen
import com.telestudy.app.ui.screens.StatsScreen
import com.telestudy.app.ui.screens.TimerScreen
import com.telestudy.app.ui.theme.TeleStudyTheme
import com.telestudy.app.ui.viewmodel.AppearanceViewModel
import com.telestudy.app.ui.viewmodel.CourseDetailViewModel
import com.telestudy.app.ui.viewmodel.CoursesViewModel
import com.telestudy.app.ui.viewmodel.LessonPlayerViewModel
import com.telestudy.app.ui.viewmodel.ScheduleViewModel
import com.telestudy.app.ui.viewmodel.StatsViewModel
import com.telestudy.app.ui.viewmodel.TimerViewModel
import kotlinx.coroutines.flow.MutableStateFlow

internal object Routes {
    const val COURSES = "courses"
    const val SCHEDULE = "schedule"
    const val TIMER = "timer"
    const val STATS = "stats"
    const val APPEARANCE = "appearance"
    const val COURSE_DETAIL = "course/{chatId}"
    const val PLAYER = "player/{chatId}/{messageId}"

    fun courseDetail(chatId: Long) = "course/$chatId"
    fun player(chatId: Long, messageId: Long) = "player/$chatId/$messageId"
}

private enum class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    COURSES(Routes.COURSES, "Cursos", Icons.Rounded.VideoLibrary),
    SCHEDULE(Routes.SCHEDULE, "Cronograma", Icons.Rounded.CalendarViewWeek),
    TIMER(Routes.TIMER, "Cronômetro", Icons.Rounded.Timer),
    STATS(Routes.STATS, "Estatísticas", Icons.Rounded.BarChart)
}

class MainActivity : ComponentActivity() {

    private val isInPipFlow = MutableStateFlow(false)
    private var shouldAutoEnterPip = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as TeleStudyApplication

        setContent {
            val preferences by app.preferencesRepository.preferencesFlow
                .collectAsStateWithLifecycle(initialValue = UserPreferences())
            val isInPip by isInPipFlow.collectAsStateWithLifecycle()

            TeleStudyTheme(preferences = preferences) {
                TeleStudyRoot(
                    studyRepository = app.studyRepository,
                    preferencesRepository = app.preferencesRepository,
                    tdLibManager = app.tdLibManager,
                    lessonDao = app.database.lessonDao(),
                    offlineDownloadManager = app.offlineDownloadManager,
                    backupManager = app.backupManager,
                    isInPip = isInPip,
                    onActivePlaybackChanged = { active -> shouldAutoEnterPip = active }
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (shouldAutoEnterPip && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipFlow.value = isInPictureInPictureMode
    }
}

@Composable
internal fun TeleStudyRoot(
    studyRepository: StudyRepository,
    preferencesRepository: UserPreferencesRepository,
    tdLibManager: TdLibManager,
    lessonDao: LessonDao,
    offlineDownloadManager: OfflineDownloadManager,
    backupManager: BackupManager,
    isInPip: Boolean = false,
    onActivePlaybackChanged: (Boolean) -> Unit = {},
    navController: NavHostController = rememberNavController()
) {
    val palette = TeleStudyTheme.palette
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val timerViewModel: TimerViewModel = viewModel(
        factory = TimerViewModel.Factory(studyRepository)
    )

    val showBottomBar = !isInPip && BottomTab.entries.any { it.route == currentRoute }

    Scaffold(
        containerColor = palette.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = palette.surfaceCard,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .border(TeleStudyTheme.metrics.hairlineBorder, palette.border)
                        .navigationBarsPadding()
                ) {
                    BottomTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    navController.navigate(tab.route) {
                                        popUpTo(Routes.COURSES) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label
                                )
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = palette.accent,
                                selectedTextColor = palette.accent,
                                unselectedIconColor = palette.textMuted,
                                unselectedTextColor = palette.textMuted,
                                indicatorColor = palette.accent.copy(alpha = 0.14f)
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        val contentModifier = if (isInPip) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .fillMaxSize()
                .background(palette.background)
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding())
        }

        Box(modifier = contentModifier) {
            NavHost(
                navController = navController,
                startDestination = Routes.COURSES,
                enterTransition = { fadeIn(animationSpec = tween(160)) },
                exitTransition = { fadeOut(animationSpec = tween(160)) },
                popEnterTransition = { fadeIn(animationSpec = tween(160)) },
                popExitTransition = { fadeOut(animationSpec = tween(160)) }
            ) {
                composable(Routes.COURSES) {
                    val vm: CoursesViewModel = viewModel(
                        factory = CoursesViewModel.Factory(studyRepository, tdLibManager)
                    )
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    CoursesScreen(
                        uiState = state,
                        onOpenCourse = { chatId ->
                            navController.navigate(Routes.courseDetail(chatId))
                        },
                        onOpenSettings = {
                            navController.navigate(Routes.APPEARANCE)
                        },
                        onSearchChats = vm::searchChats,
                        onImportCourse = vm::importCourse,
                        onSaveCustomization = vm::updateCourseCustomization,
                        onUpdateDailyGoal = vm::updateDailyGoal,
                        onDeleteCourse = vm::deleteCourse,
                        onSubmitApiParameters = vm::submitApiParameters,
                        onSubmitPhone = vm::submitPhone,
                        onSubmitCode = vm::submitCode,
                        onSubmitPassword = vm::submitPassword
                    )
                }

                composable(Routes.SCHEDULE) {
                    val vm: ScheduleViewModel = viewModel(
                        factory = ScheduleViewModel.Factory(studyRepository)
                    )
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    ScheduleScreen(
                        uiState = state,
                        onSelectSlot = vm::selectSlot,
                        onCreateSubject = vm::createSubject,
                        onAddSlot = vm::addSlot,
                        onToggleCompleted = vm::toggleSelectedCompleted,
                        onStartFocus = { slot ->
                            timerViewModel.startFocusSession(
                                label = slot.subjectName,
                                targetMinutes = slot.targetMinutes,
                                courseChatId = slot.linkedCourseChatId
                            )
                            navController.navigate(Routes.TIMER) {
                                popUpTo(Routes.COURSES) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onRemoveSlot = vm::removeSlot
                    )
                }

                composable(Routes.TIMER) {
                    val state by timerViewModel.uiState.collectAsStateWithLifecycle()
                    TimerScreen(
                        uiState = state,
                        onSelectMode = timerViewModel::setMode,
                        onSelectPomodoroMinutes = timerViewModel::setPomodoroMinutes,
                        onLinkTarget = timerViewModel::linkToTarget,
                        onToggleRunPause = timerViewModel::toggleRunPause,
                        onFinishAndSave = timerViewModel::finishAndSave,
                        onReset = timerViewModel::reset
                    )
                }

                composable(Routes.STATS) {
                    val vm: StatsViewModel = viewModel(
                        factory = StatsViewModel.Factory(studyRepository)
                    )
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    StatsScreen(
                        uiState = state,
                        onSelectCell = vm::selectCell
                    )
                }

                composable(Routes.APPEARANCE) {
                    val vm: AppearanceViewModel = viewModel(
                        factory = AppearanceViewModel.Factory(
                            preferencesRepository = preferencesRepository,
                            tdLibManager = tdLibManager,
                            lessonDao = lessonDao,
                            offlineDownloadManager = offlineDownloadManager,
                            backupManager = backupManager
                        )
                    )
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    AppearanceAccountScreen(
                        uiState = state,
                        onBack = { navController.popBackStack() },
                        onSelectBaseTheme = vm::selectBaseTheme,
                        onSetAccentColor = vm::setAccentColor,
                        onSetCardCornerRadius = vm::setCardCornerRadius,
                        onClearCompletedCache = vm::clearCompletedLessonsCache,
                        onClearAllCache = vm::clearCache,
                        onExportBackup = vm::exportBackup,
                        onImportBackup = vm::importBackup,
                        onDismissBanner = vm::dismissBanner,
                        onLogoutTelegram = vm::logoutTelegram,
                        onSubmitApiParameters = vm::submitApiParameters,
                        onSubmitPhone = vm::submitPhone,
                        onSubmitCode = vm::submitCode,
                        onSubmitPassword = vm::submitPassword
                    )
                }

                composable(
                    route = Routes.COURSE_DETAIL,
                    arguments = listOf(navArgument("chatId") { type = NavType.LongType })
                ) { entry ->
                    val chatId = entry.arguments?.getLong("chatId") ?: 0L
                    val vm: CourseDetailViewModel = viewModel(
                        key = "course_detail_$chatId",
                        factory = CourseDetailViewModel.Factory(
                            chatId = chatId,
                            repository = studyRepository,
                            tdLibManager = tdLibManager,
                            offlineDownloadManager = offlineDownloadManager
                        )
                    )
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    CourseDetailScreen(
                        uiState = state,
                        onBack = { navController.popBackStack() },
                        onSearchQueryChanged = vm::setSearchQuery,
                        onSelectViewMode = vm::setViewMode,
                        onToggleModuleExpanded = vm::toggleModuleExpanded,
                        onCreateModule = vm::createModule,
                        onRenameModule = vm::renameModule,
                        onMoveLesson = vm::moveLessonToModule,
                        onRequestThumbnail = vm::requestThumbnail,
                        onRefreshOfflineStatus = vm::refreshOfflineStatus,
                        onDownloadSingleLesson = vm::downloadSingleLesson,
                        onDownloadBatchFromLesson = vm::downloadBatchFromLesson,
                        onRemoveOfflineLesson = vm::removeOfflineLesson,
                        onPlayLesson = { messageId ->
                            navController.navigate(Routes.player(chatId, messageId))
                        }
                    )
                }

                composable(
                    route = Routes.PLAYER,
                    arguments = listOf(
                        navArgument("chatId") { type = NavType.LongType },
                        navArgument("messageId") { type = NavType.LongType }
                    )
                ) { entry ->
                    val chatId = entry.arguments?.getLong("chatId") ?: 0L
                    val messageId = entry.arguments?.getLong("messageId") ?: 0L
                    val vm: LessonPlayerViewModel = viewModel(
                        key = "player_${chatId}_$messageId",
                        factory = LessonPlayerViewModel.Factory(
                            chatId = chatId,
                            lessonMessageId = messageId,
                            repository = studyRepository,
                            tdLibManager = tdLibManager
                        )
                    )
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(isInPip) {
                        vm.setPipMode(isInPip)
                    }
                    LessonPlayerScreen(
                        uiState = state,
                        chatId = chatId,
                        lessonMessageId = messageId,
                        tdLibManager = tdLibManager,
                        onNavigateBack = { navController.popBackStack() },
                        onNextLesson = { nextId ->
                            navController.navigate(Routes.player(chatId, nextId)) {
                                popUpTo(Routes.player(chatId, messageId)) { inclusive = true }
                            }
                        },
                        onPlaybackSnapshot = vm::onPlaybackSnapshot,
                        onPersistProgress = vm::persistProgress,
                        onPlayerError = vm::onPlaybackError,
                        onRetryStream = vm::retryPlayback,
                        onMarkCompleted = vm::markCompleted,
                        onSpeedChanged = vm::setPlaybackSpeed,
                        onFullscreenChanged = vm::setFullscreen,
                        onToggleTouchLock = vm::toggleTouchLock,
                        onToggleBackgroundAudio = vm::toggleBackgroundAudio,
                        onAddNote = vm::addNote,
                        onDeleteNote = vm::deleteNote,
                        onActivePlaybackChanged = onActivePlaybackChanged,
                        playbackClockFlow = vm.clockState
                    )
                }
            }
        }
    }
}
