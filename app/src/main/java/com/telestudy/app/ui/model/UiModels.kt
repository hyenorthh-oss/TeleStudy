package com.telestudy.app.ui.model

import androidx.compose.runtime.Immutable
import com.telestudy.app.data.preferences.BaseTheme
import com.telestudy.app.data.preferences.UserPreferences
import com.telestudy.app.data.telegram.ImportProgressState
import com.telestudy.app.data.telegram.OfflineStatus
import com.telestudy.app.data.telegram.TdAuthState
import com.telestudy.app.data.telegram.TelegramChatSummary
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class CourseUiModel(
    val chatId: Long,
    val title: String,
    val originalTitle: String,
    val coverPath: String?,
    val viewMode: String,
    val completionPercent: Int,
    val progressFraction: Float,
    val watchedText: String,
    val totalText: String,
    val remainingText: String,
    val completedLessons: Int,
    val totalLessons: Int,
    val dailyGoalMinutes: Int,
    val todayStudiedMinutes: Int
)

@Immutable
data class CoursesUiState(
    val courses: ImmutableList<CourseUiModel> = persistentListOf(),
    val streakDays: Int = 0,
    val authState: TdAuthState = TdAuthState.Uninitialized,
    val authError: String? = null,
    val availableChats: ImmutableList<TelegramChatSummary> = persistentListOf(),
    val isLoadingChats: Boolean = false,
    val importProgress: ImportProgressState = ImportProgressState()
)

@Immutable
data class LessonUiModel(
    val messageId: Long,
    val chatId: Long,
    val moduleName: String,
    val orderIndex: Int,
    val title: String,
    val durationText: String,
    val durationSeconds: Long,
    val thumbnailPath: String?,
    val thumbnailFileId: Int,
    val fileId: Int,
    val fileSize: Long,
    val lastPositionMs: Long,
    val resumeLabel: String?,
    val isCompleted: Boolean,
    val offlineStatus: OfflineStatus = OfflineStatus.NONE,
    val offlineProgress: Float = 0f,
    val notesSearchText: String = ""
)

@Immutable
data class ModuleGroupUiModel(
    val moduleName: String,
    val lessons: ImmutableList<LessonUiModel>,
    val completedCount: Int,
    val totalCount: Int,
    val progressFraction: Float,
    val isExpanded: Boolean
)

@Immutable
data class CourseDetailUiState(
    val course: CourseUiModel? = null,
    val viewMode: String = "MODULES",
    val modules: ImmutableList<ModuleGroupUiModel> = persistentListOf(),
    val linearLessons: ImmutableList<LessonUiModel> = persistentListOf(),
    val customEmptyModules: ImmutableList<String> = persistentListOf(),
    val searchQuery: String = ""
)

@Immutable
data class SubjectUiModel(
    val id: Long,
    val name: String,
    val shortName: String,
    val colorHex: Long,
    val linkedCourseChatId: Long?
)

@Immutable
data class ScheduleSlotUiModel(
    val slotId: Long,
    val dayOfWeek: Int,
    val subjectId: Long,
    val subjectName: String,
    val shortName: String,
    val colorHex: Long,
    val targetMinutes: Int,
    val linkedCourseChatId: Long?,
    val isCompletedToday: Boolean,
    val isLightColor: Boolean = false
)

@Immutable
data class ScheduleDayUiModel(
    val dayOfWeek: Int,
    val shortLabel: String,
    val isToday: Boolean,
    val slots: ImmutableList<ScheduleSlotUiModel>
)

@Immutable
data class ScheduleUiState(
    val days: ImmutableList<ScheduleDayUiModel> = persistentListOf(),
    val subjects: ImmutableList<SubjectUiModel> = persistentListOf(),
    val courses: ImmutableList<CourseUiModel> = persistentListOf(),
    val selectedSlot: ScheduleSlotUiModel? = null
)

enum class TimerMode(val label: String) {
    PROGRESSIVE("Progressivo"),
    POMODORO("Pomodoro")
}

@Immutable
data class TimerUiState(
    val mode: TimerMode = TimerMode.POMODORO,
    val isRunning: Boolean = false,
    val elapsedSeconds: Long = 0L,
    val pomodoroTargetMinutes: Int = 25,
    val remainingSeconds: Long = 25 * 60L,
    val linkedCourseChatId: Long? = null,
    val linkedLabel: String = "Estudo livre",
    val courses: ImmutableList<CourseUiModel> = persistentListOf(),
    val subjects: ImmutableList<SubjectUiModel> = persistentListOf()
)

@Immutable
data class HeatmapCellUiModel(
    val epochDay: Long,
    val dateLabel: String,
    val minutesStudied: Int,
    val lessonsCompleted: Int,
    val level: Int
)

@Immutable
data class StatsUiState(
    val currentStreakDays: Int = 0,
    val bestStreakDays: Int = 0,
    val totalHoursText: String = "0m",
    val totalLessonsCompleted: Int = 0,
    val heatmapWeeks: ImmutableList<ImmutableList<HeatmapCellUiModel>> = persistentListOf(),
    val selectedCell: HeatmapCellUiModel? = null
)

@Immutable
data class LessonNoteUiModel(
    val id: Long,
    val timestampMs: Long,
    val timestampLabel: String,
    val content: String
)

@Immutable
data class PlayerUiState(
    val lesson: LessonUiModel? = null,
    val nextLessonMessageId: Long? = null,
    val notes: ImmutableList<LessonNoteUiModel> = persistentListOf(),
    val playbackSpeed: Float = 1.0f,
    val isFullscreen: Boolean = false,
    val isTouchLocked: Boolean = false,
    val isInPipMode: Boolean = false,
    val studyTimerSeconds: Long = 0L,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isBackgroundAudioEnabled: Boolean = false,
    val fallbackLocalPath: String? = null,
    val isPreparingFallback: Boolean = false,
    val fallbackProgress: Float = 0f,
    val fallbackStatusText: String = "",
    val playerError: String? = null
)

@Immutable
data class AppearanceUiState(
    val preferences: UserPreferences = UserPreferences(),
    val selectedTheme: BaseTheme = BaseTheme.DARK_OBSIDIAN,
    val authState: TdAuthState = TdAuthState.Uninitialized,
    val authError: String? = null,
    val cacheSizeText: String = "0 MB",
    val isClearingCache: Boolean = false,
    val isBusyBackup: Boolean = false,
    val statusBannerMessage: String? = null
)
