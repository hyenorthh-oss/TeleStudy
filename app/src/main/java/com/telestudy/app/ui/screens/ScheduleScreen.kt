package com.telestudy.app.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.telestudy.app.data.preferences.AccentPalette
import com.telestudy.app.ui.model.ScheduleSlotUiModel
import com.telestudy.app.ui.model.ScheduleUiState
import com.telestudy.app.ui.theme.StudioCard
import com.telestudy.app.ui.theme.StudioPrimaryButton
import com.telestudy.app.ui.theme.StudioSecondaryButton
import com.telestudy.app.ui.theme.TabularNumericStyle
import com.telestudy.app.ui.theme.TeleStudyTheme
import com.telestudy.app.ui.theme.bounceClick

@Composable
fun ScheduleScreen(
    uiState: ScheduleUiState,
    onSelectSlot: (Long) -> Unit,
    onCreateSubject: (String, String, Long, Long?) -> Unit,
    onAddSlot: (Int, Long, Int) -> Unit,
    onToggleCompleted: (ScheduleSlotUiModel) -> Unit,
    onStartFocus: (ScheduleSlotUiModel) -> Unit,
    onRemoveSlot: (Long) -> Unit
) {
    val palette = TeleStudyTheme.palette
    var showCreateSubjectDialog by remember { mutableStateOf(false) }
    var showAddBlockDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Cronograma",
                style = MaterialTheme.typography.headlineMedium,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f)
            )
            StudioSecondaryButton(
                text = "Matéria",
                icon = Icons.Rounded.Add,
                onClick = { showCreateSubjectDialog = true }
            )
            Spacer(Modifier.width(8.dp))
            StudioPrimaryButton(
                text = "Bloco",
                icon = Icons.Rounded.Add,
                enabled = uiState.subjects.isNotEmpty(),
                onClick = { showAddBlockDialog = true }
            )
        }

        Spacer(Modifier.height(12.dp))

        // Compact 7-day weekly grid (all 7 columns visible side by side without horizontal scroll).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            uiState.days.forEach { day ->
                val dayShape = RoundedCornerShape(10.dp)
                val borderColor = if (day.isToday) palette.accent else palette.border
                val borderWidth = if (day.isToday) 1.25.dp else TeleStudyTheme.metrics.hairlineBorder

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(dayShape)
                        .background(palette.surfaceCard)
                        .border(borderWidth, borderColor, dayShape)
                        .padding(horizontal = 3.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = day.shortLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (day.isToday) palette.accent else palette.textMuted,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(6.dp))

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(bottom = 4.dp)
                    ) {
                        items(
                            items = day.slots,
                            key = { it.slotId },
                            contentType = { "schedule_block" }
                        ) { slot ->
                            val blockColor = Color(slot.colorHex)
                            val onBlockColor = if (blockColor.luminance() > 0.5f) {
                                Color(0xFF09090B)
                            } else {
                                Color.White
                            }
                            val isSelected = uiState.selectedSlot?.slotId == slot.slotId
                            val blockShape = RoundedCornerShape(7.dp)

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(blockShape)
                                    .background(
                                        if (slot.isCompletedToday) blockColor.copy(alpha = 0.55f)
                                        else blockColor
                                    )
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(1.5.dp, palette.textPrimary, blockShape)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .bounceClick(pressedScale = 0.94f) {
                                        onSelectSlot(slot.slotId)
                                    }
                                    .padding(vertical = 6.dp, horizontal = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = slot.shortName,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = onBlockColor,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip
                                )
                                if (slot.isCompletedToday) {
                                    Spacer(Modifier.height(2.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Concluído",
                                        tint = onBlockColor,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Dynamic detail panel directly below the 7-day grid.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(spring(dampingRatio = 0.8f, stiffness = 400f))
        ) {
            val selected = uiState.selectedSlot
            if (selected != null) {
                StudioCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(selected.colorHex))
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selected.subjectName,
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary
                            )
                            Text(
                                text = "Previsto: ${selected.targetMinutes} min",
                                style = MaterialTheme.typography.bodyMedium.merge(TabularNumericStyle),
                                color = palette.textMuted
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StudioSecondaryButton(
                            text = if (selected.isCompletedToday) "Desmarcar" else "Concluir",
                            icon = Icons.Rounded.Check,
                            onClick = { onToggleCompleted(selected) },
                            modifier = Modifier.weight(1f)
                        )
                        StudioPrimaryButton(
                            text = "Iniciar Foco",
                            icon = Icons.Rounded.PlayArrow,
                            onClick = { onStartFocus(selected) },
                            modifier = Modifier.weight(1f)
                        )
                        StudioSecondaryButton(
                            text = "Remover",
                            icon = Icons.Rounded.DeleteOutline,
                            tint = palette.danger,
                            onClick = { onRemoveSlot(selected.slotId) }
                        )
                    }
                }
            } else if (uiState.subjects.isEmpty()) {
                StudioCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                ) {
                    Text(
                        text = "Crie uma matéria em \"+ Matéria\" e adicione blocos na grade semanal.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textMuted
                    )
                }
            }
        }
    }

    if (showCreateSubjectDialog) {
        CreateSubjectDialog(
            courses = uiState.courses,
            onDismiss = { showCreateSubjectDialog = false },
            onSave = { name, shortName, colorHex, linkedChatId ->
                onCreateSubject(name, shortName, colorHex, linkedChatId)
                showCreateSubjectDialog = false
            }
        )
    }

    if (showAddBlockDialog) {
        AddScheduleBlockDialog(
            uiState = uiState,
            onDismiss = { showAddBlockDialog = false },
            onSave = { day, subjectId, minutes ->
                onAddSlot(day, subjectId, minutes)
                showAddBlockDialog = false
            }
        )
    }
}

