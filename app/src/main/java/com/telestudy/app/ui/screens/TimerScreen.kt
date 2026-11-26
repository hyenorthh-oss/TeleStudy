package com.telestudy.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telestudy.app.ui.model.TimerMode
import com.telestudy.app.ui.model.TimerUiState
import com.telestudy.app.ui.theme.StudioCard
import com.telestudy.app.ui.theme.StudioPrimaryButton
import com.telestudy.app.ui.theme.StudioSecondaryButton
import com.telestudy.app.ui.theme.StudioSegmentedRow
import com.telestudy.app.ui.theme.TabularNumericStyle
import com.telestudy.app.ui.theme.TeleStudyTheme
import com.telestudy.app.ui.theme.bounceClick
import com.telestudy.app.ui.util.TimeFormatters

@Composable
fun TimerScreen(
    uiState: TimerUiState,
    onSelectMode: (TimerMode) -> Unit,
    onSelectPomodoroMinutes: (Int) -> Unit,
    onLinkTarget: (String, Long?) -> Unit,
    onToggleRunPause: () -> Unit,
    onFinishAndSave: () -> Unit,
    onReset: () -> Unit
) {
    val palette = TeleStudyTheme.palette
    val presets = listOf(15, 25, 45, 60)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Cronômetro de Foco",
            style = MaterialTheme.typography.headlineMedium,
            color = palette.textPrimary,
            modifier = Modifier.fillMaxWidth()
        )

        StudioSegmentedRow(modifier = Modifier.fillMaxWidth()) {
            TimerMode.entries.forEach { mode ->
                val selected = uiState.mode == mode
                val shape = RoundedCornerShape((TeleStudyTheme.metrics.cardCornerRadius.value * 0.6f).dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(if (selected) palette.accent else Color.Transparent)
                        .bounceClick(enabled = !uiState.isRunning) { onSelectMode(mode) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) palette.onAccent else palette.textMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        if (uiState.mode == TimerMode.POMODORO) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { mins ->
                    val active = uiState.pomodoroTargetMinutes == mins
                    val shape = RoundedCornerShape(10.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (active) palette.accent.copy(alpha = 0.2f) else palette.surfaceCard)
                            .bounceClick(enabled = !uiState.isRunning) { onSelectPomodoroMinutes(mins) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${mins}m",
                            style = MaterialTheme.typography.labelLarge.merge(TabularNumericStyle),
                            color = if (active) palette.accent else palette.textMuted
                        )
                    }
                }
            }
        }

        // Circular Studio Clock
        val targetSeconds = if (uiState.mode == TimerMode.POMODORO) {
            (uiState.pomodoroTargetMinutes * 60L).coerceAtLeast(1L)
        } else {
            3600L
        }
        val rawFraction = if (uiState.mode == TimerMode.POMODORO) {
            (uiState.remainingSeconds.toFloat() / targetSeconds.toFloat()).coerceIn(0f, 1f)
        } else {
            ((uiState.elapsedSeconds % 3600L).toFloat() / 3600f).coerceIn(0f, 1f)
        }
        val animatedSweep by animateFloatAsState(
            targetValue = rawFraction * 360f,
            animationSpec = tween(durationMillis = 350),
            label = "timerSweep"
        )

        Box(
            modifier = Modifier
                .size(230.dp)
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 10.dp.toPx()
                drawArc(
                    color = palette.surfaceElevated,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
                drawArc(
                    color = palette.accent,
                    startAngle = -90f,
                    sweepAngle = animatedSweep,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val clockSeconds = if (uiState.mode == TimerMode.POMODORO) {
                    uiState.remainingSeconds
                } else {
                    uiState.elapsedSeconds
                }
                Text(
                    text = TimeFormatters.formatTimerClock(clockSeconds),
                    style = MaterialTheme.typography.headlineLarge
                        .copy(fontSize = 38.sp, fontWeight = FontWeight.Bold)
                        .merge(TabularNumericStyle),
                    color = palette.textPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = uiState.linkedLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textMuted,
                    maxLines = 1
                )
            }
        }

        // Control buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StudioPrimaryButton(
                text = if (uiState.isRunning) "Pausar" else "Iniciar",
                icon = if (uiState.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                onClick = onToggleRunPause,
                modifier = Modifier.weight(1.3f)
            )
            StudioSecondaryButton(
                text = "Concluir",
                icon = Icons.Rounded.Check,
                enabled = uiState.elapsedSeconds >= 60L,
                onClick = onFinishAndSave,
                modifier = Modifier.weight(1f)
            )
            StudioSecondaryButton(
                text = "Zerar",
                icon = Icons.Rounded.Refresh,
                onClick = onReset
            )
        }

        // Link to course / subject
        StudioCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp)
        ) {
            Text(
                text = "Vincular sessão a curso ou matéria",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Spacer(Modifier.height(10.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "free_study") {
                    val active = uiState.linkedLabel == "Estudo livre"
                    TargetChip(
                        label = "Estudo livre",
                        selected = active,
                        onClick = { onLinkTarget("Estudo livre", null) }
                    )
                }
                items(uiState.courses, key = { "c_${it.chatId}" }) { course ->
                    val active = uiState.linkedCourseChatId == course.chatId && uiState.linkedLabel == course.title
                    TargetChip(
                        label = course.title,
                        selected = active,
                        onClick = { onLinkTarget(course.title, course.chatId) }
                    )
                }
                items(uiState.subjects, key = { "s_${it.id}" }) { subject ->
                    val active = uiState.linkedLabel == subject.name
                    TargetChip(
                        label = "${subject.shortName} • ${subject.name}",
                        selected = active,
                        onClick = { onLinkTarget(subject.name, subject.linkedCourseChatId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TargetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = TeleStudyTheme.palette
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) palette.accent else palette.surfaceElevated)
            .bounceClick(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) palette.onAccent else palette.textPrimary
        )
    }
}
