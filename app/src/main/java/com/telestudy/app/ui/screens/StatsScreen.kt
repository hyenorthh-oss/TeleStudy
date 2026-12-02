package com.telestudy.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.telestudy.app.ui.model.StatsUiState
import com.telestudy.app.ui.theme.StudioCard
import com.telestudy.app.ui.theme.TabularNumericStyle
import com.telestudy.app.ui.theme.TeleStudyTheme
import com.telestudy.app.ui.theme.bounceClick

@Composable
fun StatsScreen(
    uiState: StatsUiState,
    onSelectCell: (Long) -> Unit
) {
    val palette = TeleStudyTheme.palette

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Estatísticas",
            style = MaterialTheme.typography.headlineMedium,
            color = palette.textPrimary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatMetricCard(
                label = "Sequência Atual",
                value = "${uiState.currentStreakDays} dias",
                icon = Icons.Rounded.LocalFireDepartment,
                modifier = Modifier.weight(1f)
            )
            StatMetricCard(
                label = "Recorde",
                value = "${uiState.bestStreakDays} dias",
                icon = Icons.Rounded.EmojiEvents,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatMetricCard(
                label = "Total de Horas",
                value = uiState.totalHoursText,
                icon = Icons.Rounded.Schedule,
                modifier = Modifier.weight(1f)
            )
            StatMetricCard(
                label = "Aulas Concluídas",
                value = uiState.totalLessonsCompleted.toString(),
                icon = Icons.Rounded.CheckCircle,
                modifier = Modifier.weight(1f)
            )
        }

        StudioCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp)
        ) {
            Text(
                text = "Consistência de Estudos",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Últimas 16 semanas • toque em um dia para ver detalhes",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textMuted
            )
            Spacer(Modifier.height(12.dp))

            val cellShape = remember { RoundedCornerShape(3.5.dp) }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    items = uiState.heatmapWeeks,
                    key = { week -> week.firstOrNull()?.epochDay ?: 0L },
                    contentType = { "heatmap_week" }
                ) { week ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        week.forEach { cell ->
                            val cellColor = when (cell.level) {
                                0 -> palette.surfaceElevated
                                1 -> palette.accent.copy(alpha = 0.28f)
                                2 -> palette.accent.copy(alpha = 0.52f)
                                3 -> palette.accent.copy(alpha = 0.76f)
                                else -> palette.accent
                            }
                            val isSelected = uiState.selectedCell?.epochDay == cell.epochDay
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(cellShape)
                                    .background(cellColor)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(
                                                1.5.dp,
                                                palette.textPrimary,
                                                cellShape
                                            )
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .bounceClick(pressedScale = 0.85f) {
                                        onSelectCell(cell.epochDay)
                                    }
                            )
                        }
                    }
                }
            }

            uiState.selectedCell?.let { selected ->
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surfaceElevated)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "${selected.dateLabel}: ${selected.minutesStudied} min estudados • ${selected.lessonsCompleted} aulas concluídas",
                        style = MaterialTheme.typography.labelLarge.merge(TabularNumericStyle),
                        color = palette.textPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun StatMetricCard(
    label: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    val palette = TeleStudyTheme.palette
    StudioCard(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = palette.textMuted
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium
                .copy(fontWeight = FontWeight.Bold)
                .merge(TabularNumericStyle),
            color = palette.textPrimary
        )
    }
}