@Composable
private fun CreateSubjectDialog(
    courses: kotlinx.collections.immutable.ImmutableList<com.telestudy.app.ui.model.CourseUiModel>,
    onDismiss: () -> Unit,
    onSave: (String, String, Long, Long?) -> Unit
) {
    val palette = TeleStudyTheme.palette
    var name by remember { mutableStateOf("") }
    var shortName by remember { mutableStateOf("") }
    var selectedColor by remember { mutableLongStateOf(AccentPalette.EmeraldFocus.colorHex) }
    var linkedCourseId by remember { mutableStateOf<Long?>(null) }

    val subjectColors = listOf(
        0xFF10B981L,
        0xFF06B6D4L,
        0xFFF59E0BL,
        0xFFEF4444L,
        0xFF8B5CF6L,
        0xFF3B82F6L
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = { Text("Nova Matéria", color = palette.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome (ex: Matemática)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = shortName,
                    onValueChange = { shortName = it.uppercase().take(4) },
                    label = { Text("Sigla (3-4 letras, ex: MAT)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Cor do bloco",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    subjectColors.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .then(
                                    if (selectedColor == hex) {
                                        Modifier.border(2.dp, palette.textPrimary, CircleShape)
                                    } else {
                                        Modifier
                                    }
                                )
                                .bounceClick { selectedColor = hex }
                        )
                    }
                }
                if (courses.isNotEmpty()) {
                    Text(
                        text = "Vincular a curso (opcional)",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textMuted
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(courses, key = { it.chatId }) { course ->
                            val active = linkedCourseId == course.chatId
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (active) palette.accent else palette.surfaceElevated)
                                    .bounceClick {
                                        linkedCourseId = if (active) null else course.chatId
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = course.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) palette.onAccent else palette.textPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onSave(name, shortName, selectedColor, linkedCourseId) }
            ) {
                Text("Criar", color = palette.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = palette.textMuted)
            }
        }
    )
}

@Composable
private fun AddScheduleBlockDialog(
    uiState: ScheduleUiState,
    onDismiss: () -> Unit,
    onSave: (Int, Long, Int) -> Unit
) {
    val palette = TeleStudyTheme.palette
    var selectedDay by remember { mutableIntStateOf(1) }
    var selectedSubjectId by remember {
        mutableLongStateOf(uiState.subjects.firstOrNull()?.id ?: 0L)
    }
    var minutesInput by remember { mutableStateOf("50") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = { Text("Adicionar Bloco", color = palette.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Dia da semana",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textMuted
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(uiState.days, key = { it.dayOfWeek }) { day ->
                        val active = selectedDay == day.dayOfWeek
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) palette.accent else palette.surfaceElevated)
                                .bounceClick { selectedDay = day.dayOfWeek }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = day.shortLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) palette.onAccent else palette.textPrimary
                            )
                        }
                    }
                }

                Text(
                    text = "Matéria",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textMuted
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(uiState.subjects, key = { it.id }) { subject ->
                        val active = selectedSubjectId == subject.id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (active) Color(subject.colorHex) else palette.surfaceElevated
                                )
                                .bounceClick { selectedSubjectId = subject.id }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "${subject.shortName} • ${subject.name}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) Color.White else palette.textPrimary
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = minutesInput,
                    onValueChange = { minutesInput = it.filter(Char::isDigit) },
                    label = { Text("Duração prevista (minutos)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedSubjectId != 0L,
                onClick = {
                    onSave(selectedDay, selectedSubjectId, minutesInput.toIntOrNull() ?: 50)
                }
            ) {
                Text("Adicionar", color = palette.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = palette.textMuted)
            }
        }
    )
}
