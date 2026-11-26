package com.telestudy.app.ui.viewmodel

import com.telestudy.app.data.local.entity.CourseEntity
import com.telestudy.app.data.local.entity.LessonEntity
import com.telestudy.app.ui.model.CourseUiModel
import com.telestudy.app.ui.model.LessonUiModel
import com.telestudy.app.ui.util.TimeFormatters
import kotlin.math.roundToInt

fun CourseEntity.toUiModel(): CourseUiModel {
    val fraction = when {
        totalDurationSeconds > 0L ->
            (watchedDurationSeconds.toFloat() / totalDurationSeconds.toFloat()).coerceIn(0f, 1f)
        totalLessons > 0 ->
            (completedLessons.toFloat() / totalLessons.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
    val remainingSeconds = (totalDurationSeconds - watchedDurationSeconds).coerceAtLeast(0L)
    return CourseUiModel(
        chatId = chatId,
        title = customTitle,
        originalTitle = originalTelegramTitle,
        coverPath = customCoverUri,
        viewMode = viewMode,
        completionPercent = (fraction * 100f).roundToInt().coerceIn(0, 100),
        progressFraction = fraction,
        watchedText = TimeFormatters.formatHoursMinutes(watchedDurationSeconds),
        totalText = TimeFormatters.formatHoursMinutes(totalDurationSeconds),
        remainingText = if (remainingSeconds > 0L) {
            "Faltam ${TimeFormatters.formatHoursMinutes(remainingSeconds)}"
        } else {
            "Concluído"
        },
        completedLessons = completedLessons,
        totalLessons = totalLessons,
        dailyGoalMinutes = dailyGoalMinutes,
        todayStudiedMinutes = todayStudiedMinutes
    )
}

fun LessonEntity.toUiModel(): LessonUiModel {
    val resumeLabel = if (!isCompleted && lastPositionMs > 5_000L) {
        "Continuar de ${TimeFormatters.formatTimestampMs(lastPositionMs)}"
    } else {
        null
    }
    return LessonUiModel(
        messageId = messageId,
        chatId = chatId,
        moduleName = moduleName,
        orderIndex = orderIndex,
        title = title,
        durationText = TimeFormatters.formatDurationSeconds(durationSeconds),
        durationSeconds = durationSeconds,
        thumbnailPath = thumbnailPath,
        thumbnailFileId = thumbnailFileId,
        fileId = fileId,
        fileSize = fileSize,
        lastPositionMs = lastPositionMs,
        resumeLabel = resumeLabel,
        isCompleted = isCompleted
    )
}
